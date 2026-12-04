package com.filmto.app.domain.usecase

import com.filmto.app.core.time.CalendarDate
import com.filmto.app.domain.model.PhotoProfile
import com.filmto.app.domain.model.PhotoProfileDraft
import com.filmto.app.domain.model.PhotoProfileError
import com.filmto.app.domain.model.PhotoProfileLimits
import com.filmto.app.domain.model.PhotoProfileUpdateResult
import com.filmto.app.domain.repository.PhotoRepository
import java.time.ZoneId

/**
 * 保存照片档案里用户可编辑的五个字段（D39）。
 *
 * ## 为什么归一化与校验放在这里而不是页面
 *
 * 页面只负责「把输入框里的文本原样搬过来」。如果 trim / 空串转 null / 长度上限
 * 写在 Composable 里，下一次任何一个入口（批量编辑、导入时预填、以后的内联编辑）
 * 都要把同一套规则再抄一遍，抄漏一条就会在库里留下 `title = ""` 这种行。
 *
 * ## 校验只拦「确定性错误」
 *
 * 拦的是两类：字段长度超上限、日期逻辑自相矛盾（拍摄在未来、冲洗早于拍摄）。
 * **不拦**「拍摄日期为空但冲洗日期有值」这类可疑但合法的组合——用户可能只记得冲洗日，
 * 凭这点拦下来等于强迫他编一个拍摄日期，那才是真造假。
 *
 * ## 关联字段不在这里
 *
 * `filmRollId` / `cameraId` / `frameId` / `frameNo` 本阶段不可编辑：`film_rolls` 与
 * `camera_devices` 都是空表且没有建卷建相机功能，选择器没有可选项（D39）。
 * 等胶卷功能落地时，关联的赋值要连同「帧号非空必须有胶卷」的约束一起加进来——
 * 目前这个非法态在数据库层没有任何约束阻止。
 *
 * @param zone 日期校验用的时区。显式注入而非在内部读系统默认值，单测才能固定时区。
 * @param now 当前时刻。同样为了可测：判断「拍摄日期是否在未来」需要它。
 */
class UpdatePhotoProfileUseCase(
    private val photos: PhotoRepository,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val now: () -> Long = System::currentTimeMillis,
) {

    suspend operator fun invoke(
        photoId: Long,
        draft: PhotoProfileDraft,
    ): PhotoProfileUpdateResult {
        val title = draft.title.normalized()
        val note = draft.note.normalized()
        val location = draft.locationText.normalized()

        if (title != null && title.length > PhotoProfileLimits.MAX_TITLE_LENGTH) {
            return PhotoProfileUpdateResult.Invalid(PhotoProfileError.TITLE_TOO_LONG)
        }
        if (note != null && note.length > PhotoProfileLimits.MAX_NOTE_LENGTH) {
            return PhotoProfileUpdateResult.Invalid(PhotoProfileError.NOTE_TOO_LONG)
        }
        if (location != null && location.length > PhotoProfileLimits.MAX_LOCATION_LENGTH) {
            return PhotoProfileUpdateResult.Invalid(PhotoProfileError.LOCATION_TOO_LONG)
        }

        val shotAt = draft.shotAt
        val developedAt = draft.developedAt

        // 上界取「今天零点」而不是「此刻」：用此刻比较会把今天判成未来，
        // 用户填今天拍的照片会被无理由拦下
        if (shotAt != null && shotAt > CalendarDate.todayStart(zone, now())) {
            return PhotoProfileUpdateResult.Invalid(PhotoProfileError.SHOT_AT_IN_FUTURE)
        }

        // 同一天是合法（当天快洗），只有严格早于才矛盾
        if (shotAt != null && developedAt != null && developedAt < shotAt) {
            return PhotoProfileUpdateResult.Invalid(PhotoProfileError.DEVELOPED_BEFORE_SHOT)
        }

        val saved = photos.updateProfile(
            photoId = photoId,
            profile = PhotoProfile(
                title = title,
                note = note,
                shotAt = shotAt,
                developedAt = developedAt,
                locationText = location,
            ),
        )

        return if (saved) PhotoProfileUpdateResult.Saved else PhotoProfileUpdateResult.NotFound
    }

    /**
     * trim 之后空串变成 `null`。
     *
     * 全空格与空串是同一种意图（"我不想填"）。留成 `""` 会让详情页渲染一个
     * 高度为零的文本行，留成 `"   "` 更糟——它占一行但看起来是空的。
     */
    private fun String?.normalized(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
}
