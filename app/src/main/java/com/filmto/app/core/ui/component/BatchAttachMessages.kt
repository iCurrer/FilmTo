package com.filmto.app.core.ui.component

import androidx.annotation.StringRes
import com.filmto.app.R
import com.filmto.app.domain.model.BatchAttachResult

/**
 * 批量归卷结果 → 提示文案（D56）。
 *
 * 首页弹层与「建卷后自动归卷」都要报同一句话。映射写两份的下场是
 * 一处改了措辞另一处没改——用户从两个入口得到两种说法，反而更难信界面。
 * 所以规则只在这里，两边都调它（同 `RollCreationError.messageRes` 的做法）。
 */
@StringRes
fun BatchAttachResult.messageRes(): Int = when (this) {
    is BatchAttachResult.Attached ->
        if (assigned < requested) R.string.assign_result_partial else R.string.assign_result_full

    BatchAttachResult.NoEmptyFrames -> R.string.assign_result_no_frames
    is BatchAttachResult.FrameOccupied -> R.string.assign_result_occupied
    BatchAttachResult.PhotoMissing -> R.string.assign_result_missing
    BatchAttachResult.NothingToAttach -> R.string.assign_result_missing
    BatchAttachResult.Failed -> R.string.assign_result_failed
}

/** 与 [messageRes] 配套的占位符参数，顺序必须跟字符串资源一致。 */
fun BatchAttachResult.messageArgs(): List<Any> = when (this) {
    is BatchAttachResult.Attached ->
        if (assigned < requested) {
            listOf(assigned, firstFrameNo, lastFrameNo, requested - assigned)
        } else {
            listOf(assigned, firstFrameNo, lastFrameNo)
        }

    else -> emptyList()
}
