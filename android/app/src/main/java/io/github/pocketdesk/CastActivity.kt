package io.github.pocketdesk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Bildschirm suchen und verbinden (Miracast), ohne App auf dem Endgeraet: Smart-TVs, Fire TV ("Display duplizieren"),
 * Windows ("Drahtlose Anzeige"). Android legt beim Verbinden ein eigenes Display an, die Shell zeigt darauf DeX.
 * Die Arbeit macht CastMain als Root (versteckte WifiDisplay-API).
 */
class CastActivity : ComponentActivity() {
    private class Device(val mac: String, val name: String, val available: Boolean)

    private fun cast(vararg args: String, timeout: Long) =
        Root.run("CLASSPATH=${applicationInfo.sourceDir} app_process / io.github.pocketdesk.CastMain ${args.joinToString(" ")}", timeout).second

    private fun parse(out: String) = out.lines().mapNotNull { l ->
        val m = Regex("""^(verfuegbar|nicht-da) ([0-9a-f:]{17}) (.+)$""").find(l.trim()) ?: return@mapNotNull null
        Device(m.groupValues[2], m.groupValues[3], m.groupValues[1] == "verfuegbar")
    }

    private fun activeOf(out: String) = Regex("""aktiv=([0-9a-f:]{17}) zustand=2""").find(out)?.groupValues?.get(1)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        @Suppress("DEPRECATION") run { window.navigationBarColor = 0xFF101217.toInt(); window.statusBarColor = 0xFF101217.toInt() }
        setContent {
            val scope = rememberCoroutineScope()
            var devices by remember { mutableStateOf<List<Device>>(emptyList()) }
            var active by remember { mutableStateOf<String?>(null) }
            var busy by remember { mutableStateOf<String?>(null) }
            var msg by remember { mutableStateOf("") }

            fun scan() {
                busy = "Suche Bildschirme …"; msg = ""
                scope.launch {
                    val out = withContext(Dispatchers.IO) { cast("scan", "12", timeout = 30) }
                    devices = parse(out).sortedByDescending { it.available }
                    active = activeOf(out)
                    busy = null
                    if (devices.none { it.available }) msg = "Nichts gefunden. Ist am Fernseher „Bildschirm spiegeln“ bzw. „Display duplizieren“ offen?"
                }
            }

            LaunchedEffect(Unit) { scan() }

            Column(
                Modifier.fillMaxSize().background(Color(0xFF101217)).safeDrawingPadding().padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Bildschirm verbinden", color = Color.White, fontSize = 22.sp)
                Text(
                    "Am Zielgerät die Spiegel-Funktion öffnen (Smart-TV: „Bildschirm spiegeln“/„Screen Mirroring“, " +
                        "Fire TV: Home-Taste lang drücken → „Display duplizieren“, Windows: „Drahtlose Anzeige“). Dann hier antippen.",
                    color = Color(0xFFB0B4BC), fontSize = 14.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { scan() }, enabled = busy == null) { Text("Erneut suchen") }
                    if (active != null) OutlinedButton(onClick = {
                        busy = "Trenne …"
                        scope.launch {
                            CastReconnect.forget(this@CastActivity) // bewusst getrennt: nicht automatisch neu verbinden
                            withContext(Dispatchers.IO) { cast("disconnect", timeout = 10) }
                            active = null; busy = null; msg = "Getrennt."
                        }
                    }, enabled = busy == null) { Text("Trennen") }
                }
                busy?.let {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.padding(4.dp)); Text(it, color = Color.White)
                    }
                }
                if (msg.isNotEmpty()) Text(msg, color = Color(0xFFFFC66D), fontSize = 14.sp)
                for (d in devices) {
                    val isActive = d.mac == active
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (isActive) Color(0xFF1B3A8A) else Color(0xFF1B1E25))
                            .clickable(enabled = busy == null && d.available && !isActive) {
                                busy = "Verbinde mit ${d.name} …"; msg = ""
                                scope.launch {
                                    val out = withContext(Dispatchers.IO) { cast("cast", d.mac, timeout = 45) }
                                    active = activeOf(out)
                                    busy = null
                                    if (active == d.mac) CastReconnect.remember(this@CastActivity, d.mac)
                                    msg = if (active == d.mac) "Verbunden: PocketDesk läuft jetzt auf ${d.name}." else
                                        "Verbindung nicht zustande gekommen. Spiegel-Funktion am Gerät offen lassen und erneut tippen."
                                }
                            }
                            .padding(16.dp),
                    ) {
                        Text(d.name, color = if (d.available || isActive) Color.White else Color(0xFF6B7078), fontSize = 17.sp)
                        Text(
                            when { isActive -> "Verbunden"; d.available -> "Bereit, antippen zum Verbinden"; else -> "Nicht empfangsbereit" },
                            color = Color(0xFF9AA0A8), fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}
