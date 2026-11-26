package io.github.pocketdesk

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DexService : Service() {
    companion object {
        @Volatile var status = "Dienst aus"
        /** Dichte des DeX-Desktops (wie TV-/Browser-Empfaenger, siehe dort). */
        const val DEX_DPI = 130
        /** Aktive Sitzung fuer das Touchpad (gleicher Prozess). */
        @Volatile var session: DexSession? = null
    }

    private val main = Handler(Looper.getMainLooper())
    private val densityFixed = HashSet<Int>()
    private lateinit var dm: DisplayManager

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) { main.post { sync() }; NavBarRepair.schedule() }
        override fun onDisplayRemoved(displayId: Int) { main.post { sync() }; NavBarRepair.schedule() }
        override fun onDisplayChanged(displayId: Int) {}
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        dm = getSystemService(DisplayManager::class.java)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("dex", "PocketDesk", NotificationManager.IMPORTANCE_LOW))
        startForeground(
            1,
            Notification.Builder(this, "dex").setContentTitle("PocketDesk").setContentText("Tippen öffnet das Touchpad")
                .setSmallIcon(R.drawable.ic_notification)
                .setContentIntent(android.app.PendingIntent.getActivity(this, 0, Intent(this, TouchpadActivity::class.java),
                    android.app.PendingIntent.FLAG_IMMUTABLE,
                    android.app.ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle())).build()
        )
        dm.registerDisplayListener(listener, main)
        Thread {
            SettingsGuard.ensureForce() // vor dem naechsten DeX-Display (siehe SettingsGuard)
            // Flyouts: Benachrichtigungszugriff und Nicht-stoeren-Recht per Root (idempotent).
            Log.i(TAG, "listener " + Root.run("cmd notification allow_listener $packageName/io.github.pocketdesk.DexNotificationListener"))
            Log.i(TAG, "dnd " + Root.run("cmd notification allow_dnd $packageName"))
            // HyperOS-Autostart (MIUI-Appop 10008) erlauben, sonst kommt BOOT_COMPLETED nicht an.
            Log.i(TAG, "autostart " + Root.run("appops set $packageName 10008 allow"))
        }.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        sync()
        return START_STICKY
    }

    private fun eligible(d: Display): Boolean {
        if (d.displayId == Display.DEFAULT_DISPLAY) return false
        val m = DisplayMetrics().also { d.getRealMetrics(it) }
        val open = d.name.contains("scrcpy", true) || d.flags and Display.FLAG_PRESENTATION != 0 ||
            d.flags and Display.FLAG_PRIVATE == 0
        return m.widthPixels >= 1280 && open
    }

    private fun sync() {
        // Neuestes Display gewinnt: eine frische kabellose Sitzung uebernimmt auch, wenn ein aelteres (z. B. PC-scrcpy) noch offen ist.
        val target = dm.displays.filter { eligible(it) }.maxByOrNull { it.displayId }
        val cur = session
        if (cur != null && (target == null || target.displayId != cur.displayId)) {
            cur.stop(); session = null
            if (target == null && cur.miracast) CastReconnect.start(this) // Verbindung abgebrochen: Neuverbindung versuchen
            status = "Kein Bildschirm verbunden"
        }
        if (session == null && target != null) {
            // Miracast-Displays kommen mit 320 dpi (alles doppelt so gross). Vorher auf 130 dpi wie die scrcpy-Sitzungen
            // stellen, dann neu abgleichen (DisplayInfo aktualisiert sich asynchron). Belegt 10:09: 1920x1080/320.
            val m = DisplayMetrics().also { target.getRealMetrics(it) }
            if (!target.name.contains("scrcpy", true) && m.densityDpi != DEX_DPI) {
                if (densityFixed.add(target.displayId)) {
                    Thread { Root.run("wm density $DEX_DPI -d ${target.displayId}"); main.postDelayed({ sync() }, 800) }.start()
                    status = "Stelle Miracast-Display auf $DEX_DPI dpi"
                    return
                }
            }
            // HyperOS setzt das Overlay-Recht bei jeder Neuinstallation auf "ignore" zurueck: selbst per Root erteilen.
            // canDrawOverlays meldet nach einer Neuinstallation true, obwohl der Appop auf "ignore" steht
            // (Fenster bleibt dann unsichtbar). Deshalb immer setzen.
            Root.run("appops set $packageName SYSTEM_ALERT_WINDOW allow")
            if (!Settings.canDrawOverlays(this)) { status = "Overlay-Recht fehlt"; Log.w(TAG, status); return }
            try {
                session = DexSession(this, target).also { it.start() }
                status = "Aktiv auf Display ${target.displayId} (${target.name})"
            } catch (e: Exception) {
                Log.e(TAG, "Start fehlgeschlagen", e)
                session?.stop(); session = null
                status = "Start fehlgeschlagen: ${e.message}"
            }
        } else if (session == null) status = "Warte auf Display"
        Log.i(TAG, status)
    }

    override fun onDestroy() {
        dm.unregisterDisplayListener(listener)
        Thread { SettingsGuard.releaseForce() }.start()
        session?.stop(); session = null
        status = "Dienst aus"
        super.onDestroy()
    }
}

