package com.proxyguard.auditor.net

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import com.proxyguard.core.IceCandidate
import com.proxyguard.core.NetPath
import com.proxyguard.core.PhoneIssue
import com.proxyguard.core.Platform
import com.proxyguard.core.ConnectionKind
import java.security.KeyStore
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

class AndroidPlatform(
    private val context: Context,
    live: Live,
    /** Lets a test break the page on purpose. */
    private val onPage: (WebView) -> Unit = {},
) : Platform {
    override val snapshot = live.snapshot
    override val active: NetPath = AndroidPath(null)
    override val underlying: NetPath? = live.underlying?.let(::AndroidPath)
    override val trust: X509TrustManager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        .apply { init(null as KeyStore?) }.trustManagers.filterIsInstance<X509TrustManager>().first()

    /** Uses the phone's real browser engine, because that is what websites would use. */
    @SuppressLint("SetJavaScriptEnabled") // Runs only the fixed page below; no outside page is loaded.
    override suspend fun webRtc(stunHost: String, stunPort: Int): List<IceCandidate>? = withContext(Dispatchers.Main) {
        val web = try { WebView(context) } catch (_: RuntimeException) { return@withContext null }
        val gone = CompletableDeferred<Unit>()
        // If the browser's helper process dies and nobody handles it, Android closes the whole app.
        web.webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean { gone.complete(Unit); return true }
        }
        try {
            web.settings.javaScriptEnabled = true
            web.settings.allowFileAccess = false
            web.settings.allowContentAccess = false
            val host = stunHost.filter { it.isLetterOrDigit() || it in ".-" }
            web.loadDataWithBaseURL("https://webrtc-test.invalid/", page("stun:$host:$stunPort"), "text/html", "utf-8", null)
            onPage(web)
            var last: List<IceCandidate>? = null
            repeat(20) {
                delay(400)
                if (gone.isCompleted) return@withContext null
                val (done, found) = read(web) ?: return@repeat
                last = found
                if (done) return@withContext found
            }
            last
        } finally {
            if (!gone.isCompleted) web.evaluateJavascript("window.pc && pc.close()", null)
            web.destroy()
        }
    }

    private suspend fun read(web: WebView): Pair<Boolean, List<IceCandidate>>? {
        val raw = withTimeoutOrNull(2000) {
            // A dead page never answers, so do not wait for it forever.
            suspendCancellableCoroutine<String?> { c ->
                web.evaluateJavascript("window.report ? window.report() : null") { if (c.isActive) c.resume(it) }
            }
        } ?: return null
        return runCatching {
            val el = Json.parseToJsonElement(raw)
            if (el is JsonNull) return null
            val lines = Json.parseToJsonElement(el.jsonPrimitive.content).jsonArray.map { it.jsonPrimitive.content }
            (lines.firstOrNull() == "done") to lines.drop(1).mapNotNull(::candidate)
        }.getOrNull()
    }

    private fun candidate(line: String): IceCandidate? {
        val p = line.split(' ')
        val type = p.getOrNull(p.indexOf("typ").takeIf { it > 0 }?.plus(1) ?: return null) ?: return null
        return IceCandidate(type, p.getOrNull(4) ?: return null)
    }

    private fun page(stun: String) = """<!doctype html><script>
        var found = [], done = false;
        try {
          var pc = new RTCPeerConnection({iceServers: [{urls: "$stun"}]});
          pc.createDataChannel("t");
          pc.onicecandidate = function (e) { if (e.candidate) { if (e.candidate.candidate) found.push(e.candidate.candidate); } else { done = true; } };
          pc.createOffer().then(function (o) { return pc.setLocalDescription(o); });
          window.report = function () { return JSON.stringify([done ? "done" : "wait"].concat(found)); };
        } catch (e) {}
        </script>"""
}

/** Problems of the phone itself. Reported, never scored. */
object PhoneChecks {
    fun run(live: Live): List<PhoneIssue> = buildList {
        add(PhoneIssue("user_ca", "checked", runCatching {
            KeyStore.getInstance("AndroidCAStore").apply { load(null) }.aliases().toList().none { it.startsWith("user:") }
        }.getOrDefault(true)))
        // Android hides this setting from ordinary apps, so the state is honestly unknown.
        if (live.snapshot.kind == ConnectionKind.VPN) add(PhoneIssue("always_on", "unknown", null))
        add(PhoneIssue("private_dns", "checked", live.privateDns))
    }
}
