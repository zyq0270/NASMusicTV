package com.nasmusic.tv.visualizer

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import com.nasmusic.tv.backend.photo.PhotoScaleMode
import com.nasmusic.tv.data.model.VisualQuality
import com.nasmusic.tv.visualizer.photo.PhotoTransitionId

/**
 * 每帧传给渲染器的上下文（不含频谱数据，频谱在 [AudioFrame] 中）。
 *
 * **零分配约束**：实例由 UI 层持有并复用，每帧只更新字段、不重新创建。
 * 渲染器不得缓存本对象跨帧使用。
 */
class RenderContext {

    var quality: VisualQuality = VisualQuality.Default
    var palette: CoverPalette = CoverPalette.Fallback
    var cover: ImageBitmap? = null
    var canvasSize: Size = Size.Zero
    /** overscan 安全边距，≥ 5% */
    var safeAreaPx: Float = 0f
    var nowMs: Long = 0L
    /** 当前歌曲 id（E23 歌词点阵：用于检测切歌并重置行状态） */
    var songId: String? = null
    /** 当前歌曲标题（E19 粒子文字用） */
    var caption: String? = null
    /** 当前歌词行（E23 歌词点阵用） */
    var currentLyricLine: String? = null
    /** 下一句歌词（E23 两行滚动用） */
    var nextLyricLine: String? = null
    /** 当前行内演唱进度 0..1（E23 歌词点阵用，配合前快后慢曲线实现逐字感） */
    var lyricLineProgress: Float = 0f
    /** 当前行是否有逐字时间戳（E23 歌词点阵用，true=可用精确逐字，false=用进度曲线近似） */
    var lyricHasWordTimestamps: Boolean = false
    /** 当前歌词行索引（E23 两行滚动用，用于检测行切换） */
    var lyricLineIndex: Int = -1
    /** 当前行逐字时间戳列表（E23 逐字消散/凝聚用） */
    var lyricWordTimestamps: List<Long> = emptyList()
    /** 全曲歌词中最长句的字符数（E23 歌词点阵：据此计算自适应字体大小，保证最长行也不超宽） */
    var lyricMaxLineChars: Int = 0
    /** 全曲歌词中最长句的实际文本（E23 歌词点阵：用于精确测量宽度，占满 80% 屏宽） */
    var longestLyricLine: String? = null

    // ── 照片墙（`PHOTO_WALL`，阶段 7，§14.2.4）─────────────────────────────
    //
    // ⛔ 这 7 个字段**刻意不放进 `update(...)`**：
    //   ① `update()` 有 16 个位置参数、3 个调用点，加参数要动全部调用点；
    //   ② 它们**只被 `PhotoRenderer` 读**，由 `PhotoWallController` 每帧直写
    //      （在 `VisualizerStage` 绘制块里 `update(...)` 之后调 `applyTo(ctx)`）；
    //   ③ 其余 35 个渲染器对它们**零感知** ⇒ 零改动（T7.2 验收）。
    //
    // ⚠️ 默认值必须「什么都不显示」：`photoA == null` ⇒ `PhotoRenderer.draw` 立即返回，
    //   不会在控制器尚未接上时画出半张图。

    /** A：当前照片（旧图）。`null` = 本帧没有照片可画 */
    var photoA: ImageBitmap? = null

    /** B：下一张（新图）。`null` = 单图退化，`PhotoRenderer` 用 A 顶替（避免切图瞬间闪黑） */
    var photoB: ImageBitmap? = null

    /** 本次转场进度 `0..1`，**已缓动**（缓动在 `PhotoTransitionClock` 里做，转场只管画） */
    var photoProgress: Float = 0f

    /** 本次切换用的转场；`null` = 不在切换中（防御性返回） */
    var photoTransition: PhotoTransitionId? = null

    /** 停留期进度 `0..1`（Ken Burns 慢推用） */
    var photoHoldT: Float = 0f

    /** 画面适配：`CROP` 满屏（裁切）/ `FIT` 完整（留黑边） */
    var photoScaleMode: PhotoScaleMode = PhotoScaleMode.Default

    /** 音频反应强度 `0..1`（音频反应开关关闭时恒为 `0`，§5.5「不卡节拍」） */
    var photoAudioBoost: Float = 0f

