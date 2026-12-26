package com.proxyguard.auditor.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.proxyguard.auditor.AuditViewModel
import com.proxyguard.auditor.HistoryItem
import com.proxyguard.auditor.Notice
import com.proxyguard.auditor.Progress
import com.proxyguard.auditor.Screen
import com.proxyguard.auditor.data.Prefs
import com.proxyguard.auditor.data.ThemeChoice
import com.proxyguard.auditor.export.Exporter
import com.proxyguard.auditor.export.Format
import com.proxyguard.auditor.net.Live
import com.proxyguard.core.AuditReport
import com.proxyguard.core.Category
import com.proxyguard.core.CheckResult
import com.proxyguard.core.ConnectionKind
import com.proxyguard.core.Lang
import com.proxyguard.core.Reliability
import com.proxyguard.core.Reports
import com.proxyguard.core.ServerInfo
import com.proxyguard.core.ServerType
import com.proxyguard.core.Status
import com.proxyguard.core.Ids
import com.proxyguard.core.TestMode
import com.proxyguard.core.Texts
import com.proxyguard.core.allChecks
import java.io.IOException
import java.net.URI
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private fun Context.open(vararg actions: String) {
    for (a in actions) try { startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: ActivityNotFoundException) {}
}

private fun Context.browse(url: String) {
    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) {}
}

@Composable
private fun transport(t: String) = when (t) {
    "WIFI" -> "Wi-Fi"; "MOBILE" -> tr("mobile data", "بيانات الهاتف"); "ETHERNET" -> tr("cable", "كابل"); else -> tr("unknown network", "شبكة غير معروفة")
}

@Composable
private fun testName(r: AuditReport) = Texts.test(r.kind, r.mode, LocalLang.current)

@Composable
private fun time(at: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, if (LocalLang.current == Lang.AR) Locale.forLanguageTag("ar-u-nu-latn") else Locale.ENGLISH).format(Date(at))

@Composable
private fun Fact(name: String, value: String) {
    Divide()
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), Arrangement.spacedBy(16.dp)) {
        Muted(name, Modifier.weight(0.42f)); Text(value, Modifier.weight(0.58f), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End)
    }
}

// ------------------------------------------------------------------ home

