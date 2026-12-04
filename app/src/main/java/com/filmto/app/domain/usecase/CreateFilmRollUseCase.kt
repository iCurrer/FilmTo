package com.filmto.app.domain.usecase

import com.filmto.app.core.time.CalendarDate
import com.filmto.app.domain.model.FilmRollDraft
import com.filmto.app.domain.model.RollCreation
import com.filmto.app.domain.model.RollCreationError
import com.filmto.app.domain.model.RollCreationResult
import com.filmto.app.domain.model.RollLimits
import com.filmto.app.domain.model.RollPersistResult
import com.filmto.app.domain.model.RollStatus
import com.filmto.app.domain.repository.FilmRollRepository
import java.time.ZoneId
import kotlinx.coroutines.CancellationException

/**
 * 建卷（D40）：归一化 → 校验 → 落库（含生成整卷的帧）。
 *
 * ## 为什么不用一个"必填"标记就够了
 *
 * `film_rolls.filmStockId` 是非空列，`FrameRecordEntity.frameNo` 参与唯一约束，
 * 这两处都吃不下"空值"或"0"。校验放在这里而不是靠数据库报错：
 * 数据库抛出的 `ConstraintViolationException` 到 UI 层只能显示成"创建失败"，
 * 用户不知道该改哪里。
 *
 * ## 只拦确定性错误
 *
 * 拦的是"填错了"：必填为空、数字解析不出、超出合理范围、装卷日期在未来。
 * **不拦**"装卷日期为空"——用户可能只记得年份，不填就是 null，
 * 逼他编一个日期才是真造假（同 `UpdatePhotoProfileUseCase` 的口径）。
 *
 * ## 型号冲突为什么单独返回
 *
 * 见 [RollCreationResult.StockConflict]：它是"型号库已有同型号但属性不同"，
 * 需要带上库里现值才能给出可行动的提示。
 *
 * @param zone 日期校验用的时区。显式注入而非读系统默认值，单测才能固定时区。
 * @param now 当前时刻。判断"装卷日期是否在未来"需要它。
 */
class CreateFilmRollUseCase(
    private val rolls: FilmRollRepository,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val now: () -> Long = System::currentTimeMillis,
) {

    suspend operator fun invoke(draft: FilmRollDraft): RollCreationResult {
        val brand = draft.brand.trim()
        val model = draft.model.trim()
        val format = draft.format.trim()
        val note = draft.note.trim().takeIf { it.isNotEmpty() }

        if (brand.isEmpty()) {
            return RollCreationResult.Invalid(RollCreationError.BRAND_BLANK)
        }
        if (model.isEmpty()) {
            return RollCreationResult.Invalid(RollCreationError.MODEL_BLANK)
        }
        if (format.isEmpty()) {
            return RollCreationResult.Invalid(RollCreationError.FORMAT_BLANK)
        }
        if (brand.length > RollLimits.MAX_BRAND_LENGTH ||
            model.length > RollLimits.MAX_MODEL_LENGTH ||
            format.length > RollLimits.MAX_FORMAT_LENGTH ||
            (note != null && note.length > RollLimits.MAX_NOTE_LENGTH)
        ) {
            return RollCreationResult.Invalid(RollCreationError.TEXT_TOO_LONG)
        }

        // 先判"解析不出来"再判"超范围"：两者用户要做的事不同——
        // 前者是"你打的不是数字"，后者是"这个数字不合理"
        val iso = draft.iso.trim().toIntOrNull()
            ?: return RollCreationResult.Invalid(RollCreationError.ISO_INVALID)
        if (iso !in RollLimits.ISO_RANGE) {
            return RollCreationResult.Invalid(RollCreationError.ISO_OUT_OF_RANGE)
        }

        val frames = draft.nominalFrames.trim().toIntOrNull()
            ?: return RollCreationResult.Invalid(RollCreationError.FRAMES_INVALID)
        if (frames !in RollLimits.FRAMES_RANGE) {
            return RollCreationResult.Invalid(RollCreationError.FRAMES_OUT_OF_RANGE)
        }

        // 上界取"今天零点"而不是"此刻"：用此刻比较会把今天判成未来，
        // 用户今天装的卷会被无理由拦下（同 UpdatePhotoProfileUseCase）
        val todayStart = CalendarDate.todayStart(zone, now())
        if (draft.loadedAt != null && draft.loadedAt > todayStart) {
            return RollCreationResult.Invalid(RollCreationError.LOADED_AT_IN_FUTURE)
        }

        // 冲洗日期两条校验（D42）：不能在未来、不能早于装卷。
        // 后者只在两个日期都有值时才有意义——只记得其中一个的情况很常见，
        // 缺一个就无从比较，硬拦会让"我只记得冲洗日期"的用户没法建卷
        if (draft.developedAt != null) {
            if (draft.developedAt > todayStart) {
                return RollCreationResult.Invalid(RollCreationError.DEVELOPED_AT_IN_FUTURE)
            }
            if (draft.loadedAt != null && draft.developedAt < draft.loadedAt) {
                return RollCreationResult.Invalid(RollCreationError.DEVELOPED_BEFORE_LOADED)
            }
        }

        // 填了冲洗日期 = 这卷已经洗好取回（D42）。状态直接落成 RETURNED 并用它补两个
        // 时间字段——`RETURNED` 的前置条件（DATA_MODEL §5）正是这两列非空。
        //
        // 这不是"跳级"：跳级约束管的是建卷之后那条 `NOT_STARTED → … → RETURNED` 的路径。
        // 建卷时直接给终态，语义是**补录一卷已经洗过的旧卷**，此时中间态从未发生过，
        // 也就无所谓跳过。反过来，如果只记日期不动状态，列表会出现
        // 「未开始 · 冲洗日期 2026.11.20」这种自相矛盾的一行。
        val returned = draft.developedAt != null
        val initialStatus = if (returned) RollStatus.RETURNED else RollStatus.NOT_STARTED

        val result = try {
            rolls.createRoll(
                RollCreation(
                    brand = brand,
                    model = model,
                    iso = iso,
                    format = format,
                    nominalFrames = frames,
                    loadedAt = draft.loadedAt,
                    note = note,
                    filmType = draft.filmType,
                    cover = draft.cover,
                    cameraId = draft.cameraId,
                    developedAt = draft.developedAt,
                    initialStatus = initialStatus,
                    returnedAt = draft.developedAt,
                    completedAt = draft.developedAt,
                ),
            )
        } catch (cancelled: CancellationException) {
            // 协程取消必须原样抛出：吞掉它会让"用户离开页面"变成"建卷悄悄失败"，
            // 而且在结构化并发里会留下一个被认为是正常完成的协程
            throw cancelled
        } catch (error: Exception) {
            // 不把其他异常往上抛：建卷是用户主动点的按钮，抛出去会变成崩溃页。
            // 这里只归成"可重试的失败"，具体原因由 data 层的异常描述承载
            return RollCreationResult.Failed
        }

        return when (result) {
            is RollPersistResult.Created -> RollCreationResult.Created(
                rollId = result.rollId,
                frameCount = result.frameCount,
                reusedStock = result.reusedStock,
            )

            is RollPersistResult.StockConflict -> RollCreationResult.StockConflict(
                existingIso = result.existingIso,
                existingFormat = result.existingFormat,
            )
        }
    }
}
