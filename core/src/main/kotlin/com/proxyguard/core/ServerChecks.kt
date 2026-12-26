package com.proxyguard.core

import com.proxyguard.core.ServerType.*
import java.net.InetAddress

/*
 * Checks of the tunnel itself. Android hides another app's VPN, so these rest on what the user picked
 * from a list, on what the server shows to a stranger, and on what the VPN app opens on this phone.
 */

private fun AuditContext.type() = options.server?.type

private suspend fun AuditContext.serverTls(): Result<TlsInfo> {
    val s = checkNotNull(options.server)
    return attempt { io { Http(platform.active, platform.trust, bag).handshake(s.host, s.port) } }
}

/**
 * True only when the server answered with something that is not TLS. A server that hangs up says nothing:
 * many refuse a handshake that lacks the exact domain name.
 */
private fun notTls(e: Throwable) = generateSequence(e) { it.cause }.take(6).any { x ->
    x is javax.net.ssl.SSLException && listOf("unrecognized SSL message", "WRONG_VERSION_NUMBER", "parse TLS packet header", "not an SSL").any { it in x.message.orEmpty() }
}

internal val encLink = Check(Ids.ENC_LINK, Category.ENCRYPTION, Severity.CRITICAL, needsInternet = false) { c ->
    // Android's Wi-Fi proxy setting only speaks plain HTTP to the proxy.
    if (!c.isVpn) return@Check fail("none", "Proxy" ev "${c.snap.proxyHost}:${c.snap.proxyPort}", "Encryption to proxy" ev "none", cap = Cap.NO_ENCRYPTION)
    val t = c.type() ?: return@Check nt("choose_type")
    val e = arrayOf("Connection type" ev t.name, "Source" ev "chosen by you")
    when (t) {
        WIREGUARD, OPENVPN, IKEV2, REALITY, QUIC, SHADOWSOCKS -> pass("strong_type", *e)
        TLS, HTTPS -> {
            if (!c.options.server!!.hasAddress || !c.options.external) return@Check pass("tls_told", *e)
            val r = c.serverTls(); val ex = r.exceptionOrNull()
            when {
                r.isSuccess -> pass("tls_seen", *e, "Server answered with" ev r.getOrNull()!!.version)
                ex is CertificateRejected -> pass("tls_seen", *e, "Server answered with" ev "TLS")
                ex != null && notTls(ex) -> fail("tls_missing", *e, "Server answered with" ev "no TLS", cap = Cap.NO_ENCRYPTION)
                else -> nt("server_silent", *e)
            }
        }
        VMESS, L2TP -> warn("weak_type", *e)
        VLESS_PLAIN, SOCKS5, HTTP -> fail("plain_type", *e, cap = Cap.NO_ENCRYPTION)
        PPTP -> fail("pptp", *e, cap = Cap.PPTP)
    }
}

internal val encStrength = Check(Ids.ENC_STRENGTH, Category.ENCRYPTION, Severity.HIGH, needsInternet = false) { c ->
    if (!c.isVpn) return@Check na()
    val t = c.type() ?: return@Check nt("choose_type")
    val e = "Connection type" ev t.name
    when (t) {
        WIREGUARD, REALITY, QUIC -> pass("modern", e)
        OPENVPN, IKEV2, SHADOWSOCKS, L2TP -> nt("ask_cipher", e)
        VMESS, VLESS_PLAIN, SOCKS5, HTTP, PPTP -> na()
        TLS, HTTPS -> {
            if (!c.options.server!!.hasAddress) return@Check nt("needs_address", e)
            if (!c.options.external) return@Check nt("external_off", e)
            val r = c.serverTls(); val ex = r.exceptionOrNull(); val i = r.getOrNull()
            when {
                ex is CertificateRejected -> fail("bad_certificate", e, "Certificate issued by" ev ex.chain.firstOrNull()?.issuerX500Principal?.name)
                i == null -> nt("server_silent", e)
                else -> {
                    val leaf = i.chain.firstOrNull()
                    val all = arrayOf(e, "TLS version" ev i.version, "Cipher" ev i.cipher, "Certificate issued by" ev leaf?.issuerX500Principal?.name, "Valid until" ev leaf?.notAfter?.toInstant()?.toString()?.take(10))
                    val secret = i.version == "TLSv1.3" || "DHE" in i.cipher
                    if (secret) pass("tls_good", *all) else warn("no_forward_secrecy", *all)
                }
            }
        }
    }
}

internal suspend fun Check.vpnMethod(c: AuditContext): CheckResult {
    val t = c.type() ?: return nt("choose_type")
    val e = arrayOf("Connection type" ev t.name, "Source" ev "chosen by you")
    return when (t) {
        WIREGUARD, OPENVPN, IKEV2, SHADOWSOCKS -> pass("keys", *e)
        TLS, HTTPS, REALITY, QUIC, VMESS -> pass("inside", *e)
        L2TP -> warn("shared_key", *e)
        VLESS_PLAIN, SOCKS5, HTTP -> fail("readable", *e, cap = Cap.CREDENTIALS_READABLE)
        PPTP -> fail("broken", *e)
    }
}