@Composable
fun HomeScreen(vm: AuditViewModel, live: Live, prefs: Prefs, history: List<HistoryItem>, hasBaseline: Boolean, recording: Boolean) {
    val c = LocalContext.current
    val s = live.snapshot
    Page(null) {
        Text("ProxyGuard Auditor", Modifier.padding(top = 16.dp), color = LocalPalette.current.accent, style = MaterialTheme.typography.titleMedium)
        when (s.kind) {
            ConnectionKind.VPN, ConnectionKind.WIFI_PROXY -> {
                val wifi = s.kind == ConnectionKind.WIFI_PROXY
                val mode = if (wifi) TestMode.PROXY else prefs.mode
                LinkIcon()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when (mode) {
                        null -> tr("What are you connected with?", "ما نوع اتصالك؟")
                        TestMode.VPN -> tr("Your VPN is connected", "أنت متصل بشبكة VPN")
                        TestMode.PROXY -> tr("Your proxy is connected", "أنت متصل ببروكسي")
                    }, style = MaterialTheme.typography.headlineLarge)
                    Muted(if (mode == null) tr("Android shows both the same way, and each has its own test.", "يُظهر أندرويد النوعين بالطريقة نفسها، ولكل منهما فحص خاص.")
                        else tr("We can test it now. It stays connected.", "يمكننا فحصه الآن، وسيبقى متصلًا."))
                }
                if (!wifi) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ModeCard("VPN", tr("WireGuard, OpenVPN, IKEv2", "WireGuard و OpenVPN و IKEv2"), mode == TestMode.VPN, Modifier.weight(1f)) { vm.pick(TestMode.VPN) }
                    ModeCard(tr("Proxy", "بروكسي"), tr("v2rayNG and similar: VLESS, SOCKS5, HTTP", "v2rayNG وما يشبهه: VLESS و SOCKS5 و HTTP"), mode == TestMode.PROXY, Modifier.weight(1f)) { vm.pick(TestMode.PROXY) }
                }
                if (mode != null) Column {
                    if (wifi) {
                        Fact(tr("Connection", "الاتصال"), tr("Wi-Fi proxy", "بروكسي Wi-Fi"))
                        Fact(tr("Proxy address", "عنوان البروكسي"), ltr("${s.proxyHost}:${s.proxyPort}"))
                    } else {
                        Fact(tr("Connection", "الاتصال"), (if (mode == TestMode.VPN) tr("VPN over ", "VPN عبر ") else tr("Proxy app over ", "تطبيق بروكسي عبر ")) + transport(s.transport))
                        Fact(tr("DNS server", "خادم DNS"), ltr(s.dnsServers.firstOrNull() ?: tr("none", "لا يوجد")))
                        if (mode == TestMode.VPN) Fact(tr("IPv6 through the VPN", "IPv6 عبر VPN"), if (s.hasIpv6Default) tr("Yes", "نعم") else tr("No", "لا"))
                    }
                    Divide()
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Primary(if (mode == TestMode.PROXY) tr("Test my proxy", "افحص البروكسي") else if (mode == TestMode.VPN) tr("Test my VPN", "افحص VPN") else tr("Choose one to start", "اختر أحدهما للبدء"), enabled = mode != null) { vm.go(Screen.Review) }
                    Muted(tr("No username, password or config needed.", "لا حاجة إلى اسم مستخدم أو كلمة مرور."), Modifier.fillMaxWidth(), TextAlign.Center)
                }
            }
            ConnectionKind.VPN_NOT_FOR_THIS_APP -> {
                Title(tr("Your VPN skips this app", "شبكة VPN تستثني هذا التطبيق"),
                    tr("A VPN is on, but it does not carry ProxyGuard's traffic, so a test would describe your normal network instead.", "شبكة VPN تعمل لكنها لا تنقل حركة ProxyGuard، لذلك سيصف الفحص شبكتك العادية بدلًا منها."))
                Panel {
                    Heading(tr("How to fix it", "كيفية الحل"))
                    Muted(tr("In your VPN app, open split tunnelling or per-app settings and include ProxyGuard. Then reconnect.", "افتح في تطبيق VPN إعداد تقسيم النفق أو اختيار التطبيقات وأضف ProxyGuard، ثم أعد الاتصال."))
                    LinkText(tr("Open VPN settings", "افتح إعدادات VPN")) { c.open(Settings.ACTION_VPN_SETTINGS, Settings.ACTION_SETTINGS) }
                }
            }
            ConnectionKind.PROXY_SCRIPT -> Title(tr("This proxy uses a setup script", "يستخدم هذا البروكسي ملف إعداد تلقائي"),
                tr("Your Wi-Fi picks a proxy for each site with a script (PAC). The app cannot tell which proxy to test. Set the proxy address by hand to test it.", "تختار شبكة Wi-Fi البروكسي لكل موقع عبر ملف PAC، فلا يعرف التطبيق أي بروكسي يفحص. اكتب عنوان البروكسي يدويًا لفحصه."))
            ConnectionKind.OFFLINE -> Title(tr("You are offline", "أنت غير متصل بالإنترنت"), tr("Connect to the internet and to your VPN or proxy first.", "اتصل بالإنترنت ثم بشبكة VPN أو البروكسي أولًا."))
            ConnectionKind.NONE -> {
                Title(tr("Connect first, then come back", "اتصل أولًا ثم عُد"), tr("No VPN or proxy is active on this phone.", "لا يوجد VPN أو بروكسي نشط على هذا الهاتف."))
                Panel {
                    Heading(tr("Using a VPN app", "إذا كنت تستخدم تطبيق VPN"))
                    Muted(tr("Open it and connect as you normally do.", "افتحه واتصل كالمعتاد."))
                    LinkText(tr("Open VPN settings", "افتح إعدادات VPN")) { c.open(Settings.ACTION_VPN_SETTINGS, Settings.ACTION_SETTINGS) }
                }
                Panel {
                    Heading(tr("Using a proxy", "إذا كنت تستخدم بروكسي"))
                    Muted(tr("Set it in your Wi-Fi network, under Proxy.", "اضبطه في شبكة Wi-Fi ضمن خيار البروكسي."))
                    LinkText(tr("Open Wi-Fi settings", "افتح إعدادات Wi-Fi")) { c.open(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_SETTINGS) }
                }
                Panel {
                    Heading(tr("For a more certain result", "للحصول على نتيجة أدق"))
                    Muted(if (hasBaseline) tr("Your normal address is recorded. Now connect your VPN.", "سُجّل عنوانك المعتاد. اتصل الآن بشبكة VPN.")
                        else tr("Record your normal address now, so the test can tell whether your VPN hides it. It stays in memory until you close the app.", "سجّل عنوانك المعتاد الآن ليعرف الفحص إن كان VPN يخفيه. يبقى في الذاكرة حتى تغلق التطبيق."))
                    if (recording) CircularProgressIndicator(Modifier.padding(vertical = 10.dp).size(24.dp))
                    else LinkText(if (hasBaseline) tr("Record again", "سجّل من جديد") else tr("Record my normal address", "سجّل عنواني المعتاد")) { vm.recordBaseline() }
                }
                Muted(tr("A proxy set inside one app only, such as a chat app, cannot be seen or tested from here.", "لا يمكن رؤية أو فحص بروكسي مضبوط داخل تطبيق واحد فقط، مثل تطبيق محادثة."))
            }
        }
        history.firstOrNull()?.let { h -> HistoryLine(h.report, tr("Last test", "آخر فحص")) { vm.go(Screen.Results(h.report, null)) } }
    }
}

@Composable
private fun ModeCard(name: String, note: String, on: Boolean, modifier: Modifier, pick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(p.surface).border(2.dp, if (on) p.accent else p.line, RoundedCornerShape(16.dp))
            .selectable(on, role = Role.RadioButton, onClick = pick).heightIn(min = 104.dp).padding(16.dp, 14.dp), Arrangement.spacedBy(4.dp),
    ) {
        Text(name, color = if (on) p.accent else p.ink, style = MaterialTheme.typography.titleLarge)
        Text(note, color = p.muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Title(title: String, text: String) = Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
    Text(title, style = MaterialTheme.typography.headlineLarge); Muted(text)
}

/** A phone and a server joined by a line. Says "connected", not "safe". */
@Composable
private fun LinkIcon() {
    val c = LocalPalette.current.accent
    Canvas(Modifier.padding(top = 8.dp).size(64.dp)) {
        val u = size.width / 64f; val pen = Stroke(4 * u)
        for (x in listOf(4f, 42f)) drawRoundRect(c, Offset(x * u, 12 * u), Size(18 * u, 40 * u), CornerRadius(5 * u, 5 * u), style = pen)
        drawLine(c, Offset(22 * u, 32 * u), Offset(42 * u, 32 * u), 4 * u)
        for (y in listOf(22f, 30f)) drawLine(c, Offset(48 * u, y * u), Offset(54 * u, y * u), 4 * u)
    }
}

@Composable
private fun HistoryLine(r: AuditReport, label: String, onClick: () -> Unit) =
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalPalette.current.surface).clickable(role = Role.Button, onClick = onClick).padding(16.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Muted("$label, ${time(r.startedAt)}")
            Text(r.score.grade?.let { Texts.grade(it, LocalLang.current) } ?: tr("No result", "لا نتيجة"), style = MaterialTheme.typography.titleSmall)
        }
        Text(r.score.value?.let { ltr("$it%") } ?: "-", color = scoreColor(r.score.value), style = MaterialTheme.typography.headlineMedium)
    }

