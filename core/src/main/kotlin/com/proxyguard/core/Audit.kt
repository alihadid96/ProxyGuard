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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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
    /** Used when the first IP check does not answer, as some networks block it. */
    val ipV4Backup: String = "https://api.ipify.org/",
    val ipV6Backup: String = "https://api6.ipify.org/",
    val dnsOverHttps: String = "https://1.1.1.1/dns-query",
    val ipInfo: String = "https://api.ipapi.is/",
    val quicHost: String = "1.1.1.1",
    val quicPort: Int = 443,
    val timing: String = "https://1.1.1.1/cdn-cgi/trace",
) {
    fun withOwnIpCheck(url: String) = copy(ipV4 = url, ipV6 = url, ipV4Backup = url, ipV6Backup = url)
}

data class AuditOptions(
    val external: Boolean = true,
    /** The user confirmed they own the proxy or may test it. Needed for the two active proxy probes. */
    val mayProbeProxy: Boolean = false,
    val endpoints: Endpoints = Endpoints(),
    val server: ServerInfo? = null,
    /** What the user is connected with. A Wi-Fi proxy is always tested as a proxy. */
    val mode: TestMode = TestMode.VPN,
    val language: String = java.util.Locale.getDefault().language,
    val timeZone: String = java.util.TimeZone.getDefault().id,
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
    val mode = if (isProxy) TestMode.PROXY else options.mode
    val testsVpn get() = isVpn && mode == TestMode.VPN
    val bag = SocketBag()
    val proxy = if (isProxy) ProxyAddress(checkNotNull(snap.proxyHost), snap.proxyPort) else null

    /** Travels the way a browser would: through the Wi-Fi proxy when there is one. */
    val web = Http(platform.active, platform.trust, bag, proxy)
    /** Skips the VPN or proxy. Null when Android offers no such route. */
    private val direct = if (isProxy) Http(platform.active, platform.trust, bag)
        else platform.underlying?.let { Http(it, platform.trust, bag) }

    private val memo = java.util.concurrent.ConcurrentHashMap<String, Result<Any?>>()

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

    private fun ipFrom(answer: String, v6: Boolean): String {
        val text = Regex("""(?m)^ip=(.+)$""").find(answer)?.groupValues?.get(1) ?: answer.take(4000)
        return Ip.findAll(text).firstOrNull { (it is java.net.Inet6Address) == v6 }?.hostAddress?.substringBefore('%')
            ?: throw IOException("no address in the answer")
    }

    private suspend fun quiet(f: suspend () -> String?): String? =
        try { f() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    private suspend fun trace4(): String = once("t4") {
        val first = quiet { io { web.get(ep.ipV4, Family.V4).text.also { ipFrom(it, false) } } }
        first ?: io { web.get(ep.ipV4Backup, Family.V4).text }
    }

    /** Country of the address websites see, as two letters. */
    suspend fun exitCountry(): String? = quiet { Regex("""(?m)^loc=([A-Z]{2})$""").find(trace4())?.groupValues?.get(1) } ?: seenV4()?.let { lookup(it)?.country }

    /** DNS over HTTPS, so record types Android's own resolver cannot return still work. Null means no answer. */
    suspend fun doh(name: String, type: String): List<String>? = try {
        once("doh $type $name") {
            io {
                val r = web.get("${ep.dnsOverHttps}?name=$name&type=$type", accept = "application/dns-json")
                val o = Json.parseToJsonElement(r.text).jsonObject
                val status = o.getValue("Status").jsonPrimitive.content
                if (status != "0" && status != "3") throw IOException("dns error")
                val wanted = when (type) { "A" -> "1"; "PTR" -> "12"; else -> "16" }
                o["Answer"]?.jsonArray.orEmpty().map { it.jsonObject }.filter { it.getValue("type").jsonPrimitive.content == wanted }
                    .map { it.getValue("data").jsonPrimitive.content.trim('"', '.', ' ') }
            }
        }
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    /** Owner and network number from the public routing registry. No key and no daily limit. */
    suspend fun owner(ip: String): Owner? {
        val a = Ip.parse(ip) ?: return null
        val zone = if (a is java.net.Inet4Address) "origin.asn.cymru.com" else "origin6.asn.cymru.com"
        val number = doh("${Ip.reversed(a)}.$zone", "TXT")?.firstOrNull()?.substringBefore('|')?.trim()?.substringBefore(' ')?.toIntOrNull() ?: return null
        return Owner(number, doh("AS$number.asn.cymru.com", "TXT")?.firstOrNull()?.substringAfterLast('|')?.trim().orEmpty())
    }

    /** Place and time zone. The free service allows 30 questions a day per address, so it may not answer. */
    suspend fun lookup(ip: String): Place? = try {
        once("ip $ip") {
            io {
                val o = Json.parseToJsonElement(web.get("${ep.ipInfo}?q=$ip").text).jsonObject
                fun JsonObject.s(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                val l = o["location"] as? JsonObject ?: o
                val c = l.s("country_code") ?: o.s("country_code") ?: l.s("country")
                Place(c?.let { v -> if (v.length == 2) v.uppercase() else java.util.Locale.getISOCountries().firstOrNull { java.util.Locale.Builder().setRegion(it).build().getDisplayCountry(java.util.Locale.ENGLISH).equals(v, true) } },
                    l.s("city"), l.s("timezone"))
            }
        }
    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    /** The DNS server that really asks the question on the current connection. */
    suspend fun resolver(): String? = quiet { once("resolver") { io { platform.active.resolve(ep.dnsWhoami).firstOrNull()?.hostAddress } } }

    /** A way to the user's server from outside the tunnel when Android allows it, else from inside. */
    suspend fun outside(): Pair<NetPath, Boolean> {
        val u = platform.underlying
        return if (u != null && quiet { directV4() } != null) u to true else platform.active to false
    }

    suspend fun seenV4(): String? = quiet { once("v4") { ipFrom(trace4(), false) } }
    suspend fun seenV6(): String? = if (isProxy) null else quiet {
        once("v6") {
            quiet { io { ipFrom(web.get(ep.ipV6, Family.V6).text, true) } }
                ?: if (seenV4() == null) null else io { ipFrom(web.get(ep.ipV6Backup, Family.V6).text, true) }
        }
    }

    /** Throws [BypassBlocked] when Android forbids it. Null when there is no other network to try. */
    suspend fun directV4(): String? = direct?.let { d -> once("d4") {
        try { io { ipFrom(d.get(ep.ipV4, Family.V4).text, false) } }
        catch (e: BypassBlocked) { throw e }
        catch (_: IOException) { io { ipFrom(d.get(ep.ipV4Backup, Family.V4).text, false) } }
    } }

    private fun publicUnderlying(v6: Boolean) = snap.underlyingAddresses.firstOrNull { a ->
        Ip.parse(a)?.let { !Ip.isPrivate(it) && (it is java.net.Inet6Address) == v6 } == true
    }

    suspend fun realV4(): String? = (if (options.external) quiet { directV4() } else null) ?: baseline?.ipv4 ?: publicUnderlying(false)
    fun realV6(): String? = publicUnderlying(true) ?: baseline?.ipv6

    suspend fun isReal(ip: String?): Boolean =
        ip != null && (Ip.same(ip, realV4()) || (Ip.isV6(ip) && Ip.sameNetwork(ip, realV6())))

    internal suspend fun memoDoors(f: suspend () -> List<Triple<Int, Door, String>>) = once("doors", f)

    suspend fun webRtc(): List<IceCandidate>? = once("rtc") { platform.webRtc(ep.stunHost, ep.stunPort) }

    companion object {
        private val pool = Executors.newCachedThreadPool(ThreadFactory { r -> Thread(r, "audit").apply { isDaemon = true } })
    }
}

data class Owner(val asn: Int, val name: String)
data class Place(val country: String?, val city: String?, val timeZone: String?)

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
                val code = "${r.code}_proxy".takeIf { c.mode == TestMode.PROXY && Texts.has(r.checkId, it) } ?: r.code
                send(AuditEvent.Finished(r.copy(code = code, evidence = r.evidence.map { Evidence(it.label, Redactor.clean(it.value)) })))
            }
        } finally { c.bag.close() }
    }
}

internal fun SecurityCheck.result(
    s: Status, code: String, ev: List<Evidence> = emptyList(), cap: Cap? = null, sev: Severity = severity,
) = CheckResult(id, category, s, sev, code, ev, setOfNotNull(cap))
