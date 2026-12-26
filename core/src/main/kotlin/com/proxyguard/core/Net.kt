package com.proxyguard.core

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Collections
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/** One way out of the phone. Android supplies one per network. */
interface NetPath {
    fun connect(address: InetAddress, port: Int, timeoutMs: Int): Socket
    fun resolve(host: String): List<InetAddress>
    fun udp(): DatagramSocket
}

/** Android refused to let this app use the network directly: the VPN does not allow going around it. */
class BypassBlocked(cause: Throwable) : IOException("not permitted", cause)

/** Keeps open sockets so that Cancel ends every operation at once. */
class SocketBag : Closeable {
    private val open = Collections.synchronizedSet(HashSet<Closeable>())
    fun <T : Closeable> add(c: T): T = c.also { open += it }
    fun remove(c: Closeable) { open -= c }
    override fun close() {
        val all = synchronized(open) { open.toList().also { open.clear() } }
        all.forEach { runCatching { it.close() } }
    }
}

data class ProxyAddress(val host: String, val port: Int)

data class HttpResponse(val status: Int, val headers: List<Pair<String, String>>, val body: ByteArray, val chain: List<X509Certificate>) {
    fun header(name: String) = headers.firstOrNull { it.first.equals(name, true) }?.second
    fun all(name: String) = headers.filter { it.first.equals(name, true) }.map { it.second }
    val text get() = String(body, Charsets.UTF_8)
}

data class TlsInfo(val version: String, val cipher: String, val chain: List<X509Certificate>)
data class Timing(val connectMs: Double, val answerMs: Double)

class ProxyRefused(val response: HttpResponse) : IOException("proxy answered ${response.status}")
class CertificateRejected(val chain: List<X509Certificate>, cause: Throwable) : IOException("certificate rejected", cause)

enum class Family { ANY, V4, V6 }

/** Remembers the certificate chain it was shown, and leaves the trust decision to the system. */
private class RecordingTrust(private val system: X509TrustManager) : X509ExtendedTrustManager() {
    @Volatile var chain: List<X509Certificate> = emptyList()
    private val ext = system as? X509ExtendedTrustManager

    private fun note(c: Array<out X509Certificate>?) { chain = c?.toList().orEmpty() }
    override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?) { note(c); system.checkServerTrusted(c, a) }
    override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?, s: Socket?) {
        note(c); (ext ?: error("system trust manager cannot check host names")).checkServerTrusted(c, a, s)
    }
    override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?, e: SSLEngine?) {
        note(c); (ext ?: error("system trust manager cannot check host names")).checkServerTrusted(c, a, e)
    }
    override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) = throw UnsupportedOperationException()
    override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?, s: Socket?) = throw UnsupportedOperationException()
    override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?, e: SSLEngine?) = throw UnsupportedOperationException()
    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
}

/**
 * A deliberately small HTTP/1.1 client. The checks need raw answers (407 details, exact headers, the
 * presented certificate) on a chosen network, which normal clients hide or retry.
 */
