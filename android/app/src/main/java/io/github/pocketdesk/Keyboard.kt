package io.github.pocketdesk

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Handy-Tastatur fuer den DeX-Bildschirm (Nutzerwunsch 10:20): Auf dem DeX-Display ist die Bildschirmtastatur aus,
 * ohne Hardware-Tastatur konnte man dort nicht tippen. Jede Aenderung im Feld wird als Tastendruck an das fokussierte
 * Feld auf dem DeX-Display geschickt (Diff: Loeschen = Entf-Tasten, Neues = Zeichen). Zeichen ohne Taste (Emoji usw.)
 * gehen ueber die Zwischenablage + Strg+V.
 */
class KeyboardActivity : Activity() {
    private val pointer get() = DexService.session?.pointer
    private var last = ""

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (DexService.session == null) { android.widget.Toast.makeText(this, "Kein Bildschirm verbunden", android.widget.Toast.LENGTH_SHORT).show(); finish(); return }
        @Suppress("DEPRECATION") run { window.navigationBarColor = 0xFF101217.toInt(); window.statusBarColor = 0xFF101217.toInt() }
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val d = resources.displayMetrics.density
        val field = EditText(this).apply {
            setTextColor(Color.WHITE); setHintTextColor(0x66FFFFFF); textSize = 18f
            hint = "Tippen – erscheint sofort auf dem TV"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, _, _ -> key(KeyEvent.KEYCODE_ENTER); clearField(); true }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, c: Int, x: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, c: Int, x: Int) {}
                override fun afterTextChanged(s: Editable?) { sendDiff(s?.toString().orEmpty()) }
            })
        }
        fun btn(t: String, f: () -> Unit) = Button(this).apply {
            text = t; isAllCaps = false; setTextColor(Color.WHITE); setBackgroundColor(0xFF2A2D34.toInt()); textSize = 13f
            setOnClickListener { f() }
        }
        val lp = LinearLayout.LayoutParams(0, (52 * d).toInt(), 1f).apply { setMargins((4 * d).toInt(), 0, (4 * d).toInt(), 0) }
        val bar = LinearLayout(this).apply {
            addView(btn("⌫") { key(KeyEvent.KEYCODE_DEL); if (last.isNotEmpty()) { last = last.dropLast(1); typer.reset(last); field.setText(last); field.setSelection(last.length) } }, lp)
            addView(btn("Leertaste") { field.append(" ") }, lp)
            addView(btn("Enter") { key(KeyEvent.KEYCODE_ENTER); clearField() }, lp)
            addView(btn("Fertig") { finish() }, lp)
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF101217.toInt())
            setPadding((16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt(), (16 * d).toInt())
            setOnApplyWindowInsetsListener { v, ins ->
                val bars = ins.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.ime())
                v.setPadding((16 * d).toInt(), (16 * d).toInt() + bars.top, (16 * d).toInt(), (16 * d).toInt() + bars.bottom)
                ins
            }
            addView(TextView(context).apply {
                text = "Tastatur für den großen Bildschirm"; setTextColor(Color.WHITE); textSize = 20f; gravity = Gravity.START
            })
            addView(TextView(context).apply {
                text = "Vorher auf dem TV ins Eingabefeld klicken. Enter schickt ab und leert das Feld hier."
                setTextColor(0x99FFFFFF.toInt()); textSize = 13f
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (6 * d).toInt(); bottomMargin = (12 * d).toInt() })
            addView(field, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (12 * d).toInt() })
        })
        field.requestFocus()
    }

    private fun clearField() { last = ""; typer.reset(); (currentFocus as? EditText)?.setText("") }

    private fun key(code: Int) = typer.key(code)

    private val typer by lazy { DexTyper(this) }
    private fun sendDiff(now: String) { typer.sendDiff(now); last = now }

    override fun onResume() { super.onResume(); DexService.session?.pointer?.start() }
    override fun onPause() { super.onPause(); DexService.session?.pointer?.stop() }
}

/**
 * Tippt Text-Aenderungen eines Handy-Eingabefelds in das fokussierte Feld des DeX-Displays (Tastaturseite und
 * eingeblendete Tastatur im Touchpad). Diff: gemeinsamen Anfang behalten, Rest loeschen, Neues tippen (deckt
 * Autokorrektur und Vorschlaege ab). Zeichen ohne Taste (Emoji usw.) ueber Zwischenablage + Strg+V.
 */
class DexTyper(private val ctx: android.content.Context) {
    private val kcm by lazy { KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD) }
    private val pointer get() = DexService.session?.pointer
    private var last = ""

    fun reset(text: String = "") { last = text }

    fun key(code: Int) { pointer?.keyEvent(KeyEvent.ACTION_DOWN, code, 0); pointer?.keyEvent(KeyEvent.ACTION_UP, code, 0) }

    fun sendDiff(now: String) {
        val old = last
        last = now
        var p = 0
        while (p < old.length && p < now.length && old[p] == now[p]) p++
        repeat(old.length - p) { key(KeyEvent.KEYCODE_DEL) }
        val add = now.substring(p)
        if (add.isEmpty()) return
        val events = kcm.getEvents(add.toCharArray())
        if (events != null) {
            for (e in events) pointer?.keyEvent(e.action, e.keyCode, e.metaState)
        } else {
            ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("PocketDesk", add))
            val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
            pointer?.keyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_V, ctrl); pointer?.keyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_V, ctrl)
        }
    }
}
