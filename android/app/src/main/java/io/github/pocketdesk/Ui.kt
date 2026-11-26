package io.github.pocketdesk

import android.graphics.drawable.Drawable
import android.os.BatteryManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

data class AppEntry(val pkg: String, val label: String, val icon: ImageBitmap)

fun Drawable.toImage(px: Int): ImageBitmap = toBitmap(px, px).asImageBitmap()

private data class ClockState(val time: String, val date: String, val battery: Int)

/**
 * Linksklick = onClick, Rechtsklick = onSecondary, Langdruck (optional) = onLong.
 * Verbraucht die Ereignisse, damit ein darunterliegender Hintergrund-Klick nicht zusaetzlich feuert.
 */
@Composable
internal fun Modifier.clicks(
    onClick: () -> Unit,
    onSecondary: () -> Unit = {},
    onLong: (() -> Unit)? = null
): Modifier {
    val click by rememberUpdatedState(onClick)
    val secondary by rememberUpdatedState(onSecondary)
    val long by rememberUpdatedState(onLong)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val down = awaitFirstDown(requireUnconsumed = true)
                down.consume()
                val isSecondary = currentEvent.buttons.isSecondaryPressed
                if (isSecondary) {
                    waitForUpOrCancellation()?.let { it.consume(); secondary() }
                    continue
                }
                val l = long
                if (l == null) {
                    waitForUpOrCancellation()?.let { it.consume(); click() }
                } else {
                    var timedOut = true
                    val up = withTimeoutOrNull(550) { waitForUpOrCancellation().also { timedOut = false } }
                    if (up != null) { up.consume(); click() }
                    else if (timedOut) { l(); waitForUpOrCancellation() }
                }
            }
        }
    }
}

/** Klickflaeche mit Hover-Overlay (weiss 11 %, 100 ms). */
@Composable
internal fun HoverBox(
    modifier: Modifier,
    shape: RoundedCornerShape = DexShapes.Hover,
    hoverColor: Color = DexColors.HoverOverlay,
    onClick: () -> Unit,
    onSecondary: () -> Unit = {},
    onLong: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val ms = rememberMotionMs(DexMotion.HOVER_MS)
    val bg by animateColorAsState(if (hovered) hoverColor else Color.Transparent, tween(ms), label = "hover")
    Box(
        modifier.clip(shape).background(bg).hoverable(src).clicks(onClick, onSecondary, onLong),
        contentAlignment = Alignment.Center,
        content = content
    )
}

internal enum class G { Apps, Search, Recents, Home, Back, Up, Volume, Shot, Bell, Wifi, More, Close, Moon, Gear, Power }

