package com.proxyguard.auditor.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.proxyguard.auditor.R
import com.proxyguard.core.AuditReport
import com.proxyguard.core.Lang
import com.proxyguard.core.Redactor
import com.proxyguard.core.Reports
import com.proxyguard.core.Status
import com.proxyguard.core.TestMode
import com.proxyguard.core.Texts
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Format(val ext: String, val mime: String) { PDF("pdf", "application/pdf"), HTML("html", "text/html"), JSON("json", "application/json") }

object Exporter {
    private fun dir(c: Context) = File(c.cacheDir, "exports")
    fun clear(c: Context) { dir(c).deleteRecursively() }

    /** Writes a temporary copy in private storage and hands the share sheet read access to that one file. */
    fun share(c: Context, report: AuditReport, format: Format, lang: Lang, mask: Boolean): Intent {
        val r = if (mask) Redactor.maskAddresses(report) else report
        clear(c)
        val d = dir(c).apply { mkdirs() }
        val f = File(d, "ProxyGuard-report-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(r.startedAt))}.${format.ext}")
        when (format) {
            Format.JSON -> f.writeText(Reports.toJson(r))
            Format.HTML -> f.writeText(Reports.toHtml(r, lang))
            Format.PDF -> f.outputStream().use { pdf(c, r, lang).apply { writeTo(it); close() } }
        }
        val uri = FileProvider.getUriForFile(c, c.packageName + ".files", f)
        val send = Intent(Intent.ACTION_SEND).setType(format.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        return Intent.createChooser(send, null)
    }

    private class Block(val text: String, val size: Float, val bold: Boolean = false, val color: Int = INK, val before: Float = 4f, val mono: Boolean = false)

    private fun blocks(r: AuditReport, l: Lang): List<Block> = buildList {
        fun x(en: String, ar: String) = if (l == Lang.AR) ar else en
        val s = r.score
        add(Block(x("Test report: ", "تقرير الفحص: ") + Texts.test(r.kind, r.mode, l), 20f, true, before = 0f))
        add(Block("ProxyGuard Auditor, " + SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(r.startedAt)), 10f, color = MUTED))
        add(Block(s.value?.let { "$it%  ${Texts.grade(checkNotNull(s.grade), l)}" } ?: x("No result", "لا نتيجة"), 28f, true, before = 14f))
        add(Block("${x("Confidence", "مستوى الثقة")} ${s.confidence}% (${s.testedChecks}/${s.applicableChecks})", 11f))
        s.appliedCap?.let { add(Block("${x("Limited from", "خُفّضت من")} ${s.beforeCaps}%: ${Texts.cap(it, l)}", 11f)) }
        add(Block(x("How the score was calculated", "كيف حُسبت النتيجة"), 14f, true, before = 16f))
        s.categories.filter { it.applicable }.forEach { c ->
            add(Block(Texts.category(c.category, l) + ": " + (c.result?.let { "${Reports.pct(it)}% × ${c.weight} = ${Reports.num(c.points)}" } ?: Texts.status(Status.NOT_TESTED, l)), 11f, before = 2f))
        }
        if (r.mode == TestMode.PROXY) add(Block(Texts.proxyNote(r.kind, l), 11f, color = MUTED, before = 8f))
        add(Block(x("Findings", "النتائج"), 14f, true, before = 16f))
        Reports.sorted(r.results).forEach { c ->
            val f = Texts.of(c, l)
            add(Block(f.title, 12f, true, before = 12f))
            val sev = if (c.status == Status.FAIL || c.status == Status.WARNING) ", " + Texts.severity(c.severity, l) else ""
            add(Block(Texts.status(c.status, l) + sev, 10f, color = color(c.status), before = 1f))
            add(Block(f.meaning, 11f, before = 2f))
            if (c.evidence.isNotEmpty()) add(Block(c.evidence.joinToString("\n") { "${it.label}: ${it.value}" }, 9f, mono = true))
            if (f.fix.isNotEmpty() && c.status != Status.PASS) add(Block(x("Fix: ", "الحل: ") + f.fix, 11f))
        }
        val v = Reports.visibility(r.results)
        if (v.isNotEmpty()) add(Block(x("What websites see, not scored", "ما تراه المواقع، خارج النتيجة"), 14f, true, before = 16f))
        v.forEach { c ->
            val f = Texts.of(c, l)
            add(Block(f.title, 12f, true, before = 10f)); add(Block(f.meaning, 11f, before = 2f))
            if (c.evidence.isNotEmpty()) add(Block(c.evidence.joinToString("\n") { "${it.label}: ${it.value}" }, 9f, mono = true))
        }
        add(Block(x("This phone, not scored", "هذا الهاتف، خارج النتيجة"), 14f, true, before = 16f))
        r.phone.map { Texts.phone(it, l) }.forEach { f ->
            add(Block(f.title, 12f, true, before = 8f))
            listOf(f.meaning, f.fix).filter { it.isNotEmpty() }.forEach { add(Block(it, 11f, before = 2f)) }
        }
        add(Block(Texts.cannotVerify(l), 10f, color = MUTED, before = 16f))
    }

    private fun pdf(c: Context, r: AuditReport, l: Lang): PdfDocument {
        val ar = l == Lang.AR
        fun font(id: Int) = ResourcesCompat.getFont(c, id) ?: Typeface.DEFAULT
        val regular = font(if (ar) R.font.plex_arabic_regular else R.font.plex_sans_regular)
        val bold = font(if (ar) R.font.plex_arabic_semibold else R.font.plex_sans_semibold)
        val mono = font(R.font.plex_mono_regular)
        val doc = PdfDocument()
        var n = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, n).create())
        var y = M
        for (b in blocks(r, l)) {
            val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { textSize = b.size; color = b.color; typeface = if (b.mono) mono else if (b.bold) bold else regular }
            val dir = if (b.mono) TextDirectionHeuristics.LTR else if (ar) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR
            val lay = StaticLayout.Builder.obtain(b.text, 0, b.text.length, paint, (W - 2 * M).toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setTextDirection(dir).setLineSpacing(0f, 1.15f).build()
            y += b.before
            // Keep a heading with the text under it.
            val need = lay.height + if (b.bold) 40 else 0
            if (y + need > H - M && y > M) {
                doc.finishPage(page); n++
                page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, n).create()); y = M
            }
            page.canvas.save(); page.canvas.translate(M, y); lay.draw(page.canvas); page.canvas.restore()
            y += lay.height
        }
        doc.finishPage(page)
        return doc
    }

    private fun color(s: Status) = when (s) {
        Status.FAIL -> Color.rgb(0xAD, 0x3F, 0x0C); Status.WARNING -> Color.rgb(0x7A, 0x59, 0x00); Status.PASS -> Color.rgb(0x24, 0x56, 0xC4); else -> MUTED
    }
    private const val W = 595
    private const val H = 842
    private const val M = 48f
    private val INK = Color.rgb(0x15, 0x1A, 0x23)
    private val MUTED = Color.rgb(0x52, 0x5C, 0x6D)
}
