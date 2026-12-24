package com.proxyguard.core

import java.io.File
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Runs the engine against a real Squid in good and deliberately bad setups. Skipped where Squid is not installed. */
class RealSquidTest {
    private val squid = listOf("/usr/sbin/squid", "/usr/local/sbin/squid").map(::File).firstOrNull { it.canExecute() }
    private val dir = Files.createTempDirectory("squidlab").toFile()
    private var proc: Process? = null
    private val web = FakeWeb(EXIT); private val tls = FakeWeb(EXIT, TestCert.good)
    private val directWeb = FakeWeb(REAL); private val directTls = FakeWeb(REAL, TestCert.good)
    private var port = 0

    private fun start(conf: String) {
        assumeTrue("Squid is not installed", squid != null)
        port = ServerSocket(0).use { it.localPort }
        File(dir, "hosts").writeText("127.0.0.1 web.lab\n")
        val root = System.getProperty("user.name") == "root"
        if (root) { dir.setWritable(true, false); dir.setExecutable(true, false); dir.setReadable(true, false) }
        File(dir, "squid.conf").writeText("""
            http_port 127.0.0.1:$port
            hosts_file $dir/hosts
            pid_filename none
            cache deny all
            cache_mem 8 MB
            access_log none
            cache_log $dir/cache.log
            coredump_dir $dir
            connect_timeout 2 seconds
            forward_timeout 2 seconds
            shutdown_lifetime 0 seconds
            visible_hostname lab
        """.trimIndent() + "\n" + conf.trimIndent() + "\n")
        proc = ProcessBuilder(squid!!.path, "-N", "-f", "$dir/squid.conf").redirectErrorStream(true).redirectOutput(File(dir, "out")).start()
        repeat(100) {
            if (runCatching { Socket("127.0.0.1", port).close() }.isSuccess) return
            Thread.sleep(100)
        }
        error("Squid did not start: " + File(dir, "out").readText() + File(dir, "cache.log").takeIf { it.exists() }?.readText()?.takeLast(1500))
    }

    @After fun stop() {
        proc?.destroy(); proc?.waitFor(5, TimeUnit.SECONDS)
        listOf(web, tls, directWeb, directTls).forEach { it.close() }; dir.deleteRecursively()
    }

    private fun audit(may: Boolean = true): Map<String, CheckResult> {
        val h = "http://web.lab:${web.port}"; val s = "https://web.lab:${tls.port}"
        val ep = Endpoints(ipV4 = "$s/cdn-cgi/trace", tls = listOf("$s/a", "$s/b", "$s/c"), emptyPage = "$h/generate_204",
            knownPage = "$h/success.txt", redirectsToHttps = "$h/", echoHttp = "$h/get", echoHttps = "$s/get")
        val net = object : NetPath {
            override fun connect(address: InetAddress, port: Int, timeoutMs: Int) = Socket().apply {
                connect(InetSocketAddress("127.0.0.1", when (port) { web.port -> directWeb.port; tls.port -> directTls.port; else -> port }), timeoutMs)
            }
            override fun resolve(host: String) = listOf(InetAddress.getByName("127.0.0.1"))
            override fun udp() = DatagramSocket()
        }
        val p = FakePlatform(Snapshot(ConnectionKind.WIFI_PROXY, "Wi-Fi", "wlan0", proxyHost = "192.0.2.44", proxyPort = port), net, null)
        return runBlocking { Auditor().run(p, AuditOptions(mayProbeProxy = may, endpoints = ep), null).filterIsInstance<AuditEvent.Finished>().toList() }
            .associate { it.result.checkId to it.result }.also { r ->
                println("\n--- " + Thread.currentThread().stackTrace[2].methodName)
                r.values.filter { it.status != Status.NOT_APPLICABLE }.forEach { println("%-11s %-22s %-14s %s".format(it.status, it.checkId, it.code, it.evidence.joinToString { e -> "${e.label}=${e.value}" })) }
                val sc = Scorer(ScoringRules.load()).score(r.values.toList()); println("score ${sc.value} (before limits ${sc.beforeCaps}), confidence ${sc.confidence}")
            }
    }
    private fun Map<String, CheckResult>.code(id: String) = getValue(id).let { "${it.status}:${it.code}" }

    @Test fun openSquid() {
        start("http_access allow all")
        val r = audit()
        assertEquals("FAIL:open", r.code(Ids.AUTH_ANON)); assertEquals("FAIL:reachable", r.code(Ids.EXP_PRIVATE))
        assertEquals("WARNING:added", r.code(Ids.PRIV_HEADERS)); assertEquals("PASS:genuine", r.code(Ids.INT_TLS))
        assertEquals("PASS:hidden", r.code(Ids.LEAK_V4)); assertEquals("PASS:same", r.code(Ids.INT_CONTENT)); assertEquals("PASS:upgraded", r.code(Ids.INT_DOWNGRADE))
        assertTrue(Scorer(ScoringRules.load()).score(r.values.toList()).value!! <= 30)
    }

    @Test fun carefulSquid() {
        start("""
            acl lab dst 127.0.0.1
            acl labports port ${web.port} ${tls.port}
            acl CONNECT method CONNECT
            http_access allow lab labports
            http_access deny all
            via off
            forwarded_for delete
            httpd_suppress_version_string on
        """)
        val r = audit()
        assertEquals("PASS:blocked", r.code(Ids.EXP_PRIVATE)); assertEquals("PASS:limited", r.code(Ids.EXP_PORTS))
        assertEquals("PASS:clean", r.code(Ids.PRIV_HEADERS)); assertEquals("PASS:hidden", r.code(Ids.PRIV_BANNER))
    }

    @Test fun squidWithBasicLogin() {
        val helper = listOf("/usr/lib/squid/basic_ncsa_auth", "/usr/lib64/squid/basic_ncsa_auth").map(::File).firstOrNull { it.exists() }
        assumeTrue("no login helper", helper != null)
        File(dir, "users").apply { writeText("audit:\$apr1\$abcdefgh\$notARealHashAtAll0000/\n"); setReadable(true, false) }
        start("""
            auth_param basic program $helper $dir/users
            auth_param basic realm lab
            acl known proxy_auth REQUIRED
            http_access allow known
            http_access deny all
        """)
        val r = audit()
        assertEquals("PASS:required", r.code(Ids.AUTH_ANON)); assertEquals("FAIL:basic", r.code(Ids.AUTH_METHOD))
        assertEquals("PASS:refused", r.code(Ids.AUTH_DUMMY)); assertEquals("NOT_TESTED:proxy_login", r.code(Ids.LEAK_V4))
        assertEquals("WARNING:version", r.code(Ids.PRIV_BANNER))
    }
}
