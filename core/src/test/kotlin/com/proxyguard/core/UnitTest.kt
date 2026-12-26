package com.proxyguard.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitTest {
    private val scorer = Scorer(ScoringRules.load())
    private fun r(c: Category, s: Status, sev: Severity = Severity.HIGH, cap: Cap? = null) = CheckResult("x", c, s, sev, "c", caps = setOfNotNull(cap))

    @Test fun `weights add up to 100`() = TestMode.entries.forEach { assertEquals(it.name, 100, ScoringRules.load().weights.getValue(it).values.sum()) }

    @Test fun `untested categories are left out and never count as a pass`() {
        val one = listOf(r(Category.LEAKS, Status.WARNING))
        val more = one + r(Category.ENCRYPTION, Status.NOT_TESTED) + r(Category.EXPOSURE, Status.NOT_APPLICABLE)
        assertEquals(50, scorer.score(one).value); assertEquals(50, scorer.score(more).value)
        assertEquals(100, scorer.score(one).confidence); assertEquals(50, scorer.score(more).confidence)
    }

    @Test fun `nothing tested gives no score`() {
        val s = scorer.score(listOf(r(Category.LEAKS, Status.NOT_TESTED)))
        assertNull(s.value); assertNull(s.grade); assertEquals(0, s.confidence)
        assertNull(scorer.score(emptyList()).value)
    }

    @Test fun `lowest cap wins`() {
        val all = Category.entries.map { r(it, Status.PASS) }
        assertEquals(100, scorer.score(all).value)
        val s = scorer.score(all + r(Category.LEAKS, Status.PASS, cap = Cap.REAL_IP_OR_DNS_LEAK) + r(Category.LEAKS, Status.PASS, cap = Cap.TLS_INTERCEPTION))
        assertEquals(20, s.value); assertEquals(Cap.TLS_INTERCEPTION, s.appliedCap); assertEquals(100, s.beforeCaps)
    }

    @Test fun `a cap never raises a score`() {
        val s = scorer.score(listOf(r(Category.LEAKS, Status.FAIL, cap = Cap.REAL_IP_OR_DNS_LEAK)))
        assertEquals(0, s.value); assertNull(s.appliedCap)
    }

    @Test fun `every cap matches the specification`() =
        assertEquals(mapOf(Cap.NO_ENCRYPTION to 40, Cap.CREDENTIALS_READABLE to 35, Cap.OPEN_PROXY to 30, Cap.TLS_INTERCEPTION to 20, Cap.REAL_IP_OR_DNS_LEAK to 50, Cap.PPTP to 15), ScoringRules.load().caps)

    @Test fun `grade limits`() {
        val g = ScoringRules.load().grades
        fun grade(v: Int) = Grade.entries.first { v >= g.getValue(it) }
        assertEquals(listOf(Grade.EXCELLENT, Grade.GOOD, Grade.GOOD, Grade.WEAK, Grade.POOR, Grade.DANGEROUS), listOf(90, 89, 75, 74, 49, 24).map(::grade))
    }

    @Test fun `addresses are parsed without lookups`() {
        assertNull(Ip.parse("example.com")); assertNull(Ip.parse("999.1.1.1")); assertNotNull(Ip.parse("[2001:db8::1]")); assertNotNull(Ip.parse("fe80::1%wlan0"))
        assertTrue(Ip.same("2001:db8::1", "2001:0db8:0:0:0:0:0:1")); assertTrue(Ip.sameNetwork("2001:db8:1:2::a", "2001:db8:1:2:ffff::b")); assertFalse(Ip.sameNetwork("2001:db8:1:2::a", "2001:db8:1:3::a"))
        listOf("10.0.0.1", "192.168.1.1", "172.16.0.1", "100.64.0.1", "169.254.1.1", "127.0.0.1", "::1", "fe80::1", "fd00::1").forEach { assertTrue(it, Ip.isPrivate(Ip.parse(it)!!)) }
        listOf("8.8.8.8", "100.128.0.1", "172.32.0.1", "2606:4700::1111").forEach { assertFalse(it, Ip.isPrivate(Ip.parse(it)!!)) }
    }

    @Test fun `masking hides public addresses and leaves times and private ones alone`() {
        val m = Ip.maskIn("203.0.113.24, 2001:db8:4f:1::77, 192.168.1.5, 12:30:45, version 6.14")
        assertFalse(m, "113.24" in m || "4f:1" in m); assertTrue(m, "203.0.x.x" in m && "2001:db8:x" in m && "192.168.1.5" in m && "6.14" in m)
    }

    @Test fun `canary secrets never survive redaction`() {
        val k = "cAnArY-7f3e9b"; val uuid = "3f2b8c1e-7a4d-4e6b-9c0f-1a2b3c4d5e6f"; val wg = "yAnz5TF+lXXJte14tji3zlMNq+hd2rYUIgJBgB3fBmk="
        listOf(
            "Proxy-Authorization: Basic $k", "authorization: Bearer $k", "http://user:$k@host/x", "socks5://$k:$k@1.2.3.4:1", "password=$k", "\"password\":\"$k\"",
            "Set-Cookie: s=$k; path=/", "token: $k", "trojan://$k@host:443", "ss://$k", "vless://$uuid@h:443", "id $uuid", "PrivateKey = $wg", wg,
            "-----BEGIN PRIVATE KEY-----\n$k\n-----END PRIVATE KEY-----", "-----BEGIN RSA PRIVATE KEY-----\n$k",
        ).forEach { val c = Redactor.clean(it); assertFalse("$it -> $c", k in c || uuid in c || wg in c) }
        assertFalse('\n' in Redactor.clean("a\r\nFake: line")); assertTrue(Redactor.clean("x".repeat(999)).length < 210)
    }

    @Test fun `STUN answers are checked`() {
        val id = ByteArray(12) { it.toByte() }; val q = Stun.request(id)
        assertEquals(20, q.size); assertArrayEquals(byteArrayOf(0x21, 0x12, 0xA4.toByte(), 0x42), q.copyOfRange(4, 8))
        // RFC 5769 section 2.2: the published IPv4 test vector, 192.0.2.1 port 32853.
        val v = "0101003c2112a442b7e7a701bc34d686fa87dfae8022000b7465737420766563746f7220002000080001a147e112a643000800142b91f599fd9e90c38c7489f92af9ba53f06be7d780280004c07d4c96".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        assertEquals("192.0.2.1", Stun.parse(v, v.size, v.copyOfRange(8, 20))?.hostAddress)
        assertNull("wrong transaction", Stun.parse(v, v.size, id))
        for (n in 0 until v.size) Stun.parse(v, n, v.copyOfRange(8, 20)) // a cut-off packet must not crash
    }

    private val report = listOf(
        CheckResult(Ids.LEAK_V6, Category.LEAKS, Status.FAIL, Severity.CRITICAL, "exposed", listOf(Evidence("IPv6 seen", "2001:db8:4f::77"), Evidence("x", "<script>alert(1)</script>")), setOf(Cap.REAL_IP_OR_DNS_LEAK)),
        CheckResult(Ids.ENC_LINK, Category.ENCRYPTION, Status.NOT_TESTED, Severity.CRITICAL, "choose_type"),
        CheckResult(Ids.INT_TLS, Category.INTEGRITY, Status.PASS, Severity.CRITICAL, "genuine"),
    ).let { AuditReport(1_766_000_000_000, ConnectionKind.VPN, "Wi-Fi", it, listOf(PhoneIssue("user_ca", "x", false), PhoneIssue("always_on", "x", null)), scorer.score(it)) }

    @Test fun `a stored report reads back the same`() = assertEquals(report, Reports.fromJson(Reports.toJson(report), scorer))

    @Test fun `reports escape server text and can hide addresses`() {
        for (l in Lang.entries) {
            val h = Reports.toHtml(Redactor.maskAddresses(report), l)
            assertFalse("<script>" in h); assertFalse("4f::77" in h); assertTrue("2001:db8:x" in h)
        }
        assertTrue("dir=\"rtl\"" in Reports.toHtml(report, Lang.AR)); assertFalse("4f::77" in Reports.toJson(Redactor.maskAddresses(report)))
    }

    @Test fun `what websites see never changes the score or the confidence`() {
        val one = listOf(r(Category.LEAKS, Status.PASS))
        assertEquals(scorer.score(one), scorer.score(one + r(Category.VISIBILITY, Status.WARNING) + r(Category.VISIBILITY, Status.NOT_TESTED)))
    }

    @Test fun `addresses are reversed the way DNS lists expect`() {
        assertEquals("4.3.2.1", Ip.reversed(Ip.parse("1.2.3.4")!!))
        assertEquals("1.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.8.b.d.0.1.0.0.2", Ip.reversed(Ip.parse("2001:db8::1")!!))
    }

    @Test fun `masked reports hide host names and servers`() {
        val m = Redactor.maskAddresses(CheckResult(Ids.VIS_HOSTNAME, Category.VISIBILITY, Status.WARNING, Severity.LOW, "server", listOf(Evidence("Host name", "static.24.113.0.203.example.net"), Evidence("Server", "vpn.example.net"))))
        assertFalse(m.evidence.any { "113" in it.value || "vpn." in it.value })
    }

    @Test fun `the same results score differently for a VPN and a proxy`() {
        val x = listOf(r(Category.AUTHENTICATION, Status.PASS), r(Category.LEAKS, Status.FAIL))
        assertEquals(44, scorer.score(x, TestMode.VPN).value); assertEquals(56, scorer.score(x, TestMode.PROXY).value)
    }

    @Test fun `a proxy report keeps its mode, and old reports get one`() {
        val p = report.copy(mode = TestMode.PROXY, score = scorer.score(report.results, TestMode.PROXY))
        assertEquals(p, Reports.fromJson(Reports.toJson(p), scorer))
        val old = Reports.toJson(report.copy(kind = ConnectionKind.WIFI_PROXY)).replace("\"mode\":\"VPN\",", "")
        assertEquals(TestMode.PROXY, Reports.fromJson(old, scorer).mode)
        assertTrue("does not affect the score" in Reports.toHtml(p, Lang.EN)); assertFalse("does not affect the score" in Reports.toHtml(report, Lang.EN))
    }
}
