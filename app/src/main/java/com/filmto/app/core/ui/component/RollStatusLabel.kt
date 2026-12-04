package com.filmto.app.core.ui.component

import androidx.annotation.StringRes
import com.filmto.app.R
import com.filmto.app.domain.model.RollStatus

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
