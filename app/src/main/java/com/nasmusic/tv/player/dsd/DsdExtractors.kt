package com.nasmusic.tv.player.dsd

import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory

/**
 * 把 [DsdExtractor] 排在委托 [ExtractorsFactory] 之前的组合工厂。
 *
 * `BundledExtractorsAdapter` 按数组顺序逐个 `sniff`，本 extractor 严格匹配
 * DSF(`DSD `) / DFF(`FRM8`+`DSD `) 魔数，不会误伤 MP3/FLAC/WAV/M4A。
 * 两个播放器（主播放器 `PlaybackService` + 交叉淡入副播放器 `CrossfadeController`）
 * 必须**都**接入，否则副播放器先解出 DSD 一样会 `UnrecognizedInputFormatException`。
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal object DsdExtractors {
    fun extractorsFactory(delegate: ExtractorsFactory): ExtractorsFactory =
        ExtractorsFactory { arrayOf<Extractor>(DsdExtractor()) + delegate.createExtractors() }
}
