package com.nasmusic.tv.backend.network

import com.nasmusic.tv.data.model.Song
import com.nasmusic.tv.util.ArtistSplitter
import java.util.concurrent.ConcurrentHashMap

/**
 * 短曲重解析的进程内会话存储（v1.5 §4.5）。
 *
 * key = **逻辑歌曲** `normalizeKey(title)|normalizeKey(artist)`，跨替换产物保持不变；
 * ⛔ 不按 `networkSource:networkId` 记——替换后 id 会变，按 id 记等于每次点击都重置。
 *
 * ⛔ 不落 DataStore / Room：直链有时效，持久化会让几天后的正常链接被永久黑名单。
 * 上限 64 首 × 每首 8 条指纹，TTL 30 分钟，进程重启即清空。
 */
class RejectedPlayUrlStore {

    private data class Session(
        val urls: MutableSet<String> = LinkedHashSet(),
        val ids: MutableSet<String> = LinkedHashSet(),
        var autoAttempts: Int = 0,
        var touchedAt: Long = System.currentTimeMillis()
    )

    private val sessions = ConcurrentHashMap<String, Session>()

    fun logicalKey(song: Song): String =
        ArtistSplitter.normalizeKey(song.title) + "|" + ArtistSplitter.normalizeKey(song.artist)

    private fun get(key: String): Session = sessions.getOrPut(key) {
        evictIfNeeded()
        Session()
    }

    private fun evictIfNeeded() {
        if (sessions.size < MAX_SESSIONS) return
        val now = System.currentTimeMillis()
        sessions.entries.removeAll { (_, s) -> now - s.touchedAt >= TTL_MS }
        if (sessions.size >= MAX_SESSIONS) {
            sessions.entries.sortedBy { it.value.touchedAt }
                .take(sessions.size - MAX_SESSIONS + 1)
                .forEach { sessions.remove(it.key) }
        }
    }

    fun rejectedUrls(song: Song): Set<String> = synchronized(sessions) {
        get(logicalKey(song)).urls.toSet()
    }

    fun rejectedIds(song: Song): Set<String> = synchronized(sessions) {
        get(logicalKey(song)).ids.toSet()
    }

    /** 把当前 URL 写进会话（S0 之前必须调用，否则第一次强刷返回原链接会被当成新结果）。 */
    fun seed(song: Song, url: String?) = rejectUrl(song, url)

    fun rejectUrl(song: Song, url: String?) {
        val fp = PlayUrlFingerprint.of(url) ?: return
        synchronized(sessions) {
            val s = get(logicalKey(song))
            if (s.urls.size >= MAX_URLS_PER_SESSION) {
                s.urls.remove(s.urls.first())
            }
            s.urls.add(fp)
            s.touchedAt = System.currentTimeMillis()
        }
    }

    /** 直接写入已算好的指纹（会话跨策略传递时使用，避免二次归一化）。 */
    fun rejectUrlByFingerprint(song: Song, fp: String) {
        if (fp.isBlank()) return
        synchronized(sessions) {
            val s = get(logicalKey(song))
            if (s.urls.size >= MAX_URLS_PER_SESSION) s.urls.remove(s.urls.first())
            s.urls.add(fp)
            s.touchedAt = System.currentTimeMillis()
        }
    }

    fun rejectId(song: Song, id: String?) {
        if (id.isNullOrBlank()) return
        synchronized(sessions) {
            val s = get(logicalKey(song))
            s.ids.add(id)
            s.touchedAt = System.currentTimeMillis()
        }
    }

    fun autoAttempts(song: Song): Int = synchronized(sessions) {
        get(logicalKey(song)).autoAttempts
    }

    fun incrementAutoAttempt(song: Song): Int = synchronized(sessions) {
        val s = get(logicalKey(song))
        s.autoAttempts += 1
        s.touchedAt = System.currentTimeMillis()
        s.autoAttempts
    }

    fun clear() = synchronized(sessions) { sessions.clear() }

    /**
     * 会话**别名绑定**（短曲重解析 Q3）：把替换产物的逻辑键指向原曲会话。
     *
     * 为什么需要：`logicalKey = normalizeKey(title)|normalizeKey(artist)`，命中替换后队列项的
     * title 变了（`周杰伦-晴天` → `晴天`）⇒ 手动重载时黑名单与自动次数按**新键**重新计数，
     * 等于每次替换都开一个新会话（P1-3）。
     *
     * ⛔ 不按 `networkSource|networkId` 记（见类头注释）：替换后 id 必变，按 id 记与目的相反。
     * 这里做的是「锚定首次触发身份 + 别名」：新键共享**同一个 Session 对象**，
     * urls / ids / autoAttempts 全部沿用，`evict` / TTL 口径不变。
     *
     * 幂等；两键相同或原会话不存在时为空操作。
     */
    fun bindAlias(original: Song, replacement: Song) {
        val from = logicalKey(original)
        val to = logicalKey(replacement)
        if (from == to) return
        synchronized(sessions) {
            val session = sessions[from] ?: return
            val existing = sessions[to]
            if (existing === session) return
            if (existing != null) {
                // 目标键已有独立会话：合并已拒集合与自动次数，取较大者，避免绕过上限
                session.urls.addAll(existing.urls)
                session.ids.addAll(existing.ids)
                session.autoAttempts = maxOf(session.autoAttempts, existing.autoAttempts)
                while (session.urls.size > MAX_URLS_PER_SESSION) {
                    session.urls.remove(session.urls.first())
                }
            }
            evictIfNeeded()
            sessions[to] = session
            session.touchedAt = System.currentTimeMillis()
        }
    }

    private companion object {
        const val MAX_SESSIONS = 64
        const val MAX_URLS_PER_SESSION = 8
        const val TTL_MS = 30 * 60 * 1000L
    }
}
