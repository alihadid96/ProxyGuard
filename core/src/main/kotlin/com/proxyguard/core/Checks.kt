package com.proxyguard.core

import java.io.IOException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object Ids {
    const val LEAK_V4 = "leak.ipv4"
    const val LEAK_V6 = "leak.ipv6"
    const val LEAK_DNS = "leak.dns"
    const val LEAK_DNS_CONFIG = "leak.dns_config"
    const val LEAK_WEBRTC = "leak.webrtc"
    const val LEAK_UDP = "leak.udp"
    const val LEAK_BYPASS = "leak.bypass"
    const val LEAK_ROUTES = "leak.routes"
    const val LEAK_DROP = "leak.drop"
    const val INT_TLS = "integrity.tls"
    const val INT_CONTENT = "integrity.content"
    const val INT_DOWNGRADE = "integrity.downgrade"
    const val PRIV_HEADERS = "privacy.headers"
    const val PRIV_LOCAL = "privacy.local_address"
    const val PRIV_BANNER = "privacy.banner"
    const val ENC_LINK = "encryption.link"
    const val ENC_STRENGTH = "encryption.strength"
    const val AUTH_ANON = "auth.anonymous"
    const val AUTH_DUMMY = "auth.dummy"
    const val AUTH_METHOD = "auth.method"
    const val EXP_PRIVATE = "exposure.private"
    const val EXP_PORTS = "exposure.ports"
}

private class Check(
    override val id: String,
    override val category: Category,
    override val severity: Severity,
    private val needsInternet: Boolean = true,
    override val timeoutMs: Long = 15_000,
    private val body: suspend Check.(AuditContext) -> CheckResult,
) : SecurityCheck {
    override suspend fun run(c: AuditContext): CheckResult =
        if (needsInternet && !c.options.external) nt("external_off") else body(c)

    fun pass(code: String, vararg e: Evidence, sev: Severity = severity) = result(Status.PASS, code, e.toList(), sev = sev)
    fun warn(code: String, vararg e: Evidence, sev: Severity = severity) = result(Status.WARNING, code, e.toList(), sev = sev)
    fun fail(code: String, vararg e: Evidence, cap: Cap? = null) = result(Status.FAIL, code, e.toList(), cap)
    fun nt(code: String, vararg e: Evidence) = result(Status.NOT_TESTED, code, e.toList())
    fun na() = result(Status.NOT_APPLICABLE, "not_applicable")
}

private infix fun String.ev(v: Any?) = Evidence(this, v?.toString() ?: "unknown")

private suspend fun <T> attempt(f: suspend () -> T): Result<T> =
    try { Result.success(f()) } catch (e: CancellationException) { throw e } catch (e: Exception) { Result.failure(e) }

// ---------------------------------------------------------------- leaks

private val ipv4 = Check(Ids.LEAK_V4, Category.LEAKS, Severity.CRITICAL) { c ->
    val seen = c.seenV4()
    val real = c.realV4()
    when {
        seen == null && c.isProxy && c.proxyAsksLogin() -> nt("proxy_login")
        seen == null -> nt("no_answer")
        real == null -> nt("no_baseline", "IPv4 seen by websites" ev seen)
        Ip.same(seen, real) -> fail("exposed", "IPv4 seen by websites" ev seen, "Your normal IPv4" ev real, cap = Cap.REAL_IP_OR_DNS_LEAK)
        else -> pass("hidden", "IPv4 seen by websites" ev seen, "Your normal IPv4" ev real)
    }
}

private val ipv6 = Check(Ids.LEAK_V6, Category.LEAKS, Severity.CRITICAL) { c ->
    if (c.isProxy) return@Check na()
    val seen = c.seenV6()
    val real = c.realV6()
    val route = "IPv6 route in VPN" ev if (c.snap.hasIpv6Default) "yes" else "none"
    when {
        // Only a working IPv4 answer proves the internet is reachable at all.
        seen == null && c.seenV4() == null -> nt("no_answer", route)
        seen == null -> pass("none", "IPv6 seen by websites" ev "none", route)
        c.isReal(seen) -> fail("exposed", "IPv6 seen by websites" ev seen, "IPv6 of this phone" ev real, route, cap = Cap.REAL_IP_OR_DNS_LEAK)
        !c.snap.hasIpv6Default -> fail("exposed", "IPv6 seen by websites" ev seen, route, cap = Cap.REAL_IP_OR_DNS_LEAK)
        real == null -> nt("no_baseline", "IPv6 seen by websites" ev seen, route)
        else -> pass("hidden", "IPv6 seen by websites" ev seen, "IPv6 of this phone" ev real, route)
    }
}

