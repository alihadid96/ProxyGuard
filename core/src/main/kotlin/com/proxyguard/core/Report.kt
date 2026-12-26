package com.proxyguard.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.serialization.json.*

/** Storage and export. Everything here is already redacted; callers choose whether to mask addresses. */
object Reports {
    fun toJson(r: AuditReport): String = buildJsonObject {
        put("format", 1); put("startedAt", r.startedAt); put("kind", r.kind.name); put("mode", r.mode.name); put("transport", r.transport)
        put("rulesVersion", r.score.rulesVersion)
        put("score", r.score.value); put("scoreBeforeLimits", r.score.beforeCaps)
        put("grade", r.score.grade?.name); put("confidence", r.score.confidence)
        put("limitApplied", r.score.appliedCap?.name)
        putJsonArray("phone") { r.phone.forEach { p -> addJsonObject { put("id", p.id); put("code", p.code); put("ok", p.ok) } } }
        putJsonArray("results") {
            r.results.forEach { c ->
                addJsonObject {
                    put("check", c.checkId); put("category", c.category.name); put("status", c.status.name)
                    put("severity", c.severity.name); put("code", c.code)
                    putJsonArray("limits") { c.caps.forEach { add(it.name) } }
                    putJsonArray("evidence") { c.evidence.forEach { e -> addJsonObject { put("label", e.label); put("value", e.value) } } }
                }
            }
        }
    }.toString()

    /** The score is recomputed from the results, so a stored report can never disagree with itself. */
    fun fromJson(text: String, scorer: Scorer): AuditReport {
        val o = Json.parseToJsonElement(text).jsonObject
        fun JsonObject.s(k: String) = getValue(k).jsonPrimitive.content
        val results = o.getValue("results").jsonArray.map { it.jsonObject }.map { c ->
            CheckResult(
                c.s("check"), Category.valueOf(c.s("category")), Status.valueOf(c.s("status")), Severity.valueOf(c.s("severity")), c.s("code"),
                c.getValue("evidence").jsonArray.map { it.jsonObject }.map { Evidence(it.s("label"), it.s("value")) },
                c.getValue("limits").jsonArray.map { Cap.valueOf(it.jsonPrimitive.content) }.toSet(),
            )
        }
        val phone = o.getValue("phone").jsonArray.map { it.jsonObject }.map { PhoneIssue(it.s("id"), it.s("code"), it.getValue("ok").jsonPrimitive.booleanOrNull) }
        val kind = ConnectionKind.valueOf(o.s("kind"))
        val mode = o["mode"]?.jsonPrimitive?.contentOrNull?.let(TestMode::valueOf) ?: if (kind == ConnectionKind.WIFI_PROXY) TestMode.PROXY else TestMode.VPN
        return AuditReport(o.getValue("startedAt").jsonPrimitive.long, kind, o.s("transport"), results, phone, scorer.score(results, mode), mode)
    }

    fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

    fun sorted(r: List<CheckResult>): List<CheckResult> {
        val order = listOf(Status.FAIL, Status.WARNING, Status.PASS, Status.NOT_TESTED, Status.NOT_APPLICABLE)
        return r.filter { it.status != Status.NOT_APPLICABLE && it.category != Category.VISIBILITY }.sortedWith(compareBy({ order.indexOf(it.status) }, { it.severity.ordinal }))
    }

    /** What websites can tell. Kept apart from the findings because it is not part of the score. */
    fun visibility(r: List<CheckResult>): List<CheckResult> = r.filter { it.category == Category.VISIBILITY && it.status != Status.NOT_APPLICABLE }
        .sortedBy { listOf(Status.WARNING, Status.PASS, Status.NOT_TESTED).indexOf(it.status) }

