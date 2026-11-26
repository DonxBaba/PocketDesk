package io.github.pocketdesk

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskParserTest {
    @Test
    fun parsesOnlyRequestedDisplay() {
        // Zeilenformat aus echtem `dumpsys activity activities` (Redmi K80 Pro, Android 16)
        val dump = """
            Display #4 (activities from top to bottom):
              * Task{cc4ac01 #19520 type=standard A=10203:com.android.chrome U=0 visible=true visibleRequested=true mode=freeform translucent=false sz=1}
              * Task{7be6d74 #19518 type=home U=0 visible=true visibleRequested=true mode=fullscreen translucent=false sz=1}
                * Task{bb80855 #19519 type=home A=10172:com.mi.android.globallauncher nonResizable U=0 rootTaskId=19518 visible=true}
                  * Task{500c4e7 #19500 type=standard A=10502:com.example.video U=0 visible=false mode=fullscreen translucent=true sz=1}
            Display #0 (activities from top to bottom):
              * Task{178bb23 #19517 type=standard A=10383:io.github.pocketdesk U=0 visible=true mode=fullscreen sz=1}
              * Task{d097aa5 #19510 type=standard I=com.example.notes/.ui.MainActivity U=0 visible=false mode=fullscreen sz=1}
        """.trimIndent()
        assertEquals(listOf(DexTask(19520, "com.android.chrome")), parseTasks(dump, 4))
        assertEquals(listOf(DexTask(19517, "io.github.pocketdesk", true), DexTask(19510, "com.example.notes", true)), parseTasks(dump, 0))
    }

    @Test
    fun recentsNurNormaleAppsJePaketNeueste() {
        val dump = """
          * Recent #0: Task{5319f2c #19879 type=standard A=10383:io.github.pocketdesk}
          * Recent #1: Task{eac26d7 #2 type=home I=com.mi.android.globallauncher/com.miui.home.launcher.Launcher}
          * Recent #2: Task{3cc0369 #19855 type=standard A=10498:com.example.player}
          * Recent #5: Task{ceda6c8 #19846 type=standard A=10502:com.example.video}
          * Recent #6: Task{354b799 #19819 type=standard A=10502:com.example.video}
        """.trimIndent()
        assertEquals(
            listOf(DexTask(19879, "io.github.pocketdesk"), DexTask(19855, "com.example.player"), DexTask(19846, "com.example.video")),
            parseRecents(dump),
        )
    }
}
