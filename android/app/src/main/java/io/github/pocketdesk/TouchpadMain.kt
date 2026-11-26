package io.github.pocketdesk

import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * Laeuft als Root per `CLASSPATH=<apk> app_process / io.github.pocketdesk.TouchpadMain <displayId>`.
 * Liest Befehlszeilen von stdin und speist Maus-Ereignisse in das DeX-Display ein (Handy als Touchpad):
 *   m x y        Zeiger bewegen (Hover, oder Ziehen solange eine Taste gedrueckt ist)
 *   d x y btn    Taste druecken (1 = links, 2 = rechts)
 *   u x y btn    Taste loslassen
 *   s x y h v    Scrollen (h/v in Rastungen, -1..1 typisch)
 *   k code       Taste (KeyEvent-Code) druecken und loslassen
 *   td/tm/tu x y Touch runter/bewegen/hoch (Wischgeste mit Fingertempo)
 *   kv a c m     Tasten-Zustand a (0 runter, 1 hoch), Code c, Meta m (Handy-Tastatur)
 * Endet, wenn stdin schliesst (Shell beendet das Touchpad).
 */
object TouchpadMain {
    private lateinit var inject: (InputEvent) -> Unit
    private val setDisplayId = InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
    private val setActionButton = MotionEvent::class.java.getMethod("setActionButton", Int::class.javaPrimitiveType)
    private var display = 0
    private var buttons = 0
    private var downTime = 0L

    @JvmStatic
    fun main(a: Array<String>) {
        display = a[0].toInt()
        // Android 14+: InputManagerGlobal; aeltere: InputManager.getInstance(). Modus 0 = ASYNC.
        val im = runCatching { Class.forName("android.hardware.input.InputManagerGlobal").getMethod("getInstance").invoke(null) }
            .getOrNull() ?: Class.forName("android.hardware.input.InputManager").getMethod("getInstance").invoke(null)!!
        val m = im.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
        inject = { e -> setDisplayId.invoke(e, display); m.invoke(im, e, 0) }
        println("ready")
        System.`in`.bufferedReader().forEachLine { line ->
            val p = line.trim().split(' ')
            runCatching {
                when (p[0]) {
                    "m" -> motion(if (buttons != 0) MotionEvent.ACTION_MOVE else MotionEvent.ACTION_HOVER_MOVE, p[1].toFloat(), p[2].toFloat())
                    "d" -> press(p[1].toFloat(), p[2].toFloat(), p[3].toInt())
                    "u" -> release(p[1].toFloat(), p[2].toFloat(), p[3].toInt())
                    "s" -> motion(MotionEvent.ACTION_SCROLL, p[1].toFloat(), p[2].toFloat(), p[3].toFloat(), p[4].toFloat())
                    "k" -> key(p[1].toInt())
                    "kv" -> keyEvent(p[1].toInt(), p[2].toInt(), p[3].toInt())
                    "td" -> touch(MotionEvent.ACTION_DOWN, p[1].toFloat(), p[2].toFloat())
                    "tm" -> touch(MotionEvent.ACTION_MOVE, p[1].toFloat(), p[2].toFloat())
                    "tu" -> touch(MotionEvent.ACTION_UP, p[1].toFloat(), p[2].toFloat())
                }
            }.onFailure { System.err.println("fehler '$line': $it") }
        }
    }

    private fun motion(action: Int, x: Float, y: Float, h: Float = 0f, v: Float = 0f, actionButton: Int = 0) {
        val now = SystemClock.uptimeMillis()
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE }
        val coords = MotionEvent.PointerCoords().apply {
            this.x = x; this.y = y
            pressure = if (buttons != 0) 1f else 0f
            setAxisValue(MotionEvent.AXIS_HSCROLL, h)
            setAxisValue(MotionEvent.AXIS_VSCROLL, v)
        }
        val t0 = if (buttons != 0) downTime else now
        val e = MotionEvent.obtain(t0, now, action, 1, arrayOf(props), arrayOf(coords), 0, buttons, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
        if (actionButton != 0) setActionButton.invoke(e, actionButton)
        inject(e)
        e.recycle()
    }

    /** Ablauf wie bei einer echten Maus: DOWN, dann BUTTON_PRESS (scrcpy macht es genauso). */
    private fun press(x: Float, y: Float, btn: Int) {
        val first = buttons == 0
        buttons = buttons or btn
        if (first) { downTime = SystemClock.uptimeMillis(); motion(MotionEvent.ACTION_DOWN, x, y) }
        motion(MotionEvent.ACTION_BUTTON_PRESS, x, y, actionButton = btn)
    }

    private fun release(x: Float, y: Float, btn: Int) {
        if (buttons and btn == 0) return
        buttons = buttons and btn.inv()
        motion(MotionEvent.ACTION_BUTTON_RELEASE, x, y, actionButton = btn)
        if (buttons == 0) {
            // UP braucht noch den alten Zustand fuer pressure/downTime: kurz wieder setzen.
            val now = SystemClock.uptimeMillis()
            val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE }
            val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y }
            val e = MotionEvent.obtain(downTime, now, MotionEvent.ACTION_UP, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
            inject(e); e.recycle()
            motion(MotionEvent.ACTION_HOVER_MOVE, x, y)
        }
    }

    private var touchDownTime = 0L

    /**
     * Ein-Finger-Touch auf dem DeX-Display (Zwei-Finger-Wischen am Touchpad). Echte Touch-Ereignisse mit Fingertempo:
     * Apps erkennen Wischen und Schwung selbst (Instagram/TikTok rasten aufs naechste Video ein, Nutzerwunsch 09:45).
     */
    private fun touch(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) touchDownTime = now
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f }
        val e = MotionEvent.obtain(touchDownTime, now, action, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        inject(e)
        e.recycle()
    }

    /** Einzelner Tasten-Zustand mit Meta (Handy-Tastatur: Grossbuchstaben, Strg+V). */
    private fun keyEvent(action: Int, code: Int, meta: Int) {
        val now = SystemClock.uptimeMillis()
        inject(KeyEvent(now, now, action, code, 0, meta, -1, 0, 0, InputDevice.SOURCE_KEYBOARD))
    }

    private fun key(code: Int) {
        val now = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            inject(KeyEvent(now, now, action, code, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD))
        }
    }
}