private val routes = Check(Ids.LEAK_ROUTES, Category.LEAKS, Severity.HIGH, needsInternet = false) { c ->
    if (!c.isVpn) return@Check na()
    val e = arrayOf("Interface" ev c.snap.interfaceName, "All IPv4 through VPN" ev c.snap.hasIpv4Default, "All IPv6 through VPN" ev c.snap.hasIpv6Default)
    if (c.snap.hasIpv4Default) pass("full", *e) else warn("split", *e)
}

private val dns = Check(Ids.LEAK_DNS, Category.LEAKS, Severity.CRITICAL) { c ->
    if (c.isProxy) {
        // The proxy was given a name, not an address, so it did the lookup.
        val r = attempt { c.io { c.web.get(c.ep.tls.first()) } }
        return@Check when {
            r.isSuccess || r.exceptionOrNull() is CertificateRejected -> pass("proxy_resolves", "Name lookup" ev "done by the proxy")
            c.proxyAsksLogin() -> nt("proxy_login")
            else -> nt("no_answer")
        }
    }
    fun ask(p: NetPath) = p.resolve(c.ep.dnsWhoami).firstOrNull()?.hostAddress
    val used = attempt { c.io { ask(c.platform.active) } }.getOrNull() ?: return@Check nt("no_answer")
    val normal = c.platform.underlying?.let { u -> attempt { c.io { ask(u) } }.getOrNull() }
    val exit = c.seenV4(); val exit6 = c.seenV6()
    val e = arrayOf("DNS server in use" ev used, "DNS server without VPN" ev (normal ?: "not visible"), "VPN address" ev exit)
    when {
        c.isReal(used) || Ip.sameNetwork(used, c.realV4()) || (normal != null && Ip.same(used, normal) && !Ip.sameNetwork(used, exit)) ->
            fail("exposed", *e, cap = Cap.REAL_IP_OR_DNS_LEAK)
        Ip.sameNetwork(used, exit) || Ip.sameNetwork(used, exit6) -> pass("vpn", *e)
        else -> warn("third_party", *e, sev = Severity.LOW)
    }
}

private val dnsConfig = Check(Ids.LEAK_DNS_CONFIG, Category.LEAKS, Severity.MEDIUM, needsInternet = false) { c ->
    if (!c.isVpn) return@Check na()
    val v = c.snap.dnsServers; val u = c.snap.underlyingDns
    val e = arrayOf("DNS set by VPN" ev v.ifEmpty { listOf("none") }.joinToString(), "DNS of your network" ev u.ifEmpty { listOf("not visible") }.joinToString())
    when {
        v.isEmpty() -> warn("missing", *e)
        v.any { a -> u.any { Ip.same(a, it) } } -> warn("shared", *e)
        else -> pass("own", *e)
    }
}

private val webrtc = Check(Ids.LEAK_WEBRTC, Category.LEAKS, Severity.CRITICAL, timeoutMs = 20_000) { c ->
    val all = c.webRtc() ?: return@Check nt("no_webview")
    val public = all.map { it.address }.filter { a -> Ip.parse(a)?.let { !Ip.isPrivate(it) } == true }.distinct()
    val bad = public.filter { c.isReal(it) }
    val e = arrayOf("Addresses a page can read" ev public.ifEmpty { listOf("none") }.joinToString())
    val exits = listOfNotNull(c.seenV4(), c.seenV6())
    when {
        bad.isNotEmpty() -> fail("exposed", *e, cap = Cap.REAL_IP_OR_DNS_LEAK)
        public.isEmpty() -> pass("none", *e)
        public.all { p -> exits.any { Ip.same(it, p) } } || c.realV4() != null -> pass("hidden", *e)
        else -> nt("no_baseline", *e)
    }
}

private val udp = Check(Ids.LEAK_UDP, Category.LEAKS, Severity.HIGH) { c ->
    if (c.isProxy) return@Check warn("not_proxied", "UDP through the proxy" ev "never, it carries web traffic only", sev = Severity.MEDIUM)
    val seen = c.io { Stun.ask(c.platform.active, c.bag, c.ep.stunHost, c.ep.stunPort) }?.hostAddress
        ?: return@Check nt("blocked", "UDP answer" ev "none")
    val exit = c.seenV4(); val e = arrayOf("UDP address" ev seen, "Web address" ev exit)
    when {
        c.isReal(seen) -> fail("exposed", *e, cap = Cap.REAL_IP_OR_DNS_LEAK)
        Ip.same(seen, exit) -> pass("same", *e)
        c.realV4() != null -> pass("same", *e)
        else -> nt("no_baseline", *e)
    }
}

