package com.proxyguard.auditor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proxyguard.auditor.data.ThemeChoice
import com.proxyguard.auditor.ui.AppTheme
import com.proxyguard.auditor.ui.CalculationScreen
import com.proxyguard.auditor.ui.CompareScreen
import com.proxyguard.auditor.ui.DetailScreen
import com.proxyguard.auditor.ui.HistoryScreen
import com.proxyguard.auditor.ui.HomeScreen
import com.proxyguard.auditor.ui.LocalPalette
import com.proxyguard.auditor.ui.ResultsScreen
import com.proxyguard.auditor.ui.ReviewScreen
import com.proxyguard.auditor.ui.RunningScreen
import com.proxyguard.auditor.ui.SettingsScreen
import com.proxyguard.auditor.ui.tr
import com.proxyguard.core.ConnectionKind
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val vm: AuditViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val prefs by vm.prefs.collectAsStateWithLifecycle()
            val dark = when (prefs.theme) { ThemeChoice.DARK -> true; ThemeChoice.LIGHT -> false; ThemeChoice.SYSTEM -> isSystemInDarkTheme() }
            LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val bars = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(bars, bars)
            }
            AppTheme(dark, prefs.language) { Root(vm) }
        }
    }
}

@Composable
private fun Root(vm: AuditViewModel) {
    val stack by vm.stack.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val recording by vm.recording.collectAsStateWithLifecycle()
    val baseline by vm.baseline.collectAsStateWithLifecycle()
    val bar = remember { SnackbarHostState() }
    val message = when (notice) {
        Notice.CONNECTION_CHANGED -> tr("The connection changed, so the test was stopped. Start it again.", "تغيّر الاتصال فتوقف الفحص. ابدأه من جديد.")
        Notice.BASELINE_SAVED -> tr("Your normal address is recorded.", "سُجّل عنوانك المعتاد.")
        Notice.BASELINE_FAILED -> tr("Your address could not be read. Check that you are online.", "تعذرت قراءة عنوانك. تأكد من اتصالك بالإنترنت.")
        Notice.EXPORT_FAILED -> tr("The report could not be saved. Check free space on your phone.", "تعذر حفظ التقرير. تحقق من المساحة المتاحة على هاتفك.")
        null -> null
    }
    LaunchedEffect(notice) { if (message != null) { bar.showSnackbar(message); vm.notice.value = null } }
    val top = stack.last()
    val places = rememberSaveableStateHolder()
    BackHandler(stack.size > 1) { vm.back() }
    Scaffold(
        containerColor = LocalPalette.current.ground, contentColor = LocalPalette.current.ink, snackbarHost = { SnackbarHost(bar) },
        bottomBar = { if (top == Screen.Home || top == Screen.History || top == Screen.Settings) Tabs(top, vm::tab) },
    ) { pad ->
        // Going back from a finding returns to the same place in the list.
        Box(Modifier.fillMaxSize().padding(pad).imePadding()) { places.SaveableStateProvider("${stack.size}:${top.hashCode()}") {
            when (top) {
                Screen.Home -> HomeScreen(vm, live, prefs, history, live.snapshot.kind == ConnectionKind.NONE && baseline?.first == live.baseNetwork && baseline != null, recording)
                Screen.Review -> ReviewScreen(vm, live, prefs)
                Screen.Running -> RunningScreen(vm, progress)
                is Screen.Results -> ResultsScreen(vm, top.report, top.speed, history.map { it.report }.firstOrNull { it.startedAt < top.report.startedAt && it.mode == top.report.mode }) { vm.notice.value = it }
                is Screen.Detail -> DetailScreen(vm, top.result)
                is Screen.Calculation -> CalculationScreen(vm, top.report)
                Screen.History -> HistoryScreen(vm, history)
                is Screen.Compare -> CompareScreen(vm, top.older, top.newer)
                Screen.Settings -> SettingsScreen(vm, prefs)
            }
        } }
    }
}

@Composable
private fun Tabs(on: Screen, go: (Screen) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().background(p.surface).navigationBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
        listOf(Screen.Home to tr("Test", "الفحص"), Screen.History to tr("History", "السجل"), Screen.Settings to tr("Settings", "الإعدادات")).forEach { (s, name) ->
            Box(Modifier.weight(1f).selectable(on == s, role = Role.Tab, onClick = { go(s) }).heightIn(min = 64.dp), contentAlignment = Alignment.Center) {
                Text(name, color = if (on == s) p.accent else p.muted, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
        }
    }
}
