package io.github.pocketdesk

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.os.IBinder

/**
 * Laeuft als Root per `CLASSPATH=<apk> app_process / io.github.pocketdesk.LaunchMain ...` (wie tools/probe/LaunchProbe.java).
 * Ein normaler startActivity der App verwirft HyperOS-freeFormScale und Bounds (belegt: scale 0.7, Standard-Bounds).
 * Args: <pkg/cls> <displayId> <l> <t> <r> <b> <newWindow 0|1>
 */
object LaunchMain {
    @JvmStatic
    fun main(a: Array<String>) {
        val cn = ComponentName.unflattenFromString(a[0])!!
        val displayId = a[1].toInt()
        if (a[2] == "full") { startFull(cn, displayId, a[6] == "1"); return }
        val want = Rect(a[2].toInt(), a[3].toInt(), a[4].toInt(), a[5].toInt())
        // HyperOS verwirft Querformat-Startbounds (w > h) und erzwingt dann Handy-Hochformat mit scale 0.7.
        // Darum im Hochformat starten (h >= w) und danach per `am task resize` auf die Wunsch-Bounds ziehen;
        // scale 1.0 bleibt dabei erhalten (belegt 2026-11-26 mit Calculator, Galerie, Chrome).
        val landscape = want.width() > want.height()
        val start = if (landscape) Rect(want.left, want.top, want.left + want.height(), want.bottom) else want
        val before = if (landscape) tasksOf(cn.packageName, displayId) else emptyList()
        val o = ActivityOptions.makeBasic()
        o.setLaunchDisplayId(displayId)
        o.setLaunchBounds(start)
        ActivityOptions::class.java.getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType).invoke(o, 5)
        try {
            val inj = ActivityOptions::class.java.getMethod("getActivityOptionsInjector").invoke(o)!!
            inj.javaClass.getMethod("setFreeformScale", Float::class.javaPrimitiveType).invoke(inj, 1.0f)
            inj.javaClass.getMethod("setNormalFreeForm", Boolean::class.javaPrimitiveType).invoke(inj, true)
        } catch (e: Throwable) {
            System.err.println("Start ohne Injector: $e")
        }
        var flags = Intent.FLAG_ACTIVITY_NEW_TASK
        if (a[6] == "1") flags = flags or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
        // Bewusst OHNE CATEGORY_LAUNCHER: damit behandelt HyperOS den Start wie einen Launcher-Start und
        // ersetzt Bounds/scale durch Handy-Hochformat mit 0.7 (belegt 2026-11-26).
        val i = Intent(Intent.ACTION_MAIN).setComponent(cn).addFlags(flags)

        val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "activity") as IBinder
        val am = Class.forName("android.app.IActivityManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
        val startMethod = am.javaClass.methods.first { it.name == "startActivityAsUserWithFeature" }
        val args = arrayOfNulls<Any>(startMethod.parameterTypes.size)
        // caller, callingPackage, callingFeatureId, intent, resolvedType, resultTo, resultWho,
        // requestCode, flags, profilerInfo, bOptions, userId
        args[1] = "com.android.shell"
        args[3] = i
        args[7] = 0
        args[8] = 0
        args[10] = o.toBundle().also { b -> if (System.getenv("RDX_DEBUG") != null) b.keySet().forEach { println("bundle $it=${b.get(it)}") } }
        args[11] = 0
        println("result=" + startMethod.invoke(am, *args))
        if (!landscape) return
        // Neuen Task suchen (bei Wiederverwendung den obersten der App) und auf die Wunsch-Bounds ziehen.
        repeat(20) {
            Thread.sleep(100)
            val now = tasksOf(cn.packageName, displayId)
            val t = now.firstOrNull { it !in before } ?: now.firstOrNull().takeIf { a[6] == "0" }
            if (t != null) {
                // Zu frueher Resize (~100 ms, waehrend der Start-Transition) laesst HyperOS auf 0.7 zurueckfallen.
                Thread.sleep(800)
                println("resize=" + sh("am task resize $t ${want.left} ${want.top} ${want.right} ${want.bottom}"))
                return
            }
        }
        System.err.println("Task nicht gefunden, Hochformat bleibt")
    }

    /** Start im echten Vollbild (Fenstermodus 1) auf dem DeX-Display. */
    private fun startFull(cn: ComponentName, displayId: Int, newWindow: Boolean) {
        val o = ActivityOptions.makeBasic()
        o.setLaunchDisplayId(displayId)
        ActivityOptions::class.java.getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType).invoke(o, 1)
        var flags = Intent.FLAG_ACTIVITY_NEW_TASK
        if (newWindow) flags = flags or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
        println("result=" + start(Intent(Intent.ACTION_MAIN).setComponent(cn).addFlags(flags), o.toBundle()))
    }

    private fun start(i: Intent, opts: android.os.Bundle): Any? {
        val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "activity") as IBinder
        val am = Class.forName("android.app.IActivityManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
        val m = am.javaClass.methods.first { it.name == "startActivityAsUserWithFeature" }
        val args = arrayOfNulls<Any>(m.parameterTypes.size)
        args[1] = "com.android.shell"; args[3] = i; args[7] = 0; args[8] = 0; args[10] = opts; args[11] = 0
        return m.invoke(am, *args)
    }

    private fun tasksOf(pkg: String, displayId: Int): List<Int> =
        parseTasks(sh("dumpsys activity activities"), displayId).filter { it.pkg == pkg }.map { it.id }

    private fun sh(cmd: String): String {
        val p = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        return out.trim()
    }
}