/** Eigene Glyphen (2-dp-Strich auf 24er Raster), keine Fremd-Icons. */
@Composable
internal fun Glyph(g: G, dp: androidx.compose.ui.unit.Dp = 18.dp, color: Color = DexColors.TextPrimary) {
    Canvas(Modifier.size(dp)) {
        val u = size.width / 24f
        val st = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), st.width, StrokeCap.Round)
        fun poly(vararg p: Float, close: Boolean = false) {
            val path = Path().apply {
                moveTo(p[0] * u, p[1] * u)
                for (i in 2 until p.size step 2) lineTo(p[i] * u, p[i + 1] * u)
                if (close) close()
            }
            drawPath(path, color, style = st)
        }
        when (g) {
            G.Apps -> for (i in 0..2) for (j in 0..2) drawCircle(color, 2.1f * u, Offset((4.5f + 7.5f * i) * u, (4.5f + 7.5f * j) * u))
            G.Search -> { drawCircle(color, 6.5f * u, Offset(10.5f * u, 10.5f * u), style = st); line(15.5f, 15.5f, 21f, 21f) }
            G.Recents -> { line(5f, 5f, 5f, 19f); line(12f, 5f, 12f, 19f); line(19f, 5f, 19f, 19f) }
            G.Home -> drawCircle(color, 7.5f * u, Offset(12f * u, 12f * u), style = st)
            G.Back -> poly(15f, 5f, 8f, 12f, 15f, 19f)
            G.Up -> poly(5f, 15f, 12f, 8f, 19f, 15f)
            G.Volume -> {
                poly(4f, 9f, 8f, 9f, 13f, 5f, 13f, 19f, 8f, 15f, 4f, 15f, close = true)
                drawArc(color, -45f, 90f, false, Offset(6f * u, 5f * u), Size(14f * u, 14f * u), style = st)
            }
            G.Shot -> {
                poly(4f, 9f, 4f, 4f, 9f, 4f); poly(15f, 4f, 20f, 4f, 20f, 9f)
                poly(20f, 15f, 20f, 20f, 15f, 20f); poly(9f, 20f, 4f, 20f, 4f, 15f)
            }
            G.Bell -> {
                val p = Path().apply {
                    moveTo(6f * u, 17f * u)
                    cubicTo(6f * u, 17f * u, 7f * u, 15f * u, 7f * u, 11f * u)
                    cubicTo(7f * u, 7.5f * u, 9.5f * u, 5.5f * u, 12f * u, 5.5f * u)
                    cubicTo(14.5f * u, 5.5f * u, 17f * u, 7.5f * u, 17f * u, 11f * u)
                    cubicTo(17f * u, 15f * u, 18f * u, 17f * u, 18f * u, 17f * u)
                    close()
                }
                drawPath(p, color, style = st); line(10.5f, 20.5f, 13.5f, 20.5f)
            }
            G.Wifi -> {
                for (r in listOf(14f, 9.5f, 5f))
                    drawArc(color, -135f, 90f, false, Offset((12f - r) * u, (19f - r) * u), Size(2 * r * u, 2 * r * u), style = st)
                drawCircle(color, 1.5f * u, Offset(12f * u, 19f * u))
            }
            G.More -> for (y in listOf(5f, 12f, 19f)) drawCircle(color, 1.8f * u, Offset(12f * u, y * u))
            G.Close -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
            G.Moon -> {
                val p = Path().apply {
                    moveTo(19f * u, 14.5f * u)
                    cubicTo(12f * u, 18f * u, 5f * u, 12f * u, 9.5f * u, 4.5f * u)
                    cubicTo(5.5f * u, 4.5f * u, 3f * u, 9f * u, 5f * u, 14f * u)
                    cubicTo(7f * u, 19f * u, 14f * u, 21f * u, 19f * u, 14.5f * u)
                    close()
                }
                drawPath(p, color, style = st)
            }
            G.Gear -> {
                drawCircle(color, 3.2f * u, Offset(12f * u, 12f * u), style = st)
                for (k in 0 until 8) {
                    val a = Math.toRadians(k * 45.0)
                    val c = Math.cos(a).toFloat(); val sn = Math.sin(a).toFloat()
                    line(12f + 6.8f * c, 12f + 6.8f * sn, 12f + 9.2f * c, 12f + 9.2f * sn)
                }
                drawCircle(color, 6.8f * u, Offset(12f * u, 12f * u), style = st)
            }
            G.Power -> { drawArc(color, -60f, 300f, false, Offset(5f * u, 5.5f * u), Size(14f * u, 14f * u), style = st); line(12f, 3f, 12f, 11f) }
        }
    }
}

@Composable
private fun BatteryGlyph(pct: Int) {
    Canvas(Modifier.size(24.dp, 14.dp)) {
        val u = size.width / 24f
        val c = DexColors.TextPrimary
        drawRoundRect(c, Offset(1f * u, 1.5f * u), Size(19f * u, size.height - 3f * u), androidx.compose.ui.geometry.CornerRadius(3f * u), style = Stroke(1.6f * u))
        drawRect(c, Offset(21.5f * u, size.height * 0.33f), Size(2f * u, size.height * 0.34f))
        val fill = (16f * u) * (pct.coerceIn(0, 100) / 100f)
        drawRoundRect(c, Offset(2.5f * u, 3f * u), Size(fill, size.height - 6f * u), androidx.compose.ui.geometry.CornerRadius(1.5f * u))
    }
}

