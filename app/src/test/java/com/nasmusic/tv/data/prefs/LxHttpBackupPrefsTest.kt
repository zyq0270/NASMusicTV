package com.nasmusic.tv.data.prefs

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import com.nasmusic.tv.data.model.AppSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8：备份导出/恢复必须携带 `httpApiEnabled`（HTTP API 源开关）。
 *
 * 此前恢复方向漏写 keyLxHttpEnabled ⇒ 用户换机/恢复备份后开关静默丢失。
 * 契约：
 * - 新备份往返后值不变（导出顶层显式携带 + 恢复写回）；
 * - 旧版备份没有该字段（BackupData.httpApiEnabled == null）⇒ 恢复**不动本机**：
 *   不失败、也不把用户已打开的开关清回默认 false。
 *
 * ⚠️ 2026-12-09 更名（方案 §9.7）：字段 lxHttpEnabled → httpApiEnabled；
 *    旧备份 JSON 缺新字段 ⇒ 同样留 null ⇒ 「缺键不清零」行为不变。
 *    类名保留（历史名），断言里的常量/键名已全部同步。
 *
 * 照 [LocalMusicPrefsTest] 的既有写法（settle() / sdk 34）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LxHttpBackupPrefsTest {

    private lateinit var prefs: AppPreferences

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        prefs = AppPreferences(context)
    }

    private suspend fun settle() = delay(30)

    private suspend fun httpApiEnabled(): Boolean = prefs.appSettings.first().httpApiEnabled

    /** 新备份往返：导出携带真实值，导入原样恢复。 */
    @Test
    fun `备份往返后 httpApiEnabled 不变`() = runBlocking {
        prefs.setHttpApiEnabled(true); settle()
        val exported = prefs.exportBackupData()

        // 前置自证：翻转本机值，证明导入确实恢复了导出时的快照
        prefs.setHttpApiEnabled(false); settle()
        assertFalse(httpApiEnabled())

        prefs.importBackupData(exported); settle()
        assertTrue(
            "export → import 往返后应恢复导出时的 true —— 丢失该字段会让 HTTP API 源静默关闭",
            httpApiEnabled()
        )
    }

    /** 恢复显式 false 的新备份：写回 false（导出值是权威，不得被忽略）。 */
    @Test
    fun `新备份显式 false 原样恢复`() = runBlocking {
        prefs.setHttpApiEnabled(true); settle()
        prefs.importBackupData(prefs.exportBackupData().copy(httpApiEnabled = false)); settle()
        assertFalse("备份显式携带 false 时必须原样恢复", httpApiEnabled())
    }

    /** 旧版备份缺该字段（null）⇒ 不动本机：已打开的开关不被清零，也不抛异常。 */
    @Test
    fun `旧备份缺键不清零本机开关`() = runBlocking {
        prefs.setHttpApiEnabled(true); settle()

        // 旧版备份的 JSON 没有 httpApiEnabled 字段 ⇒ 反序列化留 null
        val legacyJson = """{"coverFilterEnabled":true}"""
        val legacy = backupGson.fromJson(legacyJson, AppPreferences.BackupData::class.java)

        // 不抛异常就是通过一半
        prefs.importBackupData(legacy); settle()

        assertTrue("旧备份缺键 ⇒ 本机已打开的开关必须保持 true（不得清零）", httpApiEnabled())
    }

    /** AppSettings 无参构造兜底：Gson 反序列化老备份的 appSettings 不因该字段出问题。 */
    @Test
    fun `AppSettings 无参构造的 httpApiEnabled 为默认 false`() {
        assertFalse(AppSettings().httpApiEnabled)
    }

    private companion object {
        val backupGson = Gson()
    }
}
