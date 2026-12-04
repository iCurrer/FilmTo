package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.FilmRollDetail
import com.filmto.app.domain.repository.FilmRollRepository
import kotlinx.coroutines.flow.Flow

/**
 * 订阅单卷详情（D42）。
 *
 * 只有一行转发，但仍然单独成一个类：页面不该直接持有 Repository，
 * 否则"哪一页能读什么"就没有地方声明了（ARCHITECTURE 的分层约束）。
 * 等详情页需要"顺便算一个余量"这类派生时，逻辑加在这里而不是 VM 里。
 *
 * @return 卷被删除时发 null，页面据此切到「已不存在」。
 */
class ObserveFilmRollDetailUseCase(
    private val rolls: FilmRollRepository,
) {

    operator fun invoke(rollId: Long): Flow<FilmRollDetail?> = rolls.observeDetail(rollId)
}
