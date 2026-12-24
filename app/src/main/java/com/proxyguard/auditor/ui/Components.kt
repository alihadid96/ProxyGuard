package com.proxyguard.auditor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proxyguard.core.CategoryScore
import com.proxyguard.core.Reports
import com.proxyguard.core.Status
import com.proxyguard.core.Texts
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun statusColor(s: Status): Color = LocalPalette.current.let {
    when (s) { Status.PASS -> it.accent; Status.WARNING -> it.warn; Status.FAIL -> it.bad; else -> it.muted }
}

@Composable
fun scoreColor(v: Int?): Color = LocalPalette.current.let { if (v == null) it.muted else if (v < 50) it.bad else if (v < 75) it.warn else it.accent }

/** Shape as well as colour, so the meaning never rests on colour alone. */
@Composable
fun StatusIcon(s: Status, size: Dp = 22.dp) {
    val c = statusColor(s)
    val label = Texts.status(s, LocalLang.current)
    Canvas(Modifier.size(size).semantics { contentDescription = label }) {
        val u = this.size.width / 22f
        val pen = Stroke(1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun lines(vararg p: Float, close: Boolean = false) {
            val path = Path().apply {
                moveTo(p[0] * u, p[1] * u)
                for (i in 2 until p.size step 2) lineTo(p[i] * u, p[i + 1] * u)
                if (close) close()
            }
            drawPath(path, c, style = pen)
        }
        when (s) {
            Status.PASS -> { drawCircle(c, 9 * u, style = pen); lines(7f, 11.3f, 9.8f, 14.1f, 15f, 8.6f) }
            Status.WARNING -> { lines(11f, 2.5f, 20f, 18.5f, 2f, 18.5f, close = true); lines(11f, 8.5f, 11f, 13f); lines(11f, 15.8f, 11f, 15.9f) }
            Status.FAIL -> {
                lines(7.2f, 2f, 14.8f, 2f, 20f, 7.2f, 20f, 14.8f, 14.8f, 20f, 7.2f, 20f, 2f, 14.8f, 2f, 7.2f, close = true)
                lines(7.8f, 7.8f, 14.2f, 14.2f); lines(14.2f, 7.8f, 7.8f, 14.2f)
            }
            else -> drawCircle(c, 9 * u, style = Stroke(1.8f * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f * u, 3.2f * u))))
        }
    }
}

/** The mark shows where a limit held the score down; the dashes show what it would have been. */
@Composable
fun Gauge(value: Int?, before: Int?, description: String, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    val c = scoreColor(value)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.width(300.dp).height(172.dp).semantics { contentDescription = description }, contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.fillMaxSize()) {
            val r = 126.dp.toPx(); val w = 16.dp.toPx()
            val o = Offset(size.width / 2, 144.dp.toPx())
            val box = Size(r * 2, r * 2); val at = Offset(o.x - r, o.y - r)
            fun arc(from: Int, to: Int, color: Color, dash: PathEffect? = null) {
                val start = if (rtl) 360f - from * 1.8f else 180f + from * 1.8f
                val sweep = (to - from) * if (rtl) -1.8f else 1.8f
                drawArc(color, start, sweep, false, at, box, style = Stroke(w, pathEffect = dash))
            }
            arc(0, 100, p.line)
            if (value != null) {
                if (before != null && before > value) arc(value, before, p.muted, PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 4.dp.toPx())))
                arc(0, value, c)
                if (before != null && before > value) {
                    val a = (if (rtl) 360f - value * 1.8f else 180f + value * 1.8f) * PI.toFloat() / 180f
                    val i = r - 18.dp.toPx(); val e = r + 18.dp.toPx()
                    drawLine(p.ink, Offset(o.x + i * cos(a), o.y + i * sin(a)), Offset(o.x + e * cos(a), o.y + e * sin(a)), 3.dp.toPx())
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

@Composable
fun CategoryBar(c: CategoryScore) {
    val p = LocalPalette.current; val l = LocalLang.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(Texts.category(c.category, l), Modifier.width(118.dp), style = MaterialTheme.typography.bodyMedium)
        val r = c.result
        val col = if (r == null) p.muted else if (r < 0.5) p.bad else if (r < 0.9) p.warn else p.accent
        if (r == null) Canvas(Modifier.weight(1f).height(10.dp)) {
            drawRect(p.muted, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
        } else Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(3.dp)).background(p.line)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(r.toFloat()).background(col))
        }
        Text(
            if (r == null) Texts.status(Status.NOT_TESTED, l) else ltr("${Reports.num(c.points)} / ${c.weight}"),
            Modifier.width(80.dp), color = p.muted, textAlign = TextAlign.End, style = MaterialTheme.typography.bodySmall, maxLines = 1,
        )
    }
}

