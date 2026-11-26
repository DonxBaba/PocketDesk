package io.github.pocketdesk

import android.os.Bundle
import android.view.Display
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * App-Liste auf dem Handy: Tippen startet die App auf dem DeX-Bildschirm (TV/PC), nicht auf dem Handy
 * (Nutzerwunsch 09:22). Aufruf aus dem Touchpad (Knopf "Apps") und aus der RedmiDeX-App.
 */
class AppPickerActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        // Gehoert aufs Handy, nie auf das DeX-Display (gleiche Falle wie beim Touchpad, belegt 07:58).
        if ((display?.displayId ?: 0) != Display.DEFAULT_DISPLAY) {
            startActivity(android.content.Intent(this, AppPickerActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK),
                android.app.ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle())
            finish(); return
        }
        @Suppress("DEPRECATION") run { window.navigationBarColor = 0xFF101217.toInt(); window.statusBarColor = 0xFF101217.toInt() }
        val s = DexService.session
        if (s == null) {
            Toast.makeText(this, "Kein Bildschirm verbunden", Toast.LENGTH_SHORT).show()
            finish(); return
        }
        setContent {
            var query by remember { mutableStateOf("") }
            val apps = s.apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
            Column(Modifier.fillMaxSize().background(Color(0xFF101217)).safeDrawingPadding().padding(horizontal = 12.dp)) {
                Text("Auf dem großen Bildschirm öffnen", color = Color.White, fontSize = 20.sp, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp, start = 4.dp))
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text("Suchen") }, modifier = Modifier.fillMaxWidth(),
                )
                if (s.apps.isEmpty()) Text("Apps werden geladen …", color = Color.Gray, modifier = Modifier.padding(16.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4), contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize(),
                ) {
                    items(apps, key = { it.pkg }) { app ->
                        Column(
                            Modifier.clip(RoundedCornerShape(14.dp)).clickable { open(s, app) }.padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(app.icon, app.label, Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)))
                            Text(
                                app.label, color = Color.White, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun open(s: DexSession, app: AppEntry) {
        s.launchApp(app.pkg)
        Toast.makeText(this, "${app.label} öffnet auf dem Bildschirm", Toast.LENGTH_SHORT).show()
        finish() // zurueck zum Touchpad bzw. zur RedmiDeX-App
    }
}
