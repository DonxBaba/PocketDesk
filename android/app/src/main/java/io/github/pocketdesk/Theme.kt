package io.github.pocketdesk

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Tokens aus DEX_DESIGN.md (Dark). */
object DexColors {
    val Canvas = Color(0xFF000000)
    val Surface = Color(0xFF17171A)
    val Elevated = Color(0xFF252528)
    val Hover = Color(0xFF2E2E32)
    val Flyout = Color(0xFF1E1E22)
    val Accent = Color(0xFF387AFF)
    val TextPrimary = Color(0xFFFAFAFA)
    val TextSecondary = Color(0xFFA3A3A7)
    val TextTertiary = Color(0xFF6E6E73)
    val TextDisabled = Color(0xFF77777C)
    val Destructive = Color(0xFFF74C3F)
    val Divider = Color(0xFF3A3A3F)
    val Hairline = Color.White.copy(alpha = 0.08f)
    val HairlineActive = Color.White.copy(alpha = 0.12f)
    val HoverOverlay = Color.White.copy(alpha = 0.11f)
    val MenuHover = Color.White.copy(alpha = 0.10f)
    val BarBase = Color(0xFF121214)
    val IndicatorRunning = Color(0xFF9E9E9E)
    val SearchPill = Color(0xFF2C2C2E)
}

object DexShapes {
    val Hover = RoundedCornerShape(9.dp)
    val Menu = RoundedCornerShape(20.dp)
    val MenuItem = RoundedCornerShape(14.dp)
    val Cell = RoundedCornerShape(14.dp)
}

object DexMotion {
    /** One-UI-Kurve. Linear nur fuer reine Fades. */
    val Easing = CubicBezierEasing(0.22f, 0.25f, 0f, 1f)
    const val DRAWER_MS = 280
    const val POPUP_MS = 180
    const val HOVER_MS = 100
}

/** Reduced Motion: Systemschalter "Animationen entfernen" (Skala 0) setzt jede Dauer auf 0. */
fun motionMs(ctx: Context, ms: Int): Int =
    if (Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) 0 else ms

@Composable
fun rememberMotionMs(ms: Int): Int {
    val ctx = LocalContext.current
    return remember(ms) { motionMs(ctx, ms) }
}

/**
 * Schrift: Inter liegt lokal nicht vor (kein Download erlaubt), daher System-Sans (HyperOS: MiSans/Roboto).
 * Tausch: res/font/inter_*.ttf ablegen und hier FontFamily(Font(R.font.inter_regular, ...)) eintragen.
 */
object DexType {
    val Font: FontFamily = FontFamily.SansSerif
    fun style(sizeSp: Float, color: Color = DexColors.TextPrimary, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = Font, fontSize = sizeSp.sp, fontWeight = weight, color = color, lineHeight = (sizeSp * 1.3f).sp)
}

/**
 * Eigenes Wallpaper (nachtblau-violett, leuchtende Boegen). Nicht eingebunden: Das Overlay liegt ueber den App-Fenstern,
 * ein Hintergrund darunter ist ohne Wallpaper-Dienst/Activity ausserhalb des erlaubten Umfangs (siehe PROJECT_STATE.md).
 */
@Composable
fun DexWallpaper(modifier: Modifier = Modifier.fillMaxSize()) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.linearGradient(listOf(Color(0xFF05060F), Color(0xFF0B0B24), Color(0xFF150B30)), Offset(0f, 0f), Offset(w, h)))
        drawCircle(Brush.radialGradient(listOf(Color(0x552A4BFF), Color.Transparent), Offset(w * 0.2f, h * 0.85f), w * 0.55f), w * 0.55f, Offset(w * 0.2f, h * 0.85f))
        drawCircle(Brush.radialGradient(listOf(Color(0x446A2CFF), Color.Transparent), Offset(w * 0.85f, h * 0.15f), w * 0.5f), w * 0.5f, Offset(w * 0.85f, h * 0.15f))
        for (i in 0..5) {
            val k = i / 5f
            val p = Path().apply {
                moveTo(-w * 0.05f, h * (0.95f - 0.12f * k))
                cubicTo(w * 0.25f, h * (0.35f + 0.1f * k), w * 0.6f, h * (1.05f - 0.2f * k), w * 1.05f, h * (0.25f + 0.1f * k))
            }
            drawPath(
                p,
                Brush.linearGradient(listOf(Color(0x00387AFF), Color(0x66387AFF).copy(alpha = 0.45f - 0.06f * i), Color(0x558A4BFF), Color(0x008A4BFF)), Offset(0f, h), Offset(w, 0f)),
                style = Stroke(width = (2f + 5f * (1f - k)) * (w / 1920f), cap = StrokeCap.Round)
            )
        }
    }
}
