package com.filmto.app.domain.model

/**
 * 领域枚举：纯 Kotlin，无任何 Android / 数据库注解（遵守 ARCHITECTURE R1）。
 *
 * **存储约定**（DATA_MODEL §7）：数据库里一律存枚举名而非 `ordinal`。
 * 因此新增成员只能追加在末尾，禁止重排顺序后回退到序号存储——那会让历史数据整体错位。
 */

/** 胶卷类型。业务上决定冲洗工艺与色彩表现，UI 需要据此区分黑白/彩色。 */
enum class FilmType {
    COLOR_NEGATIVE,
    BW_NEGATIVE,
    COLOR_REVERSAL,
    BW_REVERSAL,

    /** 历史补档：只知道型号、无法确认类型时使用，不参与任何自动推断。 */
    UNKNOWN,
}

/**
 * 胶卷状态机（DATA_MODEL §5）：单向流转，不允许跳级与回退。
 * 顺序即流转顺序，禁止重排。
 */
enum class RollStatus {
    NOT_STARTED,
    SHOOTING,
    SHOT,
    DEVELOPING,
    RETURNED,
}

/** 库存变动原因。任何数量的变化都必须落一条流水，不允许只改剩余量。 */
enum class StockChangeReason {
    PURCHASE,
    CONSUME,
    INVENTORY,
    DAMAGE,
    EXPIRED,
    GIFT,
}

/** 设备类型。MVP 只做相机与镜头，机身附件暂不建模。 */
enum class DeviceType {
    CAMERA,
    LENS,
}

/** 导出格式。ZIP 仅用于多页 PDF 打包场景。 */
enum class ExportFormat {
    PDF,
    JPG,
    ZIP,
}

/** 导出任务状态。后台任务中断后不得停留在 RUNNING，启动时需校正为 FAILED。 */
enum class ExportStatus {
    QUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELED,
}
