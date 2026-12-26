package com.proxyguard.core

import java.util.Base64
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

const val EXIT = "203.0.113.24"
const val REAL = "198.51.100.7"
const val REAL6 = "2001:db8:4f::77"
const val EXIT6 = "2001:db8:aaaa::1"

class AuditTest {
    private val vpn = Snapshot(ConnectionKind.VPN, "Wi-Fi", "tun0", listOf("10.8.0.1"), true, true, listOf("192.168.1.1"), listOf("192.168.1.20", REAL6))
    private fun net(ip: String, v6: String? = null, stun: String? = ip, resolver: String = "203.0.113.53", cert: TestCert = TestCert.good, web: FakeWeb = FakeWeb(ip)) =
        FakeNet(web, FakeWeb(ip, cert), v6?.let { FakeWeb(it, cert) }, stun?.let { StunServer(it) }, resolver)
    private val home get() = net(REAL, REAL6, resolver = "198.51.100.53")

    private fun audit(p: Platform, o: AuditOptions = AuditOptions(), b: Baseline? = null): Map<String, CheckResult> = runBlocking {
        Auditor().run(p, o, b).filterIsInstance<AuditEvent.Finished>().toList().map { it.result }
    }.associateBy { it.checkId }
    private fun score(r: Map<String, CheckResult>) = Scorer(ScoringRules.load()).score(r.values.toList())
    private fun Map<String, CheckResult>.code(id: String) = getValue(id).let { "${it.status}:${it.code}" }

    @Test fun `a good VPN passes every leak check`() {
        val r = audit(FakePlatform(vpn, net(EXIT, EXIT6), FakeNet(null, null, blocked = true), listOf(IceCandidate("srflx", EXIT))), b = Baseline(REAL, null))
        assertEquals("PASS:hidden", r.code(Ids.LEAK_V4))
        assertEquals("PASS:hidden", r.code(Ids.LEAK_V6))
        assertEquals("PASS:vpn", r.code(Ids.LEAK_DNS))
        assertEquals("PASS:same", r.code(Ids.LEAK_UDP))
        assertEquals("PASS:hidden", r.code(Ids.LEAK_WEBRTC))
        assertEquals("PASS:blocked", r.code(Ids.LEAK_BYPASS))
        assertEquals("PASS:genuine", r.code(Ids.INT_TLS))
        assertEquals("PASS:same", r.code(Ids.INT_CONTENT))
        assertEquals("PASS:upgraded", r.code(Ids.INT_DOWNGRADE))
        assertEquals("PASS:clean", r.code(Ids.PRIV_HEADERS))
        assertEquals("NOT_TESTED:choose_type", r.code(Ids.ENC_LINK))
        assertEquals("PASS:none", r.code(Ids.EXP_LOCAL)); assertEquals("PASS:closed", r.code(Ids.EXP_LAN))
        val s = score(r)
        assertEquals(100, s.value)
        assertTrue("untested checks must lower confidence, was ${s.confidence}", s.confidence < 80)
        assertEquals(50, s.testedWeight)
    }

    @Test fun `IPv6 going around the VPN is caught and capped at 50`() {
        val r = audit(FakePlatform(vpn.copy(hasIpv6Default = false), net(EXIT, REAL6), home))
        assertEquals("FAIL:exposed", r.code(Ids.LEAK_V6))
        assertEquals("FAIL:possible", r.code(Ids.LEAK_BYPASS))
        assertEquals("PASS:hidden", r.code(Ids.LEAK_V4))
        assertTrue(score(r).value!! <= 50)
    }

    @Test fun `split routing that shows the real IPv4 is caught`() {
        val r = audit(FakePlatform(vpn, net(REAL), FakeNet(null, null, blocked = true)), b = Baseline(REAL, null))
        assertEquals("FAIL:exposed", r.code(Ids.LEAK_V4)); assertEquals("FAIL:exposed", r.code(Ids.LEAK_UDP))
    }

    @Test fun `without a known normal address nothing is claimed`() {
        val r = audit(FakePlatform(vpn.copy(underlyingAddresses = emptyList()), net(EXIT, EXIT6), FakeNet(null, null, blocked = true)))
        assertEquals("NOT_TESTED:no_baseline", r.code(Ids.LEAK_V4)); assertEquals("NOT_TESTED:no_baseline", r.code(Ids.LEAK_V6))
    }

