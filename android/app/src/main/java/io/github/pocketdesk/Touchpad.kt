package io.github.pocketdesk

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.io.Writer
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** Eigener Mauszeiger auf dem DeX-Display: eingespeiste Maus-Ereignisse zeigen keinen System-Zeiger. */
private class ArrowView(c: Context, private val s: Float) : View(c) {
    private val path = Path().apply {
        moveTo(0f, 0f); lineTo(0f, 17f); lineTo(4.5f, 13f); lineTo(7.5f, 19.5f); lineTo(10f, 18.5f)
        lineTo(7.2f, 12.2f); lineTo(13f, 12.2f); close()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 1.2f; strokeJoin = Paint.Join.ROUND }
    override fun onDraw(c: Canvas) {
        c.save(); c.translate(1.5f * s, 1.5f * s); c.scale(s, s); c.drawPath(path, fill); c.drawPath(path, line); c.restore()
    }
}

/**
 * Zeiger und Root-Einspeisung fuer das Handy-Touchpad. Lebt in der DexSession, wird erst beim Oeffnen
 * des Touchpads gestartet und beim Schliessen (oder Sitzungsende) beendet.
 */
class DexPointer(
    private val ctx: Context,
    private val wm: WindowManager,
    private val windowCtx: Context,
    private val metrics: DisplayMetrics,
    private val displayId: Int,
) {
    private val io = Executors.newSingleThreadExecutor()
    private var proc: Process? = null
    private var out: Writer? = null
    private var view: View? = null
    private var lp: WindowManager.LayoutParams? = null
    var x = metrics.widthPixels / 2f; private set
    var y = metrics.heightPixels / 2f; private set
    private val size = (24 * metrics.density).toInt()

    private var started = false

    fun start() {
        if (started) return
        started = true
        addArrow()
        io.execute {
            try {
                val p = ProcessBuilder("su", "-c", "CLASSPATH=${ctx.applicationInfo.sourceDir} exec app_process / io.github.pocketdesk.TouchpadMain $displayId")
                    .redirectErrorStream(true).start()
                proc = p; out = p.outputStream.bufferedWriter()
                // Lesefehler beim Beenden (Stream geschlossen) abfangen: eine Exception hier reisst die ganze Shell mit (belegt 08:01).
                Thread { runCatching { p.inputStream.bufferedReader().forEachLine { Log.i(TAG, "touchpad: $it") } } }.start()
            } catch (e: Exception) { Log.e(TAG, "touchpad start", e) }
        }
    }

    private fun addArrow() {
        if (view != null) return
        val v = ArrowView(windowCtx, metrics.density)
        val l = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; fitInsetsTypes = 0; title = "PocketDesk-Zeiger" }
        place(l)
        try { wm.addView(v, l); view = v; lp = l } catch (e: Exception) { Log.e(TAG, "zeiger add", e) }
    }

    fun stop() {
        if (!started) return
        started = false
        view?.let { runCatching { wm.removeViewImmediate(it) } }
        view = null; lp = null
        io.execute {
            runCatching { out?.close() }
            proc?.destroy(); proc = null; out = null
        }
    }

    /** Neu hinzugefuegte Overlays (Drawer, Flyouts) liegen sonst ueber dem Zeiger (belegt 08:03). */
    fun raise() {
        val v = view ?: return
        val l = lp ?: return
        runCatching { wm.removeViewImmediate(v); wm.addView(v, l) }.onFailure { Log.w(TAG, "zeiger raise", it) }
    }

    private fun place(l: WindowManager.LayoutParams) {
        // Spitze des Pfeils sitzt 1,5 dp innerhalb der View.
        val off = (1.5f * metrics.density).toInt()
        l.x = x.toInt() - off; l.y = y.toInt() - off
    }

    private fun send(cmd: String) = io.execute {
        // Klicks/Gesten nachvollziehbar loggen; Bewegung nicht (zu viel), Tasten nie (getippter Text waere sonst im Logcat).
        if (!cmd.startsWith("m ") && !cmd.startsWith("k") && !cmd.startsWith("tm ")) Log.d(TAG, "touchpad cmd: $cmd")
        val o = out ?: return@execute
        try { o.write(cmd); o.write("\n"); o.flush() } catch (e: Exception) { Log.w(TAG, "touchpad send", e); out = null }
    }

    fun move(dx: Float, dy: Float) {
        x = (x + dx).coerceIn(0f, metrics.widthPixels - 1f)
        y = (y + dy).coerceIn(0f, metrics.heightPixels - 1f)
        val v = view; val l = lp
        if (v != null && l != null) { place(l); runCatching { wm.updateViewLayout(v, l) } }
        send("m ${x.toInt()} ${y.toInt()}")
    }

    fun button(down: Boolean, btn: Int) = send("${if (down) "d" else "u"} ${x.toInt()} ${y.toInt()} $btn")
    fun click(btn: Int) { button(true, btn); button(false, btn) }
    fun scroll(h: Float, v: Float) = send("s ${x.toInt()} ${y.toInt()} $h $v")
    fun key(code: Int) = send("k $code")
    fun keyEvent(action: Int, code: Int, meta: Int) = send("kv $action $code $meta")

    // Touch-Wischgeste ab Zeigerposition (Zwei-Finger-Wischen). Der Zeiger selbst bleibt stehen.
    private var tx = 0f; private var ty = 0f
    fun touchDown() { tx = x; ty = y; send("td ${tx.toInt()} ${ty.toInt()}") }
    fun touchMove(dx: Float, dy: Float) {
        tx = (tx + dx).coerceIn(0f, metrics.widthPixels - 1f); ty = (ty + dy).coerceIn(0f, metrics.heightPixels - 1f)
        send("tm ${tx.toInt()} ${ty.toInt()}")
    }
    fun touchUp() = send("tu ${tx.toInt()} ${ty.toInt()}")
}