/** Keeps numbers and addresses in reading order inside Arabic text. */
fun ltr(s: String) = "\u2066$s\u2069"

@Composable
fun MonoBlock(text: String, color: Color = LocalPalette.current.ink) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(LocalPalette.current.surface).padding(16.dp, 14.dp),
            color = color, style = TextStyle(fontFamily = Mono, fontSize = 13.sp, lineHeight = 21.sp, textDirection = TextDirection.Ltr),
        )
    }
}

@Composable
fun Primary(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 54.dp), enabled, shape = RoundedCornerShape(16.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }

@Composable
fun Secondary(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    OutlinedButton(
        onClick, modifier.fillMaxWidth().heightIn(min = 54.dp), enabled, shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, LocalPalette.current.muted), colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalPalette.current.ink),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }

@Composable
fun LinkText(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, color = LocalPalette.current.accent, style = MaterialTheme.typography.titleMedium)
    }

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(LocalPalette.current.surface).padding(18.dp, 14.dp), Arrangement.spacedBy(6.dp), content = content)

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, align: TextAlign? = null) =
    Text(text, modifier, color = LocalPalette.current.muted, style = MaterialTheme.typography.bodyMedium, textAlign = align)

@Composable
fun Divide() = HorizontalDivider(color = LocalPalette.current.line)

@Composable
fun Tick(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Checkbox(checked, null)
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleSmall); Muted(note) }
    }

@Composable
fun BackArrow(onClick: () -> Unit) {
    val c = LocalPalette.current.ink
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val label = tr("Back", "رجوع")
    IconButton(onClick) {
        Canvas(Modifier.size(22.dp).semantics { contentDescription = label }) {
            val u = size.width / 22f
            fun x(v: Float) = (if (rtl) 22f - v else v) * u
            val path = Path().apply { moveTo(x(18f), 11 * u); lineTo(x(4f), 11 * u); moveTo(x(11f), 4 * u); lineTo(x(4f), 11 * u); lineTo(x(11f), 18 * u) }
            drawPath(path, c, style = Stroke(2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** One scrolling page with an optional fixed action at the bottom. Text stays readable on tablets. */
@Composable
fun Page(title: String?, onBack: (() -> Unit)? = null, action: (@Composable () -> Unit)? = null, bottom: (@Composable ColumnScope.() -> Unit)? = null, wide: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = if (wide) 1080.dp else 640.dp).fillMaxSize()) {
            if (title != null) Row(Modifier.fillMaxWidth().padding(start = if (onBack != null) 8.dp else 20.dp, end = 20.dp, top = 8.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) { BackArrow(onBack); Spacer(Modifier.width(4.dp)) }
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                action?.invoke()
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(PaddingValues(20.dp, 8.dp, 20.dp, 24.dp)), Arrangement.spacedBy(18.dp), content = content)
            if (bottom != null) Column(Modifier.fillMaxWidth().padding(20.dp, 10.dp, 20.dp, 16.dp), Arrangement.spacedBy(10.dp), content = bottom)
        }
    }
}
