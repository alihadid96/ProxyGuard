package com.proxyguard.core

import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout

/** Every outside address the audit may contact. All are shown to the user before a test. */
data class Endpoints(
    val ipV4: String = "https://1.1.1.1/cdn-cgi/trace",
    val ipV6: String = "https://[2606:4700:4700::1111]/cdn-cgi/trace",
    /** Its A record answers with the address of the DNS server that asked. */
    val dnsWhoami: String = "whoami.akamai.net",
    val stunHost: String = "stun.cloudflare.com",
    val stunPort: Int = 3478,
    val tls: List<String> = listOf("https://www.wikipedia.org/", "https://github.com/", "https://www.cloudflare.com/"),
    val emptyPage: String = "http://connectivitycheck.gstatic.com/generate_204",
    val knownPage: String = "http://detectportal.firefox.com/success.txt",
    val knownText: String = "success",
    val redirectsToHttps: String = "http://www.wikipedia.org/",
    val echoHttp: String = "http://httpbin.org/get?show_env=1",
    val echoHttps: String = "https://httpbin.org/get?show_env=1",
    val download: String = "https://speed.cloudflare.com/__down?bytes=10000000",
    val portProbeHost: String = "1.1.1.1",
) {
    fun withOwnIpCheck(url: String) = copy(ipV4 = url, ipV6 = url)
}

data class AuditOptions(
    val external: Boolean = true,
    /** The user confirmed they own the proxy or may test it. Needed for the two active proxy probes. */
    val mayProbeProxy: Boolean = false,
    val endpoints: Endpoints = Endpoints(),
)

/** The phone's normal public address, recorded with the VPN off. Lives in memory only. */
data class Baseline(val ipv4: String?, val ipv6: String?)

data class IceCandidate(val type: String, val address: String)

interface Platform {
    val snapshot: Snapshot
    /** What ordinary apps use right now. */
    val active: NetPath
    /** The network beneath the VPN, when Android shows it. */
    val underlying: NetPath?
    val trust: X509TrustManager
    /** Runs a real WebRTC session in a WebView. Null when it could not run. */
    suspend fun webRtc(stunHost: String, stunPort: Int): List<IceCandidate>?
}

class AuditContext(val platform: Platform, val options: AuditOptions, private val baseline: Baseline?) {
    val snap get() = platform.snapshot
    val ep get() = options.endpoints
    val isProxy get() = snap.kind == ConnectionKind.WIFI_PROXY
    val isVpn get() = snap.kind == ConnectionKind.VPN
    val bag = SocketBag()
    val proxy = if (isProxy) ProxyAddress(checkNotNull(snap.proxyHost), snap.proxyPort) else null

    /** Travels the way a browser would: through the Wi-Fi proxy when there is one. */
    val web = Http(platform.active, platform.trust, bag, proxy)
    /** Skips the VPN or proxy. Null when Android offers no such route. */
    private val direct = if (isProxy) Http(platform.active, platform.trust, bag)
        else platform.underlying?.let { Http(it, platform.trust, bag) }

    private val memo = HashMap<String, Result<Any?>>()

    /** Blocking work that Cancel and timeouts can end immediately. */
    suspend fun <T> io(block: () -> T): T = suspendCancellableCoroutine { c ->
        val f = pool.submit { c.resumeWith(runCatching(block)) }
        c.invokeOnCancellation { bag.close(); f.cancel(true) }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> once(key: String, block: suspend () -> T): T {
        memo[key]?.let { return it.getOrThrow() as T }
        val r = try { Result.success(block()) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Result.failure(e) }
        memo[key] = r
        return r.getOrThrow()
    }

    private fun ipFrom(r: HttpResponse, v6: Boolean): String {
        val text = Regex("""(?m)^ip=(.+)$""").find(r.text)?.groupValues?.get(1) ?: r.text.take(4000)
        return Ip.findAll(text).firstOrNull { (it is java.net.Inet6Address) == v6 }?.hostAddress?.substringBefore('%')
            ?: throw IOException("no address in the answer")
    }

    private suspend fun quiet(f: suspend () -> String?): String? =
        try { f() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    suspend fun seenV4(): String? = quiet { once("v4") { io { ipFrom(web.get(ep.ipV4, Family.V4), false) } } }
    suspend fun seenV6(): String? = if (isProxy) null else quiet { once("v6") { io { ipFrom(web.get(ep.ipV6, Family.V6), true) } } }

    /** Throws [BypassBlocked] when Android forbids it. Null when there is no other network to try. */
    suspend fun directV4(): String? = direct?.let { d -> once("d4") { io { ipFrom(d.get(ep.ipV4, Family.V4), false) } } }

    private fun publicUnderlying(v6: Boolean) = snap.underlyingAddresses.firstOrNull { a ->
        Ip.parse(a)?.let { !Ip.isPrivate(it) && (it is java.net.Inet6Address) == v6 } == true
    }

    suspend fun realV4(): String? = (if (options.external) quiet { directV4() } else null) ?: baseline?.ipv4 ?: publicUnderlying(false)
    fun realV6(): String? = publicUnderlying(true) ?: baseline?.ipv6

    suspend fun isReal(ip: String?): Boolean =
        ip != null && (Ip.same(ip, realV4()) || (Ip.isV6(ip) && Ip.sameNetwork(ip, realV6())))

    suspend fun webRtc(): List<IceCandidate>? = once("rtc") { platform.webRtc(ep.stunHost, ep.stunPort) }

    companion object {
        private val pool = Executors.newCachedThreadPool(ThreadFactory { r -> Thread(r, "audit").apply { isDaemon = true } })
    }
}

interface SecurityCheck {
    val id: String
    val category: Category
    val severity: Severity
    val timeoutMs: Long get() = 15_000
    suspend fun run(c: AuditContext): CheckResult
}

sealed interface AuditEvent {
    data class Started(val index: Int, val total: Int, val checkId: String) : AuditEvent
    data class Finished(val result: CheckResult) : AuditEvent
}

class Auditor(private val checks: List<SecurityCheck> = allChecks) {
    val total get() = checks.size

    /** Cancelling the collector closes every open socket at once. */
    fun run(platform: Platform, options: AuditOptions, baseline: Baseline?): Flow<AuditEvent> = channelFlow {
        val c = AuditContext(platform, options, baseline)
        try {
            checks.forEachIndexed { i, check ->
                send(AuditEvent.Started(i, checks.size, check.id))
                val r = try {
                    withTimeout(check.timeoutMs) { check.run(c) }
                } catch (_: TimeoutCancellationException) {
                    check.result(Status.NOT_TESTED, "no_answer", listOf(Evidence("Result", "timed out")))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The class name is enough to diagnose. Messages can carry server text.
                    check.result(Status.NOT_TESTED, "no_answer", listOf(Evidence("Result", e.javaClass.simpleName)))
                }
                send(AuditEvent.Finished(r.copy(evidence = r.evidence.map { Evidence(it.label, Redactor.clean(it.value)) })))
            }
        } finally { c.bag.close() }
    }
}

internal fun SecurityCheck.result(
    s: Status, code: String, ev: List<Evidence> = emptyList(), cap: Cap? = null, sev: Severity = severity,
) = CheckResult(id, category, s, sev, code, ev, setOfNotNull(cap))
