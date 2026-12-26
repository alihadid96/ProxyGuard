package com.proxyguard.auditor.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.system.ErrnoException
import android.system.OsConstants
import com.proxyguard.core.BypassBlocked
import com.proxyguard.core.ConnectionKind
import com.proxyguard.core.NetPath
import com.proxyguard.core.Snapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/** What the phone is connected through right now, with the Android handles needed to test it. */
data class Live(
    val snapshot: Snapshot,
    val active: Network? = null,
    val underlying: Network? = null,
    val privateDns: Boolean = false,
) {
    /** The real network, whether or not a VPN sits on top. A recorded address is only valid on this one. */
    val baseNetwork: Long? get() = (underlying ?: active)?.networkHandle
}

@Singleton
class ConnectionReader @Inject constructor(@ApplicationContext context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    val changes: Flow<Live> = callbackFlow {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(read()) }
            override fun onLost(network: Network) { trySend(read()) }
            override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) { trySend(read()) }
            override fun onCapabilitiesChanged(network: Network, nc: NetworkCapabilities) { trySend(read()) }
        }
        trySend(read())
        cm.registerDefaultNetworkCallback(cb)
        awaitClose { cm.unregisterNetworkCallback(cb) }
    }.conflate()

    /** Reads only what Android already knows. Sends no traffic. */
    fun read(): Live {
        val active = cm.activeNetwork ?: return Live(Snapshot(ConnectionKind.OFFLINE))
        val caps = cm.getNetworkCapabilities(active) ?: return Live(Snapshot(ConnectionKind.OFFLINE))
        val lp = cm.getLinkProperties(active) ?: return Live(Snapshot(ConnectionKind.OFFLINE))
        @Suppress("DEPRECATION") // The replacement only reports changes; a one-off list is what is needed here.
        val others = cm.allNetworks.filter { it != active }.mapNotNull { n -> cm.getNetworkCapabilities(n)?.let { n to it } }
        val privateDns = Build.VERSION.SDK_INT >= 28 && lp.isPrivateDnsActive

        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
            val real = others.filter {
                it.second.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) && it.second.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }.sortedByDescending { (_, c) -> transports.count { (t, _) -> c.hasTransport(t) && caps.hasTransport(t) } }.firstOrNull()?.first
            val ulp = real?.let(cm::getLinkProperties)
            return Live(
                Snapshot(
                    kind = ConnectionKind.VPN,
                    transport = transport(caps).ifEmpty { real?.let(cm::getNetworkCapabilities)?.let(::transport).orEmpty() },
                    interfaceName = lp.interfaceName,
                    dnsServers = lp.dnsServers.text(),
                    hasIpv4Default = lp.covers(v4 = true),
                    hasIpv6Default = lp.covers(v4 = false),
                    underlyingDns = ulp?.dnsServers?.text().orEmpty(),
                    underlyingAddresses = ulp?.linkAddresses?.map { it.address }?.text().orEmpty(),
                    mtu = mtu(lp),
                ),
                active, real, privateDns,
            )
        }

        // The second one is a device-wide proxy, such as one set by an administrator.
        val proxy = lp.httpProxy ?: cm.defaultProxy
        val script = proxy != null && proxy.pacFileUrl != null && proxy.pacFileUrl != Uri.EMPTY
        val hasProxy = proxy != null && !proxy.host.isNullOrBlank() && proxy.port > 0
        val kind = when {
            others.any { it.second.hasTransport(NetworkCapabilities.TRANSPORT_VPN) } || tunnelInterfaceUp() -> ConnectionKind.VPN_NOT_FOR_THIS_APP
            script -> ConnectionKind.PROXY_SCRIPT
            hasProxy -> ConnectionKind.WIFI_PROXY
            else -> ConnectionKind.NONE
        }
        return Live(
            Snapshot(
                kind, transport(caps), lp.interfaceName, lp.dnsServers.text(), lp.covers(true), lp.covers(false),
                proxyHost = proxy?.host?.takeIf { kind == ConnectionKind.WIFI_PROXY }, proxyPort = proxy?.port?.takeIf { kind == ConnectionKind.WIFI_PROXY } ?: 0,
            ),
            active, null, privateDns,
        )
    }

    private fun transport(c: NetworkCapabilities) = transports.firstOrNull { c.hasTransport(it.first) }?.second.orEmpty()
    private fun List<InetAddress>.text() = mapNotNull { it.hostAddress?.substringBefore('%') }

    /** True when every address of the family is routed into the network, as one route or as two halves. */
    private fun LinkProperties.covers(v4: Boolean): Boolean {
        val r = routes.filter { (it.destination.address is Inet4Address) == v4 && "unreachable" !in it.toString() && "throw" !in it.toString() }
        return r.any { it.isDefaultRoute } || r.filter { it.destination.prefixLength == 1 }.map { it.destination.address }.distinct().size == 2
    }

    private fun mtu(lp: LinkProperties): Int {
        if (Build.VERSION.SDK_INT >= 29 && lp.mtu > 0) return lp.mtu
        return try { lp.interfaceName?.let(NetworkInterface::getByName)?.mtu ?: 0 } catch (_: IOException) { 0 }
    }

    private fun tunnelInterfaceUp(): Boolean = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().any { Regex("""(tun|wg|ppp)\d+""").matches(it.name) && it.isUp }
    } catch (_: IOException) { false }

    private companion object {
        val transports = listOf(
            NetworkCapabilities.TRANSPORT_WIFI to "WIFI",
            NetworkCapabilities.TRANSPORT_CELLULAR to "MOBILE",
            NetworkCapabilities.TRANSPORT_ETHERNET to "ETHERNET",
        )
    }
}

/** A path through the network ordinary apps use, or through one [network] when given. */
class AndroidPath(private val network: Network?) : NetPath {
    override fun connect(address: InetAddress, port: Int, timeoutMs: Int): Socket {
        val s = Socket()
        try {
            guard { network?.bindSocket(s) }
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(address, port), timeoutMs)
            return s
        } catch (e: Throwable) { s.close(); throw e }
    }

    override fun resolve(host: String): List<InetAddress> =
        (network?.getAllByName(host) ?: InetAddress.getAllByName(host)).toList()

    override fun udp(): DatagramSocket {
        val s = DatagramSocket()
        try { guard { network?.bindSocket(s) }; return s } catch (e: Throwable) { s.close(); throw e }
    }

    /** Android answers EPERM when the VPN does not let apps choose another network. */
    private fun guard(f: () -> Unit) = try { f() } catch (e: IOException) {
        val refused = generateSequence<Throwable>(e) { it.cause }.take(8)
            .any { it is ErrnoException && (it.errno == OsConstants.EPERM || it.errno == OsConstants.EACCES) }
        throw if (refused) BypassBlocked(e) else e
    }
}
