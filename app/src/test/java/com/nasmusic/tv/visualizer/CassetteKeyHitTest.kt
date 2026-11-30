package com.nasmusic.tv.visualizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * E56 验收 V7：手机点击必须按**落点**命中走带键，与遥控器焦点框解耦。
 *
 * 回归背景：舞台旧写法无条件调用 `focusedAction()`（默认 PLAY），
 * 于是点「上一曲 / 下一曲」实际执行的是 PLAY/PAUSE。
 */
class CassetteKeyHitTest {

    @Test
    fun `五个键中心各自命中对应动作`() {
        val expected = listOf(
            TransportAction.PREV, TransportAction.PLAY, TransportAction.PAUSE,
            TransportAction.STOP, TransportAction.NEXT
        )
        for (i in expected.indices) {
            assertEquals(
                "键 $i 命中错误", expected[i],
                CassetteKeyHit.actionAtDesign(CassetteKeyHit.CENTERS[i], 810f)
            )
        }
    }

    @Test
    fun `点击结果只由落点决定 与默认焦点在 PLAY 无关`() {
        // 焦点默认在 PLAY（索引 1），但点首尾两键必须得到 PREV / NEXT。
        assertEquals(TransportAction.PREV, CassetteKeyHit.actionAtDesign(250f, 810f))
        assertEquals(TransportAction.NEXT, CassetteKeyHit.actionAtDesign(730f, 810f))
    }

    @Test
    fun `按键外与键间隙不命中`() {
        assertNull("上方空白不应命中", CassetteKeyHit.actionAtDesign(250f, 700f))
        assertNull("下方空白不应命中", CassetteKeyHit.actionAtDesign(250f, 900f))
        assertNull("两键间隙不应命中", CassetteKeyHit.actionAtDesign(310f, 810f))
        assertNull("最左键外侧不应命中", CassetteKeyHit.actionAtDesign(60f, 810f))
    }

    @Test
    fun `命中框边界闭区间`() {
        val c = CassetteKeyHit.CENTERS[0]
        assertEquals(TransportAction.PREV,
            CassetteKeyHit.actionAtDesign(c - CassetteKeyHit.HALF_W, CassetteKeyHit.Y_TOP))
        assertEquals(TransportAction.PREV,
            CassetteKeyHit.actionAtDesign(c + CassetteKeyHit.HALF_W, CassetteKeyHit.Y_BOTTOM))
    }

    @Test
    fun `舞台点击按落点派发 不再用焦点动作`() {
        var dir: File? = File(System.getProperty("user.dir"))
        var found: File? = null
        repeat(6) {
            val candidate = File(dir, "app/src/main/java/com/nasmusic/tv/ui/components")
            if (candidate.isDirectory) {
                found = candidate
                return@repeat
            }
            dir = dir?.parentFile ?: return@repeat
        }
        val file = File(found ?: error("找不到 ui/components 源码目录"), "VisualizerStage.kt")
        assertTrue("找不到舞台源码：${file.absolutePath}", file.isFile)
        val s = file.readText(Charsets.UTF_8)
        assertTrue("舞台点击必须按落点调用 actionAtCanvas",
            s.contains("?.actionAtCanvas(pos.x, pos.y)"))
        // 焦点动作只允许出现在遥控器确认键分支；点击块内必须已移除（去注释后判定）。
        val code = s.lines()
            .filterNot { it.trimStart().startsWith("*") }
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
        val tapAt = code.indexOf("detectTapGestures(")
        assertTrue("找不到点击 detector", tapAt >= 0)
        val tapBlock = code.substring(tapAt, minOf(tapAt + 500, code.length))
        assertFalse("点击块不得再调用 focusedAction()", tapBlock.contains("focusedAction()"))
    }
}
