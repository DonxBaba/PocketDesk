package io.github.pocketdesk

import android.os.IBinder

/**
 * Root-Werkzeug fuer Fenster-Aktionen: `CLASSPATH=<apk> app_process / io.github.pocketdesk.TaskMain focus|remove|mode <taskId> [mode]`.
 * focus: Task nach vorn (Alt+Tab, Win+D). remove: nur dieses Fenster schliessen (Alt+F4), die App laeuft woanders weiter.
 */
object TaskMain {
    @JvmStatic
    fun main(a: Array<String>) {
        val b = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "activity_task") as IBinder
        val atm = Class.forName("android.app.IActivityTaskManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, b)!!
        val id = a[1].toInt()
        when (a[0]) {
            "focus" -> atm.javaClass.getMethod("setFocusedTask", Int::class.javaPrimitiveType).invoke(atm, id)
            "remove" -> println("removed=" + atm.javaClass.getMethod("removeTask", Int::class.javaPrimitiveType).invoke(atm, id))
            // mode <id> <1|5>: Vollbild bzw. Fenster. setTaskWindowingMode gibt es in Android 16 nicht mehr
            // (belegt 08:07), darum wie SystemUI per WindowContainerTransaction ueber den WindowOrganizerController.
            // back <id>: Task ans Ende des Stapels (Desktop zeigen).
            "back" -> {
                val gt = atm.javaClass.methods.first { it.name == "getTasks" }
                val args = gt.parameterTypes.map { t -> if (t == Boolean::class.javaPrimitiveType) false else if (t == Int::class.javaPrimitiveType) -1 else null }.toMutableList()
                args[0] = 200
                val info = (gt.invoke(atm, *args.toTypedArray()) as List<*>).firstOrNull { it!!.javaClass.getField("taskId").getInt(it) == id }
                    ?: error("Task $id nicht gefunden")
                val token = info.javaClass.getField("token").get(info)
                val wct = Class.forName("android.window.WindowContainerTransaction").getConstructor().newInstance()
                wct.javaClass.getMethod("reorder", Class.forName("android.window.WindowContainerToken"), Boolean::class.javaPrimitiveType).invoke(wct, token, false)
                val woc = atm.javaClass.getMethod("getWindowOrganizerController").invoke(atm)!!
                woc.javaClass.getMethod("applyTransaction", wct.javaClass).invoke(woc, wct)
                println("back=$id")
            }
            "mode" -> {
                val gt = atm.javaClass.methods.first { it.name == "getTasks" }
                val args = gt.parameterTypes.map { t -> if (t == Boolean::class.javaPrimitiveType) false else if (t == Int::class.javaPrimitiveType) -1 else null }.toMutableList()
                args[0] = 200 // maxNum
                val info = (gt.invoke(atm, *args.toTypedArray()) as List<*>).firstOrNull {
                    it!!.javaClass.getField("taskId").getInt(it) == id
                } ?: error("Task $id nicht gefunden")
                val token = info.javaClass.getField("token").get(info)
                val wct = Class.forName("android.window.WindowContainerTransaction").getConstructor().newInstance()
                val tokCls = Class.forName("android.window.WindowContainerToken")
                val mode = a[2].toInt()
                wct.javaClass.getMethod("setWindowingMode", tokCls, Int::class.javaPrimitiveType).invoke(wct, token, mode)
                // Vollbild: alte Freeform-Bounds loeschen, sonst bleibt das Fenster in alter Groesse.
                // Vollbild: Bounds setzen (a[3..6] = l t r b, z. B. bis zur Taskleiste) oder alte Freeform-Bounds loeschen.
                if (mode == 1) {
                    val r = if (a.size >= 7) android.graphics.Rect(a[3].toInt(), a[4].toInt(), a[5].toInt(), a[6].toInt()) else android.graphics.Rect()
                    wct.javaClass.getMethod("setBounds", tokCls, android.graphics.Rect::class.java).invoke(wct, token, r)
                }
                val woc = atm.javaClass.getMethod("getWindowOrganizerController").invoke(atm)!!
                woc.javaClass.getMethod("applyTransaction", wct.javaClass).invoke(woc, wct)
                println("mode=$mode")
            }
        }
    }
}