internal suspend fun Check.vpnAnonymous(c: AuditContext): CheckResult {
    val t = c.type() ?: return nt("choose_type")
    if (t != SOCKS5 && t != HTTP) return na() // The others need a key or password to say anything at all.
    val s = c.options.server!!
    if (!s.hasAddress) return nt("needs_address")
    val (path, out) = c.outside()
    val (door, kind) = attempt {
        c.io { val a = Ip.parse(s.host) ?: path.resolve(s.host).first(); ProxyProbe.ask(path, c.bag, a, s.port, 4000) }
    }.getOrNull() ?: return nt("server_silent")
    val e = arrayOf("Server answered as" ev kind.ifEmpty { "something else" }, "Tested from" ev if (out) "outside the tunnel" else "inside the tunnel")
    return when (door) {
        Door.OPEN -> if (out) fail("open", *e, cap = Cap.OPEN_PROXY) else warn("open_inside", *e)
        Door.LOGIN -> pass("required", *e)
        Door.CLOSED, Door.OTHER -> nt("server_silent", *e)
    }
}

/** Default ports of the common VPN and proxy apps for Android. */
private val appPorts = listOf(10808, 10809, 10810, 2080, 2081, 7890, 7891, 1080, 1081, 8080, 8118, 3128, 12334, 20170, 9050)

private suspend fun AuditContext.doors(): List<Triple<Int, Door, String>> = memoDoors {
    appPorts.mapNotNull { p ->
        attempt { io { ProxyProbe.ask(platform.active, bag, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), p, 700) } }
            .getOrNull()?.let { Triple(p, it.first, it.second) }?.takeIf { it.second == Door.OPEN || it.second == Door.LOGIN }
    }
}

internal val localProxy = Check(Ids.EXP_LOCAL, Category.EXPOSURE, Severity.HIGH, needsInternet = false, timeoutMs = 25_000) { c ->
    if (!c.isVpn) return@Check na()
    val all = c.doors(); val open = all.filter { it.second == Door.OPEN }
    val e = all.map { (p, d, k) -> "127.0.0.1:$p" ev "$k, " + if (d == Door.OPEN) "no login" else "asks for a login" }.toTypedArray()
    when {
        open.isNotEmpty() -> fail("open", *e)
        all.isNotEmpty() -> pass("protected", *e)
        else -> pass("none", "Ports checked" ev appPorts.size)
    }
}

internal val localNetwork = Check(Ids.EXP_LAN, Category.EXPOSURE, Severity.HIGH, needsInternet = false, timeoutMs = 20_000) { c ->
    if (!c.isVpn) return@Check na()
    val lan = c.snap.underlyingAddresses.firstOrNull { Ip.isV4(it) && Ip.isPrivate(Ip.parse(it)!!) } ?: return@Check nt("no_other_network")
    val reach = c.doors().filter { it.second == Door.OPEN }.filter { (p, _, _) ->
        attempt { c.io { ProxyProbe.ask(c.platform.active, c.bag, Ip.parse(lan)!!, p, 1000).first } }.getOrNull() == Door.OPEN
    }
    if (reach.isEmpty()) pass("closed", "Address on this network" ev lan)
    else fail("open", *reach.map { (p, _, k) -> "$lan:$p" ev "$k, no login" }.toTypedArray())
}

private val riskyPorts = mapOf(23 to "Telnet", 3306 to "MySQL", 3389 to "Remote Desktop", 5900 to "VNC", 6379 to "Redis", 54321 to "x-ui panel")
private val notedPorts = mapOf(21 to "FTP", 1080 to "SOCKS", 3128 to "Squid", 8080 to "web proxy")

internal val serverPorts = Check(Ids.EXP_SERVER, Category.EXPOSURE, Severity.MEDIUM, timeoutMs = 45_000) { c ->
    if (!c.isVpn) return@Check na()
    if (!c.options.mayProbeProxy) return@Check nt("needs_permission")
    val named = c.options.server?.takeIf { it.host.isNotEmpty() }?.host
    val host = named ?: c.seenV4() ?: return@Check nt("no_answer")
    val (path, out) = c.outside()
    val a = Ip.parse(host) ?: attempt { c.io { path.resolve(host).first() } }.getOrNull() ?: return@Check nt("no_answer")
    suspend fun opens(p: Int) = attempt { c.io { c.bag.add(path.connect(a, p, 1500)).let { s -> c.bag.remove(s); s.close() } } }.isSuccess
    val from = "Tested from" ev if (out) "outside the tunnel" else "inside the tunnel"
    // Some VPN apps answer every connection themselves. A port nobody uses gives that away.
    if (opens(49_151)) return@Check nt("tunnel_answers", from)
    val found = (riskyPorts + notedPorts).filterKeys { opens(it) }
    val e = arrayOf("Server" ev host, "Open ports" ev found.entries.joinToString { "${it.key} ${it.value}" }.ifEmpty { "none of ${riskyPorts.size + notedPorts.size}" }, from)
    when {
        found.keys.any { it in riskyPorts } -> fail("risky", *e)
        found.isNotEmpty() -> warn("some", *e)
        else -> pass("closed", *e)
    }
}