    @Test fun `DNS leak and third party DNS are told apart`() {
        assertEquals("FAIL:exposed", audit(FakePlatform(vpn, net(EXIT, resolver = "198.51.100.53"), home)).code(Ids.LEAK_DNS))
        assertEquals("WARNING:third_party", audit(FakePlatform(vpn, net(EXIT, resolver = "192.0.2.99"), home)).code(Ids.LEAK_DNS))
    }

    @Test fun `WebRTC showing the real address is caught`() {
        val r = audit(FakePlatform(vpn, net(EXIT), home, listOf(IceCandidate("host", "10.8.0.2"), IceCandidate("srflx", REAL))))
        assertEquals("FAIL:exposed", r.code(Ids.LEAK_WEBRTC)); assertEquals("WARNING:shown", r.code(Ids.PRIV_LOCAL))
    }

    @Test fun `TLS interception is caught, capped at 20 and names the issuer`() {
        val r = audit(FakePlatform(vpn, net(EXIT, cert = TestCert.mitm), home))
        assertEquals("FAIL:intercepted", r.code(Ids.INT_TLS))
        assertTrue(r.getValue(Ids.INT_TLS).evidence.any { "Evil Inspection CA" in it.value })
        assertTrue(score(r).value!! <= 20)
    }

    @Test fun `a wrong phone date is not reported as interception`() {
        val n = FakeNet(FakeWeb(EXIT), FakeWeb(EXIT, TestCert.expired))
        assertEquals("NOT_TESTED:clock", audit(FakePlatform(vpn, n, home, trust = TestCert.expired.trust)).code(Ids.INT_TLS).let {
            // The JDK accepts an expired certificate that is itself the trust anchor, so use the other store.
            if (it.startsWith("PASS")) audit(FakePlatform(vpn, n, home)).code(Ids.INT_TLS) else it
        })
    }

    @Test fun `edited pages and removed HTTPS are caught`() {
        val r = audit(FakePlatform(vpn, net(EXIT, web = FakeWeb(EXIT, knownText = "success<script src=ad.js>", strip = true)), home))
        assertEquals("FAIL:changed", r.code(Ids.INT_CONTENT)); assertEquals("FAIL:stripped", r.code(Ids.INT_DOWNGRADE))
    }

    @Test fun `added headers warn and a real address in them fails`() {
        assertEquals("WARNING:added", audit(FakePlatform(vpn, net(EXIT, web = FakeWeb(EXIT, addHeaders = mapOf("Via" to "1.1 box"))), home)).code(Ids.PRIV_HEADERS))
        assertEquals("FAIL:real_address", audit(FakePlatform(vpn, net(EXIT, web = FakeWeb(EXIT, addHeaders = mapOf("X-Forwarded-For" to REAL))), home)).code(Ids.PRIV_HEADERS))
    }

    @Test fun `outside checks off means no traffic at all`() {
        val web = FakeWeb(EXIT); val tls = FakeWeb(EXIT, TestCert.good)
        val r = audit(FakePlatform(vpn, FakeNet(web, tls), home, null), AuditOptions(external = false))
        assertTrue(web.seen.isEmpty() && tls.seen.isEmpty())
        assertTrue(r.values.filter { it.category == Category.VISIBILITY }.none { it.status == Status.PASS && it.checkId != Ids.VIS_MTU })
        assertEquals("PASS:full", r.code(Ids.LEAK_ROUTES)); assertEquals("NOT_TESTED:external_off", r.code(Ids.LEAK_V4))
    }

    @Test fun `no internet gives no score instead of a good one`() {
        val r = audit(FakePlatform(vpn.copy(kind = ConnectionKind.VPN), FakeNet(null, null), null, null))
        assertEquals("NOT_TESTED:no_answer", r.code(Ids.LEAK_V6))
        assertTrue(r.values.filter { it.status == Status.PASS }.all { it.checkId in setOf(Ids.LEAK_ROUTES, Ids.LEAK_DNS_CONFIG, Ids.EXP_LOCAL, Ids.EXP_LAN) || it.checkId == Ids.LEAK_DNS })
    }

