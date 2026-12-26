package com.proxyguard.core

import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/*
 * The signs websites use to tell that a visitor is on a VPN or proxy. Being recognised is not a leak:
 * the real address can still be hidden. So these are shown on their own and never change the score.
 */

private val V = Category.VISIBILITY

/** Well-known hosting networks. A home or mobile line is never on these. */
private val hostingAsn = setOf(
    14061, 16276, 24940, 213230, 16509, 14618, 15169, 396982, 8075, 20473, 63949, 51167, 12876, 9009, 60068, 212238, 36352,
    13335, 31898, 45102, 132203, 62240, 49981, 60781, 28753, 202422, 47583, 44477, 8100, 53667, 197540, 201011, 29802, 46606,
)
private val hostingWords = Regex("""(?i)\b(hosting|host|cloud|servers?|datacenters?|data ?center|vps|vpn|proxy|colo(?:cation)?|dedicated)\b""")

private val network = Check(Ids.VIS_NETWORK, V, Severity.MEDIUM, timeoutMs = 25_000) { c ->
    val ip = c.seenV4() ?: return@Check nt(if (c.proxyAsksLogin()) "proxy_login" else "no_answer")
    val o = c.owner(ip); val p = c.lookup(ip); val country = c.exitCountry()
    val e = arrayOf(
        "IP address" ev ip,
        "Country" ev country?.let { Locale.Builder().setRegion(it).build().getDisplayCountry(Locale.ENGLISH) + " ($it)" },
        "City" ev p?.city, "Provider" ev o?.let { "${it.name.substringAfter(" - ")} (AS${it.asn})" }, "Time zone there" ev p?.timeZone,
    )
    when {
        o == null -> nt("no_answer", *e)
        o.asn in hostingAsn || hostingWords.containsMatchIn(o.name) -> warn("hosting", *e)
        else -> pass("ordinary", *e)
    }
}

private val hostname = Check(Ids.VIS_HOSTNAME, V, Severity.LOW) { c ->
    val ip = c.seenV4()?.let(Ip::parse) ?: return@Check nt("no_answer")
    val n = c.doh(Ip.reversed(ip) + ".in-addr.arpa", "PTR") ?: return@Check nt("no_answer")
    val name = n.firstOrNull() ?: return@Check pass("none", "Host name" ev "none")
    if (Regex("""(?i)(vpn|proxy|vps|server|cloud|host|tor-?exit|static\.|contabo|hetzner|amazonaws|linode|vultr)""").containsMatchIn(name)) warn("server", "Host name" ev name)
    else pass("ordinary", "Host name" ev name)
}

private val lists = listOf("dnsbl.dronebl.org", "all.s5h.net", "bl.blocklist.de", "rbl.efnetrbl.org", "bl.spamcop.net", "psbl.surriel.com", "dnsbl-1.uceprotect.net", "torexit.dan.me.uk")

private val blacklist = Check(Ids.VIS_BLACKLIST, V, Severity.MEDIUM, timeoutMs = 30_000) { c ->
    val ip = c.seenV4()?.let(Ip::parse) ?: return@Check nt("no_answer")
    suspend fun listed(rev: String, zone: String) = c.doh("$rev.$zone", "A")?.any { it.startsWith("127.") && !it.startsWith("127.255.") }
    val r = coroutineScope {
        lists.map { z ->
            async {
                // Every list keeps 127.0.0.2 as a test entry. One that does not report it is refusing us, so it cannot vouch for anyone.
                if (listed("2.0.0.127", z) != true) null else listed(Ip.reversed(ip), z)?.let { z to it }
            }
        }.awaitAll().filterNotNull()
    }
    val bad = r.filter { it.second }.map { it.first }
    val e = arrayOf("Lists that answered" ev "${r.size} of ${lists.size}", "Listed on" ev bad.joinToString().ifEmpty { "none" })
    when { r.isEmpty() -> nt("no_answer", *e); bad.isNotEmpty() -> warn("listed", *e); else -> pass("clean", *e) }
}

private val timezone = Check(Ids.VIS_TIMEZONE, V, Severity.MEDIUM) { c ->
    val there = c.seenV4()?.let { c.lookup(it)?.timeZone } ?: return@Check nt("no_answer")
    val zone = TimeZone.getTimeZone(there)
    if (zone.id != there) return@Check nt("no_answer")
    val now = Date().time; val a = TimeZone.getTimeZone(c.options.timeZone).getOffset(now); val b = zone.getOffset(now)
    val e = arrayOf("Time zone of this phone" ev c.options.timeZone, "Time zone of the address" ev there)
    if (a == b) pass("match", *e) else warn("differs", *e)
}

private val language = Check(Ids.VIS_LANGUAGE, V, Severity.LOW) { c ->
    val country = c.exitCountry() ?: return@Check nt("no_answer")
    val l = c.options.language
    val e = arrayOf("Phone language" ev l, "Country of the address" ev country)
    val common = l == "en" || Locale.getAvailableLocales().any { it.country == country && it.language == l }
    if (common) pass("match", *e) else warn("differs", *e)
}

private val dnsCountry = Check(Ids.VIS_DNS, V, Severity.MEDIUM) { c ->
    if (c.isProxy) return@Check na()
    val exit = c.exitCountry() ?: return@Check nt("no_answer")
    val r = c.resolver() ?: return@Check nt("no_answer")
    val there = c.lookup(r)?.country ?: return@Check nt("no_answer", "DNS server" ev r)
    val e = arrayOf("DNS server" ev r, "Country of the DNS server" ev there, "Country of the address" ev exit)
    if (there == exit) pass("match", *e) else warn("differs", *e)
}

private val latency = Check(Ids.VIS_LATENCY, V, Severity.MEDIUM, timeoutMs = 25_000) { c ->
    val t = ArrayList<Timing>()
    repeat(3) { attempt { c.io { c.web.timing(c.ep.timing) } }.getOrNull()?.let { t += it } }
    if (t.isEmpty()) return@Check nt(if (c.proxyAsksLogin()) "proxy_login" else "no_answer")
    val open = t.minOf { it.connectMs }; val answer = t.minOf { it.answerMs }
    val e = arrayOf("Opening a connection" ev "${open.toInt()} ms", "Answer from the site" ev "${answer.toInt()} ms")
    // A site sees TCP end at the proxy and TLS end at the phone. The difference is the way between the two.
    val gap = if (c.isProxy) open else if (open < answer / 2) answer - open else 0.0
    if (gap > 20) warn("gap", *e) else pass("even", *e)
}

private val http3 = Check(Ids.VIS_QUIC, V, Severity.LOW) { c ->
    if (c.isProxy) return@Check warn("not_carried", "HTTP/3" ev "not possible through an HTTP proxy")
    if (c.io { Quic.ask(c.platform.active, c.bag, c.ep.quicHost, c.ep.quicPort) }) pass("works", "HTTP/3 server" ev "answered")
    else warn("not_carried", "HTTP/3 server" ev "no answer")
}

private val packetSize = Check(Ids.VIS_MTU, V, Severity.LOW, needsInternet = false) { c ->
    if (!c.testsVpn) return@Check na()
    val m = c.snap.mtu
    if (m <= 0) return@Check nt("no_answer")
    if (m < 1500) warn("tunnel", "Largest packet" ev "$m bytes, normal is 1500") else pass("ordinary", "Largest packet" ev "$m bytes")
}

internal val visibilityChecks: List<SecurityCheck> = listOf(network, hostname, blacklist, timezone, language, dnsCountry, latency, http3, packetSize)
