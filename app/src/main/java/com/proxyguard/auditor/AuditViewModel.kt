package com.proxyguard.auditor

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proxyguard.auditor.data.BaselineStore
import com.proxyguard.auditor.data.HistoryDao
import com.proxyguard.auditor.data.HistoryRow
import com.proxyguard.auditor.data.PrefStore
import com.proxyguard.auditor.data.Prefs
import com.proxyguard.auditor.net.AndroidPlatform
import com.proxyguard.auditor.net.ConnectionReader
import com.proxyguard.auditor.net.Live
import com.proxyguard.auditor.net.PhoneChecks
import com.proxyguard.core.AuditContext
import com.proxyguard.core.AuditEvent
import com.proxyguard.core.AuditOptions
import com.proxyguard.core.AuditReport
import com.proxyguard.core.Auditor
import com.proxyguard.core.Baseline
import com.proxyguard.core.CheckResult
import com.proxyguard.core.ConnectionKind
import com.proxyguard.core.Redactor
import com.proxyguard.core.Reliability
import com.proxyguard.core.Reports
import com.proxyguard.core.Scorer
import com.proxyguard.core.TestMode
import com.proxyguard.core.measure
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data object Review : Screen
    data object Running : Screen
    data class Results(val report: AuditReport, val speed: Reliability?) : Screen
    data class Detail(val result: CheckResult) : Screen
    data class Calculation(val report: AuditReport) : Screen
    data object History : Screen
    data class Compare(val older: AuditReport, val newer: AuditReport) : Screen
    data object Settings : Screen
}

data class Progress(val done: List<CheckResult> = emptyList(), val current: String? = null, val total: Int = 0, val measuring: Boolean = false)
enum class Notice { CONNECTION_CHANGED, BASELINE_SAVED, BASELINE_FAILED, EXPORT_FAILED }
data class HistoryItem(val id: Long, val report: AuditReport)

@HiltViewModel
class AuditViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val reader: ConnectionReader,
    private val dao: HistoryDao,
    private val scorer: Scorer,
    private val store: PrefStore,
    private val baselines: BaselineStore,
) : ViewModel() {
    val prefs: StateFlow<Prefs> = store.prefs
    val live: StateFlow<Live> = reader.changes.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), reader.read())
    val baseline = baselines.current
    val history: StateFlow<List<HistoryItem>> = dao.all().map { rows ->
        withContext(Dispatchers.Default) { rows.mapNotNull { r -> runCatching { HistoryItem(r.id, Reports.fromJson(r.json, scorer)) }.getOrNull() } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Kept here so rotation does not lose the place or the running test. */
    val stack = MutableStateFlow<List<Screen>>(listOf(Screen.Home))
    val progress = MutableStateFlow(Progress())
    val notice = MutableStateFlow<Notice?>(null)
    val recording = MutableStateFlow(false)
    private var job: Job? = null

    fun go(s: Screen) { stack.value += s }
    fun tab(s: Screen) { stack.value = if (s == Screen.Home) listOf(Screen.Home) else listOf(Screen.Home, s) }
    fun back() {
        if (stack.value.last() == Screen.Running) cancel() else if (stack.value.size > 1) stack.value = stack.value.dropLast(1)
    }
    fun update(f: (Prefs) -> Prefs) = store.update(f)
    fun refresh() = reader.read()

    /** Null while the customer still has to say whether they use a VPN or a proxy app. */
    fun modeOf(l: Live): TestMode? = when (l.snapshot.kind) {
        ConnectionKind.WIFI_PROXY -> TestMode.PROXY
        ConnectionKind.VPN -> store.prefs.value.mode
        else -> null
    }
    fun pick(m: TestMode) = store.update { p -> p.copy(mode = m, server = p.server?.takeIf { it.type.mode == m }) }
    fun canTest(l: Live) = modeOf(l) != null

    fun start(mayProbeProxy: Boolean, speed: Boolean) {
        val at = reader.read()
        val mode = modeOf(at)
        if (mode == null) { tab(Screen.Home); return }
        job?.cancel()
        progress.value = Progress(total = Auditor().total)
        stack.value = listOf(Screen.Home, Screen.Running)
        job = viewModelScope.launch {
            val watcher = launch {
                reader.changes.collect { now ->
                    // Half the answers would describe another connection, so stop rather than mix them.
                    if (now.active != at.active || now.snapshot.kind != at.snapshot.kind) {
                        notice.value = Notice.CONNECTION_CHANGED
                        this@AuditViewModel.cancel()
                    }
                }
            }
            val began = System.currentTimeMillis()
            val platform = AndroidPlatform(context, at)
            val p = store.prefs.value
            val options = AuditOptions(p.external, mayProbeProxy, p.endpoints, if (at.snapshot.kind == ConnectionKind.VPN) p.server else null, mode)
            val results = ArrayList<CheckResult>()
            Auditor().run(platform, options, baselines.forNetwork(at.baseNetwork)).collect { e ->
                when (e) {
                    is AuditEvent.Started -> progress.value = progress.value.copy(current = e.checkId, total = e.total)
                    is AuditEvent.Finished -> { results += e.result; progress.value = progress.value.copy(done = results.toList()) }
                }
            }
            val measured = if (p.external) {
                progress.value = progress.value.copy(measuring = true)
                measure(platform, options, speed)
            } else null
            watcher.cancel()
            val phone = withContext(Dispatchers.IO) { PhoneChecks.run(at) }
            val report = AuditReport(began, at.snapshot.kind, at.snapshot.transport, results, phone, scorer.score(results, mode), mode)
            val row = HistoryRow(time = began, kind = report.kind.name, score = report.score.value, confidence = report.score.confidence, json = Reports.toJson(Redactor.maskAddresses(report)))
            dao.add(row)
            stack.value = listOf(Screen.Home, Screen.Results(report, measured))
        }
    }

    fun cancel() {
        job?.cancel(); job = null
        if (stack.value.last() == Screen.Running) stack.value = listOf(Screen.Home)
    }

    /** Records the address websites see with no VPN or proxy in use, so a later test can compare. */
    fun recordBaseline() {
        val at = reader.read()
        val net = at.baseNetwork
        if (at.snapshot.kind != ConnectionKind.NONE || net == null || recording.value) return
        recording.value = true
        viewModelScope.launch {
            try {
                val c = AuditContext(AndroidPlatform(context, at), AuditOptions(endpoints = store.prefs.value.endpoints), null)
                val b = try { Baseline(c.seenV4(), c.seenV6()) } finally { c.bag.close() }
                if (b.ipv4 == null && b.ipv6 == null) notice.value = Notice.BASELINE_FAILED
                else { baselines.set(net, b); notice.value = Notice.BASELINE_SAVED }
            } catch (e: CancellationException) { throw e } finally { recording.value = false }
        }
    }

    fun delete(id: Long) { viewModelScope.launch { dao.delete(id) } }
    fun clearHistory() { viewModelScope.launch { dao.clear() } }
}
