package com.proxyguard.core

import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/** Test certificates made fresh on every run with the JDK's keytool. No keys are kept in the repository. */
class TestCert(cn: String, san: String, args: List<String> = emptyList()) {
    val store: KeyStore
    init {
        val f = File.createTempFile("lab", ".p12").apply { delete() }
        val cmd = listOf(File(System.getProperty("java.home"), "bin/keytool").path, "-genkeypair", "-alias", "k", "-keyalg", "RSA",
            "-keysize", "2048", "-dname", "CN=$cn", "-ext", "san=$san", "-storetype", "PKCS12", "-keystore", f.path,
            "-storepass", "lab-only", "-validity", "30") + args
        val p = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        check(p.waitFor() == 0) { out }
        store = KeyStore.getInstance("PKCS12").apply { f.inputStream().use { load(it, "lab-only".toCharArray()) } }
        f.delete()
    }
    val server: SSLContext = SSLContext.getInstance("TLS").apply {
        init(KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, "lab-only".toCharArray()) }.keyManagers, null, null)
    }
    val trust: X509TrustManager by lazy {
        val ks = KeyStore.getInstance("PKCS12").apply { load(null); setCertificateEntry("a", store.getCertificate("k")) }
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }.trustManagers.first() as X509TrustManager
    }

    companion object {
        private const val NAMES = "dns:www.wikipedia.org,dns:github.com,dns:www.cloudflare.com,dns:httpbin.org,dns:web.lab,dns:api.ipify.org,dns:api6.ipify.org,dns:api.ipapi.is,dns:vpn.lab," +
            "ip:1.1.1.1,ip:2606:4700:4700::1111,ip:127.0.0.1"
        val good by lazy { TestCert("Lab Trusted", NAMES) }
        val mitm by lazy { TestCert("Evil Inspection CA", NAMES) }
        val expired by lazy { TestCert("Lab Trusted", NAMES, listOf("-startdate", "2020/01/01 00:00:00", "-validity", "10")) }
    }
}

class Req(val line: String, val headers: List<Pair<String, String>>) {
    val target get() = line.split(' ')[1]
    fun h(n: String) = headers.firstOrNull { it.first.equals(n, true) }?.second
}

open class Server(private val tls: SSLContext? = null, private val handle: Server.(Req, Socket) -> Unit) : Closeable {
    private val ss = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val port = ss.localPort
    val seen = CopyOnWriteArrayList<Req>()
    init {
        thread(isDaemon = true) {
            while (true) {
                val s = try { ss.accept() } catch (_: Exception) { break }
                thread(isDaemon = true) {
                    try {
                        s.soTimeout = 5000
                        val c = if (tls == null) s else tls.socketFactory.createSocket(s, null, port, true).also { (it as javax.net.ssl.SSLSocket).useClientMode = false }
                        while (true) { val r = readReq(c.getInputStream()) ?: break; seen += r; handle(r, c); if (c.isClosed || r.line.startsWith("CONNECT")) break }
                        c.close()
                    } catch (_: Exception) {} finally { s.close() }
                }
            }
        }
    }
    override fun close() = ss.close()
    companion object {
        fun readReq(i: InputStream): Req? {
            val lines = ArrayList<String>(); val b = StringBuilder()
            while (true) {
                val c = i.read(); if (c < 0) return null
                if (c == 10) { val l = b.toString().trimEnd('\r'); b.clear(); if (l.isEmpty()) break; lines += l } else b.append(c.toChar())
            }
            return Req(lines[0], lines.drop(1).map { it.substringBefore(':') to it.substringAfter(':').trim() })
        }
        fun send(s: Socket, status: String, body: String = "", vararg h: String) {
            s.getOutputStream().apply {
                write(("HTTP/1.1 $status\r\n" + h.joinToString("") { "$it\r\n" } + "Content-Length: ${body.toByteArray().size}\r\n\r\n$body").toByteArray()); flush()
            }
        }
    }
}

/** Plays every outside test server. [ip] is the address the visitor appears to come from. */
class FakeWeb(
    val ip: String, cert: TestCert? = null,
    val knownText: String = "success\n", val strip: Boolean = false, val addHeaders: Map<String, String> = emptyMap(),
    val country: String = "DE", val dns: (String) -> String? = { null }, val places: Map<String, String> = emptyMap(),
) : Server(cert?.server, { r, s ->
    val path = "/" + r.target.substringAfter("://").substringAfter('/', "")
    val secure = cert != null
    when {
        path.startsWith("/cdn-cgi/trace") -> send(s, "200 OK", "fl=1\nip=$ip\nts=1\nloc=$country\n")
        path.startsWith("/dns-query") -> {
            val n = path.substringAfter("name=").substringBefore('&'); val t = path.substringAfter("type=")
            val a = dns("$t $n"); val code = when (t) { "A" -> 1; "PTR" -> 12; else -> 16 }
            send(s, "200 OK", "{\"Status\":${if (a == null) 3 else 0}" + (a?.let { ",\"Answer\":[{\"type\":$code,\"data\":\"$it\"}]" } ?: "") + "}")
        }
        path.startsWith("/?q=") -> send(s, "200 OK", places[path.substringAfter("q=")] ?: "{}")
        path.startsWith("/generate_204") -> send(s, "204 No Content")
        path.startsWith("/success.txt") -> send(s, "200 OK", knownText)
        path.startsWith("/get") -> {
            val all = r.headers.toMap() + (if (secure) emptyMap() else addHeaders)
            send(s, "200 OK", "{\"headers\":{" + all.entries.joinToString(",") { "\"${it.key}\":\"${it.value}\"" } + "}}")
        }
        secure -> send(s, "200 OK", "secure page")
        strip -> send(s, "200 OK", "<html>login</html>")
        else -> send(s, "301 Moved", "", "Location: https://${r.h("Host")}/")
    }
})