// ------------------------------------------------------------------ review

@Composable
fun ReviewScreen(vm: AuditViewModel, live: Live, prefs: Prefs) {
    var speed by rememberSaveable { mutableStateOf(false) }
    var mine by rememberSaveable { mutableStateOf(false) }
    val proxy = live.snapshot.kind == ConnectionKind.WIFI_PROXY
    val mode = vm.modeOf(live) ?: TestMode.VPN
    Page(if (mode == TestMode.PROXY) tr("Proxy test", "فحص البروكسي") else tr("VPN test", "فحص VPN"), vm::back, bottom = {
        Primary(tr("Start the test", "ابدأ الفحص"), enabled = vm.canTest(live)) { vm.start(mine, speed) }
    }) {
        Heading(tr("What we check", "ما الذي نفحصه"))
        if (mode == TestMode.VPN) {
            Item(tr("Does everything stay inside?", "هل تبقى كل الحركة داخل VPN؟"), tr("IP, IPv6, DNS, UDP and WebRTC leaks, and apps going around the VPN", "تسرب IP و IPv6 و DNS و UDP و WebRTC، والتفاف التطبيقات على VPN"))
            Item(tr("Encryption and login", "التشفير وتسجيل الدخول"), tr("How strong your VPN type is", "مدى قوة نوع VPN الذي تستخدمه"))
        } else {
            Item(tr("Is it closed to strangers?", "هل هو مغلق أمام الغرباء؟"), tr("Use without a login, open ports, and access from other apps or your Wi-Fi", "الاستخدام دون تسجيل دخول والمنافذ المفتوحة والوصول من التطبيقات الأخرى أو شبكتك"))
            Item(tr("Encryption and login", "التشفير وتسجيل الدخول"), tr("Whether others can read your traffic or your password", "هل يستطيع الآخرون قراءة حركتك أو كلمة مرورك"))
            Item(tr("Are you hidden?", "هل أنت مخفي؟"), tr("Real IP, DNS and WebRTC", "عنوان IP الحقيقي و DNS و WebRTC"))
        }
        Item(tr("Tampering", "التلاعب"), tr("Fake certificates and changed pages", "الشهادات المزيفة والصفحات المعدّلة"))
        Item(tr("What websites see", "ما تراه المواقع"), tr("Provider, blacklists, time zone, delay and other signs", "المزود والقوائم السوداء والمنطقة الزمنية والتأخير وعلامات أخرى"))
        if (!proxy) ServerPanel(vm, prefs.server?.takeIf { it.type.mode == mode }, mode)
        Panel {
            Heading(tr("What this test will contact", "ما الذي سيتصل به الفحص"))
            if (!prefs.external) Muted(tr("Nothing outside your phone. Most checks will be marked Not tested.", "لا شيء خارج هاتفك. ستظهر معظم الفحوص «لم يُختبر»."))
            else {
                val e = prefs.endpoints
                fun host(u: String) = URI(u).host.removePrefix("[").removeSuffix("]")
                Host(host(e.ipV4), tr("Shows your IP", "يعرض عنوان IP"))
                if (!proxy && e.ipV6 != e.ipV4) Host(host(e.ipV6), tr("Shows your IPv6", "يعرض عنوان IPv6"))
                if (!proxy) Host(e.dnsWhoami, tr("DNS check", "فحص DNS"))
                Host(e.stunHost, "UDP, WebRTC")
                (e.tls + e.emptyPage + e.knownPage + e.redirectsToHttps).map(::host).distinct().forEach { Host(it, tr("Page check", "فحص الصفحات")) }
                Host(host(e.echoHttp), tr("Header check", "فحص الترويسات"))
                Host(host(e.ipInfo), tr("Location", "الموقع"))
                if (e.ipV4Backup != e.ipV4) Host(host(e.ipV4Backup), tr("Backup IP check", "فحص IP احتياطي"))
                prefs.server?.takeIf { !proxy && it.hasAddress }?.let { Host("${it.host}:${it.port}", tr("Your server", "خادمك")) }
                if (speed) Host(host(e.download), tr("Speed", "السرعة"))
            }
        }
        if (!proxy && prefs.external) Muted(tr("One check tries to connect directly on purpose, to learn your normal address. If Android allows that, the first server above sees your real address once.",
            "يحاول أحد الفحوص الاتصال مباشرة عن قصد لمعرفة عنوانك المعتاد. إن سمح أندرويد بذلك فسيرى الخادم الأول أعلاه عنوانك الحقيقي مرة واحدة."))
        if (proxy) Tick(tr("I own this proxy or may test it", "أملك هذا البروكسي أو يحق لي فحصه"),
            tr("Adds one made-up login and four gentle access probes.", "يضيف محاولة دخول وهمية واحدة وأربع محاولات وصول خفيفة."), mine) { mine = it }
        else if (prefs.external) Tick(tr("I own this server or may test it", "أملك هذا الخادم أو يحق لي فحصه"),
            tr("Checks ten ports on the server, once each.", "يفحص عشرة منافذ على الخادم، مرة واحدة لكل منفذ."), mine) { mine = it }
        if (prefs.external) Tick(tr("Measure download speed", "قِس سرعة التنزيل"), tr("Uses about 10 MB of data. Not scored.", "يستهلك نحو 10 ميغابايت. لا يؤثر في النتيجة."), speed) { speed = it }
    }
}

