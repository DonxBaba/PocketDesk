package io.github.pocketdesk

import android.app.Notification
import android.graphics.PixelFormat
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Neue Benachrichtigungen kurz als Hinweis oben rechts auf dem DeX-Display (5 s, Klick oeffnet sie dort).
 * Nur echte neue Meldungen: keine laufenden (ongoing), keine Gruppen-Zusammenfassungen, keine stillen Aktualisierungen.
 */
object DexToasts {
    private val seen = HashSet<String>()
    private const val SHOW_MS = 5000L

    /** Vom NotificationListener (Main-Thread). */
    fun onPosted(sbn: StatusBarNotification) {
        val n = sbn.notification
        if (!DexNotificationListener.isShown(sbn) || n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        val first = seen.add(sbn.key)
        if (!first && n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0) return // stille Aktualisierung (Fortschritt o. ae.)
        if (System.currentTimeMillis() - sbn.postTime > 10_000) return
        if (seen.size > 500) seen.clear()
        DexService.session?.showToast(sbn)
    }
}

fun DexSession.showToast(sbn: StatusBarNotification) {
    val head = sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
    val text = sbn.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
    if (head.isEmpty() && text.isEmpty()) return
    val label = try { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(sbn.packageName, 0)).toString() } catch (e: Exception) { sbn.packageName }
    var view: View? = null
    val remove = { view?.let { v -> runCatching { toastWm.removeViewImmediate(v) } }; view = null }
    val v = ComposeView(toastCtx).apply {
        toastOwner.attach(this)
        setContent {
            val icon = remember { iconOf(sbn.packageName) }
            Row(
                Modifier.padding(12.dp).width(360.dp).shadow(16.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp))
                    .background(DexColors.Flyout.copy(alpha = 0.96f)).border(1.dp, DexColors.HairlineActive, RoundedCornerShape(18.dp))
                    .clickable { remove(); openNotification(sbn) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) Image(icon, label, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
                Column(Modifier.padding(start = 12.dp)) {
                    Text(label, style = DexType.style(11f, DexColors.TextSecondary), maxLines = 1)
                    if (head.isNotEmpty()) Text(head, style = DexType.style(14f, DexColors.TextPrimary, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (text.isNotEmpty()) Text(text, style = DexType.style(13f, DexColors.TextSecondary), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    val lp = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.END; title = "PocketDesk-Hinweis" }
    try { toastWm.addView(v, lp); view = v; pointer.raise() } catch (e: Exception) { Log.w(TAG, "toast", e); return }
    v.postDelayed({ remove() }, 5000)
}