    @Test fun `cancel stops at once even while a server hangs`() = runBlocking {
        val hang = Server { _, _ -> Thread.sleep(20_000) }
        val job = async { audit2(FakePlatform(vpn, FakeNet(hang, hang), null)) }
        delay(700); val t = System.nanoTime(); job.cancel(); job.join()
        assertTrue((System.nanoTime() - t) / 1e6 < 500)
    }
    private suspend fun audit2(p: Platform) = Auditor().run(p, AuditOptions(), null).toList()

    // ---- Wi-Fi proxy

    private class FakeProxy(val auth: List<String> = emptyList(), val acceptAny: Boolean = false, val https: Server, val http: FakeWeb, val connect: (String) -> String = { "200 OK" }) :
        Server(null, { r, s ->
            val given = r.h("Proxy-Authorization")
            if (auth.isNotEmpty() && !(acceptAny && given != null)) send(s, "407 Auth", "", *auth.map { "Proxy-Authenticate: $it" }.toTypedArray(), "Server: squid/5.7")
            else if (r.line.startsWith("CONNECT")) {
                val a = connect(r.target)
                s.getOutputStream().write("HTTP/1.1 $a\r\n\r\n".toByteArray())
                if (a.startsWith("200")) relay(s, https.port)
            } else {
                val u = java.net.Socket("127.0.0.1", http.port)
                u.getOutputStream().write((r.line + "\r\n" + r.headers.joinToString("") { "${it.first}: ${it.second}\r\n" } + "\r\n").toByteArray())
                u.getInputStream().copyTo(s.getOutputStream()); u.close()
            }
        })

    private fun proxySnap(host: String = "192.0.2.44") = Snapshot(ConnectionKind.WIFI_PROXY, "Wi-Fi", "wlan0", proxyHost = host, proxyPort = 3128)
    private fun proxied(p: FakeProxy, host: String = "192.0.2.44") =
        FakePlatform(proxySnap(host), FakeNet(FakeWeb(REAL), FakeWeb(REAL, TestCert.good), proxy = 3128 to p), null)

    @Test fun `open proxy on a public address is capped at 30`() {
        val p = FakeProxy(https = FakeWeb(EXIT, TestCert.good), http = FakeWeb(EXIT))
        val r = audit(proxied(p), AuditOptions(mayProbeProxy = true))
        assertEquals("FAIL:open", r.code(Ids.AUTH_ANON)); assertEquals("FAIL:none", r.code(Ids.ENC_LINK))
        assertEquals("FAIL:reachable", r.code(Ids.EXP_PRIVATE)); assertEquals("WARNING:open", r.code(Ids.EXP_PORTS))
        assertEquals("PASS:hidden", r.code(Ids.LEAK_V4)); assertEquals("PASS:proxy_resolves", r.code(Ids.LEAK_DNS))
        assertTrue(score(r).value!! <= 30)
    }

    @Test fun `open proxy on the local network is a warning, not an open relay`() {
        val p = FakeProxy(https = FakeWeb(EXIT, TestCert.good), http = FakeWeb(EXIT))
        assertEquals("WARNING:open_local", audit(proxied(p, "192.168.1.5")).code(Ids.AUTH_ANON))
    }

    @Test fun `proxy probes need permission`() {
        val p = FakeProxy(https = FakeWeb(EXIT, TestCert.good), http = FakeWeb(EXIT))
        assertEquals("NOT_TESTED:needs_permission", audit(proxied(p)).code(Ids.EXP_PRIVATE))
        assertTrue(p.seen.none { "192.168" in it.target || "127.0.0.1" in it.target || "169.254" in it.target })
    }

