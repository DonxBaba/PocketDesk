package io.github.pocketdesk

data class DexTask(val id: Int, val pkg: String, val fullscreen: Boolean = false)

/**
 * Liest die Top-Level-Tasks eines Displays aus `dumpsys activity activities`.
 * Display-Abschnitt: "Display #<id> ..." bis zum naechsten "Display #".
 * Task-Zeile: "* Task\{hash #id type=standard A=uid:pkg U=0 ..."
 */
fun parseTasks(dump: String, displayId: Int): List<DexTask> {
    val out = LinkedHashMap<Int, DexTask>()
    var inDisplay = false
    val display = Regex("""Display #(\d+)""")
    // Nur Root-Tasks (genau 2 Leerzeichen eingerueckt): DeX-Fenster sind Root-Tasks. Tiefer verschachtelte
    // Tasks unter dem Home-Stapel sind unsichtbare HyperOS-Reste und gehoeren nicht in die Taskleiste.
    val task = Regex("""^  \* Task\{\w+ #(\d+) type=standard (?:A=\d+:([\w.]+)|I=([\w.]+)/)""")
    for (line in dump.lineSequence()) {
        display.find(line)?.let { inDisplay = it.groupValues[1].toInt() == displayId; return@let }
        if (!inDisplay) continue
        task.find(line)?.let {
            val id = it.groupValues[1].toInt()
            out.putIfAbsent(id, DexTask(id, it.groupValues[2].ifEmpty { it.groupValues[3] }, line.contains(" mode=fullscreen")))
        }
    }
    return out.values.toList()
}

/** "* Recent #n: Task{hash #id type=standard A=uid:pkg}" (dumpsys activity recents), nur normale Apps, je Paket die neueste. */
fun parseRecents(dump: String): List<DexTask> {
    val re = Regex("""Recent #\d+: Task\{\w+ #(\d+) type=standard (?:A=\d+:([\w.]+)|I=([\w.]+)/)""")
    return dump.lineSequence().mapNotNull { re.find(it) }.map { DexTask(it.groupValues[1].toInt(), it.groupValues[2].ifEmpty { it.groupValues[3] }) }
        .distinctBy { it.pkg }.toList()
}