    fun toHtml(r: AuditReport, l: Lang): String {
        val ar = l == Lang.AR
        fun x(en: String, a: String) = if (ar) a else en
        val s = r.score
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(r.startedAt))
        return buildString {
            append("<!doctype html><html lang=\"${if (ar) "ar" else "en"}\" dir=\"${if (ar) "rtl" else "ltr"}\"><meta charset=\"utf-8\">")
            append("<meta name=\"viewport\" content=\"width=device-width\"><title>ProxyGuard Auditor</title><style>")
            append("body{font:16px/1.5 'IBM Plex Sans','IBM Plex Sans Arabic',system-ui,sans-serif;max-width:46rem;margin:2rem auto;padding:0 1rem;color:#151A23;background:#fff}")
            append("h1{font-size:1.5rem}h2{font-size:1.2rem;margin-top:2rem}h3{font-size:1rem;margin:1.4rem 0 .2rem}.n{font-size:3.5rem;font-weight:600;line-height:1}")
            append("table{border-collapse:collapse;width:100%}td,th{text-align:start;padding:.45rem 0;border-top:1px solid #CFD6E1}p{margin:.2rem 0}.m{color:#525C6D}")
            append(".FAIL{color:#AD3F0C}.WARNING{color:#7A5900}.PASS{color:#2456C4}.NOT_TESTED{color:#525C6D}code{font:.85rem/1.5 monospace;white-space:pre-wrap;overflow-wrap:anywhere}</style>")
            append("<h1>${x("Test report: ", "تقرير الفحص: ")}${Texts.test(r.kind, r.mode, l)}</h1><p class=m>ProxyGuard Auditor, <bdi>$date</bdi></p>")
            append("<p class=n><bdi>${s.value?.let { "$it%" } ?: "-"}</bdi></p><p>${s.grade?.let { Texts.grade(it, l) } ?: x("No result", "لا نتيجة")}. ")
            append("${x("Confidence", "مستوى الثقة")} <bdi>${s.confidence}%</bdi> (${s.testedChecks}/${s.applicableChecks})</p>")
            s.appliedCap?.let { append("<p>${x("Limited from", "خُفّضت من")} <bdi>${s.beforeCaps}%</bdi>: ${Texts.cap(it, l)}</p>") }
            append("<h2>${x("How the score was calculated", "كيف حُسبت النتيجة")}</h2><table>")
            s.categories.filter { it.applicable }.forEach {
                append("<tr><td>${Texts.category(it.category, l)}<td><bdi>${it.result?.let { v -> "${pct(v)}% × ${it.weight}" } ?: Texts.status(Status.NOT_TESTED, l)}</bdi><td><bdi>${it.result?.let { _ -> num(it.points) } ?: ""}</bdi>")
            }
            append("</table>")
            if (r.mode == TestMode.PROXY) append("<p>${esc(Texts.proxyNote(r.kind, l))}</p>")
            append("<h2>${x("Findings", "النتائج")}</h2>")
            sorted(r.results).forEach { c ->
                val f = Texts.of(c, l)
                append("<h3>${esc(f.title)}</h3><p class=${c.status.name}>${Texts.status(c.status, l)}")
                if (c.status == Status.FAIL || c.status == Status.WARNING) append(", ${Texts.severity(c.severity, l)}")
                append("</p><p>${esc(f.meaning)}</p>")
                if (c.evidence.isNotEmpty()) append("<p dir=ltr><code>${c.evidence.joinToString("\n") { esc("${it.label}: ${it.value}") }}</code></p>")
                if (f.fix.isNotEmpty() && c.status != Status.PASS) append("<p><b>${x("Fix", "الحل")}:</b> ${esc(f.fix).replace("\n", "<br>")}</p>")
            }
            val v = visibility(r.results)
            if (v.isNotEmpty()) append("<h2>${x("What websites see, not scored", "ما تراه المواقع، خارج النتيجة")}</h2>")
            v.forEach { c ->
                val f = Texts.of(c, l)
                append("<h3>${esc(f.title)}</h3><p>${esc(f.meaning)}</p>")
                if (c.evidence.isNotEmpty()) append("<p dir=ltr><code>${c.evidence.joinToString("\n") { esc("${it.label}: ${it.value}") }}</code></p>")
            }
            append("<h2>${x("This phone, not scored", "هذا الهاتف، خارج النتيجة")}</h2>")
            r.phone.forEach { p -> Texts.phone(p, l).let { append("<h3>${esc(it.title)}</h3><p>${esc(it.meaning)}</p><p>${esc(it.fix)}</p>") } }
            append("<p class=m>${Texts.cannotVerify(l)}</p><p class=m>${x("Scoring rules version", "إصدار قواعد التقييم")} <bdi>${s.rulesVersion}</bdi></p></html>")
        }
    }

    fun pct(v: Double) = Math.round(v * 100).toString()
    fun num(v: Double) = String.format(Locale.US, "%.1f", v).removeSuffix(".0")
}
