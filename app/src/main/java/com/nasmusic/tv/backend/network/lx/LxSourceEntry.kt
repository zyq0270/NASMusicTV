package com.nasmusic.tv.backend.network.lx

import org.json.JSONArray
import org.json.JSONObject

/**
 * 一条已安装脚本的元数据（方案 §8 `settings_lx_sources` 的一条）。
 *
 * 正文不入 DataStore：333 KB 只能放文件（[LxScriptRepo]）。这里只放「列表页要显示什么」。
 *
 * @param id 稳定标识（由 URL 派生，见 [idOf]）—— 文件名叫 `<id>.js`，改 URL 等于换源
 * @param installedAt 正文写入时间；`0` = **只登记了 URL、正文还没下载**
 * @param lastStatus 紧凑验证结果（§8.1，⛔ 不含 URL / 响应头）
 */
internal data class LxSourceEntry(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean,
    val version: String?,
    val installedAt: Long,
    val lastStatus: String? = null,
    /**
     * 安装时正文的 SHA-256（hex，小写）。
     *
     * 用于**落盘后完整性校验**：脚本正文是会被 QuickJS 直接执行的代码，一旦磁盘上的文件被
     * 其它途径改写（备份恢复、外部工具、越权写入），加载前必须能发现。
     *
     * `null` = 老版本安装的记录，未做 pin（下次刷新/重装后自动补上）。
     */
    val sha256: String? = null,
) {
    val installed: Boolean get() = installedAt > 0

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("url", url)
        put("enabled", enabled)
        put("version", version ?: "")
        put("installedAt", installedAt)
        if (lastStatus != null) put("lastStatus", JSONObject(lastStatus))
        if (!sha256.isNullOrBlank()) put("sha256", sha256)
    }

    companion object {
        fun fromJson(obj: JSONObject): LxSourceEntry = LxSourceEntry(
            id = obj.optString("id"),
            name = obj.optString("name"),
            url = obj.optString("url"),
            enabled = obj.optBoolean("enabled", true),
            version = obj.optString("version").takeIf { it.isNotBlank() },
            installedAt = obj.optLong("installedAt", 0L),
            lastStatus = obj.optJSONObject("lastStatus")?.toString(),
            sha256 = obj.optString("sha256").takeIf { it.isNotBlank() },
        )

        fun parseList(json: String?): List<LxSourceEntry> {
            if (json.isNullOrBlank()) return DEFAULT
            val stored = runCatching {
                val array = JSONArray(json)
                buildList {
                    for (i in 0 until array.length()) add(fromJson(array.getJSONObject(i)))
                }
            }.getOrDefault(DEFAULT)
            return withNewDefaults(stored)
        }

        /**
         * 把**后加进 [DEFAULT] 的内置源**补进用户已有列表（v2.39.8），并**清死换活**（2026-12-08）。
         *
         * 为什么需要它：`parseList` 只在**从未写过** DataStore 时回退 [DEFAULT]。先装旧版的用户
         * 库里只有墨澜 + 星海，后来实测能播的 1010 / 星澜 / HYW 永远不会出现在设置页
         * —— 表现为「验证过的源没加进设置页」。
         *
         * ⚠️ 清死换活（所有者裁决）：`DEFAULT` 换清单后，**历史出厂清单里已被移除的条目自动剔除**，
         * 否则老用户设置页会出现「旧 5 条 + 新 5 条 = 10 条」，其中旧 5 条永远验证失败。
         * 判据是 `RETIRED_BUILTIN_URLS` 的 id 集合 **+ URL 逐字相等**（主题 E / L2）：
         * id 由 URL 派生，单看 id 会把「哈希相同但 URL 已改写」的用户源也删掉；
         * ⛔ 用户从 URL 导入的其它自定义源（URL 不同）永不自动删除（用户自行管理）。
         * ⚠️ 残余边界：用户原样重导入退役 URL 时条目与出厂记录完全同构（无来源标记），
         *    仍会被清掉；结构上无法区分，属已知可接受风险。
         *
         * 用户的启停选择与验证结果都保留（只补缺失的 id、只删已退役的内置 id）。
         */
        internal fun withNewDefaults(stored: List<LxSourceEntry>): List<LxSourceEntry> {
            val currentIds = DEFAULT.mapTo(HashSet()) { it.id }
            // 清死：只删「退役 id + URL 与历史出厂常量逐字相等 + 不在当前清单」的条目；
            // 仅凭 id（URL 哈希）会误删用户导入的变体 URL，故加 URL 精确比对（主题 E / L2）
            val kept = stored.filter {
                it.id in currentIds || it.id !in RETIRED_IDS || it.url.trim() !in RETIRED_BUILTIN_URLS
            }
            // 换活：补当前清单里缺失的 id
            val known = kept.mapTo(HashSet()) { it.id }
            val missing = DEFAULT.filter { it.id !in known }
            return if (missing.isEmpty()) kept else kept + missing
        }

        fun toListJson(entries: List<LxSourceEntry>): String =
            JSONArray().apply { entries.forEach { put(it.toJson()) } }.toString()

        /**
         * 稳定 id：URL 归一化后取哈希。
         *
         * 用 URL 派生而不是自增序号：同一份脚本重复导入 ⇒ 同一条记录（不产生「墨澜 ×3」），
         * 换人换了下载地址 ⇒ 视为另一个源（文件名也不同，旧正文不会串味）。
         */
        fun idOf(url: String): String {
            val normalized = url.trim()
            var hash = 0
            for (ch in normalized) hash = hash * 31 + ch.code
            return "lx" + Integer.toHexString(hash)
        }

        /**
         * 出厂内置清单 = 5 个 LX 取链源（2026-12-08 实测替换）。
         *
         * 2026-12-08 实测结论：上一批 URL 全部失效——墨澜 / 星澜 / HYW 的脚本文件被改名或删除
         * （旧 URL 一律 404），星海脚本虽在但后端已死（yy.zddyr.top 被注册局封禁、
         * zrcdy.dpdns.org 返回 410/429），仅 1010 存活。本清单按当日实测全部更换：
         *
         * - 墨澜 / 1010 / 星澜 / HYW 走 **ghproxy.net 镜像**：脚本本体托管在 GitHub raw
         *   （大陆直连 raw.githubusercontent.com 不稳，镜像在大陆网络实测 200）；
         * - 星海换到官方新域名 yy.kxwa.top（v3.2.23，旧后端已死）；
         * - 星澜 / HYW 用 pdone 仓库的 `latest.js` 固定路径——上游脚本升级不需要改本清单。
         *
         * ⛔ **不要把其余失效源也塞进来**：列出来只会让用户在设置页看到一排永远红的源。
         * 想装的自定义源走「从 URL 导入」。
         *
         * ⚠️ **只登记 URL，不内置正文**（§9.4：脚本不随 APK 分发）。`installedAt = 0` ⇒
         * 正文要等用户点「刷新全部」（`MainViewModel.refreshLxScripts`）才拉；失败就停在
         * 「未下载」，不影响播放。点单个源的「验证」也会先补下载（`MainViewModel.runOneLxVerify`）。
         *
         * ⚠️ 内存：每个启用的脚本常驻一个 QuickJS runtime（§9.3 单 runtime < 15 MB）。
         * 5 个全开在老电视上偏高，子块底部有「建议只留 1~2 个」的提示。
         */
        /**
         * 历史出厂 URL（已退役）——`idOf(url)` 派生 id，与当前 [DEFAULT] 逐条比对即可识别旧条目。
         *
         * ⚠️ 这里只放**本仓库真的出厂过的 URL**：⛔ 不要把用户自定义 URL 加进来，
         * 否则清死换活会越权删除用户数据。每次换 [DEFAULT] 清单时，把被替换掉的老 URL 追加到这里。
         */
        private val RETIRED_BUILTIN_URLS: List<String> = listOf(
            "https://raw.githubusercontent.com/shiliu6924/lx-music-source/main/墨澜2.3.4.js",
            "https://zrcdy.dpdns.org/lx/xinghai-music-sourcev2.3.15.js",
            "https://raw.githubusercontent.com/Lingeng27/lx-music-1010-source/main/1010.js",
            "https://raw.githubusercontent.com/shiliu6924/lx-music-source/main/星澜4.0.0.js",
            "https://raw.githubusercontent.com/shiliu6924/lx-music-source/main/HYW1.2.0.js",
        )

        private val RETIRED_IDS: Set<String> by lazy { RETIRED_BUILTIN_URLS.mapTo(HashSet()) { idOf(it) } }

        val DEFAULT: List<LxSourceEntry> = listOf(
            entry(
                name = "墨澜 Molan",
                url = "https://ghproxy.net/https://raw.githubusercontent.com/shiliu6924/lx-music-source/main/墨澜2.4.0.js",
            ),
            entry(
                name = "星海 XingHai",
                url = "https://yy.kxwa.top/lx/xinghai-music-sourcev3.2.23.js",
            ),
            entry(
                name = "1010 音源",
                url = "https://ghproxy.net/https://raw.githubusercontent.com/Lingeng27/lx-music-1010-source/main/1010.js",
            ),
            entry(
                name = "星澜 StellarWave",
                url = "https://ghproxy.net/https://raw.githubusercontent.com/pdone/lx-music-source/main/xinglan/latest.js",
            ),
            entry(
                name = "HYW 公益版",
                url = "https://ghproxy.net/https://raw.githubusercontent.com/pdone/lx-music-source/main/hyw/latest.js",
            ),
        )

        private fun entry(name: String, url: String) = LxSourceEntry(
            id = idOf(url),
            name = name,
            url = url,
            enabled = true,
            version = null,
            installedAt = 0L,
        )
    }
}
