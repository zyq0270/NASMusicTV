package com.nasmusic.tv.visualizer.qingcheng

/** 天气顺序推进游标：自动换歌与手动上下键共用同一个实例（§6.2）。 */
internal class WeatherCursor(private val keys: List<String>) {
    var index: Int = 0
        private set

    fun current(): String = keys[index]

    /** 推进一档并返回新键；越界回卷。 */
    fun advance(): String {
        index = (index + 1) % keys.size
        return keys[index]
    }

    /** 手动指定（页面回报后对齐用）；非法键忽略。 */
    fun setTo(key: String) {
        val i = keys.indexOf(key)
        if (i >= 0) index = i
    }
}
