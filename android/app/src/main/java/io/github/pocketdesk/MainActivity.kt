package io.github.pocketdesk

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Startseite der PocketDesk-App: Status oben, vier Aktionen, Technik eingeklappt unter "System".
 * Farben aus Theme.kt (DexColors), Symbole selbst gezeichnet.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { Home() }
    }

    private fun open(c: Class<*>) = startActivity(Intent(this, c))

    @Composable
    private fun Home() {
        val scope = rememberCoroutineScope()
        val session by produceState(DexService.session) { while (true) { value = DexService.session; delay(1000) } }
        val serviceStatus by produceState(DexService.status) { while (true) { value = DexService.status; delay(1000) } }

        Box(
            Modifier.fillMaxSize().background(DexColors.Canvas)
                .background(Brush.radialGradient(listOf(DexColors.Accent.copy(alpha = 0.22f), Color.Transparent), Offset(200f, -100f), 1100f))
        ) {
            Column(
                Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Header()
                StatusCard(session) { open(CastActivity::class.java) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile("Touchpad", "Maus und Gesten", Modifier.weight(1f), { IconTouchpad(it) }) { open(TouchpadActivity::class.java) }
                    ActionTile("Apps", "Auf dem TV öffnen", Modifier.weight(1f), { IconApps(it) }) { open(AppPickerActivity::class.java) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionTile("Tastatur", "Auf dem TV tippen", Modifier.weight(1f), { IconKeyboard(it) }) { open(KeyboardActivity::class.java) }
                    ActionTile("Verbinden", "Bildschirm suchen", Modifier.weight(1f), { IconCast(it) }) { open(CastActivity::class.java) }
                }
                SystemSection(serviceStatus)
                Text(
                    "PocketDesk · Desktop aus dem Handy", style = DexType.style(12f, DexColors.TextTertiary),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), textAlign = TextAlign.Center,
                )
            }
        }
    }

    @Composable
    private fun Header() {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))) {
                Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.fillMaxSize())
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text("PocketDesk", style = DexType.style(26f, DexColors.TextPrimary, FontWeight.SemiBold))
                Text("Dein Handy als Desktop", style = DexType.style(14f, DexColors.TextSecondary))
            }
        }
    }

    @Composable
    private fun StatusCard(session: DexSession?, onConnect: () -> Unit) {
        val on = session != null
        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier.fillMaxWidth().clip(shape)
                .background(
                    if (on) Brush.linearGradient(listOf(Color(0xFF1B3A8A), DexColors.Accent))
                    else Brush.linearGradient(listOf(DexColors.Elevated, DexColors.Surface))
                )
                .border(1.dp, DexColors.HairlineActive, shape)
                .padding(22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (on) Color(0xFF6CF0A0) else DexColors.TextTertiary))
                Text(
                    if (on) "Verbunden" else "Nicht verbunden", style = DexType.style(13f, DexColors.TextPrimary.copy(alpha = 0.85f), FontWeight.Medium),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                if (session != null) session.displayName.let { if (it.contains("scrcpy", true)) "PC per USB" else it } else "Kein Bildschirm aktiv",
                style = DexType.style(24f, DexColors.TextPrimary, FontWeight.SemiBold),
            )
            Text(
                if (on) "PocketDesk läuft. Steuern mit Touchpad und Tastatur am Handy."
                else "Mit einem TV, Monitor oder PC verbinden – per Miracast („Bildschirm spiegeln“) oder per USB am PC.",
                style = DexType.style(14f, DexColors.TextPrimary.copy(alpha = 0.75f)), modifier = Modifier.padding(top = 4.dp),
            )
            if (on) {
                // Trennen vom Handy aus (Nutzerwunsch 11:38): Miracast oder PC per USB.
                var busy by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .clickable(enabled = !busy) {
                            busy = true
                            scope.launch { withContext(Dispatchers.IO) { DexDisconnect.run(this@MainActivity) }; busy = false }
                        }
                        .padding(horizontal = 22.dp, vertical = 11.dp)
                ) { Text(if (busy) "Trenne …" else "Trennen", style = DexType.style(15f, Color.White, FontWeight.SemiBold)) }
            }
            if (!on) {
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(DexColors.Accent).clickable(onClick = onConnect)
                        .padding(horizontal = 22.dp, vertical = 12.dp)
                ) { Text("Bildschirm verbinden", style = DexType.style(15f, Color.White, FontWeight.SemiBold)) }
            }
        }
    }

    @Composable
    private fun ActionTile(title: String, sub: String, modifier: Modifier, icon: @Composable (Color) -> Unit, onClick: () -> Unit) {
        val shape = RoundedCornerShape(22.dp)
        Column(
            modifier.aspectRatio(1.25f).clip(shape).background(DexColors.Surface).border(1.dp, DexColors.Hairline, shape)
                .clickable(onClick = onClick).padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(DexColors.Accent.copy(alpha = 0.16f)), Alignment.Center) {
                icon(DexColors.Accent)
            }
            Column {
                Text(title, style = DexType.style(17f, DexColors.TextPrimary, FontWeight.SemiBold))
                Text(sub, style = DexType.style(13f, DexColors.TextSecondary))
            }
        }
    }

    @Composable
    private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title.uppercase(), style = DexType.style(12f, DexColors.TextTertiary, FontWeight.SemiBold), modifier = Modifier.padding(start = 4.dp, top = 6.dp))
            content()
        }
    }

    @Composable
    private fun Hint(t: String) = Text(t, style = DexType.style(14f, DexColors.TextSecondary), modifier = Modifier.padding(start = 4.dp))

    @Composable
    private fun SystemSection(status: String) {
        var open by remember { mutableStateOf(false) }
        var msg by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()
        val shape = RoundedCornerShape(18.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(DexColors.Surface)) {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("System", style = DexType.style(15f, DexColors.TextPrimary, FontWeight.Medium), modifier = Modifier.weight(1f))
                Text(if (open) "▴" else "▾", style = DexType.style(15f, DexColors.TextSecondary))
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Dienst: $status", style = DexType.style(13f, DexColors.TextSecondary))
                    Text("Overlay-Recht: ${if (Settings.canDrawOverlays(this@MainActivity)) "erteilt" else "fehlt"}", style = DexType.style(13f, DexColors.TextSecondary))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SmallButton("Dienst starten") { startForegroundService(Intent(this@MainActivity, DexService::class.java)); msg = "Dienst gestartet." }
                        SmallButton("Overlay-Recht") {
                            scope.launch {
                                val r = withContext(Dispatchers.IO) { Root.run("appops set $packageName SYSTEM_ALERT_WINDOW allow") }
                                msg = if (r.first == 0) "Overlay-Recht erteilt." else "Fehler: ${r.second}"
                            }
                        }
                    }
                    if (msg.isNotEmpty()) Text(msg, style = DexType.style(13f, DexColors.Accent))
                }
            }
        }
    }

    @Composable
    private fun SmallButton(t: String, onClick: () -> Unit) = Text(
        t, style = DexType.style(13f, DexColors.TextPrimary, FontWeight.Medium),
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(DexColors.Elevated).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
    )

    // ---- Symbole (24-dp-Raster, Strich 2 dp)

    @Composable
    private fun Icon(draw: DrawScope.(Float) -> Unit) = Canvas(Modifier.size(24.dp)) { draw(size.width / 24f) }

    @Composable
    private fun IconTouchpad(c: Color) = Icon { u ->
        drawRoundRect(c, Offset(3 * u, 4 * u), Size(18 * u, 14 * u), CornerRadius(3 * u), style = Stroke(2 * u))
        drawLine(c, Offset(3 * u, 14 * u), Offset(21 * u, 14 * u), 2 * u)
        drawLine(c, Offset(12 * u, 14 * u), Offset(12 * u, 18 * u), 2 * u)
    }

    @Composable
    private fun IconApps(c: Color) = Icon { u ->
        for (x in 0..2) for (y in 0..2) drawCircle(c, 1.9f * u, Offset((5 + 7 * x) * u, (5 + 7 * y) * u))
    }

    @Composable
    private fun IconKeyboard(c: Color) = Icon { u ->
        drawRoundRect(c, Offset(2 * u, 6 * u), Size(20 * u, 13 * u), CornerRadius(3 * u), style = Stroke(2 * u))
        for (x in 0..3) drawCircle(c, 1.1f * u, Offset((6 + 4 * x) * u, 10.5f * u))
        drawLine(c, Offset(8 * u, 15 * u), Offset(16 * u, 15 * u), 2 * u)
    }

    @Composable
    private fun IconCast(c: Color) = Icon { u ->
        // Bildschirmrahmen mit offener Ecke unten links (wie das uebliche Cast-Symbol), darin zwei Funkboegen um (3/20).
        val frame = androidx.compose.ui.graphics.Path().apply {
            moveTo(2 * u, 9 * u); lineTo(2 * u, 6.5f * u); quadraticTo(2 * u, 4 * u, 4.5f * u, 4 * u)
            lineTo(19.5f * u, 4 * u); quadraticTo(22 * u, 4 * u, 22 * u, 6.5f * u)
            lineTo(22 * u, 15.5f * u); quadraticTo(22 * u, 18 * u, 19.5f * u, 18 * u); lineTo(13 * u, 18 * u)
        }
        drawPath(frame, c, style = Stroke(2 * u, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        for (r in floatArrayOf(4.5f, 8.5f)) drawArc(c, 270f, 90f, false, Offset((3 - r) * u, (20 - r) * u), Size(2 * r * u, 2 * r * u), style = Stroke(2 * u, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        drawCircle(c, 1.6f * u, Offset(3 * u, 20 * u))
    }

    @Composable
    private fun IconScreen(c: Color) = Icon { u ->
        drawRoundRect(c, Offset(3 * u, 4 * u), Size(18 * u, 12 * u), CornerRadius(2.5f * u), style = Stroke(2 * u))
        drawLine(c, Offset(9 * u, 20 * u), Offset(15 * u, 20 * u), 2 * u)
    }
}
