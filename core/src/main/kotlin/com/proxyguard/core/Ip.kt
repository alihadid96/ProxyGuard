package com.proxyguard.core

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

object Ip {
    private val v4 = Regex("""(?<![\w.])(?:(?:25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(?:25[0-5]|2[0-4]\d|1?\d?\d)(?![\w.])""")
    private val v6 = Regex("""(?<![\w:.])(?=[0-9a-fA-F:]*:[0-9a-fA-F:]*:)[0-9a-fA-F:]{2,39}(?![\w:])""")

    /** Parses literals only. Never triggers a DNS lookup. */
    fun parse(text: String): InetAddress? {
        val t = text.trim().removePrefix("[").removeSuffix("]").substringBefore('%')
        if (v4.matches(t)) return InetAddress.getByName(t)
        if (t.count { it == ':' } >= 2 && t.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' })
            return runCatching { InetAddress.getByName(t) }.getOrNull()
        return null
    }

    fun findAll(text: String): List<InetAddress> =
        (v4.findAll(text) + v6.findAll(text)).mapNotNull { parse(it.value) }.toList()

    fun same(a: String?, b: String?): Boolean {
        val x = a?.let(::parse) ?: return false
        return x == b?.let(::parse)
    }

    /** Same /24 for IPv4, same /64 for IPv6: close enough to be the same line or the same server. */
    fun sameNetwork(a: String?, b: String?): Boolean {
        val x = a?.let(::parse)?.address ?: return false
        val y = b?.let(::parse)?.address ?: return false
        if (x.size != y.size) return false
        val n = if (x.size == 4) 3 else 8
        return (0 until n).all { x[it] == y[it] }
    }

    fun isV6(a: String) = parse(a) is Inet6Address
    fun isV4(a: String) = parse(a) is Inet4Address

    /** True for addresses that are only meaningful inside a phone or local network. */
    fun isPrivate(a: InetAddress): Boolean {
        if (a.isAnyLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isMulticastAddress) return true
        val b = a.address.map { it.toInt() and 0xff }
        return if (b.size == 4) b[0] == 100 && b[1] in 64..127 // carrier NAT
        else (b[0] and 0xfe) == 0xfc // unique local
    }

    /** The form DNS lists use: 1.2.3.4 becomes 4.3.2.1, and IPv6 is spelled out digit by digit. */
    fun reversed(a: InetAddress): String =
        if (a is Inet4Address) a.address.reversed().joinToString(".") { (it.toInt() and 0xff).toString() }
        else a.address.joinToString("") { "%02x".format(it) }.reversed().toList().joinToString(".")

    fun mask(a: InetAddress): String = when (a) {
        is Inet4Address -> a.hostAddress!!.split('.').let { "${it[0]}.${it[1]}.x.x" }
        else -> a.address.take(4).chunked(2).joinToString(":") { (h, l) ->
            (((h.toInt() and 0xff) shl 8) or (l.toInt() and 0xff)).toString(16)
        } + ":x"
    }

    /** Masks public addresses. Private ones identify nobody and are useful evidence. */
    fun maskIn(text: String): String {
        val f: (MatchResult) -> CharSequence = { m ->
            val p = parse(m.value)
            if (p == null || isPrivate(p)) m.value else mask(p)
        }
        return v6.replace(v4.replace(text, f), f)
    }
}
