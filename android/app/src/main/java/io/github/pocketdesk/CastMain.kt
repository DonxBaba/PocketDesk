package io.github.pocketdesk

/**
 * Miracast ohne App auf dem Endgeraet: Root-Werkzeug fuer das Android-WifiDisplay (HyperOS nutzt es, belegt 10:05).
 * Beim Verbinden legt Android ein eigenes Display an; die Shell zeigt darauf den DeX-Desktop statt des Handy-Bildes.
 * Aufruf: CLASSPATH=<apk> app_process / io.github.pocketdesk.CastMain scan|connect <mac>|disconnect|status
 * scan: sucht ~8 s und gibt "verfuegbar <mac> <name>" je Geraet aus.
 */
object CastMain {
    @JvmStatic
    fun main(a: Array<String>) {
        val dmg = Class.forName("android.hardware.display.DisplayManagerGlobal").getMethod("getInstance").invoke(null)!!
        fun call(name: String, vararg args: Any) =
            dmg.javaClass.methods.first { it.name == name && it.parameterTypes.size == args.size }.invoke(dmg, *args)
        // Die Suche verlangt einen angemeldeten Display-Beobachter des Prozesses ("has not registered an
        // IDisplayManagerCallback", belegt 10:01): leeren DisplayListener ueber DisplayManagerGlobal anmelden.
        android.os.Looper.prepareMainLooper()
        val listener = object : android.hardware.display.DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) {}
            override fun onDisplayRemoved(id: Int) {}
            override fun onDisplayChanged(id: Int) {}
        }
        val reg = dmg.javaClass.methods.first { it.name == "registerDisplayListener" && it.parameterTypes.firstOrNull() == android.hardware.display.DisplayManager.DisplayListener::class.java }
        reg.invoke(dmg, *reg.parameterTypes.map { t ->
            when (t) {
                android.hardware.display.DisplayManager.DisplayListener::class.java -> listener
                android.os.Handler::class.java -> android.os.Handler(android.os.Looper.getMainLooper())
                Long::class.javaPrimitiveType -> 7L
                Int::class.javaPrimitiveType -> 7
                String::class.java -> "com.android.shell"
                else -> null
            }
        }.toTypedArray())
        when (a.getOrNull(0)) {
            "scan" -> {
                call("startWifiDisplayScan")
                Thread.sleep((a.getOrNull(1)?.toLongOrNull() ?: 8) * 1000)
                print(status(call("getWifiDisplayStatus")!!))
                call("stopWifiDisplayScan")
            }
            "connect" -> { call("connectWifiDisplay", a[1]); println("verbinde ${a[1]}") }
            // cast <mac>: suchen, bis das Geraet verfuegbar ist, dann im selben Prozess verbinden und auf "verbunden"
            // (activeDisplayState 2) warten. Getrennt aufgerufen blieb connect wirkungslos (belegt 10:09).
            "cast" -> {
                call("startWifiDisplayScan")
                var connecting = false
                for (i in 0 until 60) {
                    Thread.sleep(500)
                    val st = call("getWifiDisplayStatus")!!
                    val state = st.javaClass.getMethod("getActiveDisplayState").invoke(st) as Int
                    if (state == 2) { println("verbunden"); break }
                    if (!connecting && status(st).lines().any { it.startsWith("verfuegbar ${a[1]}") }) {
                        call("connectWifiDisplay", a[1]); connecting = true; println("verbinde ${a[1]}")
                    }
                }
                call("stopWifiDisplayScan")
                print(status(call("getWifiDisplayStatus")!!))
            }
            "disconnect" -> { call("disconnectWifiDisplay"); println("getrennt") }
            else -> print(status(call("getWifiDisplayStatus")!!))
        }
    }

    /** Geraeteliste aus WifiDisplayStatus (verstecktes API, per Reflection). */
    private fun status(st: Any): String {
        val sb = StringBuilder()
        val active = st.javaClass.getMethod("getActiveDisplay").invoke(st)
        val state = st.javaClass.getMethod("getActiveDisplayState").invoke(st)
        sb.append("aktiv=").append(active?.let { addr(it) } ?: "-").append(" zustand=").append(state).append('\n')
        @Suppress("UNCHECKED_CAST")
        val list = st.javaClass.getMethod("getDisplays").invoke(st) as Array<Any>
        for (d in list) {
            val ok = d.javaClass.getMethod("isAvailable").invoke(d) as Boolean
            sb.append(if (ok) "verfuegbar " else "nicht-da ").append(addr(d)).append(' ')
                .append(d.javaClass.getMethod("getFriendlyDisplayName").invoke(d)).append('\n')
        }
        return sb.toString()
    }

    private fun addr(d: Any) = d.javaClass.getMethod("getDeviceAddress").invoke(d) as String
}