class Http(
    private val path: NetPath,
    private val trust: X509TrustManager,
    private val bag: SocketBag,
    private val proxy: ProxyAddress? = null,
    private val timeoutMs: Int = 5000,
) {
    fun get(url: String, family: Family = Family.ANY, proxyHeaders: List<String> = emptyList(), accept: String = "*/*"): HttpResponse =
        fetch(url, family, proxyHeaders, LIMIT, accept)

    /** Counts up to [max] bytes of the answer without keeping them. */
    fun download(url: String, max: Int): Int {
        counted = 0
        fetch(url, Family.ANY, emptyList(), max)
        return counted
    }
    private var counted = 0

    private fun fetch(url: String, family: Family, proxyHeaders: List<String>, max: Int, accept: String = "*/*"): HttpResponse {
        val u = URI(url)
        val tls = u.scheme == "https"
        val host = u.host.removePrefix("[").removeSuffix("]")
        val port = if (u.port > 0) u.port else if (tls) 443 else 80
        val target = (u.rawPath.ifEmpty { "/" }) + (u.rawQuery?.let { "?$it" } ?: "")
        val hostHeader = (if (':' in host) "[$host]" else host) + (if (u.port > 0) ":$port" else "")

        val raw = open(host, port, family)
        try {
            if (proxy != null && tls) {
                val r = connectThrough(raw, host, port, proxyHeaders)
                if (r.status != 200) throw ProxyRefused(r)
            }
            var socket = raw
            var chain = emptyList<X509Certificate>()
            if (tls) { val t = secure(raw, host, port); chain = t.second; socket = t.first }
            val line = if (proxy != null && !tls) "http://$hostHeader$target" else target
            val req = buildString {
                append("GET $line HTTP/1.1\r\nHost: $hostHeader\r\nUser-Agent: Mozilla/5.0\r\nAccept: $accept\r\n")
                if (proxy != null && !tls) proxyHeaders.forEach { append(it).append("\r\n") }
                append("Connection: close\r\n\r\n")
            }
            socket.getOutputStream().apply { write(req.toByteArray()); flush() }
            val r = read(socket.getInputStream(), chain, keep = max)
            if (proxy != null && !tls && r.status == 407) throw ProxyRefused(r)
            return r
        } finally {
            bag.remove(raw); runCatching { raw.close() }
        }
    }

    private fun secure(raw: Socket, host: String, port: Int): Pair<SSLSocket, List<X509Certificate>> {
        val rec = RecordingTrust(trust)
        val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(rec), null) }
        val s = ctx.socketFactory.createSocket(raw, host, port, true) as SSLSocket
        s.sslParameters = s.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
        try { s.startHandshake() } catch (e: IOException) {
            if (rec.chain.isNotEmpty() && isCertificateProblem(e)) throw CertificateRejected(rec.chain, e)
            throw e
        }
        return s to rec.chain
    }

    /** Completes a TLS handshake and hangs up. Sends no request. */
    fun handshake(host: String, port: Int): TlsInfo {
        val raw = open(host, port, Family.ANY)
        try {
            val (s, chain) = secure(raw, host, port)
            return TlsInfo(s.session.protocol, s.session.cipherSuite, chain)
        } finally { bag.remove(raw); runCatching { raw.close() } }
    }

    /**
     * Times opening a connection against one question and answer inside it. When something on the way
     * ends the TCP connection early, opening is much faster than the round trip to the site.
     */
    fun timing(url: String): Timing {
        val u = URI(url); val host = u.host; val port = if (u.port > 0) u.port else 443
        val t0 = System.nanoTime()
        val raw = open(host, port, Family.V4)
        val connect = (System.nanoTime() - t0) / 1e6
        try {
            if (proxy != null) connectThrough(raw, host, port, emptyList()).let { if (it.status != 200) throw ProxyRefused(it) }
            val (s, chain) = secure(raw, host, port)
            val req = "GET ${u.rawPath} HTTP/1.1\r\nHost: $host\r\nUser-Agent: Mozilla/5.0\r\n\r\n".toByteArray()
            val times = (1..4).map {
                val t = System.nanoTime()
                s.outputStream.apply { write(req); flush() }
                read(s.inputStream, chain)
                (System.nanoTime() - t) / 1e6
            }
            return Timing(connect, times.drop(1).min())
        } finally { bag.remove(raw); runCatching { raw.close() } }
    }

    /** Asks the proxy for a tunnel and closes it straight away. Sends nothing through it. */
    fun tryConnect(host: String, port: Int, proxyHeaders: List<String> = emptyList()): HttpResponse {
        val s = open(host, port, Family.ANY)
        try { return connectThrough(s, host, port, proxyHeaders) } finally { bag.remove(s); runCatching { s.close() } }
    }

    private fun open(host: String, port: Int, family: Family): Socket {
        val h = proxy?.host ?: host
        val p = proxy?.port ?: port
        val all = Ip.parse(h)?.let { listOf(it) } ?: path.resolve(h)
        val usable = all.filter {
            proxy != null || family == Family.ANY || (family == Family.V4 && it is Inet4Address) || (family == Family.V6 && it is Inet6Address)
        }
        var last: IOException = IOException("no address for this family")
        for (a in usable.take(2)) {
            try {
                return bag.add(path.connect(a, p, timeoutMs)).apply { soTimeout = timeoutMs }
            } catch (e: BypassBlocked) { throw e } catch (e: IOException) { last = e }
        }
        throw last
    }

    private fun connectThrough(s: Socket, host: String, port: Int, extra: List<String>): HttpResponse {
        val h = if (':' in host) "[$host]:$port" else "$host:$port"
        val req = "CONNECT $h HTTP/1.1\r\nHost: $h\r\n" + extra.joinToString("") { "$it\r\n" } + "\r\n"
        s.getOutputStream().apply { write(req.toByteArray()); flush() }
        return read(s.getInputStream(), emptyList(), headersOnly = true)
    }

    private fun isCertificateProblem(e: Throwable) =
        generateSequence(e) { it.cause }.take(8).any { it is java.security.cert.CertificateException || it is java.security.cert.CertPathValidatorException }

    private fun read(input: InputStream, chain: List<X509Certificate>, headersOnly: Boolean = false, keep: Int = LIMIT): HttpResponse {
        val status = line(input)
        val code = Regex("""^HTTP/1\.[01] (\d{3})""").find(status)?.groupValues?.get(1)?.toInt()
            ?: throw IOException("not an HTTP answer")
        val headers = ArrayList<Pair<String, String>>()
        while (true) {
            val l = line(input)
            if (l.isEmpty()) break
            if (headers.size > 100) throw IOException("too many headers")
            headers += l.substringBefore(':').trim() to l.substringAfter(':', "").trim()
        }
        val r = HttpResponse(code, headers, ByteArray(0), chain)
        if (headersOnly || code == 204 || code == 304) return r
        if (keep > LIMIT) {
            val buf = ByteArray(65_536)
            while (counted < keep) { val n = input.read(buf); if (n < 0) break; counted += n }
            return r
        }
        val body = if (r.header("Transfer-Encoding")?.contains("chunked", true) == true) chunked(input)
        else upTo(input, r.header("Content-Length")?.toLongOrNull()?.coerceIn(0, LIMIT.toLong())?.toInt() ?: LIMIT)
        return r.copy(body = body)
    }

    private fun line(i: InputStream): String {
        val b = ByteArrayOutputStream()
        while (true) {
            val c = i.read()
            if (c < 0) { if (b.size() == 0) throw IOException("connection closed"); break }
            if (c == '\n'.code) break
            if (b.size() > 16_384) throw IOException("line too long")
            b.write(c)
        }
        return b.toString("ISO-8859-1").trimEnd('\r')
    }

    private fun upTo(i: InputStream, n: Int): ByteArray {
        val out = ByteArrayOutputStream(); val buf = ByteArray(8192)
        while (out.size() < n) {
            val r = i.read(buf, 0, minOf(buf.size, n - out.size()))
            if (r < 0) break
            out.write(buf, 0, r)
        }
        return out.toByteArray()
    }

    private fun chunked(i: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (out.size() < LIMIT) {
            val n = line(i).substringBefore(';').trim().toIntOrNull(16) ?: throw IOException("bad chunk")
            if (n <= 0) break
            out.write(upTo(i, minOf(n, LIMIT - out.size()))); if (n > LIMIT) break
            line(i)
        }
        return out.toByteArray()
    }

    private companion object { const val LIMIT = 256 * 1024 }
}

