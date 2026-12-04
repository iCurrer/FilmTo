package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.repository.PhotoRepository

/**
 * 删除一条照片档案（D38）。
 *
 * 目前只是转发 Repository，保留这一层的理由与 [ImportPhotosUseCase] 相同：
 * 删除前后必然要加领域规则（例如「这一帧的最后一张扫描图被删时，是否把整帧标记为未扫描」
 * 「是否允许批量删除」），这些规则不属于数据层。
 *
 * 本类**不做**"确认"这类交互判断：确认对话框属于 UI，领域层只回答"删了之后留下什么"。
 */
class DeletePhotoUseCase(
    private val photoRepository: PhotoRepository,
) {

    /**
     * @param deleteOriginalFile 用户是否显式勾选了"同时删除原始图片副本"。
     *   调用方不要在这里替用户默认成 true——默认值由 UI 决定，且必须是 false。
     * @return 原始文件的实际处置结果，供界面决定是否需要提示残留文件。
     */
    suspend operator fun invoke(
        photoId: Long,
        deleteOriginalFile: Boolean,
    ): FileDeletionOutcome = photoRepository.deletePhoto(
        photoId = photoId,
        deleteOriginalFile = deleteOriginalFile,
    )
}
