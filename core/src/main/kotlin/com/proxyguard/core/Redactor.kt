package com.proxyguard.core

/**
 * The only path by which text from a server reaches a result, a report or a log.
 * The app never asks for logins, but a server or proxy may echo one back.
 */
object Redactor {
    private const val HIDDEN = "[hidden]"
    private val rules = listOf(
        Regex("""(?i)\b((?:proxy-)?authorization\s*[:=]\s*(?:basic|digest|bearer|ntlm|negotiate)?\s*)[^\r\n]+""") to "$1$HIDDEN",
        Regex("""(?i)\b((?:set-)?cookie\s*[:=]\s*)[^\r\n]+""") to "$1$HIDDEN",
        Regex("""(?i)\b([a-z][a-z0-9+.-]*://)[^/\s@]+@""") to "$1$HIDDEN@",
        Regex("""(?i)\b(pass(?:word|wd)?|pwd|secret|token|api[_-]?key|private[_-]?key|preshared[_-]?key|uuid)(["']?\s*[:=]\s*["']?)[^\s"',;&]+""") to "$1$2$HIDDEN",
        Regex("""(?i)\b(vless|vmess|trojan|ss|tuic|hysteria2?|hy2)://\S+""") to "$1://$HIDDEN",
        Regex("""\b[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}\b""") to HIDDEN,
        Regex("""-----BEGIN [^-]*PRIVATE KEY-----[\s\S]*?(?:-----END [^-]*PRIVATE KEY-----|$)""") to HIDDEN,
        // WireGuard keys
        Regex("""(?<![A-Za-z0-9+/])[A-Za-z0-9+/]{43}=(?![A-Za-z0-9+/=])""") to HIDDEN,
    )

    fun clean(text: String, max: Int = 200): String {
        // Drop control characters so a server cannot fake extra evidence lines.
        var t = rules.fold(text) { acc, (r, by) -> r.replace(acc, by) }
        t = t.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()
        return if (t.length > max) t.take(max) + "..." else t
    }

    fun maskAddresses(r: CheckResult): CheckResult =
        r.copy(evidence = r.evidence.map {
            it.copy(value = when {
                // Host names often spell out the address, as in static-203-0-113-24.example.net.
                it.label == "Host name" -> it.value.replace(Regex("\\d"), "x")
                it.label == "Server" && Ip.parse(it.value) == null -> "[hidden]"
                else -> Ip.maskIn(it.value)
            })
        })

    fun maskAddresses(r: AuditReport): AuditReport = r.copy(results = r.results.map(::maskAddresses))
}