/** One tap fills in what Android hides. There is deliberately no field for a login. */
@Composable
private fun ServerPanel(vm: AuditViewModel, s: ServerInfo?, mode: TestMode) {
    val l = LocalLang.current
    val title = if (mode == TestMode.PROXY) tr("Your proxy type", "نوع البروكسي") else tr("Your connection type", "نوع اتصالك")
    var choosing by remember { mutableStateOf(false) }
    var host by rememberSaveable { mutableStateOf(s?.host.orEmpty()) }
    var port by rememberSaveable { mutableStateOf(s?.port?.takeIf { it > 0 }?.toString().orEmpty()) }
    fun save(type: ServerType?, h: String, p: String) = vm.update { q -> q.copy(server = type?.let { ServerInfo(it, h, p.toIntOrNull()?.takeIf { n -> n in 1..65535 } ?: 0) }) }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Choice(tr("I don't know", "لا أعرف"), s == null) { save(null, "", ""); choosing = false }
                ServerType.entries.filter { it.mode == mode }.forEach { t -> Choice(Texts.serverType(t, l), s?.type == t) { save(t, host, port); choosing = false } }
            }
        },
        confirmButton = { TextButton({ choosing = false }) { Text(tr("Close", "إغلاق")) } },
    )
    Panel {
        Heading(title)
        Muted(tr("Android hides this from other apps. Pick it to test encryption and authentication.", "يخفي أندرويد ذلك عن التطبيقات الأخرى. اختره لفحص التشفير والمصادقة."))
        LinkText(s?.let { Texts.serverType(it.type, l) } ?: tr("Choose the type", "اختر النوع"), Modifier.fillMaxWidth()) { choosing = true }
        if (s != null && s.type in listOf(ServerType.TLS, ServerType.HTTPS, ServerType.SOCKS5, ServerType.HTTP)) {
            OutlinedTextField(
                host, { v -> host = v.trim().filter { it.isLetterOrDigit() || it in ".-:" }.take(253); save(s.type, host, port) },
                Modifier.fillMaxWidth(), label = { Text(tr("Server address (optional)", "عنوان الخادم (اختياري)")) }, singleLine = true,
            )
            OutlinedTextField(
                port, { v -> port = v.filter { it in '0'..'9' }.take(5); save(s.type, host, port) },
                Modifier.fillMaxWidth(), label = { Text(tr("Port", "المنفذ")) }, singleLine = true,
            )
            Muted(tr("With the address, the app tests the server itself. Never enter a password here.", "مع العنوان يفحص التطبيق الخادم نفسه. لا تكتب كلمة مرور هنا أبدًا."))
        }
    }
}

@Composable
private fun Item(title: String, note: String) = Column { Text(title, style = MaterialTheme.typography.titleSmall); Muted(note) }

@Composable
private fun Host(name: String, why: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Text(ltr(name), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.copy(fontFamily = Mono)); Muted(why)
}

// ------------------------------------------------------------------ running

@Composable
fun RunningScreen(vm: AuditViewModel, p: Progress) {
    val l = LocalLang.current; val c = LocalPalette.current
    Page(tr("Testing your connection", "جارٍ فحص اتصالك"), bottom = { Secondary(tr("Cancel", "إلغاء")) { vm.cancel() } }) {
        val run = p.done.filter { it.status != Status.NOT_APPLICABLE }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${p.done.size}", style = MaterialTheme.typography.displayLarge)
            Muted(tr("of ${p.total} checks done", "من ${p.total} فحصًا"), Modifier.padding(bottom = 12.dp))
        }
        Row(Modifier.fillMaxWidth().height(20.dp), Arrangement.spacedBy(3.dp)) {
            val order = listOf(Status.PASS, Status.WARNING, Status.FAIL, Status.NOT_TESTED, Status.NOT_APPLICABLE)
            val done = p.done.sortedBy { order.indexOf(it.status) }
            repeat(p.total) { i ->
                val s = done.getOrNull(i)?.status
                Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(if (s == null || s == Status.NOT_APPLICABLE) c.line else statusColor(s)))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            for (s in listOf(Status.PASS, Status.WARNING, Status.FAIL)) Text("${run.count { it.status == s }} ${Texts.status(s, l)}", color = statusColor(s), style = MaterialTheme.typography.bodySmall)
        }
        Panel(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            Muted(tr("Now checking", "يُفحص الآن"))
            Text(if (p.measuring) tr("Speed and delay", "السرعة والتأخير") else p.current?.let { Texts.name(it, l) } ?: "", style = MaterialTheme.typography.titleLarge)
        }
        Column {
            for (cat in Category.entries) {
                val all = allChecks.count { it.category == cat }
                val d = p.done.filter { it.category == cat }
                val worst = d.map { it.status }.let { s -> listOf(Status.FAIL, Status.WARNING, Status.PASS).firstOrNull { it in s } } ?: Status.NOT_TESTED
                Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    StatusIcon(worst)
                    Text(Texts.category(cat, l), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Muted(when {
                        d.isEmpty() -> tr("Waiting", "بالانتظار")
                        d.size == all && d.all { it.status == Status.NOT_APPLICABLE } -> Texts.status(Status.NOT_APPLICABLE, l)
                        d.size == all && d.none { it.status in listOf(Status.PASS, Status.WARNING, Status.FAIL) } -> Texts.status(Status.NOT_TESTED, l)
                        else -> tr("${d.size} of $all", "${d.size} من $all")
                    })
                }
                Divide()
            }
        }
    }
}

