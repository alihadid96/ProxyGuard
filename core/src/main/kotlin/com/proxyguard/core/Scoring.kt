package com.proxyguard.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToInt

class ScoringRules private constructor(
    val version: String,
    val weights: Map<TestMode, Map<Category, Int>>,
    val statusValue: Map<Status, Double>,
    val severityWeight: Map<Severity, Int>,
    val caps: Map<Cap, Int>,
    val grades: Map<Grade, Int>,
) {
    companion object {
        fun parse(text: String): ScoringRules {
            val o = Json.parseToJsonElement(text).jsonObject
            fun obj(k: String): JsonObject = o.getValue(k).jsonObject
            return ScoringRules(
                version = o.getValue("version").jsonPrimitive.content,
                weights = TestMode.entries.associateWith { m -> obj("weights").getValue(m.name).jsonObject.let { w -> Category.entries.associateWith { w.getValue(it.name).jsonPrimitive.int } } },
                statusValue = listOf(Status.PASS, Status.WARNING, Status.FAIL)
                    .associateWith { obj("statusValue").getValue(it.name).jsonPrimitive.double },
                severityWeight = Severity.entries.associateWith { obj("severityWeight").getValue(it.name).jsonPrimitive.int },
                caps = Cap.entries.associateWith { obj("caps").getValue(it.name).jsonPrimitive.int },
                grades = Grade.entries.associateWith { obj("grades").getValue(it.name).jsonPrimitive.int },
            )
        }

        fun load(): ScoringRules = parse(
            checkNotNull(ScoringRules::class.java.getResourceAsStream("/scoring_rules.json")) { "scoring rules missing" }
                .bufferedReader().use { it.readText() }
        )
    }
}

/** Which checks can reveal each cap. A cap whose checks never ran is reported as not tested. */
private val capSources = mapOf(
    Cap.NO_ENCRYPTION to setOf(Ids.ENC_LINK),
    Cap.CREDENTIALS_READABLE to setOf(Ids.AUTH_METHOD),
    Cap.OPEN_PROXY to setOf(Ids.AUTH_ANON),
    Cap.TLS_INTERCEPTION to setOf(Ids.INT_TLS),
    Cap.PPTP to setOf(Ids.ENC_LINK),
    Cap.REAL_IP_OR_DNS_LEAK to setOf(Ids.LEAK_V4, Ids.LEAK_V6, Ids.LEAK_DNS, Ids.LEAK_WEBRTC, Ids.LEAK_UDP),
)

class Scorer(private val rules: ScoringRules) {
    fun score(results: List<CheckResult>, mode: TestMode = TestMode.VPN): Score {
        val applicable = results.filter { it.status != Status.NOT_APPLICABLE && it.category != Category.VISIBILITY }
        val tested = applicable.filter { it.status != Status.NOT_TESTED }

        val categories = Category.entries.filter { it != Category.VISIBILITY }.map { c ->
            val inCat = tested.filter { it.category == c }
            val weight = rules.weights.getValue(mode).getValue(c)
            val total = inCat.sumOf { rules.severityWeight.getValue(it.severity) }
            val result = if (total == 0) null else
                inCat.sumOf { rules.statusValue.getValue(it.status) * rules.severityWeight.getValue(it.severity) } / total
            CategoryScore(c, weight, result, (result ?: 0.0) * weight, applicable.any { it.category == c })
        }
        val testedWeight = categories.filter { it.result != null }.sumOf { it.weight }
        val before = if (testedWeight == 0) null else (categories.sumOf { it.points } * 100 / testedWeight).roundToInt()

        val triggered = tested.flatMap { it.caps }.toSet()
        val caps = Cap.entries.map { cap ->
            CapState(
                cap, rules.caps.getValue(cap), cap in triggered,
                tested = cap in triggered || tested.any { it.checkId in capSources.getValue(cap) },
            )
        }
        val lowest = caps.filter { it.triggered }.minByOrNull { it.limit }
        val value = before?.let { b -> lowest?.let { minOf(b, it.limit) } ?: b }
        return Score(
            value = value,
            beforeCaps = before,
            grade = value?.let { v -> Grade.entries.first { v >= rules.grades.getValue(it) } },
            confidence = if (applicable.isEmpty()) 0 else (tested.size * 100.0 / applicable.size).roundToInt(),
            testedChecks = tested.size,
            applicableChecks = applicable.size,
            testedWeight = testedWeight,
            categories = categories,
            caps = caps,
            appliedCap = lowest?.takeIf { before != null && it.limit < before }?.cap,
            rulesVersion = rules.version,
        )
    }
}
