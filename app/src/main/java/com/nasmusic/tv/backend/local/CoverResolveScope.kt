package com.nasmusic.tv.backend.local

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * v2.39.47（所有者指定）：**统一封面解析 worker** —— 单线程调度器。
 *
 * 专辑/艺术家页加载本地、NAS、百度网盘数据时产生的封面解析请求，
 * 全部串行走这同一个 worker（此前散在多个 Default/IO 线程并发跑）：
 *
 *  - **串行**：一次只解析一个条目 —— 配「每个条目解析前等 2~5 秒」的节流，
 *    CPU/耗电从「并发风暴」降为「低频持续工作」；
 *  - **缓存优先**：内存表（启动时已从磁盘预载）+ [CoverUrlPersistentCache] 双层缓存，
 *    已解析过的条目直接命中 ⇒ **解析只做一次，之后读缓存**；
 *  - **跨类型互斥**：专辑 / 艺人的解析 job 都经本 dispatcher 的 `withContext` 进入 ⇒
 *    天然互斥，不会同时打两个源的 HTTP。
 *
 * ⛔ 不要改成多线程或并发池 —— 这是有意的串行设计（耗电治理）。
 */
object CoverResolveScope {
    val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
}