/** RFC 5389 binding request: asks a server which address our UDP packets come from. */
object Stun {
    private const val COOKIE = 0x2112A442

    fun request(id: ByteArray): ByteArray = ByteArray(20).also {
        it[1] = 1
        for (k in 0..3) it[4 + k] = (COOKIE ushr (24 - 8 * k)).toByte()
        id.copyInto(it, 8)
    }

    fun parse(p: ByteArray, len: Int, id: ByteArray): InetAddress? {
        if (len < 20 || p[0].toInt() != 1 || p[1].toInt() != 1) return null
        if (!p.copyOfRange(8, 20).contentEquals(id)) return null
        var o = 20
        while (o + 4 <= len) {
            val type = u16(p, o); val n = u16(p, o + 2); val v = o + 4
            if (v + n > len) return null
            if ((type == 0x0020 || type == 0x0001) && n >= 8) {
                val size = if (p[v + 1].toInt() == 2) 16 else 4
                if (n < 4 + size) return null
                val a = p.copyOfRange(v + 4, v + 4 + size)
                if (type == 0x0020) for (k in a.indices) a[k] = (a[k].toInt() xor p[4 + k].toInt()).toByte()
                return InetAddress.getByAddress(a)
            }
            o = v + (n + 3) / 4 * 4
        }
        return null
    }