private val bypass = Check(Ids.LEAK_BYPASS, Category.LEAKS, Severity.HIGH) { c ->
    val r = attempt { c.directV4() }
    val ex = r.exceptionOrNull()
    when {
        ex is BypassBlocked -> pass("blocked", "Direct connection" ev "refused by Android")
        ex != null -> nt("no_answer", "Direct connection" ev ex.javaClass.simpleName)
        r.getOrNull() == null -> nt("no_other_network")
        c.isProxy -> warn("app_choice", "Address without proxy" ev r.getOrNull(), sev = Severity.MEDIUM)
        else -> fail("possible", "Direct connection" ev "worked", "Address outside VPN" ev r.getOrNull())
    }
}

private val drop = Check(Ids.LEAK_DROP, Category.LEAKS, Severity.HIGH, needsInternet = false) { c ->
    if (c.isVpn) nt("manual") else na()
}

// ---------------------------------------------------------------- integrity

private val tls = Check(Ids.INT_TLS, Category.INTEGRITY, Severity.CRITICAL, timeoutMs = 25_000) { c ->
    var ok = 0; var login = false
    val bad = ArrayList<List<X509Certificate>>()
    for (u in c.ep.tls) {
        val e = attempt { c.io { c.web.get(u) } }.exceptionOrNull()
        when {
            e == null -> ok++
            e is CertificateRejected -> bad += e.chain
            e is ProxyRefused && e.response.status == 407 -> login = true
        }
    }
    val now = Date()
    val dated = bad.count { ch -> ch.firstOrNull()?.let { now.before(it.notBefore) || now.after(it.notAfter) } == true }
    val e = arrayOf("Genuine certificates" ev "$ok of ${c.ep.tls.size}") +
        bad.mapNotNull { it.firstOrNull() }.take(1).map { "Issued by" ev it.issuerX500Principal.name }
    when {
        bad.size >= 2 && dated == bad.size -> nt("clock", *e)
        bad.size >= 2 -> fail("intercepted", *e, cap = Cap.TLS_INTERCEPTION)
        bad.size == 1 -> warn("one_rejected", *e)
        ok > 0 -> pass("genuine", *e)
        login -> nt("proxy_login")
        else -> nt("no_answer")
    }
}

/** An answer the proxy or an outage produced says nothing about tampering. */
private fun usable(r: HttpResponse) = r.status in 200..399

private val content = Check(Ids.INT_CONTENT, Category.INTEGRITY, Severity.HIGH) { c ->
    val empty = attempt { c.io { c.web.get(c.ep.emptyPage) } }.getOrNull()?.takeIf(::usable)
    val known = attempt { c.io { c.web.get(c.ep.knownPage) } }.getOrNull()?.takeIf(::usable)
    if (empty == null && known == null) return@Check nt(if (c.proxyAsksLogin()) "proxy_login" else "no_answer")
    val e1 = empty?.let { it.status == 204 && it.body.isEmpty() }
    val e2 = known?.let { it.status == 200 && it.text.trim() == c.ep.knownText }
    val e = arrayOf("Empty page" ev word(e1), "Known text" ev word(e2))
    if (e1 == false || e2 == false) fail("changed", *e) else pass("same", *e)
}

private fun word(b: Boolean?) = when (b) { true -> "arrived unchanged"; false -> "arrived changed"; null -> "no answer" }

private val downgrade = Check(Ids.INT_DOWNGRADE, Category.INTEGRITY, Severity.HIGH) { c ->
    val r = attempt { c.io { c.web.get(c.ep.redirectsToHttps) } }.getOrNull()
        ?: return@Check nt(if (c.proxyAsksLogin()) "proxy_login" else "no_answer")
    val to = r.header("Location").orEmpty()
    val e = "Answer" ev "${r.status} ${to.take(60)}".trim()
    when {
        r.status in 300..399 && to.startsWith("https://", true) -> pass("upgraded", e)
        r.status == 200 || (r.status in 300..399 && to.startsWith("http://", true)) -> fail("stripped", e)
        else -> nt("no_answer", e)
    }
}

// ---------------------------------------------------------------- privacy

private val tellTale = listOf(
    "via", "forwarded", "x-forwarded-for", "x-real-ip", "client-ip", "x-client-ip", "true-client-ip",
    "x-originating-ip", "proxy-connection", "x-proxy-id", "x-cache", "x-bluecoat-via",
)

