package io.github.pocketdesk

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.media.AudioManager
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class Flyout { Notifications, Quick, Calendar, Recents }

private val PanelShape = RoundedCornerShape(24.dp)
private val TileOff = Color(0xFF333338)

/** Gemeinsamer Rahmen: unten rechts, Radius 24, 90 %, Oeffnen 180 ms (Slide 14 + Scale 0.95 + Alpha). */
@Composable
private fun FlyoutPanel(width: Dp, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val ms = rememberMotionMs(DexMotion.POPUP_MS)
    val p = remember { Animatable(if (ms == 0) 1f else 0f) }
    LaunchedEffect(Unit) { if (ms > 0) p.animateTo(1f, tween(ms, easing = DexMotion.Easing)) }
    Column(
        modifier
            .graphicsLayer {
                alpha = p.value
                val sc = 0.95f + 0.05f * p.value
                scaleX = sc; scaleY = sc
                translationY = (1f - p.value) * 14.dp.toPx()
                transformOrigin = TransformOrigin(1f, 1f)
            }
            .width(width)
            .shadow(20.dp, PanelShape)
            .clip(PanelShape)
            .background(DexColors.Flyout.copy(alpha = 0.90f))
            .border(1.dp, DexColors.HairlineActive, PanelShape)
            .clicks({}),
        content = content
    )
}