    fun ask(path: NetPath, bag: SocketBag, host: String, port: Int, timeoutMs: Int = 1500, tries: Int = 3): InetAddress? {
        val to = Ip.parse(host) ?: path.resolve(host).firstOrNull { it is Inet4Address } ?: return null
        val s = bag.add(path.udp())
        try {
            s.soTimeout = timeoutMs
            val id = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val req = request(id); val buf = ByteArray(1024)
            repeat(tries) {
                s.send(DatagramPacket(req, req.size, to, port))
                try {
                    val r = DatagramPacket(buf, buf.size); s.receive(r)
                    parse(buf, r.length, id)?.let { return it }
                } catch (_: java.net.SocketTimeoutException) {}
            }
            return null
        } finally { bag.remove(s); s.close() }
    }

    private fun u16(p: ByteArray, o: Int) = ((p[o].toInt() and 0xff) shl 8) or (p[o + 1].toInt() and 0xff)
}

/** Asks a QUIC server which versions it speaks (RFC 9000, section 6). An answer proves HTTP/3 can work. */
object Quic {
    fun request(dcid: ByteArray, scid: ByteArray): ByteArray = ByteArray(1200).also {
        it[0] = 0xC0.toByte()
        for (k in 1..4) it[k] = 0x1a // a version nobody speaks, so the server must answer with its list
        it[5] = 8; dcid.copyInto(it, 6); it[14] = 8; scid.copyInto(it, 15)
    }

    fun isAnswer(p: ByteArray, len: Int, scid: ByteArray): Boolean =
        len >= 23 && p[0] < 0 && (1..4).all { p[it].toInt() == 0 } && p[5].toInt() == 8 && p.copyOfRange(6, 14).contentEquals(scid)

    fun ask(path: NetPath, bag: SocketBag, host: String, port: Int, timeoutMs: Int = 1200, tries: Int = 2): Boolean {
        val to = Ip.parse(host) ?: path.resolve(host).firstOrNull() ?: return false
        val s = bag.add(path.udp())
        try {
            s.soTimeout = timeoutMs
            val r = SecureRandom(); val d = ByteArray(8).also(r::nextBytes); val c = ByteArray(8).also(r::nextBytes)
            val q = request(d, c); val buf = ByteArray(1500)
            repeat(tries) {
                s.send(DatagramPacket(q, q.size, to, port))
                try {
                    val a = DatagramPacket(buf, buf.size); s.receive(a)
                    if (isAnswer(buf, a.length, c)) return true
                } catch (_: java.net.SocketTimeoutException) {}
            }
            return false
        } finally { bag.remove(s); s.close() }
    }
}

enum class Door { CLOSED, OPEN, LOGIN, OTHER }

/** Finds out whether a port is a proxy, and whether it lets a stranger in. Sends no login. */
object ProxyProbe {
    fun ask(path: NetPath, bag: SocketBag, address: InetAddress, port: Int, timeoutMs: Int): Pair<Door, String> {
        fun <T> with(f: (Socket) -> T): T {
            val s = bag.add(path.connect(address, port, timeoutMs))
            try { s.soTimeout = timeoutMs; return f(s) } finally { bag.remove(s); runCatching { s.close() } }
        }
        val socks = try {
            with { s -> s.getOutputStream().apply { write(byteArrayOf(5, 1, 0)); flush() }; val i = s.getInputStream(); if (i.read() == 5) i.read() else -1 }
        } catch (e: java.net.SocketTimeoutException) { -1 } catch (e: java.net.ConnectException) { return Door.CLOSED to "" }
        catch (e: java.net.SocketException) { -1 } catch (e: IOException) { return Door.CLOSED to "" }
        if (socks == 0) return Door.OPEN to "SOCKS5"
        if (socks == 0xff) return Door.LOGIN to "SOCKS5"
        val http = runCatching {
            with { s ->
                s.getOutputStream().apply { write("CONNECT 1.1.1.1:443 HTTP/1.1\r\nHost: 1.1.1.1:443\r\n\r\n".toByteArray()); flush() }
                val b = ByteArray(12); var n = 0
                while (n < 12) { val r = s.getInputStream().read(b, n, 12 - n); if (r < 0) break; n += r }
                Regex("""HTTP/1\.[01] (\d{3})""").find(String(b, Charsets.ISO_8859_1))?.groupValues?.get(1)?.toInt()
            }
        }.getOrNull()
        return when (http) { 200 -> Door.OPEN to "HTTP"; 407 -> Door.LOGIN to "HTTP"; else -> Door.OTHER to "" }
    }
}
