package com.nasmusic.tv.data.prefs

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 音量平衡一次性迁移测试（方案 docs/archive/volume-balance-dev-plan.md §12.3.5 / §八）。
 *
 * 旧「响度归一」键在 roadmap DataStore（`roadmap_replay_gain_enabled`），
 * 新键在 AppPreferences 的 DataStore（`settings_volume_balance_*`）。
 * 四象限：旧 ON ⇒ 新 ON + 目标 -18 LUFS + 上限 24；旧 OFF / 未写 ⇒ OFF（默认）；
 * 幂等（migrated 标记同事务写，只迁一次）；已写过新值不被覆盖。
 *
 * AppPreferences 每用例独立 DataStore（internal 构造器）；RoadmapPreferences 单例跨用例共享
 * ⇒ 每个用例显式设定旧开关、@After 复位 false。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VolumeBalanceMigrationTest {

    private lateinit var prefs: AppPreferences
    private lateinit var roadmap: RoadmapPreferences
    private lateinit var prefsDir: File

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // 每条用例一个独占临时目录：NasMusicApp.onCreate 已开一枚 AppPreferences 单例在同一 DataStore 文件，
        // 直接 AppPreferences(context) 会撞 DataStore 多实例检查（同 VocalPitchSpeedPreviewCommitTest）。
        prefsDir = File(System.getProperty("java.io.tmpdir"), "nasmusictv-prefs-vbmig-${System.nanoTime()}")
        prefsDir.mkdirs()
        val isolatedContext = object : ContextWrapper(context) {
            override fun getFilesDir(): File = prefsDir
        }
        prefs = AppPreferences(isolatedContext)
        roadmap = RoadmapPreferences.getInstance(context)
    }

    @After
    fun tearDown() {
        runBlocking {
            setLegacyEnabled(false)
            settle()
        }
        prefsDir.deleteRecursively()
    }

    private suspend fun settle() = delay(30)

    /** 旧「响度归一」开关键（跨 DataStore，旧 setter 已随 v2.40.7 退场，测试直接写旧键）。 */
    private val keyLegacyEnabled = booleanPreferencesKey("roadmap_replay_gain_enabled")

    private suspend fun setLegacyEnabled(value: Boolean) {
        roadmap.dataStore.edit { it[keyLegacyEnabled] = value }
    }

    private val keyEnabled = booleanPreferencesKey("settings_volume_balance_enabled")
    private val keyTarget = intPreferencesKey("settings_volume_balance_target_lufs")
    private val keyMaxBoost = intPreferencesKey("settings_volume_balance_max_boost_db")
    private val keyMigrated = booleanPreferencesKey("settings_volume_balance_migrated")

    @Test
    fun `legacy replay gain on migrates to volume balance on with -18 lufs and cap 24`() = runBlocking {
        setLegacyEnabled(true); settle()

        prefs.migrateVolumeBalanceIfNeeded(); settle()

        assertTrue(prefs.volumeBalanceEnabled.first())
        assertEquals("旧 RG 参考口径 -18 LUFS", -18, prefs.volumeBalanceTargetLufs.first())
        assertEquals("新默认上限 24 dB", 24, prefs.volumeBalanceMaxBoostDb.first())

        // 实名键落盘校验（方案 §12.1 命名表）
        val raw = prefs.dataStoreData().first()
        assertEquals(true, raw[keyEnabled])
        assertEquals(-18, raw[keyTarget])
        assertEquals(24, raw[keyMaxBoost])
        assertEquals("迁移标记必须写入（幂等）", true, raw[keyMigrated])

        // 旧 key 保留不删（回退用）
        assertTrue(roadmap.replayGainEnabledFlow().first())
    }

    @Test
    fun `legacy replay gain off leaves volume balance off and writes no extra keys`() = runBlocking {
        setLegacyEnabled(false); settle()

        prefs.migrateVolumeBalanceIfNeeded(); settle()

        assertFalse(prefs.volumeBalanceEnabled.first())
        assertEquals(-16, prefs.volumeBalanceTargetLufs.first())
        assertEquals(24, prefs.volumeBalanceMaxBoostDb.first())

        val raw = prefs.dataStoreData().first()
        assertEquals("迁移标记照写", true, raw[keyMigrated])
        assertFalse("旧 key 非 ON 时不得写开关键（未写过保持未写过）", raw.contains(keyEnabled))
        assertFalse("旧 key 非 ON 时不得写目标响度键", raw.contains(keyTarget))
        assertFalse("旧 key 非 ON 时不得写最大提升键", raw.contains(keyMaxBoost))
    }

    @Test
    fun `migration is idempotent and runs only once`() = runBlocking {
        setLegacyEnabled(true); settle()
        prefs.migrateVolumeBalanceIfNeeded(); settle()
        assertTrue(prefs.volumeBalanceEnabled.first())
        assertEquals(-18, prefs.volumeBalanceTargetLufs.first())
        assertEquals(24, prefs.volumeBalanceMaxBoostDb.first())

        // 用户随后改成自定义值；旧 key 仍为 true、再次迁移也不得回滚
        prefs.setVolumeBalanceEnabled(false); settle()
        prefs.setVolumeBalanceTargetLufs(-14); settle()
        prefs.setVolumeBalanceMaxBoostDb(12); settle()

        prefs.migrateVolumeBalanceIfNeeded(); settle()
        prefs.migrateVolumeBalanceIfNeeded(); settle()

        assertFalse("已迁移后再次调用不得重新打开", prefs.volumeBalanceEnabled.first())
        assertEquals("已迁移后再次调用不得覆写目标响度", -14, prefs.volumeBalanceTargetLufs.first())
        assertEquals("已迁移后再次调用不得覆写最大提升", 12, prefs.volumeBalanceMaxBoostDb.first())
        assertEquals(true, prefs.dataStoreData().first()[keyMigrated])
    }

    @Test
    fun `already written new values are not overwritten even when legacy on`() = runBlocking {
        // 升级后（迁移尚未跑）本机已写过新值：显式关 + 自定义目标/上限
        prefs.setVolumeBalanceEnabled(false); settle()
        prefs.setVolumeBalanceTargetLufs(-14); settle()
        prefs.setVolumeBalanceMaxBoostDb(12); settle()

        setLegacyEnabled(true); settle()

        prefs.migrateVolumeBalanceIfNeeded(); settle()

        assertFalse("已显式写过开关键 ⇒ 迁移不得把它翻成 true", prefs.volumeBalanceEnabled.first())
        assertEquals("已写过目标响度 ⇒ 不得覆写为 -18", -14, prefs.volumeBalanceTargetLufs.first())
        assertEquals("已写过最大提升 ⇒ 不得覆写为 24", 12, prefs.volumeBalanceMaxBoostDb.first())
        assertEquals(true, prefs.dataStoreData().first()[keyMigrated])
    }

    @Test
    fun `already written on flag keeps custom target when legacy on`() = runBlocking {
        prefs.setVolumeBalanceEnabled(true); settle()
        prefs.setVolumeBalanceTargetLufs(-14); settle()
        setLegacyEnabled(true); settle()

        prefs.migrateVolumeBalanceIfNeeded(); settle()

        assertTrue(prefs.volumeBalanceEnabled.first())
        assertEquals("已写过新值时目标响度保持 -14", -14, prefs.volumeBalanceTargetLufs.first())
        assertEquals(24, prefs.volumeBalanceMaxBoostDb.first())
    }
}
