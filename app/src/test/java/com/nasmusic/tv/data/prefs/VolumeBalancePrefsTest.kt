package com.nasmusic.tv.data.prefs

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import com.nasmusic.tv.data.model.LoudnessCacheStats
import com.nasmusic.tv.data.model.LoudnessEntry
import com.nasmusic.tv.data.model.ReplayGainInfo
import com.nasmusic.tv.data.model.ReplayGainSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 音量平衡偏好层 + 响度缓存测试（方案 docs/archive/volume-balance-dev-plan.md §八 / §12.3）。
 *
 * 覆盖：默认值（OFF / -16 LUFS / 24 dB）；DataStore 实名键读写往返与钳制；
 * `BackupData` 导出/导入含新字段（旧备份缺字段不动本机）；响度缓存不进备份；
 * 缓存 FIFO 上限 5000（第 5001 条淘汰 addedAt 最旧，重播不刷新）；
 * `volumeBalanceLoudnessStatsFlow()` 空 (0,0) / 2 条 count=2 且 bytes>0 /
 * `clearVolumeBalanceLoudness()` 回 (0,0) 且 `roadmap_replay_gain_map` 不动。
 *
 * 照 [LocalMusicPrefsTest] 写法：AppPreferences 走 internal 构造器（每用例独立 DataStore 文件）；
 * RoadmapPreferences 是单例 DataStore（跨用例共享）⇒ @Before/@After 清响度缓存保证隔离。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VolumeBalancePrefsTest {

    private lateinit var prefs: AppPreferences
    private lateinit var roadmap: RoadmapPreferences
    private lateinit var prefsDir: File

    @Before
    fun setup() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            // 每条用例一个独占临时目录：NasMusicApp.onCreate 的 AppPreferences 单例开在同一 DataStore 文件，
            // 直接 AppPreferences(context) 会撞 DataStore 多实例检查（同 VocalPitchSpeedPreviewCommitTest）。
            prefsDir = File(System.getProperty("java.io.tmpdir"), "nasmusictv-prefs-vb-${System.nanoTime()}")
            prefsDir.mkdirs()
            val isolatedContext = object : ContextWrapper(context) {
                override fun getFilesDir(): File = prefsDir
            }
            prefs = AppPreferences(isolatedContext)
            roadmap = RoadmapPreferences.getInstance(context)
            roadmap.clearVolumeBalanceLoudness()
            settle()
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            roadmap.clearVolumeBalanceLoudness()
            settle()
        }
        prefsDir.deleteRecursively()
    }

    private suspend fun settle() = delay(30)

    // ── ① 默认值 ────────────────────────────────────────────────────────────

    @Test
    fun `defaults are off -16 lufs and 24 db boost limit`() = runBlocking {
        assertFalse(prefs.volumeBalanceEnabled.first())
        assertEquals(-16, prefs.volumeBalanceTargetLufs.first())
        assertEquals(24, prefs.volumeBalanceMaxBoostDb.first())
        // PlayerPrefs 门面暴露同一组 Flow
        assertEquals(false, prefs.player.volumeBalanceEnabled.first())
        assertEquals(-16, prefs.player.volumeBalanceTargetLufs.first())
        assertEquals(24, prefs.player.volumeBalanceMaxBoostDb.first())
    }

    // ── ② DataStore 读写往返 + 实名键 ──────────────────────────────────────

    @Test
    fun `settings round trip through datastore and player facade`() = runBlocking {
        prefs.setVolumeBalanceEnabled(true); settle()
        prefs.setVolumeBalanceTargetLufs(-20); settle()
        prefs.setVolumeBalanceMaxBoostDb(6); settle()

        assertTrue(prefs.volumeBalanceEnabled.first())
        assertEquals(-20, prefs.volumeBalanceTargetLufs.first())
        assertEquals(6, prefs.volumeBalanceMaxBoostDb.first())

        val raw = prefs.dataStoreData().first()
        assertEquals(true, raw[booleanPreferencesKey("settings_volume_balance_enabled")])
        assertEquals(-20, raw[intPreferencesKey("settings_volume_balance_target_lufs")])
        assertEquals(6, raw[intPreferencesKey("settings_volume_balance_max_boost_db")])

        // PlayerPrefs 门面 setter 写的是同一组键
        prefs.player.setVolumeBalanceEnabled(false); settle()
        prefs.player.setVolumeBalanceTargetLufs(-14); settle()
        prefs.player.setVolumeBalanceMaxBoostDb(12); settle()

        assertFalse(prefs.volumeBalanceEnabled.first())
        assertEquals(-14, prefs.volumeBalanceTargetLufs.first())
        assertEquals(12, prefs.volumeBalanceMaxBoostDb.first())
        val rawAfter = prefs.dataStoreData().first()
        assertEquals(false, rawAfter[booleanPreferencesKey("settings_volume_balance_enabled")])
        assertEquals(-14, rawAfter[intPreferencesKey("settings_volume_balance_target_lufs")])
        assertEquals(12, rawAfter[intPreferencesKey("settings_volume_balance_max_boost_db")])
    }

    @Test
    fun `target lufs and max boost are clamped on write and on read`() = runBlocking {
        prefs.setVolumeBalanceTargetLufs(-30); settle()
        assertEquals(-23, prefs.volumeBalanceTargetLufs.first())
        assertEquals(-23, prefs.dataStoreData().first()[intPreferencesKey("settings_volume_balance_target_lufs")])

        prefs.setVolumeBalanceTargetLufs(0); settle()
        assertEquals(-12, prefs.volumeBalanceTargetLufs.first())
        assertEquals(-12, prefs.dataStoreData().first()[intPreferencesKey("settings_volume_balance_target_lufs")])

        prefs.setVolumeBalanceMaxBoostDb(99); settle()
        assertEquals(24, prefs.volumeBalanceMaxBoostDb.first())
        assertEquals(24, prefs.dataStoreData().first()[intPreferencesKey("settings_volume_balance_max_boost_db")])

        prefs.setVolumeBalanceMaxBoostDb(-5); settle()
        assertEquals(0, prefs.volumeBalanceMaxBoostDb.first())
        assertEquals(0, prefs.dataStoreData().first()[intPreferencesKey("settings_volume_balance_max_boost_db")])
    }

    // ── ③ 备份导出/导入 ────────────────────────────────────────────────────

    @Test
    fun `backup export and import carry the three volume balance fields`() = runBlocking {
        prefs.setVolumeBalanceEnabled(true); settle()
        prefs.setVolumeBalanceTargetLufs(-20); settle()
        prefs.setVolumeBalanceMaxBoostDb(6); settle()

        val exported = prefs.exportBackupData()
        assertEquals(true, exported.volumeBalanceEnabled)
        assertEquals(-20, exported.volumeBalanceTargetLufs)
        assertEquals(6, exported.volumeBalanceMaxBoostDb)

        // Gson 往返（备份文件写的就是 JSON）
        val json = Gson().toJson(exported)
        val parsed = Gson().fromJson(json, AppPreferences.BackupData::class.java)
        assertEquals(true, parsed.volumeBalanceEnabled)
        assertEquals(-20, parsed.volumeBalanceTargetLufs)
        assertEquals(6, parsed.volumeBalanceMaxBoostDb)

        // 翻转本机值，证明导入确实恢复了导出快照
        prefs.setVolumeBalanceEnabled(false); settle()
        prefs.setVolumeBalanceTargetLufs(-12); settle()
        prefs.setVolumeBalanceMaxBoostDb(12); settle()

        prefs.importBackupData(parsed); settle()
        assertTrue(prefs.volumeBalanceEnabled.first())
        assertEquals(-20, prefs.volumeBalanceTargetLufs.first())
        assertEquals(6, prefs.volumeBalanceMaxBoostDb.first())
    }

    @Test
    fun `backup export writes effective values even when keys were never written`() = runBlocking {
        val exported = prefs.exportBackupData()
        assertEquals(false, exported.volumeBalanceEnabled)
        assertEquals(-16, exported.volumeBalanceTargetLufs)
        assertEquals(24, exported.volumeBalanceMaxBoostDb)
    }

    @Test
    fun `old backup missing volume balance fields leaves local values untouched`() = runBlocking {
        prefs.setVolumeBalanceEnabled(true); settle()
        prefs.setVolumeBalanceTargetLufs(-20); settle()
        prefs.setVolumeBalanceMaxBoostDb(6); settle()

        // 旧版备份 JSON 没有这三个字段 ⇒ Gson 反序列化留 null
        val legacy = Gson().fromJson("""{"coverFilterEnabled":true}""", AppPreferences.BackupData::class.java)
        assertNull(legacy.volumeBalanceEnabled)
        assertNull(legacy.volumeBalanceTargetLufs)
        assertNull(legacy.volumeBalanceMaxBoostDb)

        prefs.importBackupData(legacy); settle()

        assertTrue("旧备份缺字段 ⇒ 本机开关必须保持 true", prefs.volumeBalanceEnabled.first())
        assertEquals("旧备份缺字段 ⇒ 本机目标响度不动", -20, prefs.volumeBalanceTargetLufs.first())
        assertEquals("旧备份缺字段 ⇒ 本机最大提升不动", 6, prefs.volumeBalanceMaxBoostDb.first())
    }

    @Test
    fun `import coerces out of range backup values back into legal domain`() = runBlocking {
        val base = prefs.exportBackupData()

        prefs.importBackupData(
            base.copy(volumeBalanceEnabled = false, volumeBalanceTargetLufs = 0, volumeBalanceMaxBoostDb = 999)
        ); settle()
        assertFalse(prefs.volumeBalanceEnabled.first())
        assertEquals(-12, prefs.volumeBalanceTargetLufs.first())
        assertEquals(24, prefs.volumeBalanceMaxBoostDb.first())

        prefs.importBackupData(
            base.copy(volumeBalanceEnabled = true, volumeBalanceTargetLufs = -999, volumeBalanceMaxBoostDb = -5)
        ); settle()
        assertTrue(prefs.volumeBalanceEnabled.first())
        assertEquals(-23, prefs.volumeBalanceTargetLufs.first())
        assertEquals(0, prefs.volumeBalanceMaxBoostDb.first())
    }

    @Test
    fun `loudness cache is not exported in backup`() = runBlocking {
        roadmap.putLoudness(
            "cache-only-key-xyz",
            LoudnessEntry(lufs = -15.5f, peakDb = -0.2f, algoVer = 1, addedAt = 42L)
        ); settle()

        val json = Gson().toJson(prefs.exportBackupData())
        assertFalse("响度缓存不进备份", json.contains("cache-only-key-xyz"))
        assertFalse("BackupData 不应有响度缓存字段", json.contains("loudness"))
    }

    // ── ④ 响度缓存：读写往返 / 统计 / 清除 ─────────────────────────────────

    @Test
    fun `loudness stats empty two entries then clear leaves replay gain map untouched`() = runBlocking {
        assertEquals("空缓存概况必须是 (0, 0)", LoudnessCacheStats(0, 0L), roadmap.volumeBalanceLoudnessStatsFlow().first())

        roadmap.putReplayGain("rg-keep-key", ReplayGainInfo(dB = -6f, source = ReplayGainSource.TAG_ID3)); settle()

        roadmap.putLoudness(
            "s1",
            LoudnessEntry(lufs = -14.5f, peakDb = -0.3f, algoVer = 1, addedAt = 100L)
        ); settle()
        roadmap.putLoudness(
            "s2",
            LoudnessEntry(lufs = -9.2f, peakDb = null, algoVer = 1, addedAt = 200L, failed = true)
        ); settle()

        val stats = roadmap.volumeBalanceLoudnessStatsFlow().first()
        assertEquals(2, stats.count)
        assertTrue("bytes 必须 > 0（JSON 的 UTF-8 字节数）", stats.bytes > 0L)

        val map = roadmap.volumeBalanceLoudnessFlow().first()
        assertEquals(2, map.size)
        val first = map.getValue("s1")
        assertEquals(-14.5f, first.lufs, 1e-4f)
        assertEquals(-0.3f, first.peakDb!!, 1e-4f)
        assertEquals(1, first.algoVer)
        assertEquals(100L, first.addedAt)
        assertFalse(first.failed)
        val second = map.getValue("s2")
        assertEquals(-9.2f, second.lufs, 1e-4f)
        assertNull(second.peakDb)
        assertTrue(second.failed)

        roadmap.clearVolumeBalanceLoudness(); settle()

        assertEquals("清除后概况必须回到 (0, 0)", LoudnessCacheStats(0, 0L), roadmap.volumeBalanceLoudnessStatsFlow().first())
        assertTrue("清除后响度 map 为空", roadmap.volumeBalanceLoudnessFlow().first().isEmpty())
        assertNotNull(
            "清除响度缓存不得动 L1 标签 map（roadmap_replay_gain_map）",
            roadmap.replayGainMapFlow().first()["rg-keep-key"]
        )
    }

    @Test
    fun `loudness cache caps at 5000 and evicts oldest addedAt without refresh on replay`() = runBlocking {
        val max = RoadmapPreferences.LOUDNESS_CACHE_MAX
        assertEquals(5000, max)

        for (i in 0 until max) {
            roadmap.putLoudness(
                "k$i",
                LoudnessEntry(algoVer = 1, addedAt = 1_000L + i)
            )
            // 5000 次连续写同一 DataStore 文件：每 1000 次让出 30 ms（沿用 settle 写法，规避 Windows rename 竞态）
            if (i % 1000 == 999) settle()
        }

        // 重播/命中（读取）不刷新顺序：FIFO 按 addedAt，不是 LRU
        val before = roadmap.volumeBalanceLoudnessFlow().first()
        assertEquals(max, before.size)
        assertEquals(max, roadmap.volumeBalanceLoudnessStatsFlow().first().count)
        assertNotNull(before["k0"])

        roadmap.putLoudness("k$max", LoudnessEntry(algoVer = 1, addedAt = 9_999L)); settle()

        val after = roadmap.volumeBalanceLoudnessFlow().first()
        assertEquals("上限必须是 5000 首", max, after.size)
        assertNull("第 5001 条写入必须淘汰 addedAt 最旧的 k0", after["k0"])
        assertNotNull("次旧条目应保留", after["k1"])
        assertNotNull("新写入条目必须在", after["k$max"])
        assertEquals(max, roadmap.volumeBalanceLoudnessStatsFlow().first().count)
    }
}