private fun echoed(r: HttpResponse): Map<String, String>? = runCatching {
    Json.parseToJsonElement(r.text).jsonObject.getValue("headers").jsonObject
        .entries.associate { it.key.lowercase() to it.value.jsonPrimitive.content }
}.getOrNull()

/**
 * Asks the same echo service twice. Nothing on the way can edit the HTTPS request, so any extra
 * header on the plain one was added by the VPN, the proxy or the network.
 */
private val headers = Check(Ids.PRIV_HEADERS, Category.PRIVACY, Severity.MEDIUM) { c ->
    val plain = attempt { c.io { c.web.get(c.ep.echoHttp) } }.getOrNull()?.let(::echoed)
    val safe = attempt { c.io { c.web.get(c.ep.echoHttps) } }.getOrNull()?.let(::echoed)
    if (plain == null || safe == null) return@Check nt(if (c.proxyAsksLogin()) "proxy_login" else "no_answer")
    val added = tellTale.mapNotNull { n ->
        val p = plain[n] ?: return@mapNotNull null
        val s = safe[n] ?: return@mapNotNull n to p
        val extra = p.split(',').size - s.split(',').size
        if (extra > 0) n to p.split(',').take(extra).joinToString(",").trim() else null
    }
    val e = added.map { (n, v) -> n ev v }.toTypedArray()
    val real = added.any { (_, v) -> Ip.findAll(v).any { c.isReal(it.hostAddress) } }
    when {
        real -> fail("real_address", *e, cap = Cap.REAL_IP_OR_DNS_LEAK)
        added.isNotEmpty() -> warn("added", *e)
        else -> pass("clean", "Added headers" ev "none")
    }
}

private val localAddress = Check(Ids.PRIV_LOCAL, Category.PRIVACY, Severity.LOW, timeoutMs = 20_000) { c ->
    val all = c.webRtc() ?: return@Check nt("no_webview")
    val local = all.filter { it.type == "host" }.map { it.address }.filter { Ip.parse(it) != null }.distinct()
    if (local.isEmpty()) pass("hidden", "Local addresses shown" ev "none")
    else warn("shown", "Local addresses shown" ev local.joinToString())
}

private val banner = Check(Ids.PRIV_BANNER, Category.PRIVACY, Severity.LOW) { c ->
    if (!c.isProxy) return@Check na()
    val r = c.anonymous() ?: return@Check nt("no_answer")
    val lines = listOf("Server", "Via", "X-Cache", "X-Squid-Error", "Proxy-Agent").flatMap { n -> r.all(n).map { n ev it } }
    val versioned = lines.filter { Regex("""(?i)[a-z][a-z-]*/\d+\.\d""").containsMatchIn(it.value.replace(Regex("""(?i)http/1\.\d"""), "")) }
    if (versioned.isNotEmpty()) warn("version", *versioned.toTypedArray()) else pass("hidden", *lines.take(3).toTypedArray())
}

// ---------------------------------------------------------------- the link to the VPN or proxy

/** What the proxy says to a request without any login. */
private suspend fun AuditContext.anonymous(): HttpResponse? = attempt {
    io { try { web.get(ep.emptyPage) } catch (e: ProxyRefused) { e.response } }
}.getOrNull()

internal suspend fun AuditContext.proxyAsksLogin(): Boolean = isProxy && anonymous()?.status == 407

private val encLink = Check(Ids.ENC_LINK, Category.ENCRYPTION, Severity.CRITICAL, needsInternet = false) { c ->
    if (c.isVpn) nt("vpn_private")
    // Android's Wi-Fi proxy setting only speaks plain HTTP to the proxy.
    else fail("none", "Proxy" ev "${c.snap.proxyHost}:${c.snap.proxyPort}", "Encryption to proxy" ev "none", cap = Cap.NO_ENCRYPTION)
}

private val encStrength = Check(Ids.ENC_STRENGTH, Category.ENCRYPTION, Severity.HIGH, needsInternet = false) { c ->
    if (c.isVpn) nt("vpn_private") else na()
}

private val anon = Check(Ids.AUTH_ANON, Category.AUTHENTICATION, Severity.CRITICAL) { c ->
    if (c.isVpn) return@Check nt("vpn_private")
    val r = c.anonymous() ?: return@Check nt("no_answer")
    val e = "Answer without login" ev r.status
    val addr = Ip.parse(checkNotNull(c.snap.proxyHost)) ?: attempt { c.io { c.platform.active.resolve(c.snap.proxyHost!!).first() } }.getOrNull()
    when {
        r.status == 407 || r.status == 403 -> pass("required", e)
        r.status !in 200..399 -> nt("no_answer", e)
        addr != null && Ip.isPrivate(addr) -> warn("open_local", e, sev = Severity.MEDIUM)
        else -> fail("open", e, cap = Cap.OPEN_PROXY)
    }
}

