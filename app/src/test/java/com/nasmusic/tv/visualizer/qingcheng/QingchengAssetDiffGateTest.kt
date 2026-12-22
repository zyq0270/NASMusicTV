package com.nasmusic.tv.visualizer.qingcheng

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * E60「雨后青城山」资源差异门禁（方案 §7.2-⑰ / 裁决 ⑬）。
 *
 * `docs/archive/mountain-climb/` 是**冻结对照基准**，改造只落在 `app/src/main/assets/qingcheng/`。
 * 两个目录**有意不一致** —— 但差异必须恰好落在方案允许的清单内：
 *
 * - 修改的既有文件 ⊆ §7.1 的改造清单（其中 `drizzle.js` / `showers.js` 是 ⑥ 的 gain 注入）；
 * - 新增文件 ⊆ 3 个（host.js / spectrum.js / showcase.css）；
 * - 缺失文件 ⊆ 7 个排除项（6 个音源 + footsteps.js）；
 * - 冻结基准 `docs/archive/mountain-climb/` 未被改动（git 工作树洁净）。
 */
class QingchengAssetDiffGateTest {

    private fun repoRoot(): File? {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "docs/archive/mountain-climb").isDirectory &&
                File(dir, "app/src/main/assets/qingcheng").isDirectory
            ) return dir
            dir = dir.parentFile
        }
        return null
    }

    private fun walk(root: File, skipDir: String? = null): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        root.walkTopDown().forEach { f ->
            if (!f.isFile) return@forEach
            val rel = f.relativeTo(root).invariantSeparatorsPath
            if (skipDir != null && rel.startsWith("$skipDir/")) return@forEach
            if (rel == "README.md") return@forEach
            out[rel] = sha256(f)
        }
        return out
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = ins.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private val ALLOWED_MODIFIED = setOf(
        "index.html",
        "src/app/walk.js",
        "src/app/quality.js",
        "src/effects/atmosphere/weather.js",
        "src/effects/rain/drizzle.js",
        "src/effects/rain/showers.js",
        "src/effects/runtime.js",
        "src/platform/toy.js",
        "src/player/walker.js",
        "src/ui/weather.js",
    )

    private val ALLOWED_NEW = setOf(
        "src/platform/host.js",
        "src/effects/spectrum.js",
        "styles/showcase.css",
    )

    private val ALLOWED_EXCLUDED = setOf(
        "assets/footsteps.js",
        "src/audio/ambient/forest.js",
        "src/audio/footsteps/stride.js",
        "src/audio/music/instruments.js",
        "src/audio/music/score.js",
        "src/audio/sound.js",
        "src/audio/spatial/mixer.js",
    )

    @Test
    fun `assets 相对冻结基准的差异不超过方案清单`() {
        // ⛔ 找不到仓库根不能静默 return（门禁假绿）；直接失败让人看见
        val root = repoRoot() ?: error("找不到仓库根：docs/archive/mountain-climb 与 app/src/main/assets/qingcheng 不同时存在")
        val base = walk(File(root, "docs/archive/mountain-climb"), skipDir = "_source")
        val asset = walk(File(root, "app/src/main/assets/qingcheng"))

        assertTrue("冻结基准文件数不应过少（实测 ${base.size}）", base.size >= 90)

        val added = (asset.keys - base.keys).sorted()
        val removed = (base.keys - asset.keys).sorted()
        val modified = base.keys.intersect(asset.keys)
            .filter { base[it] != asset[it] }
            .sorted()

        assertTrue(
            "assets 里出现了清单外的新增文件：${(added - ALLOWED_NEW)}",
            (added - ALLOWED_NEW).isEmpty()
        )
        assertTrue(
            "assets 里出现了清单外的排除/缺失文件：${(removed - ALLOWED_EXCLUDED)}",
            (removed - ALLOWED_EXCLUDED).isEmpty()
        )
        assertTrue(
            "assets 里出现了清单外的改动文件：${(modified - ALLOWED_MODIFIED)}",
            (modified - ALLOWED_MODIFIED).isEmpty()
        )
        // 新增 / 排除项必须真的发生（防止门禁空转）
        assertEquals("3 个新增文件必须全部落地", ALLOWED_NEW.sorted(), added)
        assertEquals("7 个排除项必须全部缺失", ALLOWED_EXCLUDED.sorted(), removed)
    }

    @Test
    fun `冻结基准 docs mountain-climb 未被改动`() {
        val root = repoRoot() ?: error("找不到仓库根：docs/archive/mountain-climb 与 app/src/main/assets/qingcheng 不同时存在")
        val proc = try {
            ProcessBuilder("git", "status", "--porcelain=v1", "--untracked-files=all", "--", "docs/archive/mountain-climb")
                .directory(root)
                .redirectErrorStream(true)
                .start()
        } catch (_: Exception) {
            return    // 没有 git（某些 runner）⇒ 跳过
        }
        val out = try {
            proc.inputStream.bufferedReader(Charsets.UTF_8).readText()
        } catch (_: Exception) {
            ""
        }
        val finished = proc.waitFor(60, TimeUnit.SECONDS)
        if (!finished) {
            proc.destroyForcibly()
            return
        }
        if (proc.exitValue() != 0) return   // 非 git 工作树 ⇒ 跳过
        assertTrue(
            "⛔ 冻结基准 docs/archive/mountain-climb/ 被改动了（裁决 ⑬：只作对照，一个文件都不动）：\n$out",
            out.trim().isEmpty()
        )
    }
}
