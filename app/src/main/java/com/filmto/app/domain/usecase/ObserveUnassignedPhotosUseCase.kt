package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.PhotoChoice
import com.filmto.app.domain.repository.PhotoRepository
import kotlinx.coroutines.flow.Flow

/**
 * 帧关联选择器的候选照片（D46）：还没归帧的那些。
 *
 * 只有一行转发，但仍然单独成类——页面不许直接持有 Repository（ARCHITECTURE §3），
 * 而「候选是谁」是一条业务定义（未归帧），写在接口名上比留在 SQL 里更难被改错。
 */
class ObserveUnassignedPhotosUseCase(
    private val photos: PhotoRepository,
) {

    operator fun invoke(): Flow<List<PhotoChoice>> = photos.observeUnassignedPhotos()
}