// Lint-Fehlalarm: produceState setzt value in der Endlosschleife (Uhr/Akku alle 10 s).
@android.annotation.SuppressLint("ProduceStateDoesNotAssignValue")
@Composable
fun Taskbar(s: DexSession) {
    val ctx = s.ctx
    val clock by produceState(ClockState("", "", 0), s) {
        val tf = SimpleDateFormat("HH:mm", Locale.GERMANY)
        val df = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)
        val bm = ctx.getSystemService(BatteryManager::class.java)
        while (true) {
            val d = Date()
            value = ClockState(tf.format(d), df.format(d), bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
            delay(10_000)
        }
    }
    val menu = s.menuItem
    val scope = rememberCoroutineScope()
    fun key(code: Int) { scope.launch(Dispatchers.IO) { Root.run("input -d ${s.displayId} keyevent $code") } }
    LaunchedEffect(menu != null) { s.setBarExpanded(menu != null) }
    val active = s.tasks.firstOrNull()?.pkg

    // Versteckt (4-px-Streifen) nichts zeichnen, nur Hover fangen (siehe DexSession.barShown).
    if (!s.barShown) { Box(Modifier.fillMaxSize()); return }
    BoxWithConstraints(Modifier.fillMaxSize().then(if (menu != null) Modifier.clicks({ s.menuItem = null }) else Modifier)) {
        if (menu != null) {
            val xDp = with(LocalDensity.current) { s.menuX.toDp() }
            ContextMenu(
                s, menu,
                Modifier.align(Alignment.BottomStart)
                    .offset(x = (xDp - 100.dp).coerceIn(8.dp, (maxWidth - 208.dp).coerceAtLeast(8.dp)), y = (-56).dp)
            )
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(48.dp).background(DexColors.BarBase.copy(alpha = BAR_ALPHA))) {
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(1.dp).background(DexColors.Hairline))

            // Links: Apps, Suche, Recents, Home, Zurueck
            Row(Modifier.align(Alignment.CenterStart).padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                HoverBox(Modifier.size(40.dp), onClick = { s.toggleDrawer() }) { Glyph(G.Apps, 20.dp) }
                HoverBox(Modifier.size(40.dp), onClick = { s.toggleDrawer() }) { Glyph(G.Search, 20.dp) }
                // Recents/Home NICHT als Systemtaste: HyperOS oeffnet beides nur auf dem Handy (Nutzerhinweis 08:40).
                HoverBox(Modifier.size(40.dp), onClick = { s.toggleFlyout(Flyout.Recents) }) { Glyph(G.Recents, 20.dp) }
                HoverBox(Modifier.size(40.dp), onClick = { s.shortcut("desktop") }) { Glyph(G.Home, 20.dp) }
                HoverBox(Modifier.size(40.dp), onClick = { key(4) }) { Glyph(G.Back, 20.dp) }
            }

            // Mitte: angeheftete und laufende Apps
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for (item in s.barItems()) {
                    val icon = remember(item.pkg) { s.iconOf(item.pkg) }
                    var cx by remember { mutableFloatStateOf(0f) }
                    val openMenu = { s.menuX = cx; s.menuItem = item }
                    Box(Modifier.size(40.dp, 48.dp).onGloballyPositioned { cx = it.positionInRoot().x + it.size.width / 2f }) {
                        HoverBox(Modifier.align(Alignment.Center).offset(y = (-2).dp).size(40.dp), onClick = { s.onBarClick(item) }, onSecondary = openMenu, onLong = openMenu) {
                            if (icon != null) Image(icon, item.pkg, Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)))
                        }
                        if (item.task != null) {
                            val isActive = item.pkg == active
                            Box(
                                Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp)
                                    .size(if (isActive) 18.dp else 7.dp, 3.dp).clip(CircleShape)
                                    .background(if (isActive) DexColors.Accent else DexColors.IndicatorRunning)
                            )
                        }
                    }
                }
            }

            // Rechts: Tray, Sprache, Lautstaerke, Screenshot, Status, Uhr (Tray-Icons sind Dekoration)
            Row(Modifier.align(Alignment.CenterEnd).padding(end = 14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                HoverBox(Modifier.size(32.dp), onClick = {}) { Glyph(G.Up, 18.dp, DexColors.TextSecondary) }
                HoverBox(Modifier.height(32.dp).widthIn(min = 32.dp), onClick = {}) { Text("DE", style = DexType.style(12f, DexColors.TextPrimary, FontWeight.Medium), modifier = Modifier.padding(horizontal = 6.dp)) }
                HoverBox(Modifier.size(32.dp), onClick = { s.toggleFlyout(Flyout.Quick) }) { Glyph(G.Volume, 18.dp) }
                HoverBox(Modifier.size(32.dp), onClick = { s.screenshot() }) { Glyph(G.Shot, 18.dp) }
                Box(Modifier.padding(horizontal = 5.dp).width(1.dp).height(20.dp).background(DexColors.Divider))
                HoverBox(Modifier.size(32.dp), onClick = { s.toggleFlyout(Flyout.Notifications) }) {
                    Glyph(G.Bell, 18.dp)
                    if (DexNotificationListener.visible.isNotEmpty())
                        Box(Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 6.dp).size(8.dp).clip(CircleShape).background(DexColors.Accent))
                }
                HoverBox(Modifier.size(32.dp), onClick = { s.toggleFlyout(Flyout.Quick) }) { Glyph(G.Wifi, 18.dp) }
                HoverBox(Modifier.height(32.dp).padding(horizontal = 0.dp), onClick = {}) {
                    Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BatteryGlyph(clock.battery)
                        Text("${clock.battery} %", style = DexType.style(12f, DexColors.TextPrimary, FontWeight.Medium))
                    }
                }
                HoverBox(Modifier.height(40.dp), onClick = { s.toggleFlyout(Flyout.Calendar) }) {
                    Column(Modifier.padding(horizontal = 8.dp), horizontalAlignment = Alignment.End) {
                        Text(clock.time, style = DexType.style(12f, DexColors.TextPrimary, FontWeight.Medium))
                        Text(clock.date, style = DexType.style(11f, DexColors.TextSecondary))
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextMenu(s: DexSession, item: DexSession.BarItem, modifier: Modifier) {
    val ms = rememberMotionMs(DexMotion.POPUP_MS)
    val p = remember { Animatable(if (ms == 0) 1f else 0f) }
    LaunchedEffect(Unit) { if (ms > 0) p.animateTo(1f, tween(ms, easing = DexMotion.Easing)) }
    val task = item.task
    Column(
        modifier
            .graphicsLayer {
                alpha = p.value
                val sc = 0.95f + 0.05f * p.value
                scaleX = sc; scaleY = sc
                translationY = (1f - p.value) * 14.dp.toPx()
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .shadow(16.dp, DexShapes.Menu)
            .clip(DexShapes.Menu)
            .background(DexColors.Elevated.copy(alpha = 0.94f))
            .border(1.dp, DexColors.Hairline, DexShapes.Menu)
            .padding(7.dp)
            .widthIn(min = 200.dp)
            .width(IntrinsicSize.Max)
            .clicks({})
    ) {
        if (task == null) {
            MenuRow("Öffnen") { s.menuItem = null; s.onBarClick(item) }
        } else {
            MenuRow("Links 50 %") { s.snap(task, 0) }
            MenuRow("Rechts 50 %") { s.snap(task, 1) }
            MenuRow("Maximieren") { s.snap(task, 2) }
            Box(Modifier.padding(vertical = 4.dp, horizontal = 11.dp).fillMaxWidth().height(1.dp).background(DexColors.Divider))
            MenuRow("Schließen", destructive = true) { s.close(task) }
        }
    }
}

@Composable
private fun MenuRow(text: String, destructive: Boolean = false, onClick: () -> Unit) {
    HoverBox(Modifier.fillMaxWidth().height(42.dp), DexShapes.MenuItem, DexColors.MenuHover, onClick) {
        Text(
            text, style = DexType.style(14f, if (destructive) DexColors.Destructive else DexColors.TextPrimary),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)
        )
    }
}

/** FLAG_BLUR_BEHIND blurt das ganze Display (nicht nur das Fensterrechteck), darum nur im Drawer. Leiste: Fallback-Deckkraft 94 %. */
private const val BAR_ALPHA = 0.94f
private const val PAGE_COLS = 8
private const val PAGE_ROWS = 5

@Composable
fun Drawer(s: DexSession) {
    var query by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val ms = rememberMotionMs(DexMotion.DRAWER_MS)
    val p = remember { Animatable(if (ms == 0) 1f else 0f) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(Unit) { if (ms > 0) p.animateTo(1f, tween(ms, easing = DexMotion.Easing)) }
    val shown = remember(query, desc, s.apps) {
        s.apps.filter { it.label.contains(query.trim(), ignoreCase = true) }.let { if (desc) it.reversed() else it }
    }
    val perPage = PAGE_COLS * PAGE_ROWS
    val pages = ceil(shown.size / perPage.toFloat()).toInt().coerceAtLeast(1)
    val pager = rememberPagerState(pageCount = { pages })
    LaunchedEffect(query, desc) { pager.scrollToPage(0) }
    var lastWheel by remember { mutableStateOf(0L) }

    Box(
        Modifier.fillMaxSize().clicks({ s.closeDrawer() })
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) { s.closeDrawer(); true } else false
            }
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = p.value }.background(Color.Black.copy(alpha = if (s.blurOk) 0.60f else 0.93f)))
        Column(
            Modifier.fillMaxSize().graphicsLayer {
                alpha = p.value
                val sc = 0.93f + 0.07f * p.value
                scaleX = sc; scaleY = sc
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(36.dp))
            Row(
                Modifier.width(520.dp).height(46.dp).clip(CircleShape)
                    .background(DexColors.SearchPill.copy(alpha = 0.75f))
                    .border(1.dp, DexColors.HairlineActive, CircleShape)
                    .clicks({})
                    .padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Glyph(G.Search, 20.dp, DexColors.TextSecondary)
                Spacer(Modifier.width(12.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = DexType.style(15f),
                    cursorBrush = SolidColor(DexColors.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { shown.firstOrNull()?.let { s.launchApp(it.pkg) } }),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) Text("Suchen", style = DexType.style(15f, DexColors.TextTertiary))
                            inner()
                        }
                    }
                )
                HoverBox(Modifier.size(34.dp), RoundedCornerShape(17.dp), onClick = { desc = !desc }) { Glyph(G.More, 20.dp, DexColors.TextSecondary) }
            }
            Spacer(Modifier.height(28.dp))
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 140.dp)
                    .pointerInput(pages) {
                        awaitPointerEventScope {
                            while (true) {
                                val e = awaitPointerEvent()
                                if (e.type == PointerEventType.Scroll) {
                                    val d = e.changes.first().scrollDelta.let { it.x + it.y }
                                    val now = System.nanoTime()
                                    if (d != 0f && now - lastWheel > 350_000_000L) {
                                        lastWheel = now
                                        val t = (pager.currentPage + if (d > 0) 1 else -1).coerceIn(0, pages - 1)
                                        scope.launch { pager.animateScrollToPage(t) }
                                    }
                                    e.changes.forEach { it.consume() }
                                }
                            }
                        }
                    }
            ) {
                HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                    val list = shown.drop(page * perPage).take(perPage)
                    Column(Modifier.fillMaxSize()) {
                        repeat(PAGE_ROWS) { r ->
                            Row(Modifier.weight(1f).fillMaxWidth()) {
                                repeat(PAGE_COLS) { c ->
                                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                        list.getOrNull(r * PAGE_COLS + c)?.let { app ->
                                            HoverBox(Modifier.width(112.dp), DexShapes.Cell, onClick = { s.launchApp(app.pkg) }) {
                                                Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                                    Image(app.icon, app.label, Modifier.size(60.dp))
                                                    Text(
                                                        app.label, style = DexType.style(12.5f).copy(textAlign = TextAlign.Center),
                                                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(top = 8.dp).fillMaxWidth()
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.height(44.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (pages > 1) repeat(pages) { i ->
                    val on = i == pager.currentPage
                    Box(
                        Modifier.size(20.dp).clicks({ scope.launch { pager.animateScrollToPage(i) } }),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (on) DexColors.TextPrimary else Color.White.copy(alpha = 0.30f)))
                    }
                }
            }
        }
    }
}