// ------------------------------------------------------------------ results

@Composable
fun ResultsScreen(vm: AuditViewModel, r: AuditReport, speed: Reliability?, earlier: AuditReport?, onNotice: (Notice) -> Unit) {
    var export by remember { mutableStateOf(false) }
    if (export) ExportDialog(r, onNotice) { export = false }
    Page(testName(r), vm::back, action = { LinkText(tr("Export", "تصدير")) { export = true } }, wide = true, bottom = {
        Primary(tr("Test again", "أعد الفحص")) { vm.tab(Screen.Home); vm.go(Screen.Review) }
        if (earlier != null) Secondary(tr("Compare with the test before", "قارن بالفحص السابق")) { vm.go(Screen.Compare(earlier, r)) }
    }) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 760.dp) Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(18.dp)) { Summary(vm, r, speed) }
                Column(Modifier.weight(1f), Arrangement.spacedBy(18.dp)) { Findings(vm, r) }
            } else Column(verticalArrangement = Arrangement.spacedBy(18.dp)) { Summary(vm, r, speed); Findings(vm, r) }
        }
    }
}

@Composable
private fun Summary(vm: AuditViewModel, r: AuditReport, speed: Reliability?) {
    val s = r.score; val l = LocalLang.current
    val grade = s.grade?.let { Texts.grade(it, l) } ?: tr("No result", "لا نتيجة")
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Gauge(s.value, s.beforeCaps, "${s.value ?: "-"}%, $grade") {
            Text(s.value?.let { ltr("$it%") } ?: "-", style = MaterialTheme.typography.displayLarge)
            Text(grade, color = scoreColor(s.value), style = MaterialTheme.typography.titleLarge)
        }
        s.appliedCap?.let { Muted(tr("Held down from ${s.beforeCaps}%: ", "خُفّضت من ${ltr("${s.beforeCaps}%")}: ") + Texts.cap(it, l), align = TextAlign.Center) }
        if (s.value == null) Muted(tr("Too few checks could run to give a score.", "لم يعمل عدد كافٍ من الفحوص لإعطاء نتيجة."), align = TextAlign.Center)
        else LinkText(tr("How this was calculated", "كيف حُسبت النتيجة")) { vm.go(Screen.Calculation(r)) }
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Confidence", "مستوى الثقة"), style = MaterialTheme.typography.titleSmall)
                Muted(tr("${s.testedChecks} of ${s.applicableChecks} checks gave an answer", "أعطى ${s.testedChecks} من ${s.applicableChecks} فحصًا إجابة"))
            }
            Text(ltr("${s.confidence}%"), style = MaterialTheme.typography.titleLarge)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { s.categories.filter { it.applicable }.forEach { CategoryBar(it) } }
    if (speed != null) Panel {
        Heading(tr("Speed, not scored", "السرعة، خارج النتيجة"))
        val ms = tr("ms", "م.ث")
        Muted(listOfNotNull(
            speed.latencyMs?.let { tr("Delay", "التأخير") + " $it $ms" }, speed.jitterMs?.let { tr("jitter", "التذبذب") + " $it $ms" },
            tr("failed connections", "اتصالات فاشلة") + " " + ltr("${speed.lossPercent}%"), speed.mbps?.let { tr("download", "التنزيل") + " " + ltr("${Reports.num(it)} Mbit/s") },
        ).joinToString(tr(", ", "، ")))
    }
}

@Composable
private fun Findings(vm: AuditViewModel, r: AuditReport) {
    val l = LocalLang.current
    val all = Reports.sorted(r.results)
    val groups = listOf(
        tr("Fix these first", "أصلح هذه أولًا") to all.filter { it.status == Status.FAIL || it.status == Status.WARNING },
        tr("Passed", "نجحت") to all.filter { it.status == Status.PASS },
        tr("Not tested", "لم تُختبر") to all.filter { it.status == Status.NOT_TESTED },
    )
    // Being recognised matters more to proxy users, so they see it before the full list.
    if (r.mode == TestMode.PROXY) { Muted(Texts.proxyNote(r.kind, l)); Visibility(vm, r) }
    for ((name, list) in groups) if (list.isNotEmpty()) Column {
        Row(Modifier.padding(bottom = 8.dp)) { Heading(name, Modifier.weight(1f)); Muted("${list.size}") }
        list.forEach { c -> FindingRow(vm, c, l) }
    }
    if (r.mode == TestMode.VPN) Visibility(vm, r)
    if (r.phone.isNotEmpty()) Panel {
        Heading(tr("This phone, not part of the score", "هذا الهاتف، خارج النتيجة"))
        r.phone.map { Texts.phone(it, l) }.forEach { f ->
            Text(f.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
            if (f.meaning.isNotEmpty()) Muted(f.meaning)
            if (f.fix.isNotEmpty()) Muted(f.fix)
        }
    }
    Muted(Texts.cannotVerify(l))
}

/** The signs sites like whoer and detectme look for. Kept apart, because being recognised is not a leak. */
@Composable
private fun Visibility(vm: AuditViewModel, r: AuditReport) {
    val l = LocalLang.current; val c = LocalContext.current
    val all = Reports.visibility(r.results)
    if (all.isEmpty()) return
    val signs = all.count { it.status == Status.WARNING }; val ran = all.count { it.status != Status.NOT_TESTED }
    Column {
        Heading(tr("What websites see", "ما تراه المواقع"))
        Muted(tr("$signs of $ran checks show signs of a VPN or proxy. This does not change the score: your address can be hidden and still be recognised.",
            "$signs من $ran فحوص تُظهر علامات على VPN أو بروكسي. لا يغيّر ذلك النتيجة: قد يكون عنوانك مخفيًا ومع ذلك يُعرف."), Modifier.padding(top = 4.dp, bottom = 10.dp))
        all.firstOrNull { it.checkId == Ids.VIS_NETWORK }?.evidence?.filter { it.value != "unknown" }?.forEach { e -> Fact(evidenceName(e.label), ltr(e.value)) }
        all.forEach { v -> FindingRow(vm, v, l) }
    }
    Panel {
        Heading(tr("Compare with a website", "قارن مع موقع"))
        Muted(tr("These sites also read the exact form of your packets, which an app cannot see. They open in your browser and will see your current address.",
            "تقرأ هذه المواقع أيضًا الشكل الدقيق للحزم، وهو ما لا يستطيع التطبيق رؤيته. تُفتح في متصفحك وسترى عنوانك الحالي."))
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            LinkText("detectme.pro") { c.browse("https://detectme.pro") }
            LinkText("whoer.net") { c.browse("https://whoer.net") }
        }
    }
}

