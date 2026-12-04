package com.filmto.app.domain.usecase

import com.filmto.app.core.time.CalendarDate
import com.filmto.app.domain.model.PhotoProfile
import com.filmto.app.domain.model.PhotoProfileDraft
import com.filmto.app.domain.model.PhotoProfileError
import com.filmto.app.domain.model.PhotoProfileLimits
import com.filmto.app.domain.model.PhotoProfileUpdateResult
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.repository.PhotoRepository
import java.time.ZoneId

/**
 * 保存照片档案里用户可编辑的字段（D39 五个文本/日期字段，D40 补上胶卷与帧号）。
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
 * ## 关联字段的三条规则（D40）
 *
 * 1. **帧号必须有卷**：`frameNo != null && filmRollId == null` 直接拒绝。这是数据模型
 *    里明令禁止的非法态，而数据库层没有任何约束能阻止它——`frameNo` 与 `filmRollId`
 *    是两个独立可空列，这里是唯一防线。
 * 2. **帧号必须属于该卷**：帧号要翻译成 `frameId` 才能填强关联列，翻译失败说明
 *    这个帧号不在该卷里（切换卷时没清空旧帧号就会这样）。静默接受会让详情页
 *    显示一个永远点不开的帧号。
 * 3. **只挂卷不挂帧是合法的**：用户记得是这卷拍的，但不记得第几张。
 *    这时 `frameId` 与 `frameNo` 一起写 null，不能留旧值。
 *
 * @param photos 照片档案仓库。
 * @param rolls 胶卷仓库。只用来把帧号翻译成 `frameId`，以及校验帧归属。
 * @param zone 日期校验用的时区。显式注入而非在内部读系统默认值，单测才能固定时区。
 * @param now 当前时刻。同样为了可测：判断「拍摄日期是否在未来」需要它。
 */
class UpdatePhotoProfileUseCase(
    private val photos: PhotoRepository,
    private val rolls: FilmRollRepository,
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

        // ---- 关联字段（D40） ----
        val rollId = draft.filmRollId
        val frameNo = draft.frameNo

        // 有帧号没卷：PRD F1 明令禁止的非法态。数据库层拦不住，只能在这里拦
        if (rollId == null && frameNo != null) {
            return PhotoProfileUpdateResult.Invalid(PhotoProfileError.FRAME_WITHOUT_ROLL)
        }

        // 帧号 → frameId。强关联列必须指向真实的帧记录，否则详情页从 frame_records
        // 取曝光参数会取到 null，而 frameNo 仍显示"第 12 帧"，看着有信息其实是空的
        var frameId: Long? = null
        if (rollId != null && frameNo != null) {
            val frame = rolls.findFrame(rollId, frameNo)
                ?: return PhotoProfileUpdateResult.Invalid(PhotoProfileError.FRAME_NOT_IN_ROLL)
            frameId = frame.frameId
        }

        val saved = photos.updateProfile(
            photoId = photoId,
            profile = PhotoProfile(
                title = title,
                note = note,
                shotAt = shotAt,
                developedAt = developedAt,
                locationText = location,
                filmRollId = rollId,
                frameId = frameId,
                // 帧号与 frameId 同进同退：只挂卷不挂帧时两个一起写 null，
                // 不能只清 frameId 而留着 frameNo（那就是"有帧号没帧记录"）
                frameNo = frameId?.let { frameNo },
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
