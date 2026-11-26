package io.github.pocketdesk

import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

/**
 * DeX-Desktophintergrund. Wird beim Session-Start als ERSTE Task im Vollbild auf dem DeX-Display gestartet,
 * damit alle spaeter geoeffneten Freeform-Fenster darueber liegen. Nicht beruehrbar und nicht fokussierbar,
 * damit ein Klick auf den Desktop sie nie ueber die App-Fenster hebt.
 */
class DesktopActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Verschwindet das DeX-Display, wandert die Task aufs Handy (Neuaufbau hier): dort sofort beenden.
        if ((display?.displayId ?: Display.DEFAULT_DISPLAY) == Display.DEFAULT_DISPLAY) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        setContent { DexWallpaper() }
    }
}
