package com.filmto.app.data.local.model

/**
 * 胶卷详情的数据库投影（D42）。
 *
 * 与 [FilmRollRow]（列表投影）的区别：详情页要 `filmType` / `coverKey` / 相机名 /
 * 冲洗日期这几列，列表不需要。合成一个更宽的投影会让列表每次查询都多读四列，
 * 而列表是滚动时反复重组的地方。
 *
 * [cameraName] 来自 `LEFT JOIN camera_devices`：`cameraId` 可空，用户允许不选相机，
 * 也允许后来把设备归档（归档不删行，名字仍能解析）。所以这里是 `String?`，
 * 三层 null 语义一致：卷没填相机 → null；相机行不存在（异常数据）→ 也是 null。
 */
data class FilmRollDetailRow(
    val id: Long,
    val status: String,
    val nominalFrames: Int,
    val loadedAt: Long?,
    val developedAt: Long?,
    val sentAt: Long?,
    val returnedAt: Long?,
    val note: String?,
    val brand: String,
    val model: String,
    val format: String,
    val iso: Int,
    val filmType: String,
    val coverKey: String?,
    val cameraName: String?,
    /** 已挂到本卷的照片张数，口径与列表一致（主版本 + 未关联帧的独立照片）。 */
    val photoCount: Int,
)

/**
 * 胶卷详情页「帧网格」的一格（D42）。
 *
 * [photoId] 为 null 表示这一帧没拍/没导，是正常状态而不是数据缺失——
 * 用户很少拍满 36 张，空格必须画出来，否则"这卷还剩几格"就看不出来。
 *
 * [thumbnailPath] 是 `photo_assets` 里的相对路径，与首页卡片同源；
 * 为 null 时界面画占位底色（照片文件被外部清理掉的情况在真机上一定会遇到）。
 */
data class FrameCellRow(
    val frameNo: Int,
    val photoId: Long?,
    val thumbnailPath: String?,
)
