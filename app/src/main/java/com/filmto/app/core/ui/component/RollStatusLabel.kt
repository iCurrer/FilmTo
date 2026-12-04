package com.filmto.app.core.ui.component

import androidx.annotation.StringRes
import com.filmto.app.R
import com.filmto.app.domain.model.RollAdvanceRejection
import com.filmto.app.domain.model.RollStatus
import com.filmto.app.domain.model.RollTransition

/**
 * 胶卷状态 → 文案。
 *
 * 放在 `core/ui/component` 而不是某一个 feature 里：详情页（§12 的「胶卷状态」行）
 * 与胶卷列表页（每张卡片的状态后缀）都要用这套映射。
 *
 * 这不是"提前抽象"：复制一份之后，改一处漏一处会让同一条数据在两个页面显示成
 * 不同状态名，而这种不一致极难被发现——用户只会觉得"这里显示的和刚才不一样"。
 *
 * 映射放在 feature 层而不是 domain：`RollStatus` 是纯枚举，
 * 一旦它带上 `@StringRes`，domain 就反向依赖了资源与 Android（ARCHITECTURE R1）。
 */
@StringRes
fun RollStatus.labelRes(): Int = when (this) {
    RollStatus.NOT_STARTED -> R.string.detail_roll_status_not_started
    RollStatus.SHOOTING -> R.string.detail_roll_status_shooting
    RollStatus.SHOT -> R.string.detail_roll_status_shot
    RollStatus.DEVELOPING -> R.string.detail_roll_status_developing
    RollStatus.RETURNED -> R.string.detail_roll_status_returned
}

/**
 * 状态流转按钮的文案（D47）。
 *
 * 用动词而不是目标状态名：「已拍完」是一个状态，「拍完了」是一个动作。
 * 按钮上写状态名，用户会以为那是当前状态而不是点下去会发生什么。
 */
@StringRes
fun RollTransition.actionLabelRes(): Int = when (this) {
    RollTransition.START_SHOOTING -> R.string.roll_advance_start
    RollTransition.FINISH_SHOOTING -> R.string.roll_advance_finish
    RollTransition.SEND_TO_LAB -> R.string.roll_advance_send
    RollTransition.MARK_RETURNED -> R.string.roll_advance_return
}

/**
 * 需要日期的那两步，日历弹窗的标题。
 *
 * 不能省：同一个日历组件在这里被调两次，差的就是这一行字。
 * 没有标题时用户只看到「确定 / 取消」，无法回答"我在选哪个日期"。
 */
@StringRes
fun RollTransition.dateLabelRes(): Int? = when (this) {
    RollTransition.SEND_TO_LAB -> R.string.roll_field_sent_at
    RollTransition.MARK_RETURNED -> R.string.roll_field_returned_at
    RollTransition.START_SHOOTING, RollTransition.FINISH_SHOOTING -> null
}

/**
 * 流转被拒绝的原因 → 文案（D47）。
 *
 * 每一条都要说清"哪里不对"，而不是统一「操作失败」：`DATE_BEFORE_SENT`
 * 与 `DATE_BEFORE_LOADED` 对用户来说是完全不同的两件事，
 * 前者说明取回早于送洗（可能是送洗日填错了），后者说明日期早于装卷。
 */
@StringRes
fun RollAdvanceRejection.rejectMessageRes(): Int = when (this) {
    RollAdvanceRejection.ALREADY_RETURNED -> R.string.roll_advance_reject_returned
    RollAdvanceRejection.DATE_REQUIRED -> R.string.roll_advance_reject_date_required
    RollAdvanceRejection.DATE_IN_FUTURE -> R.string.roll_advance_reject_future
    RollAdvanceRejection.DATE_BEFORE_LOADED -> R.string.roll_advance_reject_before_loaded
    RollAdvanceRejection.DATE_BEFORE_SENT -> R.string.roll_advance_reject_before_sent
}
