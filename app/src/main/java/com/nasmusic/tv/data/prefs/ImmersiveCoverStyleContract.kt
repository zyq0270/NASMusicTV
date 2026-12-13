package com.nasmusic.tv.data.prefs

/**
 * 沉浸页封面样式序号的取值契约。
 *
 * 与 [LyricsStageModeContract] / [QianliColorVersion] 同构：这是一个**纯数值**的显示偏好，
 * 放在 `data/prefs` 里，**避免 `data` 层反向依赖 `ui` 层的枚举**
 * （全仓 `data` 包此前 0 处 `import com.nasmusic.tv.ui.*`；方向永远是 ui → data）。
 *
 * 取值与 `com.nasmusic.tv.ui.components.ImmersiveCoverStyle` 的声明顺序一一对应：
 *  0 封面 / 1 黑胶 / 2 写真
 *
 * ⛔ **新样式必须追加在枚举末尾**（持久化存的是 `ordinal`）：这里存的是序号，
 * 插在中间会让旧版本存下的值串档（旧 `1` = 黑胶会被读成新样式）。
 * ⚠️ 枚举每增一项，[COUNT] 必须同步 +1 —— 一致性由
 * `ImmersiveCoverStyleContractTest` 守着（`entries.size == COUNT`、`entries[i].ordinal == i`）。
 */
object ImmersiveCoverStyleContract {

    /** 样式数量（= `ImmersiveCoverStyle` 的枚举项数） */
    const val COUNT = 3

    /** 合法序号区间 */
    val RANGE = 0 until COUNT

    /** 默认样式：封面 */
    const val DEFAULT = 0

    /**
     * 钳制到合法区间。
     *
     * 偏好值可能来自旧版本、手改的 prefs 文件或备份导入 ⇒ 绝不把非法值喂给
     * 渲染分支的 `when`。⚠️ 越界一律回落 [DEFAULT]（**不是**「钳到最近的合法值」：
     * 旧版本里 `2` 从来不存在，把它当成「写真」等于替用户改选择）。
     */
    fun normalize(value: Int): Int = if (value in RANGE) value else DEFAULT
}