    @Test fun `basic login without encryption is capped at 35 and web checks say why they stopped`() {
        val p = FakeProxy(listOf("Basic realm=\"x\""), https = FakeWeb(EXIT, TestCert.good), http = FakeWeb(EXIT))
        val r = audit(proxied(p), AuditOptions(mayProbeProxy = true))
        assertEquals("PASS:required", r.code(Ids.AUTH_ANON)); assertEquals("FAIL:basic", r.code(Ids.AUTH_METHOD))
        assertEquals("PASS:refused", r.code(Ids.AUTH_DUMMY)); assertEquals("WARNING:version", r.code(Ids.PRIV_BANNER))
        assertEquals("NOT_TESTED:proxy_login", r.code(Ids.LEAK_V4)); assertEquals("NOT_TESTED:proxy_login", r.code(Ids.INT_TLS))
        assertTrue(score(r).value!! <= 35)
        val sent = p.seen.mapNotNull { it.h("Proxy-Authorization") }
        assertEquals("exactly one login attempt", 1, sent.size)
        val login = String(Base64.getDecoder().decode(sent[0].removePrefix("Basic ")))
        assertFalse("the made-up login must not appear in results", r.values.flatMap { it.evidence }.any { login.substringAfter(':') in it.value || sent[0] in it.value })
    }

    @Test fun `a proxy that accepts any login fails`() {
        val p = FakeProxy(listOf("Basic realm=\"x\""), acceptAny = true, https = FakeWeb(EXIT, TestCert.good), http = FakeWeb(EXIT))
        assertEquals("FAIL:accepted", audit(proxied(p), AuditOptions(mayProbeProxy = true)).code(Ids.AUTH_DUMMY))
    }

    @Test fun `strongest claim follows the weakest login offered`() {
        fun m(vararg a: String) = audit(proxied(FakeProxy(a.toList(), https = FakeWeb(EXIT, TestCert.good), http = FakeWeb(EXIT)))).code(Ids.AUTH_METHOD)
        assertEquals("PASS:negotiate", m("Negotiate")); assertEquals("WARNING:ntlm", m("Negotiate", "NTLM"))
        assertEquals("WARNING:digest", m("Digest realm=\"x\", nonce=\"1\"")); assertEquals("FAIL:basic", m("Negotiate", "Basic realm=\"x\""))
    }

    @Test fun `every outcome in the code has wording in both languages`() {
        val dir = listOf("src/main/kotlin/com/proxyguard/core", "core/src/main/kotlin/com/proxyguard/core").map { java.io.File(it) }.first { it.exists() }
        val all = listOf("Checks.kt", "ServerChecks.kt", "VisibilityChecks.kt").associateWith { java.io.File(dir, it).readText() }
        val ids = Regex("""const val (\w+) = "([^"]+)"""").findAll(all.getValue("Checks.kt")).associate { it.groupValues[1] to it.groupValues[2] }
        val helpers = mapOf("Check.vpnMethod" to Ids.AUTH_METHOD, "Check.vpnAnonymous" to Ids.AUTH_ANON)
        var n = 0
        val parts = all.values.flatMap { t -> t.split(Regex("(?=Check\\(Ids\\.)|(?=suspend fun Check\\.)")).drop(1) }
        parts.forEach { part ->
            val id = if (part.startsWith("Check(")) ids.getValue(part.removePrefix("Check(Ids.").substringBefore(',')) else helpers.getValue(part.removePrefix("suspend fun ").substringBefore('('))
            Regex("""\b(?:pass|warn|fail|nt)\((?:if \([^"]*\) )?"(\w+)"(?: else "(\w+)")?""").findAll(part).flatMap { it.groupValues.drop(1) }.filter { it.isNotEmpty() }.forEach { code ->
                for (l in Lang.entries) { val t = Texts.find(id, code, l); assertTrue("$id.$code $l", t != null && t.title.isNotBlank() && t.meaning.isNotBlank()); n++ }
            }
        }
        assertEquals(allChecks.map { it.id }.toSet(), ids.values.toSet())
        assertTrue("found only $n", n > 230)
        assertNull(Texts.find(Ids.LEAK_V4, "no_such_code", Lang.EN))
    }
}

private fun Server.relay(s: java.net.Socket, port: Int) {
    val u = java.net.Socket("127.0.0.1", port)
    kotlin.concurrent.thread(isDaemon = true) { runCatching { s.getInputStream().copyTo(u.getOutputStream()) }; runCatching { u.close() } }
    runCatching { u.getInputStream().copyTo(s.getOutputStream()) }
}