@Composable
private fun evidenceName(s: String) = when (s) {
    "IP address" -> tr(s, "عنوان IP"); "Country" -> tr(s, "البلد"); "City" -> tr(s, "المدينة"); "Provider" -> tr(s, "المزود"); "Time zone there" -> tr("Time zone", "المنطقة الزمنية"); else -> s
}

@Composable
private fun FindingRow(vm: AuditViewModel, c: CheckResult, l: Lang) {
    Divide()
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { vm.go(Screen.Detail(c)) }.heightIn(min = 60.dp).padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        StatusIcon(c.status)
        Column(Modifier.weight(1f)) {
            Text(Texts.of(c, l).title, style = MaterialTheme.typography.titleSmall)
            if (c.category != Category.VISIBILITY && (c.status == Status.FAIL || c.status == Status.WARNING)) Muted(Texts.severity(c.severity, l))
        }
    }
}

@Composable
private fun ExportDialog(r: AuditReport, onNotice: (Notice) -> Unit, close: () -> Unit) {
    val c = LocalContext.current; val l = LocalLang.current
    var format by remember { mutableStateOf(Format.PDF) }
    var mask by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(tr("Export report", "تصدير التقرير"), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                Format.entries.forEach { f -> Choice(f.name, format == f) { format = f } }
                Tick(tr("Hide IP addresses", "إخفاء عناوين IP"), tr("Recommended if you send it to someone.", "يُنصح به عند إرسال التقرير إلى شخص آخر."), mask) { mask = it }
            }
        },
        confirmButton = {
            TextButton({
                try { c.startActivity(Exporter.share(c, r, format, l, mask)) } catch (_: IOException) { onNotice(Notice.EXPORT_FAILED) }
                close()
            }) { Text(tr("Share", "مشاركة")) }
        },
        dismissButton = { TextButton(close) { Text(tr("Cancel", "إلغاء")) } },
    )
}

@Composable
private fun Choice(name: String, on: Boolean, pick: () -> Unit) =
    Row(Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = pick).heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        RadioButton(on, null); Text(name, style = MaterialTheme.typography.titleSmall)
    }

// ------------------------------------------------------------------ one finding, and the sums

@Composable
fun DetailScreen(vm: AuditViewModel, c: CheckResult) {
    val l = LocalLang.current; val f = Texts.of(c, l)
    Page(tr("Finding", "التفاصيل"), vm::back) {
        Row(Modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            StatusIcon(c.status)
            val sev = if (c.category != Category.VISIBILITY && (c.status == Status.FAIL || c.status == Status.WARNING)) tr(", ", "، ") + Texts.severity(c.severity, l) else ""
            Text(Texts.status(c.status, l) + sev, color = statusColor(c.status), style = MaterialTheme.typography.titleMedium)
        }
        Text(f.title, style = MaterialTheme.typography.headlineMedium)
        Heading(tr("What it means", "ماذا يعني هذا"))
        Text(f.meaning, color = LocalPalette.current.muted, style = MaterialTheme.typography.bodyLarge)
        if (c.evidence.isNotEmpty()) {
            Heading(tr("Evidence", "الدليل"))
            SelectionContainer { MonoBlock(c.evidence.joinToString("\n") { "${it.label}: ${it.value}" }) }
        }
        if (f.fix.isNotEmpty() && c.status != Status.PASS) {
            Heading(if (c.status == Status.NOT_TESTED) tr("What you can do", "ما الذي يمكنك فعله") else tr("Fix", "الحل"))
            val prose = f.fix.lines().filter { !isConfig(it) }.joinToString("\n")
            val config = f.fix.lines().filter(::isConfig).joinToString("\n")
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (prose.isNotEmpty()) Text(prose, color = LocalPalette.current.muted, style = MaterialTheme.typography.bodyLarge)
                    if (config.isNotEmpty()) MonoBlock(config, LocalPalette.current.accent)
                }
            }
        }
        c.caps.forEach { Text(tr("This limits the total score: ", "هذا يحد من النتيجة الكلية: ") + Texts.cap(it, l), color = LocalPalette.current.bad, style = MaterialTheme.typography.bodyMedium) }
    }
}

/** Config lines are shown as code: they start with a lower-case directive or are a key = value pair. */
private fun isConfig(s: String) = Regex("""^(?:[a-z_]+ [a-zA-Z_!]+.*|\w+ = .+)$""").matches(s) && !s.endsWith(".")

