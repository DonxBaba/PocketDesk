package io.github.pocketdesk

import android.content.Context
import android.graphics.Rect
import android.util.Log

/** App-Start mit HyperOS-freeFormScale 1.0: Root startet LaunchMain (siehe dort). Blockierend, nicht auf dem Main-Thread. */
object Launcher {
    private var cascade = 0

    /** Neues Fenster kaskadiert, ca. 60 % der nutzbaren Flaeche. */
    fun nextBounds(w: Int, usableH: Int, step: Int): Rect {
        val bw = w * 6 / 10
        val bh = usableH * 6 / 10
        val off = (cascade++ % 6) * step
        val l = (w - bw) / 2 - 3 * step + off
        val t = (usableH - bh) / 2 - 3 * step + off
        return Rect(l, t, l + bw, t + bh)
    }

    /** b == null: Start im Vollbild. */
    fun launch(c: Context, pkg: String, displayId: Int, b: Rect?, newWindow: Boolean) {
        val cn = c.packageManager.getLaunchIntentForPackage(pkg)?.component ?: return
        val r = Root.run(
            "CLASSPATH=${c.applicationInfo.sourceDir} app_process / io.github.pocketdesk.LaunchMain " +
                "'${cn.flattenToString()}' $displayId ${b?.let { "${it.left} ${it.top} ${it.right} ${it.bottom}" } ?: "full 0 0 0"} ${if (newWindow) 1 else 0}",
            15
        )
        Log.i(TAG, "launch $pkg -> $r")
    }
}
