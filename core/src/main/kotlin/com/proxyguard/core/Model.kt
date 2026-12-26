package com.proxyguard.core

enum class Category { LEAKS, INTEGRITY, PRIVACY, ENCRYPTION, AUTHENTICATION, EXPOSURE,
    /** What websites can tell about the connection. Shown, but never part of the score. */
    VISIBILITY }
enum class Status { PASS, WARNING, FAIL, NOT_TESTED, NOT_APPLICABLE }
enum class Severity { CRITICAL, HIGH, MEDIUM, LOW }
enum class Cap { NO_ENCRYPTION, CREDENTIALS_READABLE, OPEN_PROXY, TLS_INTERCEPTION, REAL_IP_OR_DNS_LEAK, PPTP }
enum class Grade { EXCELLENT, GOOD, WEAK, POOR, DANGEROUS }
enum class Lang { EN, AR }

/** What the phone is connected through. */
enum class ConnectionKind { VPN, WIFI_PROXY, PROXY_SCRIPT, VPN_NOT_FOR_THIS_APP, NONE, OFFLINE }

/**
 * A VPN should carry everything, a proxy only what is sent to it. So they get different checks and weights.
 * Android shows proxy apps such as v2rayNG as a VPN, which is why the user picks the mode.
 */
enum class TestMode { VPN, PROXY }

/** What the user says the VPN app uses. Chosen from a list, never read from a config. */
enum class ServerType { WIREGUARD, OPENVPN, IKEV2, REALITY, TLS, HTTPS, QUIC, SHADOWSOCKS, VMESS, VLESS_PLAIN, SOCKS5, HTTP, L2TP, PPTP;

    val mode get() = if (this in setOf(WIREGUARD, OPENVPN, IKEV2, L2TP, PPTP)) TestMode.VPN else TestMode.PROXY
}

/** Optional and without any login: enough to look at the server the way a stranger would. */
data class ServerInfo(val type: ServerType, val host: String = "", val port: Int = 0) {
    val hasAddress get() = host.isNotEmpty() && port in 1..65535
}

/** Everything the phone itself reports about the connection. Reading it sends no traffic. */
data class Snapshot(
    val kind: ConnectionKind,
    val transport: String = "",
    val interfaceName: String? = null,
    val dnsServers: List<String> = emptyList(),
    val hasIpv4Default: Boolean = false,
    val hasIpv6Default: Boolean = false,
    val underlyingDns: List<String> = emptyList(),
    val underlyingAddresses: List<String> = emptyList(),
    val proxyHost: String? = null,
    val proxyPort: Int = 0,
    val mtu: Int = 0,
)

/** One line of technical evidence. [label] is a short English technical term, never a secret. */
data class Evidence(val label: String, val value: String)

/**
 * [code] names the exact outcome. Texts.kt turns (checkId, code) into a title, explanation and fix
 * in each language, so results can be stored once and shown in either language.
 */
data class CheckResult(
    val checkId: String,
    val category: Category,
    val status: Status,
    val severity: Severity,
    val code: String,
    val evidence: List<Evidence> = emptyList(),
    val caps: Set<Cap> = emptySet(),
)

data class PhoneIssue(val id: String, val code: String, val ok: Boolean?)

data class CategoryScore(
    val category: Category,
    val weight: Int,
    /** 0..1, or null when nothing in this category could be tested. */
    val result: Double?,
    val points: Double,
    val applicable: Boolean,
)

data class CapState(val cap: Cap, val limit: Int, val triggered: Boolean, val tested: Boolean)

data class Score(
    /** Null when no check could run, so there is nothing honest to show. */
    val value: Int?,
    val beforeCaps: Int?,
    val grade: Grade?,
    val confidence: Int,
    val testedChecks: Int,
    val applicableChecks: Int,
    val testedWeight: Int,
    val categories: List<CategoryScore>,
    val caps: List<CapState>,
    val appliedCap: Cap?,
    val rulesVersion: String,
)

data class AuditReport(
    val startedAt: Long,
    val kind: ConnectionKind,
    val transport: String,
    val results: List<CheckResult>,
    val phone: List<PhoneIssue>,
    val score: Score,
    val mode: TestMode = TestMode.VPN,
)