@Composable
fun CalculationScreen(vm: AuditViewModel, r: AuditReport) {
    val l = LocalLang.current; val s = r.score
    Page(tr("How ${s.value ?: "-"}% was calculated", "كيف حُسبت ${ltr("${s.value ?: "-"}%")}"), vm::back) {
        Column {
            Sum(tr("Category", "الفئة"), tr("Result × weight", "النتيجة × الوزن"), tr("Points", "النقاط"), head = true)
            s.categories.filter { it.applicable }.forEach { c ->
                val v = c.result
                if (v != null) Sum(Texts.category(c.category, l), ltr("${Reports.pct(v)}% × ${c.weight}"), Reports.num(c.points))
                else Sum(Texts.category(c.category, l), Texts.status(Status.NOT_TESTED, l), tr("Left out", "مستبعد"))
            }
            Sum(tr("Tested total", "مجموع المختبَر"), tr("${Reports.num(s.categories.sumOf { it.points })} of ${s.testedWeight}", "${Reports.num(s.categories.sumOf { it.points })} من ${s.testedWeight}"), ltr("${s.beforeCaps ?: "-"}%"), head = true)
        }
        Column {
            Heading(tr("Limits, lowest one wins", "الحدود، ويُطبق الأدنى"), Modifier.padding(bottom = 8.dp))
            s.caps.sortedByDescending { it.triggered }.forEach { c ->
                Divide()
                Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    StatusIcon(if (c.triggered) Status.FAIL else if (c.tested) Status.PASS else Status.NOT_TESTED, 20.dp)
                    Text(Texts.cap(c.cap, l), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (c.triggered) tr("Max ${c.limit}%", "الحد ${ltr("${c.limit}%")}") else if (c.tested) tr("Not triggered", "لم يُطبق") else Texts.status(Status.NOT_TESTED, l),
                        color = if (c.triggered) LocalPalette.current.bad else LocalPalette.current.muted, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        Panel { Heading(tr("Not tested is not a pass", "«لم يُختبر» لا يعني النجاح")); Muted(tr("It does not raise the score, and it lowers Confidence.", "لا يرفع النتيجة، ويخفض مستوى الثقة.")) }
        Muted(tr("Inside a category, critical checks count 4, high 3, medium 2 and low 1. A warning is worth half.", "داخل كل فئة يُحسب الفحص الحرج 4 والمرتفع 3 والمتوسط 2 والمنخفض 1، ويساوي التحذير النصف."))
        Muted(Texts.cannotVerify(l))
        Muted(tr("Scoring rules version ", "إصدار قواعد التقييم ") + ltr(s.rulesVersion))
    }
}

@Composable
private fun Sum(a: String, b: String, c: String, head: Boolean = false) {
    val st = if (head) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), Arrangement.spacedBy(10.dp)) {
        Text(a, Modifier.weight(1.2f), style = st)
        Text(b, Modifier.weight(1.1f), color = LocalPalette.current.muted, textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
        Text(c, Modifier.width(76.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.titleSmall)
    }
    Divide()
}

// ------------------------------------------------------------------ history

@Composable
fun HistoryScreen(vm: AuditViewModel, items: List<HistoryItem>) {
    var picked by rememberSaveable { mutableStateOf(listOf<Long>()) }
    var ask by remember { mutableStateOf(false) }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false }, title = { Text(tr("Delete all results?", "حذف كل النتائج؟"), style = MaterialTheme.typography.titleLarge) },
        text = { Muted(tr("This cannot be undone.", "لا يمكن التراجع عن ذلك.")) },
        confirmButton = { TextButton({ vm.clearHistory(); picked = emptyList(); ask = false }) { Text(tr("Delete all", "احذف الكل")) } },
        dismissButton = { TextButton({ ask = false }) { Text(tr("Cancel", "إلغاء")) } },
    )
    val two = items.filter { it.id in picked }.sortedBy { it.report.startedAt }
    Page(tr("History", "السجل"), bottom = if (items.size < 2) null else ({
        Primary(tr("Compare two tests", "قارن بين فحصين"), enabled = two.size == 2) { vm.go(Screen.Compare(two[0].report, two[1].report)) }
    })) {
        if (items.isEmpty()) Muted(tr("Your results will appear here after the first test.", "ستظهر نتائجك هنا بعد أول فحص."))
        else {
            if (items.size > 1) Muted(tr("Tick two tests of the same kind to compare them.", "حدّد فحصين من النوع نفسه للمقارنة بينهما."))
            items.forEach { h ->
                val on = h.id in picked
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (items.size > 1) androidx.compose.material3.Checkbox(on, { 
                        // A VPN score and a proxy score use different weights, so only the same kind can be paired.
                        picked = if (on) picked - h.id else (picked.filter { id -> items.any { it.id == id && it.report.mode == h.report.mode } } + h.id).takeLast(2)
                    })
                    Box(Modifier.weight(1f)) { HistoryLine(h.report, testName(h.report)) { vm.go(Screen.Results(h.report, null)) } }
                }
            }
            Muted(tr("Only results are kept, on this phone, with IP addresses shortened.", "تُحفظ النتائج فقط على هذا الهاتف مع اختصار عناوين IP."))
            LinkText(tr("Delete all results", "احذف كل النتائج")) { ask = true }
        }
    }
}

