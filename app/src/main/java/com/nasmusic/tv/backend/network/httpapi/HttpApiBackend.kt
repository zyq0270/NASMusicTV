package com.nasmusic.tv.backend.network.httpapi

import com.nasmusic.tv.data.model.Song

/**
 * 【HTTP API】通道内的一个协议适配器（方案 §9.1）。
 *
 * 通道（sourceId = `lx_http`）保持**单一身份**，内部串行回退多个后端 ——
 * ⛔ 不要给每个聚合器新开一个 `NetworkMusicService`：那要再改来源身份三件套
 * （`SearchAggregator` 过滤集合 / `SourceVisibility` OR 判定 / `NetworkSongId`），
 * 开关语义也会混乱（用户面对 4 个开关还是 1 个开关？）。
 *
 * 每个后端**独立节流 / 熔断 / 健康**（GD 的 45 次/5 分钟是 GD 的限流，
 * 其它后端各自留独立窗口，上线后按实测收紧 —— 方案 §9.3 阶段二第 6 条）。
 *
 * 健康三态复用 `MetingEndpointHealth` 的语义（方案 §4B）：
 * - HEALTHY：正常；
 * - DEGRADED：连败 1~2 次（还没到阈值）；
 * - COOLDOWN：连败 3 次或命中 429 ⇒ 冷却 5 分钟，冷却期内调度器不再尝试它。
 */
interface HttpApiBackend {

    /** 健康三态（设置页徽标，方案 §4B）：正常 / 连败降级 / 失败冷却。 */
    enum class Status { HEALTHY, DEGRADED, COOLDOWN }

    /**
     * 后端名（= DataStore `http_api_default_backend` 的取值，也是健康统计的 key）。
     * 内置四个：`gd` / `jbsou` / `xiaobai` / `tunehub`。
     */
    val name: String

    /**
     * 搜索。返回空列表 = 无结果或本后端此刻不可用（调度器继续试下一个）。
     *
     * @param platform 平台快照（netease / qq / kugou / kuwo / mg …），由调用方按
     *                `Song.networkPlatform` 或全局平台提供；解析结果必须写进
     *                [Song.networkPlatform]（方案 §4C：enhancer 按平台取链，
     *                收藏回放不串台）。
     */
    suspend fun search(keyword: String, limit: Int, platform: String): List<Song>

    /**
     * 取链。返回 null = 解析失败 / 直链被守卫拒绝（调度器继续试下一个）。
     *
     * ⛔ 相对路径直链必须 `urljoin` 成绝对 URL 才能返回（方案 §9.2 共性约束）；
     * ⛔ 内网 / 回环 / 云元数据地址一律按解析失败处理（见 [guardPlayUrl]）。
     */
    suspend fun resolvePlayUrl(song: Song): String?

    /** 设置页徽标快照（方案 §9.3 阶段三）。 */
    fun healthStatus(): Status
}