    // ── 照片墙 · 拍摄日期水印（2026-11-13）────────────────────────────────
    //
    // 与上面 7 个字段同一口径：**不进 `update(...)`**，由 `PhotoWallController.applyTo` 每帧直写。
    // ⛔ 单位是 **epoch 秒**（不是毫秒）：`0` = 这张没有可用日期 ⇒ 不画水印。
    // ⚠️ 两张各存一个：转场进行中两张都在画面上 ，各自显示各自的日期；
    //    水印何时出现由 `PhotoRenderer` 按 `photoProgress` 判定（转场走完才显示）。

    /** A（当前图）的拍摄时间（epoch 秒）；`0` = 未知 */
    var photoACapturedAt: Long = 0L

    /** B（正在入场的新图）的拍摄时间（epoch 秒）；`0` = 未知 */
    var photoBCapturedAt: Long = 0L

    // ── E50「千里江山」三版设色（`QIANLI_SCROLL`）─────────────────────────────
    //
    // ⛔ 与照片墙同一口径：**不进 `update(...)`**（`update()` 有 16 个位置参数、3 个调用点，
    //    加参数要动全部调用点）⇒ 由 UI 层在**用户切换时直写**，渲染器每帧读它即可。
    //    其余渲染器对这 1 个字段**零感知**。
    //
    // ⚠️ 取值范围只有 0/1/2；越界值由调用方（`QianliColorVersion.normalize`）挡住，
    //    这里以默认版 2 兜底。

    /** E50「千里江山」三版设色：0 = V_A（上游原样灰阶）/ 1 = V_B / 2 = V_C（当前默认）。 */
    var qianliColorVersion: Int = 2

    // ── E56「磁带」播放列表（2026-11-30）────────────────────────────
    // ⛔ 与照片墙 / qianli 同一口径：不进 `update()`（16 位置参数、3 调用点），
    //    由舞台在队列 / 当前曲变化时直写，其余渲染器零感知。
    /** 队列标题（按 currentIndex 的自然顺序）；切歌时由舞台重建后直写。 */
    var cassetteQueue: List<String> = emptyList()
    /** 当前曲在 [cassetteQueue] 中的索引。 */
    var cassetteIndex: Int = 0
    /** 当前播放位置（毫秒）—— 计数器显示真值，逐帧直写。 */
    var cassettePositionMs: Long = 0L
    /**
     * 当前走带方向是否倒带（E56 R1）。
     * 由舞台在用户确认 REW / 其它走带动作时直写 ⇒ 卷轴与流光同步反向。
     */
    var cassetteRew: Boolean = false

    val width: Float get() = canvasSize.width
    val height: Float get() = canvasSize.height
    /** 短边——多数效果用它做基准半径，保证竖屏也协调 */
    val minDim: Float get() = minOf(canvasSize.width, canvasSize.height)

    /** 更新字段（复用实例，零分配） */
    fun update(
        quality: VisualQuality,
        palette: CoverPalette,
        cover: ImageBitmap?,
        canvasSize: Size,
        safeAreaPx: Float,
        nowMs: Long,
        caption: String?,
        currentLyricLine: String? = null,
        nextLyricLine: String? = null,
        lyricLineProgress: Float = 0f,
        lyricHasWordTimestamps: Boolean = false,
        lyricLineIndex: Int = -1,
        lyricWordTimestamps: List<Long> = emptyList(),
        lyricMaxLineChars: Int = 0,
        longestLyricLine: String? = null,
        songId: String? = null
    ) {
        this.quality = quality
        this.palette = palette
        this.cover = cover
        this.canvasSize = canvasSize
        this.safeAreaPx = safeAreaPx
        this.nowMs = nowMs
        this.caption = caption
        this.currentLyricLine = currentLyricLine
        this.nextLyricLine = nextLyricLine
        this.lyricLineProgress = lyricLineProgress
        this.lyricHasWordTimestamps = lyricHasWordTimestamps
        this.lyricLineIndex = lyricLineIndex
        this.lyricWordTimestamps = lyricWordTimestamps
        this.lyricMaxLineChars = lyricMaxLineChars
        this.longestLyricLine = longestLyricLine
        this.songId = songId
    }
}
