package io.github.pocketdesk

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log

/**
 * Nach dem Hochfahren den DeX-Dienst starten: er startet auch den Root-Server (dexserver.sh ensure) und meldet mDNS an.
 * Vorher lief nach einem Neustart nichts, bis die App geoeffnet wurde (Nutzerwunsch 10:20).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Log.i(TAG, "Autostart: ${i.action}")
        c.startForegroundService(Intent(c, DexService::class.java))
    }
}

/**
 * Kachel in den Schnelleinstellungen: mit DeX-Bildschirm oeffnet sie das Touchpad, ohne die Geraetesuche (Miracast).
 */
class DexTileService : TileService() {
    override fun onStartListening() {
        val t = qsTile ?: return
        val on = DexService.session != null
        t.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "PocketDesk"
        t.subtitle = if (on) "Touchpad" else "Verbinden"
        t.icon = Icon.createWithResource(this, R.drawable.ic_notification)
        t.updateTile()
    }

    override fun onClick() {
        val target = if (DexService.session != null) TouchpadActivity::class.java else CastActivity::class.java
        val pi = PendingIntent.getActivity(this, 0, Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        startActivityAndCollapse(pi)
    }
}

/**
 * Miracast automatisch neu verbinden: bricht die Verbindung ab (z. B. Tastendruck an der Fire-TV-Fernbedienung beendet
 * das Spiegeln), versucht der Dienst 5 Minuten lang alle 15 s, sich wieder mit dem zuletzt verbundenen Geraet zu
 * verbinden, sobald es wieder empfangsbereit ist. "Trennen" in der Geraetesuche schaltet das ab.
 */
object CastReconnect {
    private const val PREFS = "cast"
    @Volatile private var running = false

    fun remember(c: Context, mac: String) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("mac", mac).putBoolean("auto", true).apply()
    fun forget(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("auto", false).apply()

    fun start(c: Context) {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Nur gueltige MAC-Adressen in den Root-Befehl (Verteidigung in der Tiefe, auch wenn die Datei privat ist).
        val mac = p.getString("mac", null)?.takeIf { it.matches(Regex("[0-9a-f]{2}(:[0-9a-f]{2}){5}")) } ?: return
        if (!p.getBoolean("auto", false) || running) return
        running = true
        Thread {
            try {
                val end = System.currentTimeMillis() + 5 * 60_000
                while (System.currentTimeMillis() < end) {
                    if (DexService.session != null || !p.getBoolean("auto", false)) return@Thread
                    Log.i(TAG, "Miracast: versuche Neuverbindung mit $mac")
                    val out = Root.run("CLASSPATH=${c.applicationInfo.sourceDir} app_process / io.github.pocketdesk.CastMain cast $mac", 45).second
                    if (out.contains("zustand=2")) { Log.i(TAG, "Miracast: wieder verbunden"); return@Thread }
                    Thread.sleep(15_000)
                }
                Log.i(TAG, "Miracast: Neuverbindung aufgegeben")
            } finally { running = false }
        }.start()
    }
}

/**
 * Verbindung vom Handy aus trennen (Trennen-Knopf der Startseite). Miracast: Funkverbindung beenden, ohne
 * Neuverbindung. PC per USB: scrcpy-Server auf dem Handy beenden.
 * Blockierend, nicht auf dem Main-Thread.
 */
object DexDisconnect {
    fun run(c: Context) {
        val s = DexService.session ?: return
        if (s.miracast) {
            CastReconnect.forget(c)
            Root.run("CLASSPATH=${c.applicationInfo.sourceDir} app_process / io.github.pocketdesk.CastMain disconnect", 15)
            return
        }
        // PC per USB: scrcpy-Server auf dem Handy beenden (nur Prozesse mit scrcpy.Server in der Befehlszeile).
        Log.i(TAG, "trenne scrcpy " + Root.run("for p in \$(pidof app_process); do grep -q scrcpy.Server /proc/\$p/cmdline && kill \$p; done; echo ok"))
    }
}
