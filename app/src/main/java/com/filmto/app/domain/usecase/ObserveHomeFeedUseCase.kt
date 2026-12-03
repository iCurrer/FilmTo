package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.HomeFeed
import com.filmto.app.domain.model.HomeSummary
import com.filmto.app.domain.repository.CameraRepository
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.repository.PhotoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * 组合首页所需的三类数据：照片卡片、照片总数、卷数、设备数。
 *
 * 之所以要有这个 UseCase 而不是让 ViewModel 直接调三个 Repository：
 * "首页统计条"是一处**跨聚合的取数规则**（哪个状态算已拍摄、归档设备是否计入），
 * 规则只能有一份，散落到 ViewModel 里迟早出现两个页面算法不一致。
 *
 * @param cardLimit 首页卡片上限。统计条的数字不受此限制，走独立的计数查询。
 */
class ObserveHomeFeedUseCase(
    private val photos: PhotoRepository,
    private val rolls: FilmRollRepository,
    private val cameras: CameraRepository,
) {

    operator fun invoke(cardLimit: Int = DEFAULT_CARD_LIMIT): Flow<HomeFeed> = combine(
        photos.observeCards(cardLimit),
        photos.observeVisibleCount(),
        rolls.observeShotRollCount(),
        cameras.observeActiveDeviceCount(),
    ) { cards, photoCount, shotRolls, activeCameras ->
        HomeFeed(
            summary = HomeSummary(
                shotRollCount = shotRolls,
                photoCount = photoCount,
                cameraCount = activeCameras,
            ),
            cards = cards,
        )
    }

    private companion object {
        /** 首屏加载量：约 3~4 屏内容，兼顾首帧速度与滚动连续性。 */
        const val DEFAULT_CARD_LIMIT = 60
    }
}
