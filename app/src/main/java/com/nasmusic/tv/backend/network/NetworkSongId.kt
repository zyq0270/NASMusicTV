package com.nasmusic.tv.backend.network

/**
 * 网络歌曲主键的**唯一**构造点（艺人全量方案 红线 1）。
 *
 * `MetingApiService.parseSongs` 与 `NeteaseOpenApi` 都必须经这里生成 `Song.id`。
 * 两条链路给同一首歌生成不同 id，等于同一首歌在收藏 / 下载 / 断点续传索引里变成两个实体
 * （这些主键全部建在这个字符串上）。
 */
object NetworkSongId {
    /**
     * 红线 2 的**唯一合法值**（F5，终审 B1）：`Song.networkSource` 只能取这个字符串，
     * 同时是 `NetworkMusicManager.services` 的注册键与 `MetingApiService.sourceId` 的值。
     *
     * main 源集原先有 8 个声明点各自硬编码 `"meting"`，常量漂移时只有播放会坏
     * （`NetworkMusicManager` 精确路由不 fallback）——全部收口到这里。
     * ⛔ 代码位不得再写裸字面量；注释/KDoc 里的 `"meting"` 说明文字不动。
     * v2.39.8 起 `NetworkSource` 枚举已删除（方案 §7.5），UI 侧直接用本常量作 key。
     */
    const val METING_SOURCE: String = "meting"

    /**
     * 【HTTP API】通道的 sourceId（`NetworkMusicService.sourceId` / `Song.networkSource` /
     * `NetworkMusicManager.services` 注册键三处同一值）。⛔ 不与 `METING_SOURCE` 共用一个 key：
     * `services` 是 `ConcurrentHashMap`，同 key 会互相覆盖。
     *
     * ⚠️ 符号名 2026-12-09 由 `LX_HTTP_SOURCE` 更名为 `HTTP_API_SOURCE`（所有者裁决，
     * 方案 §9.7：通道接入的聚合 API 与洛雪 QuickJS 脚本无关，「LX」之名是误导），
     * **持久化值保留 `\"lx_http\"` 不改** —— 网络歌曲的收藏 / 历史 / 队列全部存在
     * DataStore JSON 里、没有 Room 表，改持久化值要在多处做读取归一化，风险高收益低
     * ⇒ 零数据迁移：只改符号名，字符串值不动。
     */
    const val HTTP_API_SOURCE: String = "lx_http"

    /** 形如 `ntwk_meting_2652820720`；⛔ sourceId 只能是注册源 key，不能是平台名（红线 2） */
    fun forNetworkSong(sourceId: String, netId: String): String = "ntwk_${sourceId}_$netId"
}
