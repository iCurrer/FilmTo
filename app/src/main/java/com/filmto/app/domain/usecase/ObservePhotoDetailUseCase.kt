package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.repository.PhotoRepository
import kotlinx.coroutines.flow.Flow

/**
 * 读取单张照片的完整详情。
 *
 * 目前同样是转发，但保留下来的理由和 [ImportPhotosUseCase] 一样：详情页迟早要加
 * 「同卷同帧的其他版本」「前后相邻帧」这类跨聚合内容，届时规则写在这里，
 * 页面不用改签名。
 *
 * @return null 表示档案已不存在（被删除）。这是状态不是错误，见 [PhotoRepository.observeDetail]。
 */
class ObservePhotoDetailUseCase(
    private val photos: PhotoRepository,
) {

    operator fun invoke(photoId: Long): Flow<PhotoDetail?> = photos.observeDetail(photoId)
}