private val authMethod = Check(Ids.AUTH_METHOD, Category.AUTHENTICATION, Severity.HIGH) { c ->
    if (c.isVpn) return@Check nt("vpn_private")
    val r = c.anonymous() ?: return@Check nt("no_answer")
    if (r.status != 407) return@Check na()
    val offered = r.all("Proxy-Authenticate").map { it.substringBefore(' ').lowercase() }.distinct()
    val e = "Login types offered" ev offered.joinToString()
    when {
        "basic" in offered -> fail("basic", e, cap = Cap.CREDENTIALS_READABLE)
        "digest" in offered -> warn("digest", e)
        "ntlm" in offered -> warn("ntlm", e)
        "negotiate" in offered -> pass("negotiate", e)
        else -> nt("no_answer", e)
    }
}

private val dummy = Check(Ids.AUTH_DUMMY, Category.AUTHENTICATION, Severity.CRITICAL) { c ->
    if (c.isVpn) return@Check nt("vpn_private")
    val r = c.anonymous() ?: return@Check nt("no_answer")
    if (r.status != 407) return@Check na()
    if (!c.options.mayProbeProxy) return@Check nt("needs_permission")
    if (r.all("Proxy-Authenticate").none { it.startsWith("basic", true) }) return@Check nt("only_basic")
    // One attempt with a random login that cannot belong to anyone, so no account can be locked.
    val junk = ByteArray(18).also { SecureRandom().nextBytes(it) }.let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }
    val h = "Proxy-Authorization: Basic " + Base64.getEncoder().encodeToString("audit-${junk.take(8)}:$junk".toByteArray())
    val s = c.io { try { c.web.get(c.ep.emptyPage, proxyHeaders = listOf(h)).status } catch (e: ProxyRefused) { e.response.status } }
    val e = "Answer to a made-up login" ev s
    when (s) { 407, 401, 403 -> pass("refused", e); in 200..399 -> fail("accepted", e); else -> nt("no_answer", e) }
}

private suspend fun probe(c: AuditContext, host: String, port: Int): Int? =
    attempt { c.io { c.web.tryConnect(host, port).status } }.getOrNull()

private val expPrivate = Check(Ids.EXP_PRIVATE, Category.EXPOSURE, Severity.HIGH, timeoutMs = 25_000) { c ->
    if (c.isVpn) return@Check nt("vpn_private")
    if (!c.options.mayProbeProxy) return@Check nt("needs_permission")
    if (c.proxyAsksLogin()) return@Check nt("proxy_login")
    val port = c.snap.proxyPort
    // Fixed list, one attempt each, nothing is sent through the tunnel.
    val got = listOf("127.0.0.1" to port, "192.168.1.1" to 80, "169.254.169.254" to 80).map { (h, p) -> "$h:$p" to probe(c, h, p) }
    val e = got.map { (t, s) -> "CONNECT $t" ev (s ?: "no answer") }.toTypedArray()
    when {
        got.any { it.second == 200 } -> fail("reachable", *e)
        got.all { it.second == 403 || it.second == 405 } -> pass("blocked", *e)
        got.all { it.second == null } -> nt("no_answer", *e)
        else -> warn("not_filtered", *e)
    }
}

private val expPorts = Check(Ids.EXP_PORTS, Category.EXPOSURE, Severity.MEDIUM) { c ->
    if (c.isVpn) return@Check nt("vpn_private")
    if (!c.options.mayProbeProxy) return@Check nt("needs_permission")
    if (c.proxyAsksLogin()) return@Check nt("proxy_login")
    val s = probe(c, c.ep.portProbeHost, 853)
    val e = "CONNECT to port 853" ev (s ?: "no answer")
    when (s) { 200 -> warn("open", e); 403, 405 -> pass("limited", e); null -> nt("no_answer", e); else -> warn("open", e) }
}

val allChecks: List<SecurityCheck> = listOf(
    routes, dnsConfig, ipv4, ipv6, dns, udp, webrtc, bypass, drop,
    tls, content, downgrade,
    headers, localAddress, banner,
    encLink, encStrength, anon, authMethod, dummy, expPrivate, expPorts,
)