/** Fenster-Inhalt der Flyouts: Klick daneben oder Esc schliesst. */
@Composable
fun Flyouts(s: DexSession) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) { s.closeFlyout(); true } else false }
            .focusRequester(focus).focusable()
            .clicks({ s.closeFlyout() })
    ) {
        val maxH = maxHeight * 0.75f - 10.dp
        // Fensterliste sitzt links ueber ihrem Knopf (|||), die anderen Flyouts rechts ueber dem Infobereich.
        val left = s.flyout == Flyout.Recents
        Box(Modifier.align(if (left) Alignment.BottomStart else Alignment.BottomEnd).padding(start = if (left) 60.dp else 0.dp, end = 10.dp, bottom = 10.dp)) {
            key(s.flyout) {
                when (s.flyout) {
                    Flyout.Notifications -> NotificationCenter(s, maxH)
                    Flyout.Quick -> QuickSettings(s)
                    Flyout.Calendar -> CalendarPopup()
                    Flyout.Recents -> RecentWindows(s)
                    null -> {}
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Benachrichtigungen

private fun StatusBarNotification.title(): String =
    notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()

private fun StatusBarNotification.body(): String =
    (notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: notification.extras.getCharSequence(Notification.EXTRA_TEXT))
        ?.toString().orEmpty()

@Composable
private fun NotificationCenter(s: DexSession, maxH: Dp) {
    val list = DexNotificationListener.visible
    val pm = s.ctx.packageManager
    val tf = remember { SimpleDateFormat("HH:mm", Locale.GERMANY) }
    FlyoutPanel(370.dp, Modifier.heightIn(max = maxH)) {
        Text("Benachrichtigungen", style = DexType.style(15f, DexColors.TextPrimary, FontWeight.SemiBold), modifier = Modifier.padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 8.dp))
        if (list.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                Text("Keine Benachrichtigungen", style = DexType.style(13f, DexColors.TextTertiary))
            }
        } else {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                for ((pkg, group) in list.groupBy { it.packageName }) {
                    val label = remember(pkg) { try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (e: Exception) { pkg } }
                    val icon = remember(pkg) { s.iconOf(pkg) }
                    Row(Modifier.padding(start = 8.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (icon != null) Image(icon, label, Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)))
                        Spacer(Modifier.width(8.dp))
                        Text(label, style = DexType.style(12f, DexColors.TextSecondary, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    for (n in group) {
                        Row(
                            Modifier.padding(bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(17.dp))
                                .background(DexColors.Elevated).clicks({ s.openNotification(n) })
                                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(n.title().ifEmpty { label }, style = DexType.style(14f, DexColors.TextPrimary, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    Spacer(Modifier.width(8.dp))
                                    Text(tf.format(Date(n.postTime)), style = DexType.style(11f, DexColors.TextTertiary))
                                }
                                val body = n.body()
                                if (body.isNotEmpty()) Text(body, style = DexType.style(13f, DexColors.TextSecondary), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                            }
                            if (n.isClearable) HoverBox(Modifier.size(28.dp), RoundedCornerShape(14.dp), onClick = { DexNotificationListener.cancel(n.key) }) { Glyph(G.Close, 14.dp, DexColors.TextSecondary) }
                            else Spacer(Modifier.size(28.dp))
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                HoverBox(
                    Modifier.height(36.dp).clip(CircleShape).background(TileOff), CircleShape,
                    onClick = { DexNotificationListener.cancelAllVisible() }
                ) { Text("Alle löschen", style = DexType.style(13f, DexColors.TextPrimary, FontWeight.Medium), modifier = Modifier.padding(horizontal = 22.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------- Quick-Settings

@Composable
private fun QuickSettings(s: DexSession) {
    val am = remember { s.ctx.getSystemService(AudioManager::class.java) }
    val nm = remember { s.ctx.getSystemService(NotificationManager::class.java) }
    val max = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var vol by remember { mutableIntStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    var dnd by remember { mutableStateOf(nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) }
    var confirm by remember { mutableStateOf(false) }
    var sliderW by remember { mutableIntStateOf(1) }
    fun setFrac(x: Float) {
        val v = Math.round((x / sliderW).coerceIn(0f, 1f) * max)
        if (v != vol) { vol = v; am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0) }
    }

    FlyoutPanel(380.dp) {
        Column(Modifier.padding(20.dp)) {
            Text("Schnelleinstellungen", style = DexType.style(15f, DexColors.TextPrimary, FontWeight.SemiBold))
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glyph(G.Volume, 20.dp, DexColors.TextSecondary)
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.weight(1f).height(26.dp).clip(CircleShape).background(TileOff)
                        .onSizeChanged { sliderW = it.width.coerceAtLeast(1) }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val d = awaitFirstDown()
                                d.consume(); setFrac(d.position.x)
                                drag(d.id) { it.consume(); setFrac(it.position.x) }
                            }
                        }
                ) {
                    Box(Modifier.fillMaxHeight().width(with(androidx.compose.ui.platform.LocalDensity.current) { (sliderW * vol / max.toFloat()).toDp() }).background(DexColors.Accent))
                }
                Spacer(Modifier.width(12.dp))
                Text("${vol * 100 / max} %", style = DexType.style(12f, DexColors.TextSecondary), modifier = Modifier.width(38.dp), textAlign = TextAlign.End)
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Tile("Nicht stören", G.Moon, dnd) {
                    if (!nm.isNotificationPolicyAccessGranted) Log.w(TAG, "DND-Recht fehlt")
                    else {
                        nm.setInterruptionFilter(if (dnd) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                        dnd = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                    }
                }
                Tile("Screenshot", G.Shot, false) { s.screenshot() }
                Tile("PocketDesk-Einstellungen", G.Gear, false) { s.openSettings() }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(DexColors.Divider))
        HoverBox(
            Modifier.fillMaxWidth().height(52.dp), RoundedCornerShape(0.dp),
            if (confirm) DexColors.Destructive.copy(alpha = 0.18f) else DexColors.HoverOverlay,
            onClick = { if (confirm) s.endDex() else confirm = true }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glyph(G.Power, 18.dp, if (confirm) DexColors.Destructive else DexColors.TextPrimary)
                Spacer(Modifier.width(10.dp))
                Text(
                    if (confirm) "Wirklich beenden? Nochmal klicken" else "Desktop beenden",
                    style = DexType.style(14f, if (confirm) DexColors.Destructive else DexColors.TextPrimary, FontWeight.Medium)
                )
            }
        }
    }
}

@Composable
private fun Tile(label: String, g: G, active: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(112.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HoverBox(Modifier.size(46.dp).clip(CircleShape).background(if (active) DexColors.Accent else TileOff), CircleShape, onClick = onClick) { Glyph(g, 22.dp) }
        Text(label, style = DexType.style(12f, DexColors.TextSecondary).copy(textAlign = TextAlign.Center), maxLines = 2, modifier = Modifier.padding(top = 6.dp))
    }
}

// ---------------------------------------------------------------- Offene Fenster (Knopf |||)

/** Eigene Fensteruebersicht des DeX-Displays: die System-Recents von HyperOS oeffnen nur auf dem Handy (belegt 08:40). */
@Composable
private fun RecentWindows(s: DexSession) {
    val pm = LocalContext.current.packageManager
    FlyoutPanel(340.dp) {
        Text("Geöffnete Fenster", style = DexType.style(14f, DexColors.TextPrimary, FontWeight.Medium), modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 8.dp))
        if (s.tasks.isEmpty()) {
            Text("Keine Fenster geöffnet", style = DexType.style(13f, DexColors.TextSecondary), modifier = Modifier.padding(start = 18.dp, bottom = 18.dp))
        }
        for (t in s.tasks) {
            val label = remember(t.pkg) { try { pm.getApplicationLabel(pm.getApplicationInfo(t.pkg, 0)).toString() } catch (e: Exception) { t.pkg } }
            val icon = remember(t.pkg) { s.iconOf(t.pkg) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                HoverBox(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(10.dp)), RoundedCornerShape(10.dp), onClick = {
                    s.closeFlyout(); s.onBarClick(DexSession.BarItem(t.pkg, t))
                }) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (icon != null) Image(icon, label, Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)))
                        Text(label, style = DexType.style(14f, DexColors.TextPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                HoverBox(Modifier.size(40.dp).clip(CircleShape), CircleShape, onClick = { s.close(t) }) { Glyph(G.Close, 16.dp) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------------------------------------------------------- Kalender

@Composable
private fun CalendarPopup() {
    var shift by remember { mutableIntStateOf(0) }
    val today = remember { Calendar.getInstance() }
    val month = remember(shift) { (today.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, shift) } }
    val title = remember(shift) { SimpleDateFormat("MMMM yyyy", Locale.GERMANY).format(month.time) }
    val lead = (month.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Montag = 0
    val days = month.getActualMaximum(Calendar.DAY_OF_MONTH)
    val isThisMonth = shift == 0
    FlyoutPanel(320.dp, Modifier.height(340.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically) {
                HoverBox(Modifier.size(32.dp), CircleShape, onClick = { shift-- }) { Glyph(G.Back, 18.dp) }
                Text(title, style = DexType.style(15f, DexColors.TextPrimary, FontWeight.SemiBold).copy(textAlign = TextAlign.Center), modifier = Modifier.weight(1f))
                HoverBox(Modifier.size(32.dp).graphicsLayer { scaleX = -1f }, CircleShape, onClick = { shift++ }) { Glyph(G.Back, 18.dp) }
            }
            Spacer(Modifier.height(6.dp))
            Row {
                for (d in listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So"))
                    Box(Modifier.weight(1f).height(28.dp), contentAlignment = Alignment.Center) { Text(d, style = DexType.style(12f, DexColors.TextTertiary, FontWeight.Medium)) }
            }
            for (r in 0 until 6) {
                Row {
                    for (c in 0 until 7) {
                        val day = r * 7 + c - lead + 1
                        Box(Modifier.weight(1f).height(36.dp), contentAlignment = Alignment.Center) {
                            if (day in 1..days) {
                                val now = isThisMonth && day == today.get(Calendar.DAY_OF_MONTH)
                                Box(Modifier.size(32.dp).clip(CircleShape).background(if (now) DexColors.Accent else Color.Transparent), contentAlignment = Alignment.Center) {
                                    Text("$day", style = DexType.style(13f, if (now) Color.White else DexColors.TextPrimary, if (now) FontWeight.SemiBold else FontWeight.Normal))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Aktionen (Sitzung)

/** Klick auf eine Karte: contentIntent auf dem DeX-Display starten, dann Flyout schliessen. */
fun DexSession.openNotification(n: StatusBarNotification) {
    closeFlyout()
    val pi = n.notification.contentIntent ?: return
    try {
        // Ohne diese Freigabe blockt Android (BAL) den Start, weil der PendingIntent-Ersteller (z. B. System) ihn nicht erlaubt.
        val o = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
            .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        pi.send(ctx, 0, null, null, null, null, o.toBundle())
        if (n.notification.flags and Notification.FLAG_AUTO_CANCEL != 0) DexNotificationListener.cancel(n.key)
    } catch (e: Exception) { Log.w(TAG, "contentIntent", e) }
}