class StunServer(private val answer: String) : Closeable {
    private val s = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
    val port = s.localPort
    init {
        thread(isDaemon = true) {
            val b = ByteArray(1024)
            while (true) try {
                val p = DatagramPacket(b, b.size); s.receive(p)
                val a = InetAddress.getByName(answer).address
                val r = ByteArray(20 + 8 + a.size); r[0] = 1; r[1] = 1; r[3] = (8 + a.size).toByte()
                b.copyInto(r, 4, 4, 20); r[21] = 0x20; r[23] = (4 + a.size).toByte(); r[25] = if (a.size == 4) 1 else 2
                for (i in a.indices) r[28 + i] = (a[i].toInt() xor r[4 + i].toInt()).toByte()
                s.send(DatagramPacket(r, r.size, p.socketAddress))
            } catch (_: Exception) { break }
        }
    }
    override fun close() = s.close()
}

/** A network that leads to local servers, so tests never touch the internet. */
class FakeNet(
    private val http: Server?, private val https: Server?, private val https6: Server? = null, private val stun: StunServer? = null,
    private val resolver: String = "198.51.100.53", private val proxy: Pair<Int, Server>? = null, private val blocked: Boolean = false,
    /** Ports that answer on the phone itself or on its network address. */
    private val phonePorts: Map<String, Int> = emptyMap(), private val quic: Boolean = false, private val answersEverything: Boolean = false,
    private val serverPorts: Map<Int, Int> = emptyMap(),
) : NetPath, Closeable {
    override fun connect(address: InetAddress, port: Int, timeoutMs: Int): Socket {
        if (blocked) throw BypassBlocked(java.net.SocketException("EPERM"))
        if (address.isLoopbackAddress || address.isSiteLocalAddress && phonePorts.isNotEmpty()) {
            val p = phonePorts["${address.hostAddress}:$port"] ?: throw java.net.ConnectException("refused")
            return Socket().apply { connect(InetSocketAddress("127.0.0.1", p), timeoutMs) }
        }
        serverPorts[port]?.let { p -> return Socket().apply { connect(InetSocketAddress("127.0.0.1", p), timeoutMs) } }
        if (port !in setOf(80, 443) && port != proxy?.first && !answersEverything) throw java.net.ConnectException("refused")
        val to = when {
            proxy != null && port == proxy.first -> proxy.second
            address is java.net.Inet6Address -> https6
            port == 443 -> https
            else -> http
        } ?: throw NoRouteToHostException()
        return Socket().apply { connect(InetSocketAddress("127.0.0.1", to.port), timeoutMs) }
    }
    override fun resolve(host: String): List<InetAddress> =
        listOf(InetAddress.getByName(if (host == Endpoints().dnsWhoami) resolver else "192.0.2.10"))
    override fun udp() = object : DatagramSocket() {
        override fun send(p: DatagramPacket) {
            if (p.port == 443) { if (quic) { // plays a QUIC server: version 0, our IDs swapped
                val q = p.data; val r = ByteArray(27); r[0] = 0x80.toByte(); r[5] = 8; q.copyInto(r, 6, 15, 23); r[14] = 8; q.copyInto(r, 15, 6, 14)
                DatagramSocket().use { it.send(DatagramPacket(r, r.size, InetAddress.getByName("127.0.0.1"), localPort)) }
            } } else if (stun != null) { p.socketAddress = InetSocketAddress("127.0.0.1", stun.port); super.send(p) }
        }
    }
    override fun close() { http?.close(); https?.close(); https6?.close(); stun?.close(); proxy?.second?.close() }
}

class FakePlatform(
    override val snapshot: Snapshot, override val active: NetPath, override val underlying: NetPath?,
    private val ice: List<IceCandidate>? = emptyList(), override val trust: X509TrustManager = TestCert.good.trust,
) : Platform {
    override suspend fun webRtc(stunHost: String, stunPort: Int) = ice
}

/** A SOCKS5 port as VPN apps open it, with or without a password. */
class SocksDoor(private val login: Boolean) : Closeable {
    private val ss = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")); val port = ss.localPort
    init {
        thread(isDaemon = true) {
            while (true) { val s = try { ss.accept() } catch (_: Exception) { break }
                try { s.soTimeout = 1000; val i = s.getInputStream(); if (i.read() == 5) { repeat(i.read()) { i.read() }; s.getOutputStream().write(byteArrayOf(5, if (login) -1 else 0)) } } catch (_: Exception) {} finally { s.close() } }
        }
    }
    override fun close() = ss.close()
}