/**
 * Handy als Touchpad fuer das DeX-Display. Gesten wie bei einem Laptop-Touchpad:
 * 1 Finger bewegen = Zeiger, Tippen = Linksklick, 2 Finger tippen = Rechtsklick,
 * 2 Finger ziehen = Scrollen, lange druecken und ziehen = Ziehen mit gedrueckter linker Taste.
 */
class TouchpadActivity : Activity() {
    private val pointer get() = DexService.session?.pointer

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        // Ohne Vorgabe landet die Activity auf dem zuletzt fokussierten Display, oft dem DeX-Display (belegt 07:58).
        // Das Touchpad gehoert aufs Handy: dort neu starten.
        if ((display?.displayId ?: 0) != android.view.Display.DEFAULT_DISPLAY) {
            startActivity(android.content.Intent(this, TouchpadActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK),
                android.app.ActivityOptions.makeBasic().setLaunchDisplayId(android.view.Display.DEFAULT_DISPLAY).toBundle())
            finish(); return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION") run { window.navigationBarColor = 0xFF101217.toInt(); window.statusBarColor = 0xFF101217.toInt() }
        val d = resources.displayMetrics.density
        val pad = Pad(this)
        val hint = TextView(this).apply {
            setTextColor(0x66FFFFFF); textSize = 13f; gravity = Gravity.CENTER
            text = "1 Finger: Zeiger · Tippen: Klick · 2 Finger tippen: Rechtsklick\n2 Finger wischen: Scrollen · 3 Finger tippen: Tastatur"
        }
        // Eingeblendete Tastatur (Nutzerwunsch 11:28): Feld oben, Touchpad bleibt darunter nutzbar.
        val typer = DexTyper(this)
        kbField = android.widget.EditText(this).apply {
            visibility = android.view.View.GONE
            setTextColor(Color.WHITE); setHintTextColor(0x66FFFFFF); textSize = 16f
            setHint("Tippen – erscheint sofort auf dem TV"); setSingleLine()
            setBackgroundColor(0xFF1B1E25.toInt()); setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt())
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { v, _, _ -> typer.key(KeyEvent.KEYCODE_ENTER); typer.reset(); (v as android.widget.EditText).setText(""); true }
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, c: Int, x: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, c: Int, x: Int) {}
                override fun afterTextChanged(e: android.text.Editable?) { typer.sendDiff(e?.toString().orEmpty()) }
            })
        }
        val kbChip = TextView(this).apply {
            text = "⌨  Tastatur"; setTextColor(Color.WHITE); textSize = 14f
            setBackgroundColor(0xFF2A2D34.toInt()); setPadding((14 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            setOnClickListener { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); toggleKeyboard() }
        }
        fun btn(t: String, f: () -> Unit) = Button(this).apply {
            text = t; isAllCaps = false; setTextColor(Color.WHITE); setBackgroundColor(0xFF2A2D34.toInt())
            textSize = 12f; maxLines = 1; setPadding(0, 0, 0, 0) // 5 Knoepfe: 12 sp passt einzeilig
            setOnClickListener { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); f() }
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val lp = LinearLayout.LayoutParams(0, (56 * d).toInt(), 1f).apply { setMargins((4 * d).toInt(), 0, (4 * d).toInt(), 0) }
            addView(btn("Zurück") { pointer?.key(KeyEvent.KEYCODE_BACK) }, lp)
            // Home: auf dem DeX-Bildschirm alle Apps nach hinten, Desktop zeigen (wie ○ in der Taskleiste, Nutzerwunsch 09:50).
            addView(btn("Home") { DexService.session?.shortcut("desktop") }, lp)
            addView(btn("Apps") { startActivity(android.content.Intent(this@TouchpadActivity, AppPickerActivity::class.java)) }, lp) // Handy-Liste, startet auf DeX
            addView(btn("Tastatur") { toggleKeyboard() }, lp)
            addView(btn("Rechtsklick") { pointer?.click(2) }, lp) // Schliessen entfaellt: Zurueck-Geste des Handys schliesst
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF101217.toInt())
            setPadding((8 * d).toInt(), (8 * d).toInt(), (8 * d).toInt(), (16 * d).toInt())
            addView(LinearLayout(context).apply {
                gravity = Gravity.END
                addView(kbChip)
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * d).toInt() })
            addView(kbField, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (8 * d).toInt() })
            addView(hint, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (12 * d).toInt() })
            addView(pad, LinearLayout.LayoutParams(-1, 0, 1f).apply { setMargins(0, (8 * d).toInt(), 0, (8 * d).toInt()) })
            addView(bar, LinearLayout.LayoutParams(-1, -2))
        }
        // Platz fuer Status- und Navigationsleiste (Home-Button lag sonst ueber den Knoepfen, Hinweis vom Nutzer 08:06).
        root.setOnApplyWindowInsetsListener { v, ins ->
            val bars = ins.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
            v.setPadding((8 * d).toInt() + bars.left, (8 * d).toInt() + bars.top, (8 * d).toInt() + bars.right, (16 * d).toInt() + bars.bottom)
            ins
        }
        setContentView(root)
    }

    private var kbField: android.widget.EditText? = null

    /** Handy-Tastatur im Touchpad ein-/ausblenden (Chip oben rechts, Knopf unten, 3 Finger tippen). */
    private fun toggleKeyboard() {
        val f = kbField ?: return
        val imm = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        if (f.visibility == android.view.View.VISIBLE) {
            imm.hideSoftInputFromWindow(f.windowToken, 0); f.clearFocus(); f.visibility = android.view.View.GONE
        } else {
            f.visibility = android.view.View.VISIBLE; f.requestFocus()
            f.post { imm.showSoftInput(f, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT) }
        }
    }

    override fun onResume() {
        super.onResume()
        val s = DexService.session
        if (s == null) { android.widget.Toast.makeText(this, "Kein Bildschirm verbunden", android.widget.Toast.LENGTH_SHORT).show(); finish(); return }
        s.pointer.start()
    }

    override fun onPause() {
        super.onPause()
        DexService.session?.pointer?.stop()
    }

    private inner class Pad(c: Context) : View(c) {
        private val slop = ViewConfiguration.get(c).scaledTouchSlop.toFloat()
        private val dens = c.resources.displayMetrics.density
        private val longMs = 450L
        private var lastX = 0f; private var lastY = 0f
        private var downAt = 0L
        private var moved = 0f
        private var maxFingers = 0
        private var dragging = false
        private var swipe = false // Zwei-Finger-Wischen laeuft als Touch-Geste auf dem DeX-Display
        private val longPress = Runnable {
            if (moved < slop && maxFingers == 1) {
                dragging = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                pointer?.button(true, 1)
            }
        }
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1B1E25.toInt() }

        override fun onDraw(c: Canvas) {
            val r = 20 * resources.displayMetrics.density
            c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, bg)
        }

        private fun cx(e: MotionEvent): Float { var s = 0f; for (i in 0 until e.pointerCount) s += e.getX(i); return s / e.pointerCount }
        private fun cy(e: MotionEvent): Float { var s = 0f; for (i in 0 until e.pointerCount) s += e.getY(i); return s / e.pointerCount }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val p = pointer ?: return true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = e.x; lastY = e.y; downAt = SystemClock.uptimeMillis(); moved = 0f; maxFingers = 1
                    dragging = false; swipe = false
                    postDelayed(longPress, longMs)
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                    // Schwerpunkt neu setzen, sonst springt der Zeiger beim Aufsetzen des zweiten Fingers.
                    maxFingers = maxOf(maxFingers, e.pointerCount)
                    val skip = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) e.actionIndex else -1
                    var sx = 0f; var sy = 0f; var n = 0
                    for (i in 0 until e.pointerCount) if (i != skip) { sx += e.getX(i); sy += e.getY(i); n++ }
                    if (n > 0) { lastX = sx / n; lastY = sy / n }
                    removeCallbacks(longPress)
                    if (e.actionMasked == MotionEvent.ACTION_POINTER_UP && swipe) { p.touchUp(); swipe = false }
                }
                MotionEvent.ACTION_MOVE -> {
                    val x = cx(e); val y = cy(e)
                    val dx = x - lastX; val dy = y - lastY
                    lastX = x; lastY = y
                    moved += hypot(dx, dy)
                    if (moved >= slop) removeCallbacks(longPress)
                    if (e.pointerCount >= 2) {
                        // 2 Finger: echte Touch-Wischgeste (natuerliche Richtung, Fingertempo, 3 px je dp). Statt Mausrad-
                        // Rasten: so rasten Reels/Feeds selbst aufs naechste Element ein und Listen bekommen Schwung.
                        if (!swipe && moved >= slop) { swipe = true; p.touchDown() }
                        if (swipe) p.touchMove(dx / dens * 3f, dy / dens * 3f)
                    } else if (moved >= slop || dragging) {
                        // In dp rechnen (Handy hat Dichte 3,75), dann Beschleunigung: langsam 2 px/dp praezise,
                        // schnell bis 5 px/dp. Belegt 07:58: ohne dp-Umrechnung lief der Zeiger ~8 px/dp, viel zu schnell.
                        val ddx = dx / dens; val ddy = dy / dens
                        val g = 2f + min(hypot(ddx, ddy) / 4f, 3f)
                        p.move(ddx * g, ddy * g)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    removeCallbacks(longPress)
                    val dt = SystemClock.uptimeMillis() - downAt
                    if (swipe) { p.touchUp(); swipe = false }
                    else if (dragging) p.button(false, 1)
                    else if (e.actionMasked == MotionEvent.ACTION_UP && moved < slop * 2 && dt < 300) {
                        if (maxFingers >= 3) toggleKeyboard() else p.click(if (maxFingers >= 2) 2 else 1)
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    dragging = false
                }
            }
            return true
        }
    }
}