@Composable
fun CompareScreen(vm: AuditViewModel, a: AuditReport, b: AuditReport) {
    val l = LocalLang.current; val p = LocalPalette.current
    Page(tr("Compare", "المقارنة"), vm::back) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for (r in listOf(a, b)) Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(r.score.value?.let { ltr("$it%") } ?: "-", color = scoreColor(r.score.value), style = MaterialTheme.typography.displayLarge.copy(fontSize = MaterialTheme.typography.displayLarge.fontSize * 0.8f))
                Text(r.score.grade?.let { Texts.grade(it, l) } ?: tr("No result", "لا نتيجة"), style = MaterialTheme.typography.titleMedium)
                Muted(testName(r)); Muted(time(r.startedAt)); Muted(tr("Confidence ", "الثقة ") + ltr("${r.score.confidence}%"))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            a.score.categories.zip(b.score.categories).filter { (x, y) -> x.result != null || y.result != null }.forEach { (x, y) ->
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(Texts.category(x.category, l), style = MaterialTheme.typography.bodyMedium); CompareBar(x.result, p.muted); CompareBar(y.result, p.accent)
                }
            }
        }
        val old = a.results.associateBy { it.checkId }
        val changed = Reports.sorted(b.results).filter { n -> old[n.checkId]?.let { it.status != n.status || it.code != n.code } == true }
        Heading(tr("What changed", "ما الذي تغيّر"))
        if (changed.isEmpty()) Muted(tr("Nothing changed between these tests.", "لم يتغير شيء بين الفحصين."))
        changed.forEach { n ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusIcon(n.status)
                Column(Modifier.weight(1f)) {
                    Text(Texts.of(n, l).title, style = MaterialTheme.typography.titleSmall)
                    Muted(tr("Before: ", "سابقًا: ") + Texts.of(old.getValue(n.checkId), l).title + " (" + Texts.status(old.getValue(n.checkId).status, l) + ")")
                }
            }
        }
    }
}

@Composable
private fun CompareBar(v: Double?, c: androidx.compose.ui.graphics.Color) = Row(Modifier, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(2.dp)).background(LocalPalette.current.line)) { Box(Modifier.fillMaxHeight().fillMaxWidth(v?.toFloat() ?: 0f).background(c)) }
    Muted(v?.let { ltr(Reports.pct(it) + "%") } ?: Texts.status(Status.NOT_TESTED, LocalLang.current), Modifier.width(86.dp), TextAlign.End)
}

// ------------------------------------------------------------------ settings

@Composable
fun SettingsScreen(vm: AuditViewModel, p: Prefs) {
    var own by rememberSaveable { mutableStateOf(p.ownIpCheck) }
    val valid = own.isBlank() || runCatching { URI(own.trim()).let { it.scheme == "https" && !it.host.isNullOrBlank() && it.userInfo == null } }.getOrDefault(false)
    Page(tr("Settings", "الإعدادات")) {
        Column {
            Heading(tr("Language", "اللغة"))
            Choice(tr("Same as phone", "لغة الهاتف"), p.lang == null) { vm.update { it.copy(lang = null) } }
            Choice("English", p.lang == Lang.EN) { vm.update { it.copy(lang = Lang.EN) } }
            Choice("العربية", p.lang == Lang.AR) { vm.update { it.copy(lang = Lang.AR) } }
        }
        Column {
            Heading(tr("Appearance", "المظهر"))
            Choice(tr("Same as phone", "مظهر الهاتف"), p.theme == ThemeChoice.SYSTEM) { vm.update { it.copy(theme = ThemeChoice.SYSTEM) } }
            Choice(tr("Dark", "داكن"), p.theme == ThemeChoice.DARK) { vm.update { it.copy(theme = ThemeChoice.DARK) } }
            Choice(tr("Light", "فاتح"), p.theme == ThemeChoice.LIGHT) { vm.update { it.copy(theme = ThemeChoice.LIGHT) } }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(tr("Outside test servers", "خوادم الاختبار الخارجية"))
            Tick(tr("Use outside servers", "استخدم خوادم خارجية"), tr("Without them, only settings on the phone can be checked.", "بدونها لا يمكن فحص سوى إعدادات الهاتف."), p.external) { v -> vm.update { it.copy(external = v) } }
            OutlinedTextField(
                own, { own = it; val t = it.trim(); if (t.isEmpty() || runCatching { URI(t).scheme == "https" && !URI(t).host.isNullOrBlank() && URI(t).userInfo == null }.getOrDefault(false)) vm.update { q -> q.copy(ownIpCheck = t) } },
                Modifier.fillMaxWidth(), label = { Text(tr("Your own IP check address (optional)", "عنوان خاص بك لفحص IP (اختياري)")) }, placeholder = { Text("https://example.org/ip") },
                supportingText = { Text(if (valid) tr("Must answer with the visitor's IP address as text.", "يجب أن يرد بعنوان IP للزائر كنص.") else tr("Start with https:// and leave out any login.", "ابدأ بـ https:// دون أي بيانات دخول.")) },
                isError = !valid, singleLine = true,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading(tr("Privacy", "الخصوصية"))
            Muted(tr("This app has no account, ads or tracking, and never asks for a VPN or proxy login. Results stay on this phone until you export them.", "لا يحتوي التطبيق على حساب أو إعلانات أو تتبع، ولا يطلب بيانات VPN أو البروكسي أبدًا. تبقى النتائج على هاتفك إلى أن تصدّرها."))
            Muted(tr("Version ", "الإصدار ") + ltr(com.proxyguard.auditor.BuildConfig.VERSION_NAME))
            Muted(tr("Uses AndroidX, Hilt, Room and Kotlin (Apache 2.0) and the IBM Plex fonts (OFL 1.1).", "يستخدم AndroidX و Hilt و Room و Kotlin (Apache 2.0) وخطوط IBM Plex (OFL 1.1)."))
        }
    }
}
