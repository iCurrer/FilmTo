package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.FrameOption
import com.filmto.app.domain.repository.FilmRollRepository
import kotlinx.coroutines.flow.Flow

/**
 * 胶卷列表与帧选项的读取入口（D40）。
 *
 * 两个方法放在一起而不是拆成两个 UseCase：它们的读取对象不同（卷 / 帧），
 * 但**服务的是同一条交互**——胶卷列表页要卷，编辑页选完卷要帧。
 * 拆开后两个 UseCase 各自只有一个一行方法，反而让调用方多一个构造参数。
 *
 * 这一层目前只是透传。留着它不是"为了将来可能需要"的占位：
 * 它让 UI 层不必知道 `FilmRollRepository` 的存在，从而保持
 * 「Screen / ViewModel 只依赖 UseCase」这条分层约束（ARCHITECTURE R5）。
 * 一旦开始做"只显示有照片的卷"或"按状态分组"这类口径变化，
 * 过滤逻辑会落在这里而不是散进 ViewModel。
 */
class ObserveFilmRollsUseCase(
    private val rolls: FilmRollRepository,
) {

    operator fun invoke(): Flow<List<FilmRollSummary>> = rolls.observeRolls()

    /**
     * 某一卷的帧选项。
     *
     * 换卷时必须用新的 rollId 重新订阅——`flatMapLatest` 负责这件事，
     * 旧的订阅会被取消，不会出现"选第二卷时还收到第一卷的帧"。
     */
    fun frameOptions(rollId: Long): Flow<List<FrameOption>> = rolls.observeFrameOptions(rollId)
}
