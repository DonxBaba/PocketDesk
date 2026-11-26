package io.github.pocketdesk

import android.os.IBinder

/**
 * Laeuft als Root per `CLASSPATH=<apk> app_process / io.github.pocketdesk.ImeMain <displayId>`.
 * Setzt die IME-Policy des DeX-Displays auf HIDE (2): keine Bildschirmtastatur auf dem Monitor,
 * Eingabe kommt von der Hardware-Tastatur. FALLBACK (1) ignoriert HyperOS (belegt 2026-11-26).
 */
object ImeMain {
    @JvmStatic
    fun main(a: Array<String>) {
        val b = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "window") as IBinder
        val wm = Class.forName("android.view.IWindowManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, b)!!
        val id = a[0].toInt()
        wm.javaClass.getMethod("setDisplayImePolicy", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).invoke(wm, id, 2)
        println("imePolicy=" + wm.javaClass.getMethod("getDisplayImePolicy", Int::class.javaPrimitiveType).invoke(wm, id))
    }
}
