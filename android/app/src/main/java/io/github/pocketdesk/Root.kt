package io.github.pocketdesk

import android.content.Context
import android.util.Log
import java.util.concurrent.TimeUnit

const val TAG = "PocketDesk"

/** su -c ueber ProcessBuilder. Blockierend, nie auf dem Main-Thread aufrufen. */
object Root {
    fun run(cmd: String, timeoutSec: Long = 8): Pair<Int, String> = try {
        val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
        // Ausgabe parallel lesen, sonst blockiert der Prozess bei vollem Pipe-Puffer (dumpsys).
        var out = ""
        // runCatching: nach destroyForcibly wirft read(); ungefangen beendet das die ganze Shell.
        val reader = Thread { runCatching { out = p.inputStream.bufferedReader().readText().trim() } }.also { it.start() }
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            Log.w(TAG, "su timeout: $cmd")
            -1 to "timeout"
        } else {
            reader.join(2000)
            p.exitValue() to out
        }
    } catch (e: Exception) {
        Log.w(TAG, "su failed: $cmd", e)
        -2 to (e.message ?: "su failed")
    }
}

/**
 * Sichert und setzt die beiden Freeform-Schalter, schreibt sie beim Ende zurueck.
 * "null" im Snapshot heisst: Wert war nicht gesetzt, also beim Zurueckschreiben "settings delete".
 * Der Snapshot wird nur geschrieben, wenn keiner aussteht (Absturz mitten im DeX darf die Basis nicht ueberschreiben).
 */
object SettingsGuard {
    private const val FREEFORM = "enable_freeform_support"
    private const val FORCE = "force_desktop_mode_on_external_displays"

    private fun prefs(c: Context) = c.getSharedPreferences("guard", Context.MODE_PRIVATE)

    private fun get(key: String) = Root.run("settings get global $key").second.ifEmpty { "null" }

    private fun set(key: String, v: String) {
        val cmd = if (v == "null") "settings delete global $key" else "settings put global $key $v"
        Log.i(TAG, "$cmd -> ${Root.run(cmd)}")
    }

    private fun snapshot(c: Context, key: String) {
        val p = prefs(c)
        if (!p.contains("prev_$key")) p.edit().putString("prev_$key", get(key)).commit()
    }

    private fun restore(c: Context, key: String) {
        val p = prefs(c)
        val prev = p.getString("prev_$key", null) ?: return
        set(key, prev)
        p.edit().remove("prev_$key").commit()
    }

    /**
     * FORCE bleibt AUS (Werkszustand 0). Mit FORCE=1 wird die HyperOS-Navigationsleiste auf dem DeX-Display grau und
     * deckend; mit 0 ist sie transparent (Wallpaper sichtbar, belegt 04:13/04:28). Das leere Chrome nach dem Snappen
     * hing NICHT an FORCE (04:22 widerlegt), sondern wird per DPI-Anstoss in DexSession.snap behoben.
     */
    fun ensureForce() { set(FORCE, "0") }

    fun releaseForce() { set(FORCE, "0") }

    fun applyFreeform(c: Context) {
        snapshot(c, FREEFORM)
        prefs(c).edit().remove("prev_$FORCE").commit() // alter Sicherungswert aus frueheren Versionen
        set(FREEFORM, "1"); ensureForce()
    }

    /** Werkszustand: Schalter war nie gesetzt. Kein Snapshot mehr, weil ein frueherer Lauf schon "1" gesichert haben kann. */
    fun restoreFreeform(c: Context) {
        prefs(c).edit().remove("prev_$FREEFORM").commit()
        set(FREEFORM, "null")
    }
}

/**
 * HyperOS-SystemUI vertauscht beim Anlegen/Entfernen von Zweitdisplays manchmal die Navigationsleisten: Die Leiste des
 * Handys laeuft dann als "NavigationBar<id>" eines (alten) DeX-Displays, und Android blendet dort "Letzte Apps" aus
 * (belegt 26.11. 08:30 und 09:55). Reparatur ohne SystemUI-Neustart: Navigationsart kurz auf Gesten und zurueck.
 * Nur bei 3-Tasten-Navigation und nur, wenn die Leiste wirklich bloss 2 Knopfbereiche meldet.
 */
object NavBarRepair {
    private val pending = java.util.concurrent.atomic.AtomicBoolean(false)

    fun schedule() {
        if (!pending.compareAndSet(false, true)) return
        Thread {
            try {
                Thread.sleep(4000) // SystemUI erst fertig umbauen lassen
                if (Root.run("settings get secure navigation_mode").second.trim() != "0") return@Thread
                if (Root.run("settings get global force_fsg_nav_bar").second.trim() != "0") return@Thread
                val region = Root.run("dumpsys activity service com.android.systemui/.SystemUIService | grep -m1 mActiveNavBarRegion", 10).second
                val buttons = Regex("""\(\d+,\d+,\d+,\d+\)""").findAll(region).count()
                if (buttons != 2) return@Thread
                android.util.Log.i(TAG, "Navigationsleiste ohne 'Letzte Apps' erkannt: baue neu auf")
                Root.run("settings put global force_fsg_nav_bar 1"); Thread.sleep(4000); Root.run("settings put global force_fsg_nav_bar 0")
            } finally { pending.set(false) }
        }.start()
    }
}
