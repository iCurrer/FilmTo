package com.filmto.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.filmto.app.domain.model.RollStatus

/**
 * 胶卷与帧（对应 DATA_MODEL §3 的 FilmRoll / FrameRecord）。
 *
 * 这两张表是"照片 → 胶卷 → 设备/时间/参数"追溯链的中段，也是本项目区别于普通相册的核心。
 */

@Entity(
    tableName = "film_rolls",
    indices = [
        Index(value = ["status"]),
        Index(value = ["filmStockId"]),
        Index(value = ["cameraId"]),
    ],
)
data class FilmRollEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val filmStockId: Long,
    val cameraId: Long? = null,
    /** 装卷日期。用户可能只记得月份，允许为空。 */
    val loadedAt: Long? = null,
    val status: RollStatus = RollStatus.NOT_STARTED,
    /** 本卷实际可拍张数，默认取型号标称值，可被用户改写（如自己分装不足 36 张）。 */
    val nominalFrames: Int,
    val labName: String? = null,
    /** 送洗日期。进入 [RollStatus.DEVELOPING] 前必须非空（DATA_MODEL §5）。 */
    val sentAt: Long? = null,
    /**
     * 冲洗完成日期（D42）。与 [sentAt] 是两个日期：送洗是交给冲印店，冲洗是拿到成片。
     *
     * 建卷时填了它，等于宣布「这卷已经洗好取回」，所以建卷会把状态直接落成
     * [RollStatus.RETURNED] 并用它补 [returnedAt] 与 [completedAt]
     * （见 `CreateFilmRollUseCase`）。这是一卷**补录**的初始状态，不是一次状态流转，
     * 因此不违反「禁止跳级」——跳级约束管的是建卷之后的那条路径。
     */
    val developedAt: Long? = null,
    /** 取回日期。 */
    val returnedAt: Long? = null,
    /** 归档完成时间，与 [returnedAt] 一起作为进入 [RollStatus.RETURNED] 的前置条件。 */
    val completedAt: Long? = null,
    val note: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * 拍摄记录：一卷里的第 N 帧。
 *
 * 曝光参数用文本而非数值（[aperture] / [shutter] / [exposureComp]）：
 * 用户实际输入的是 "f/2.8"、"1/125"、"+1EV" 这类带单位的写法，强行拆成数值列
 * 会在"1/125"变成 0.008 时产生歧义。若后续需要按参数统计，再增加数值列做派生存储。
 *
 * 唯一约束 `(filmRollId, frameNo)`：一帧一号，禁止重号——重号会让扫描图关联到错误的帧。
 */
@Entity(
    tableName = "frame_records",
    indices = [
        Index(value = ["filmRollId", "frameNo"], unique = true),
        Index(value = ["lensId"]),
    ],
)
data class FrameRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val filmRollId: Long,
    val frameNo: Int,
    val shotAt: Long? = null,
    val aperture: String? = null,
    val shutter: String? = null,
    val exposureComp: String? = null,
    val lensId: Long? = null,
    val locationText: String? = null,
    val note: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
