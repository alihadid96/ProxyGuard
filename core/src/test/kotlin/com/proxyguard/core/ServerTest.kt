package com.proxyguard.core

import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerTest {
    private val vpn = Snapshot(ConnectionKind.VPN, "Wi-Fi", "tun0", listOf("10.8.0.1"), true, true, listOf("192.168.1.1"), listOf("192.168.1.20"), mtu = 1420)
    private fun run(net: FakeNet, server: ServerInfo? = null, may: Boolean = false, under: NetPath? = FakeNet(null, null, blocked = true), lang: String = "en", zone: String = "Europe/Berlin", snap: Snapshot = vpn, mode: TestMode = server?.type?.mode ?: TestMode.VPN) = runBlocking {
        Auditor().run(FakePlatform(snap, net, under), AuditOptions(mayProbeProxy = may, server = server, language = lang, timeZone = zone, mode = mode), Baseline(REAL, null))
            .filterIsInstance<AuditEvent.Finished>().toList().map { it.result }
    }.associateBy { it.checkId }
    private fun Map<String, CheckResult>.code(id: String) = getValue(id).let { "${it.status}:${it.code}" }
    private fun score(r: Map<String, CheckResult>) = Scorer(ScoringRules.load()).score(r.values.toList())
    private fun web(ip: String = EXIT) = FakeNet(FakeWeb(ip), FakeWeb(ip, TestCert.good), resolver = "203.0.113.53")

    @Test fun `picking a type fills encryption and authentication`() {
        fun codes(t: ServerType) = run(web(), ServerInfo(t)).let { listOf(it.code(Ids.ENC_LINK), it.code(Ids.AUTH_METHOD), score(it).value) }
        assertEquals(listOf("PASS:strong_type", "PASS:keys", 100), codes(ServerType.WIREGUARD))
        assertEquals("PASS:inside", codes(ServerType.REALITY)[1])
        codes(ServerType.VLESS_PLAIN).let { assertEquals("FAIL:plain_type", it[0]); assertEquals("FAIL:readable", it[1]); assertTrue(it[2] as Int <= 35) }
        codes(ServerType.PPTP).let { assertEquals("FAIL:pptp", it[0]); assertTrue(it[2] as Int <= 15) }
    }

    @Test fun `every type gives an answer for encryption and authentication`() {
        for (t in ServerType.entries) { val r = run(web(), ServerInfo(t)); assertTrue(t.name, r.getValue(Ids.ENC_LINK).status != Status.NOT_TESTED && r.getValue(Ids.AUTH_METHOD).status != Status.NOT_TESTED) }
    }

    @Test fun `the server's TLS is really tested`() {
        val good = FakeWeb(EXIT, TestCert.good); val bad = FakeWeb(EXIT, TestCert.mitm); val plain = Server { _, _ -> }; val banner = java.net.ServerSocket(0)
        kotlin.concurrent.thread(isDaemon = true) { while (true) { val c = try { banner.accept() } catch (_: Exception) { break }; c.getOutputStream().write("HTTP/1.1 400 Bad Request\r\nServer: nginx\r\n\r\n".toByteArray()); Thread.sleep(50); c.close() } }
        fun at(p: Int) = run(FakeNet(FakeWeb(EXIT), FakeWeb(EXIT, TestCert.good), serverPorts = mapOf(8443 to p)), ServerInfo(ServerType.TLS, "vpn.lab", 8443))
        at(good.port).let { r ->
            assertEquals("PASS:tls_seen", r.code(Ids.ENC_LINK)); assertEquals("PASS:tls_good", r.code(Ids.ENC_STRENGTH))
            assertTrue(r.getValue(Ids.ENC_STRENGTH).evidence.any { it.value.startsWith("TLSv1.") })
        }
        at(bad.port).let { r -> assertEquals("PASS:tls_seen", r.code(Ids.ENC_LINK)); assertEquals("FAIL:bad_certificate", r.code(Ids.ENC_STRENGTH)) }
        at(banner.localPort).let { r -> assertEquals("FAIL:tls_missing", r.code(Ids.ENC_LINK)) }
        assertEquals("NOT_TESTED:server_silent", at(plain.port).code(Ids.ENC_LINK))
        run(web(), ServerInfo(ServerType.TLS, "vpn.lab", 8443)).let { r -> assertEquals("NOT_TESTED:server_silent", r.code(Ids.ENC_LINK)) }
    }

    @Test fun `a SOCKS server open to strangers is told apart from one with a login`() {
        val open = SocksDoor(false); val login = SocksDoor(true)
        fun at(p: Int, out: Boolean) = run(FakeNet(FakeWeb(EXIT), FakeWeb(EXIT, TestCert.good), serverPorts = mapOf(1080 to p)), ServerInfo(ServerType.SOCKS5, "vpn.lab", 1080),
            under = if (out) FakeNet(FakeWeb(REAL), FakeWeb(REAL, TestCert.good), serverPorts = mapOf(1080 to p)) else FakeNet(null, null, blocked = true)).code(Ids.AUTH_ANON)
        assertEquals("FAIL:open", at(open.port, true)); assertEquals("WARNING:open_inside", at(open.port, false)); assertEquals("PASS:required", at(login.port, true))
    }

    @Test fun `open proxy ports on the phone and on the Wi-Fi are found`() {
        val open = SocksDoor(false); val login = SocksDoor(true)
        fun net(m: Map<String, Int>) = FakeNet(FakeWeb(EXIT), FakeWeb(EXIT, TestCert.good), phonePorts = m)
        run(net(mapOf("127.0.0.1:10808" to open.port))).let { assertEquals("FAIL:open", it.code(Ids.EXP_LOCAL)); assertEquals("PASS:closed", it.code(Ids.EXP_LAN)) }
        run(net(mapOf("127.0.0.1:10808" to open.port, "192.168.1.20:10808" to open.port))).let { assertEquals("FAIL:open", it.code(Ids.EXP_LAN)) }
        run(net(mapOf("127.0.0.1:10808" to login.port))).let { assertEquals("PASS:protected", it.code(Ids.EXP_LOCAL)) }
    }

    @Test fun `server ports need permission and are not guessed when the tunnel answers everything`() {
        val db = FakeWeb(EXIT)
        assertEquals("NOT_TESTED:needs_permission", run(web()).code(Ids.EXP_SERVER))
        assertEquals("PASS:closed", run(web(), may = true).code(Ids.EXP_SERVER))
        assertEquals("FAIL:risky", run(FakeNet(FakeWeb(EXIT), FakeWeb(EXIT, TestCert.good), serverPorts = mapOf(3306 to db.port)), may = true).code(Ids.EXP_SERVER))
        assertEquals("NOT_TESTED:tunnel_answers", run(FakeNet(FakeWeb(EXIT), FakeWeb(EXIT, TestCert.good), answersEverything = true), may = true).code(Ids.EXP_SERVER))
    }

    @Test fun `a second IP check is used when the first is blocked`() {
        val r = run(FakeNet(FakeWeb(EXIT), Server(TestCert.good.server) { q, s -> if (q.h("Host") == "1.1.1.1") s.close() else Server.send(s, "200 OK", EXIT) }))
        assertEquals("PASS:hidden", r.code(Ids.LEAK_V4))
    }

    private fun seen(asn: String, name: String, dns: Map<String, String> = emptyMap(), zone: String = "Europe/Berlin", quic: Boolean = false): FakeNet {
        val rev = "24.113.0.203"
        val d = mapOf("TXT $rev.origin.asn.cymru.com" to "$asn | 203.0.113.0/24 | DE | ripe | 2010-01-01", "TXT AS$asn.asn.cymru.com" to "$asn | DE | ripe | 2010-01-01 | $name", "A 2.0.0.127.all.s5h.net" to "127.0.0.2") + dns
        val place = "{\"ip\":\"x\",\"city\":\"Berlin\",\"country\":\"Germany\",\"timezone\":\"$zone\"}"
        return FakeNet(FakeWeb(EXIT), FakeWeb(EXIT, TestCert.good, dns = d::get, places = mapOf(EXIT to place, "203.0.113.53" to "{\"location\":{\"country_code\":\"SY\",\"timezone\":\"Asia/Damascus\"}}")), quic = quic, resolver = "203.0.113.53")
    }

    @Test fun `signs of a VPN are recognised`() {
        val r = run(seen("24940", "HETZNER-AS, DE", mapOf("PTR 24.113.0.203.in-addr.arpa" to "static.24.113.0.203.clients.your-server.de.", "A 24.113.0.203.all.s5h.net" to "127.0.0.2")), lang = "ar", zone = "Asia/Damascus")
        assertEquals("WARNING:hosting", r.code(Ids.VIS_NETWORK)); assertEquals("WARNING:server", r.code(Ids.VIS_HOSTNAME)); assertEquals("WARNING:listed", r.code(Ids.VIS_BLACKLIST))
        assertEquals("WARNING:differs", r.code(Ids.VIS_TIMEZONE)); assertEquals("WARNING:differs", r.code(Ids.VIS_LANGUAGE)); assertEquals("WARNING:differs", r.code(Ids.VIS_DNS))
        assertEquals("WARNING:not_carried", r.code(Ids.VIS_QUIC)); assertEquals("WARNING:tunnel", r.code(Ids.VIS_MTU))
        assertEquals("being recognised is not a leak", 100, score(r).value)
    }

    @Test fun `an ordinary connection shows no signs`() {
        val r = run(seen("3320", "DTAG Internet service provider operations, DE", quic = true), lang = "de", snap = vpn.copy(mtu = 1500))
        assertEquals("PASS:ordinary", r.code(Ids.VIS_NETWORK)); assertEquals("PASS:none", r.code(Ids.VIS_HOSTNAME)); assertEquals("PASS:clean", r.code(Ids.VIS_BLACKLIST))
        assertEquals("PASS:match", r.code(Ids.VIS_TIMEZONE)); assertEquals("PASS:match", r.code(Ids.VIS_LANGUAGE)); assertEquals("PASS:works", r.code(Ids.VIS_QUIC)); assertEquals("PASS:even", r.code(Ids.VIS_LATENCY))
    }

    @Test fun `a list that does not prove it works is not counted`() {
        val r = run(FakeNet(FakeWeb(EXIT), FakeWeb(EXIT, TestCert.good)))
        assertEquals("NOT_TESTED:no_answer", r.code(Ids.VIS_BLACKLIST))
    }

    @Test fun `a slow site behind a fast first hop looks like a proxy`() {
        val slow = Server(TestCert.good.server) { q, s -> Thread.sleep(120); Server.send(s, "200 OK", "ip=$EXIT\nloc=DE\n") }
        assertEquals("WARNING:gap", run(FakeNet(FakeWeb(EXIT), slow)).code(Ids.VIS_LATENCY))
    }

    @Test fun `a proxy app is not judged like a VPN`() {
        val split = vpn.copy(hasIpv4Default = false, dnsServers = emptyList())
        val home = FakeNet(FakeWeb(REAL), FakeWeb(REAL, TestCert.good), resolver = "198.51.100.53")
        val v = run(web(), snap = split, under = home); val p = run(web(), snap = split, under = home, mode = TestMode.PROXY)
        assertEquals("WARNING:split", v.code(Ids.LEAK_ROUTES)); assertEquals("FAIL:possible", v.code(Ids.LEAK_BYPASS)); assertEquals("WARNING:tunnel", v.code(Ids.VIS_MTU))
        for (id in listOf(Ids.LEAK_ROUTES, Ids.LEAK_DNS_CONFIG, Ids.LEAK_BYPASS, Ids.LEAK_DROP, Ids.VIS_MTU)) assertEquals(id, Status.NOT_APPLICABLE, p.getValue(id).status)
        assertEquals("PASS:hidden", p.code(Ids.LEAK_V4)); assertEquals("PASS:vpn_proxy", p.code(Ids.LEAK_DNS)); assertEquals("PASS:none", p.code(Ids.EXP_LOCAL))
        assertEquals("NOT_TESTED:choose_type_proxy", p.code(Ids.ENC_LINK))
    }

    @Test fun `a real address showing through a proxy app is still a leak`() {
        val r = run(web(REAL), mode = TestMode.PROXY)
        assertEquals("FAIL:exposed_proxy", r.code(Ids.LEAK_V4)); assertTrue(score(r).value!! <= 50)
    }

    @Test fun `each type belongs to one test`() {
        assertEquals(setOf(ServerType.WIREGUARD, ServerType.OPENVPN, ServerType.IKEV2, ServerType.L2TP, ServerType.PPTP), ServerType.entries.filter { it.mode == TestMode.VPN }.toSet())
    }

    @Test fun `proxy wording never talks about a VPN`() {
        for (l in Lang.entries) for (c in allChecks.filter { it.id !in setOf(Ids.LEAK_ROUTES, Ids.LEAK_DNS_CONFIG, Ids.LEAK_DROP, Ids.LEAK_BYPASS) }) for (code in listOf("exposed", "hidden", "same", "vpn", "third_party", "choose_type", "no_baseline").map { it + "_proxy" }) if (Texts.has(c.id, code)) {
            val f = Texts.find(c.id, code, l)!!
            assertTrue("${c.id}.$code $l", "VPN" !in f.title + f.meaning + f.fix)
        }
    }
}