class DexSession(val ctx: Context, display: Display) {
    val displayId = display.displayId
    /** Anzeigename des DeX-Bildschirms fuer die App (bei Miracast der Geraetename, bei USB "scrcpy"). */
    val displayName: String = display.name
    /** Miracast-Display (Android-WifiDisplay) statt scrcpy: fuer die automatische Neuverbindung. */
    val miracast = !display.name.contains("scrcpy", true)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val owner = ViewOwner()
    private val metrics = DisplayMetrics().also { display.getRealMetrics(it) }
    /** Taskleiste 25 % groesser als die uebrige Oberflaeche (Nutzerwunsch 09:52): Hoehe, Symbole und Schrift gemeinsam. */
    private val barScale = 1.25f
    private val barPx = (48 * metrics.density * barScale).toInt()
    private val wm: WindowManager
    private val windowCtx: Context = ctx.createDisplayContext(display)
        .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)

    /**
     * Die Taskleiste sitzt ueber der System-Navigationsleiste des Displays (belegt: 985 statt 1032 bei 1080 px).
     * Versuch 03:26: Mit NO_LIMITS + fitInsetsTypes=0 liegt sie ganz unten, aber das NavigationBar-Fenster von
     * SystemUI liegt ueber Overlays und schluckt dort alle Klicks. Darum zurueck auf "ueber der Navigationsleiste".
     */
    private val usableH: Int
    private val decor: Boolean

    init {
        // Navigationsleiste gibt es nur bei Displays mit Systemdekoration (verstecktes Flag 0x40,
        // FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS). Wireless-Sitzungen laufen ohne; die Insets melden trotzdem Platz.
        decor = display.flags and 0x40 != 0
        val nav = if (!decor) 0 else windowCtx.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
        usableH = metrics.heightPixels - nav - barPx
    }
    private var barView: View? = null
    private var barLp: WindowManager.LayoutParams? = null
    /** Menue-Reserve ueber der Leiste (Kontextmenue, siehe Ui.kt). */
    private val menuReservePx = (280 * metrics.density * barScale).toInt()
    /** Belegt 03:24: Auf dem virtuellen scrcpy-Display rendert HyperOS FLAG_BLUR_BEHIND nicht, daher immer Fallback-Deckkraft. */
    val blurOk: Boolean = false
    private var drawerView: View? = null
    val pointer by lazy { DexPointer(ctx, wm, windowCtx, metrics, displayId) }
    // Fuer die Benachrichtigungs-Hinweise (Toasts.kt): gleiches Fenster-Umfeld wie Leiste und Flyouts.
    internal val toastWm get() = wm
    internal val toastCtx get() = windowCtx
    internal val toastOwner get() = owner
    private val icons = HashMap<String, androidx.compose.ui.graphics.ImageBitmap?>()
    private val pinned: List<String>

    var tasks by mutableStateOf<List<DexTask>>(emptyList())
    var apps by mutableStateOf<List<AppEntry>>(emptyList())
    var menuItem by mutableStateOf<BarItem?>(null)
    var menuX by mutableStateOf(0f)

    class BarItem(val pkg: String, val task: DexTask?, val recent: DexTask? = null)

    init {
        wm = windowCtx.getSystemService(WindowManager::class.java)
        val pm = ctx.packageManager
        fun first(vararg c: String) = c.firstOrNull { pm.getLaunchIntentForPackage(it) != null }
        pinned = listOfNotNull(
            first("com.android.chrome"),
            first("com.android.settings"),
            first("com.google.android.documentsui", "com.android.documentsui", "com.mi.android.globalFileexplorer")
        )
    }

    fun start() {
        scope.launch(Dispatchers.IO) {
            // Overlay-Appop: nach Neuinstallation "ignore" -> Fenster unsichtbar; Aenderung wirkt live.
            Log.i(TAG, "overlay " + Root.run("appops set ${ctx.packageName} SYSTEM_ALERT_WINDOW allow; appops get ${ctx.packageName} SYSTEM_ALERT_WINDOW"))
            SettingsGuard.applyFreeform(ctx)
            Log.i(TAG, Root.run("CLASSPATH=${ctx.applicationInfo.sourceDir} app_process / io.github.pocketdesk.ImeMain $displayId").toString())
            // Wallpaper als Vollbild-Task ganz unten: nur starten, wenn noch keins da ist. Laufen schon Fenster
            // (z. B. nach Neustart der Shell), danach alle von unten nach oben wieder nach vorn holen.
            val existing = parseTasks(Root.run("dumpsys activity activities | grep -E 'Display #|\\* Task\\{'", 6).second, displayId)
            if (existing.none { it.pkg == ctx.packageName }) {
                Log.i(TAG, "desktop " + Root.run("am start --display $displayId --windowingMode 1 -n ${ctx.packageName}/.DesktopActivity"))
                existing.reversed().forEach { task("focus", it.id) }
            }
        }
        scope.launch(Dispatchers.IO) { apps = loadApps() }
        val bar = ComposeView(windowCtx).apply { owner.attach(this); setContent {
            val d = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density * barScale, d.fontScale)
            ) { Taskbar(this@DexSession) }
        } }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, barPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
            // Ohne Navigationsleiste (Wireless) ganz nach unten; die gemeldeten Insets sind dort leer reserviert.
            if (!decor) fitInsetsTypes = 0
        }
        // Hover am Fenster der Leiste: Eintritt zeigt, Austritt versteckt (false: Compose bekommt die Ereignisse weiter).
        bar.setOnHoverListener { _, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_HOVER_ENTER, android.view.MotionEvent.ACTION_HOVER_MOVE -> { barHovered = true; showBar() }
                android.view.MotionEvent.ACTION_HOVER_EXIT -> { barHovered = false; scheduleHideBar() }
            }
            false
        }
        // Klick/Tippen auf den versteckten 4-px-Streifen zeigt die Leiste ebenfalls (Fernbedienung, Maus ohne Hover).
        bar.setOnTouchListener { _, e ->
            if (!barShown && e.actionMasked == android.view.MotionEvent.ACTION_DOWN) { showBar(); scheduleHideBar(3000); true } else false
        }
        wm.addView(bar, lp)
        barView = bar
        barLp = lp
        scheduleHideBar(3000)
        scope.launch {
            while (isActive) {
                val dump = withContext(Dispatchers.IO) { Root.run("dumpsys activity activities | grep -E 'Display #|\\* Task\\{'", 6).second }
                val all = parseTasks(dump, displayId)
                desktopTaskId = all.firstOrNull { it.pkg == ctx.packageName }?.id
                tasks = all.filter { it.pkg != ctx.packageName } // Desktop-Hintergrund nicht in der Taskleiste
                // Zuletzt genutzte Apps vom Handy (laufen noch, z. B. nach einem Display-Wechsel aufs Handy gewandert).
                val rec = withContext(Dispatchers.IO) { Root.run("dumpsys activity recents | grep 'Recent #'", 6).second }
                recent = parseRecents(rec).filter { r -> r.pkg != ctx.packageName && tasks.none { it.pkg == r.pkg } }.take(6)
                delay(2000)
            }
        }
    }

    /** Fenster waechst fuer das Kontextmenue nach oben, die Leiste bleibt unten bei 48. */
    private var barMenuOpen = false
    fun setBarExpanded(open: Boolean) { barMenuOpen = open; if (open) showBar() else applyBarHeight() }

    // ---- Ausblendende Taskleiste (Nutzerwunsch 08:50): Vollbild-Apps sollen nicht dauerhaft unter der Leiste liegen.
    // Versteckt schrumpft das Fenster auf einen 4-px-Streifen am unteren Rand; Zeiger dort (Hover) holt sie zurueck.
    var barShown by mutableStateOf(true)
        private set
    private val revealPx = 4
    private val hideRunnable = Runnable { if (!keepBar()) { barShown = false; applyBarHeight() } }
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private var barHovered = false
    private fun keepBar() = barHovered || barMenuOpen || drawerView != null || flyoutView != null

    private fun applyBarHeight() {
        val v = barView ?: return
        val lp = barLp ?: return
        val h = if (!barShown) revealPx else if (barMenuOpen) barPx + menuReservePx else barPx
        if (lp.height == h) return
        lp.height = h
        try { wm.updateViewLayout(v, lp) } catch (e: Exception) { Log.w(TAG, "bar layout", e) }
    }

    fun showBar() {
        mainHandler.removeCallbacks(hideRunnable)
        if (!barShown) barShown = true
        applyBarHeight()
    }

    fun scheduleHideBar(ms: Long = 800) {
        mainHandler.removeCallbacks(hideRunnable)
        mainHandler.postDelayed(hideRunnable, ms)
    }

    fun stop() {
        mainHandler.removeCallbacks(hideRunnable)
        scope.cancel()
        pointer.stop()
        closeDrawer()
        closeFlyout()
        barView?.let { try { wm.removeViewImmediate(it) } catch (e: Exception) { Log.w(TAG, "remove bar", e) } }
        barView = null
        owner.destroy()
        // Nicht abbrechbar: Settings muessen zurueck, auch wenn der Dienst endet.
        Thread { SettingsGuard.restoreFreeform(ctx) }.start()
    }

    private fun loadApps(): List<AppEntry> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != ctx.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm).toImage(96)) }
            .sortedBy { it.label.lowercase() }
    }

    fun iconOf(pkg: String) = icons.getOrPut(pkg) {
        try { ctx.packageManager.getApplicationIcon(pkg).toImage(96) } catch (e: Exception) { null }
    }

    /** Zuletzt genutzte Apps, die nicht auf dem DeX-Display laufen (Taskleiste zeigt sie ohne Laufpunkt). */
    var recent by mutableStateOf<List<DexTask>>(emptyList())

    fun barItems(): List<BarItem> {
        val run = tasks
        val rec = recent
        val items = pinned.map { p -> BarItem(p, run.firstOrNull { it.pkg == p }, rec.firstOrNull { it.pkg == p }) }
        val extra = run.filter { t -> t.pkg !in pinned }.distinctBy { it.pkg }.map { BarItem(it.pkg, it) }
        val other = rec.filter { r -> r.pkg !in pinned && extra.none { it.pkg == r.pkg } }.map { BarItem(it.pkg, null, it) }
        return items + extra + other
    }

    /** Laufende App: Fenster nur nach vorn holen (wie DeX, kein Neustart/Resize). Sonst neu starten. */
    fun onBarClick(item: BarItem) {
        val t = item.task
        val r = item.recent
        when {
            t != null -> focus(t.id)
            // Laufende App vom Handy (mit ihrem Zustand) auf das DeX-Display holen, im Vollbild. Belegt 10:12 mit YouTube.
            r != null -> scope.launch(Dispatchers.IO) {
                val res = Root.run("am display move-stack ${r.id} $displayId")
                Log.i(TAG, "hole ${r.pkg} (${r.id}) -> $res")
                if (res.first != 0) Launcher.launch(ctx, r.pkg, displayId, null, true) else { task("mode", r.id, "1"); focus(r.id) }
            }
            else -> launchApp(item.pkg, true)
        }
    }

    fun launchApp(pkg: String, newWindow: Boolean = true) {
        closeDrawer()
        // Apps starten im Vollbild (Nutzerwunsch 08:05): Freeform-Fenster bekommen auf HyperOS eine 140 px hohe
        // Griffleiste und starten klein. Einrasten (snap) wandelt bei Bedarf in ein Fenster.
        scope.launch(Dispatchers.IO) { Launcher.launch(ctx, pkg, displayId, null, newWindow) }
    }

    /** 0 = links, 1 = rechts, 2 = Vollflaeche ueber der Taskleiste. */
    fun snap(t: DexTask, mode: Int) {
        val w = metrics.widthPixels
        val b = when (mode) { 0 -> listOf(0, 0, w / 2, usableH); 1 -> listOf(w / 2, 0, w, usableH); else -> listOf(0, 0, w, usableH) }
        menuItem = null
        scope.launch(Dispatchers.IO) {
            if (mode == 2) {
                // Maximieren = echtes Vollbild (ohne HyperOS-Griffleiste).
                Log.i(TAG, "max ${task("mode", t.id, "1")}")
                return@launch
            }
            // Vollbild-Apps nicht halbieren: Der Wechsel Vollbild -> Fenster (WindowContainerTransaction oder Neustart
            // mit Injector) ergibt auf HyperOS immer ein Mini-Fenster mit Skalierung 0.7 (belegt 08:10). Lieber nichts tun.
            if (t.fullscreen) { Log.i(TAG, "snap uebersprungen: ${t.pkg} ist Vollbild"); return@launch }
            Log.i(TAG, "resize ${Root.run("am task resize ${t.id} ${b.joinToString(" ")}")}")
            // Chromium-Browser zeichnen nach einer spaeteren Groessenaenderung auf HyperOS nur noch den Hintergrund,
            // bis eine Konfigurationsaenderung kommt (belegt 04:26: DPI +1 und zurueck stellt das Bild wieder her).
            if (t.pkg in CHROMIUM) {
                delay(600)
                val dpi = metrics.densityDpi
                Root.run("wm density ${dpi + 1} -d $displayId; sleep 0.4; wm density $dpi -d $displayId")
            }
        }
    }

    private val CHROMIUM = setOf("com.android.chrome", "com.chrome.beta", "com.brave.browser", "com.microsoft.emmx",
        "com.sec.android.app.sbrowser", "com.opera.browser", "com.vivaldi.browser", "com.kiwibrowser.browser")

    /** Schliesst nur dieses Fenster (Task entfernen); die App wird nicht beendet. */
    fun close(t: DexTask) {
        menuItem = null
        scope.launch(Dispatchers.IO) { Log.i(TAG, "close ${task("remove", t.id)}") }
    }

    private var desktopTaskId: Int? = null

    private fun task(cmd: String, id: Int, extra: String = "") =
        Root.run("CLASSPATH=${ctx.applicationInfo.sourceDir} app_process / io.github.pocketdesk.TaskMain $cmd $id $extra")

    private fun focus(id: Int) { scope.launch(Dispatchers.IO) { task("focus", id) } }

    /** DeX-Tastenkuerzel, vom DexServer abgefangen und per Broadcast geliefert. tasks[0] = oberstes Fenster. */
    fun shortcut(key: String) {
        val top = tasks.firstOrNull()
        when (key) {
            "apps" -> toggleDrawer()
            "snap_left" -> top?.let { snap(it, 0) }
            "snap_right" -> top?.let { snap(it, 1) }
            "max" -> top?.let { snap(it, 2) }
            // Desktop zeigen (Home-Knopf, Win+D): alle App-Fenster per WindowContainerTransaction nach hinten
            // (hinter die Desktop-Task). Ein erneuter Start der Desktop-Activity half nicht: sie ist nicht beruehrbar,
            // Klicks gingen dann an die verdeckte App.
            "desktop" -> { closeDrawer(); closeFlyout(); val all = tasks; scope.launch(Dispatchers.IO) { all.forEach { task("back", it.id) } } }
            "alt_tab" -> tasks.getOrNull(1)?.let { focus(it.id) }
            "close" -> top?.let { close(it) }
        }
        Log.i(TAG, "Kuerzel $key")
    }

    // ---- Flyouts (Benachrichtigungen, Quick-Settings, Kalender): immer nur eins, eigenes Fenster ueber der Leiste.
    var flyout by mutableStateOf<Flyout?>(null)
    private var flyoutView: View? = null

    fun toggleFlyout(f: Flyout) { if (flyout == f) closeFlyout() else openFlyout(f) }

    private fun openFlyout(f: Flyout) {
        closeDrawer(); menuItem = null
        flyout = f
        if (flyoutView != null) return
        val v = ComposeView(windowCtx).apply { owner.attach(this); setContent { Flyouts(this@DexSession) } }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, usableH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, // sonst schluckt das fokussierbare Fenster auch die Klicks auf die Taskleiste
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP }
        try { wm.addView(v, lp); flyoutView = v; pointer.raise(); showBar() } catch (e: Exception) { Log.e(TAG, "flyout add", e); flyout = null }
    }

    fun closeFlyout() {
        flyout = null
        flyoutView?.let { try { wm.removeViewImmediate(it) } catch (e: Exception) { Log.w(TAG, "remove flyout", e) } }
        flyoutView = null
        scheduleHideBar(1500)
    }

    /** PNG in /sdcard/Pictures/Screenshots; die SurfaceFlinger-ID des juengsten virtuellen Displays ist das DeX-Display. */
    fun screenshot() {
        closeFlyout()
        scope.launch(Dispatchers.IO) {
            delay(250) // Flyout ist weg, bevor aufgenommen wird
            val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES).path + "/Screenshots"
            val f = "$dir/PocketDesk_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date()) + ".png"
            val r = Root.run(
                "mkdir -p '$dir'; " +
                    "id=$(dumpsys SurfaceFlinger --display-id | sed -n 's/^Display \\([0-9]*\\) (Virtual display).*/\\1/p' | tail -1); " +
                    "screencap -d \$id -p '$f' && echo '$f'"
            )
            Log.i(TAG, "screenshot $r")
        }
    }

    /** MainActivity auf dem DeX-Display (gleicher Start wie jede App: scale 1.0). */
    fun openSettings() {
        closeFlyout()
        val b = Launcher.nextBounds(metrics.widthPixels, usableH, (40 * metrics.density).toInt())
        scope.launch(Dispatchers.IO) { Launcher.launch(ctx, ctx.packageName, displayId, b, true) }
    }

    /** Desktop beenden = Verbindung trennen (Miracast oder PC per USB). */
    fun endDex() {
        closeFlyout()
        scope.launch(Dispatchers.IO) { DexDisconnect.run(ctx) }
    }

    fun toggleDrawer() { if (drawerView != null) closeDrawer() else openDrawer() }

    private fun openDrawer() {
        closeFlyout()
        val v = ComposeView(windowCtx).apply { owner.attach(this); setContent { Drawer(this@DexSession) } }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, usableH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, // sonst schluckt die Liste die Klicks auf die Taskleiste (belegt 08:46)
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP } // ohne BLUR_BEHIND: der Blur deckt das ganze Display ab und verwischt die Taskleiste (belegt 08:44)
        try { wm.addView(v, lp); drawerView = v; pointer.raise(); showBar() } catch (e: Exception) { Log.e(TAG, "drawer add", e) }
    }

    fun closeDrawer() {
        drawerView?.let { try { wm.removeViewImmediate(it) } catch (e: Exception) { Log.w(TAG, "remove drawer", e) } }
        drawerView = null
        scheduleHideBar(1500)
    }
}
