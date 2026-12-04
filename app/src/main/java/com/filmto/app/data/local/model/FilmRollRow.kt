package com.filmto.app.data.local.model

/**
 * 胶卷列表的数据库投影。
 *
 * `film_rolls` 自身没有任何"显示用"的文本字段——型号名在 `film_stocks` 里，
 * 所以列表必须 JOIN。用投影而不是返回两个实体：列表不需要 `createdAt` / `labName`
 * 这类详情才用到的列，查整行在滚动列表里是纯粹浪费。
 *
 * [photoCount] 是子查询而不是第三个 JOIN：一帧可以挂多张扫描版本，
 * 直接 JOIN `photo_records` 会让一帧变多行，卷的条目数在列表里翻倍。
 *
 * 字段名必须与 DAO 查询里的 `AS` 别名一致。
 */
data class FilmRollRow(
    val id: Long,
    val status: String,
    val loadedAt: Long?,
    val sentAt: Long?,
    val returnedAt: Long?,
    val nominalFrames: Int,
    val note: String?,
    val brand: String,
    val model: String,
    val format: String,
    val iso: Int,
    /** 胶片类型（D43）。枚举名而非序号，转换在 Repository 里做一次。 */
    val filmType: String,
    /** 封面标识（D43）。自定义型号为 null，卡片画占位。 */
    val coverKey: String?,
    /** 已挂到本卷的照片张数（只计主版本与未关联帧的独立照片，与首页口径一致）。 */
    val photoCount: Int,
)

/**
 * 帧选择项：编辑页给照片挑帧时用的最小投影。
 *
 * `frame_records` 一行有 10 列，而选择器只需要"第几帧 + 它是否已经有照片"。
 * 带上 [photoId] 让选择器能区分「空帧」与「已被占用的帧」——
 * 后者用户可以选（一帧多扫描版本是合法场景），但要在界面上标出来，
 * 否则他会以为自己正在把两张照片挤进同一帧。
 */
data class FrameChoiceRow(
    val frameId: Long,
    val frameNo: Int,
    val photoId: Long?,
)
