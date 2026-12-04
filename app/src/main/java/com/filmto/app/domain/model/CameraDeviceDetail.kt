package com.filmto.app.domain.model

/**
 * 设备库里的一台设备（F3，D51）。
 *
 * ## 为什么不再是最小型
 *
 * D42 建 `CameraDevice` 时 D 只留了 id 与显示名，理由是"选择器不需要更多"。
 * 设备库页面需要的是编辑这五项、以及看它被多少卷用过，所以模型补齐；
 * **选择器仍然只用 `displayName`**，多出来的字段不会污染那一屏。
 *
 * ## 为什么没有 `imagePath`
 *
 * 实体里有这一列，但当前没有任何入口能写它（没有选图流程、没有压缩策略）。
 * 把一个永远为 null 的字段抬进领域模型，只会让界面写一段永远走不到的占位分支。
 *
 * @param usedRollCount 有多少卷用过这台机器。归档前的**唯一依据**：
 *   被引用过就只能归档，不能物理删除（PRD F3 的硬约束）。
 * @param isArchived 已归档。归档设备不出现在建卷选择器里，但历史记录仍能解析出名字。
 */
data class CameraDeviceDetail(
    val id: Long,
    val displayName: String,
    val brand: String?,
    val model: String?,
    val deviceType: DeviceType,
    /** 画幅或卡口，如 "135" / "M42"。文本以容纳用户自己的写法。 */
    val format: String?,
    val note: String?,
    val usedRollCount: Int,
    val isArchived: Boolean,
) {
    /**
     * 第二行要显示的规格：品牌 + 型号 + 卡口，缺哪项就少哪项。
     *
     * 只给"有哪些段"，**连接符与文案都不在这里拼**——那是 `strings.xml` 的事。
     * `model` 与 `displayName` 相同就不重复显示：用户常把显示名直接写成"FM2"，
     * 再显示一次型号就是同一行字念两遍。
     */
    val specParts: List<String>
        get() = listOfNotNull(
            brand?.takeIf { it.isNotBlank() },
            model?.takeIf { it.isNotBlank() && it != displayName },
            format?.takeIf { it.isNotBlank() },
        )
}

/**
 * 设备编辑表单的提交结果。
 *
 * 分五种而不是布尔值：用户接下来要做的事不一样——
 * 改名冲突要去改名字、被引用要改去归档、记录没了要返回。
 */
sealed interface DeviceSaveResult {
    data class Saved(val id: Long) : DeviceSaveResult

    /** 名称与另一台设备重复。带出冲突的那台，界面才能说"已经有一台叫这个"。 */
    data class NameTaken(val existingName: String) : DeviceSaveResult

    data class Invalid(val error: DeviceFormError) : DeviceSaveResult

    /** 记录已不存在（并发删除）。 */
    data object NotFound : DeviceSaveResult

    data object Failed : DeviceSaveResult
}

/** 归档操作的结果。 */
sealed interface DeviceArchiveResult {
    data object Archived : DeviceArchiveResult

    data object NotFound : DeviceArchiveResult

    data object Failed : DeviceArchiveResult
}

/** 设备表单的校验错误。顺序即判定顺序。 */
enum class DeviceFormError {
    /** 显示名为空。这是唯一必填项——用户可能只写"爸爸的 FM2"。 */
    NAME_BLANK,

    /** 某个文本字段超长。 */
    TEXT_TOO_LONG,
}

/** 设备字段的长度上限。与照片档案同类上限同量级，够写"六代传下来的机身"。 */
object DeviceLimits {
    const val MAX_NAME_LENGTH = 40
    const val MAX_BRAND_LENGTH = 30
    const val MAX_MODEL_LENGTH = 40
    const val MAX_FORMAT_LENGTH = 20
    const val MAX_NOTE_LENGTH = 200
}
