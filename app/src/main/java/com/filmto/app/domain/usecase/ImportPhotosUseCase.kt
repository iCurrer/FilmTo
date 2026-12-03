package com.filmto.app.domain.usecase

import com.filmto.app.domain.model.ImportResult
import com.filmto.app.domain.repository.PhotoRepository

/**
 * 批量导入照片。
 *
 * 目前只是转发 Repository，看起来"多一层"，保留它的理由是：
 * 导入前后必然要加规则（导入后自动关联当前胶卷、按 EXIF 补拍摄时间、超量提示等），
 * 这些规则属于领域，不该塞回数据层。空壳阶段也不新增测试负担——ARCHITECTURE §6
 * 要求每个 UseCase 至少一个用例，本类在导入规则落地时一并补测。
 */
class ImportPhotosUseCase(
    private val photoRepository: PhotoRepository,
) {

    suspend operator fun invoke(uris: List<String>): ImportResult {
        if (uris.isEmpty()) return ImportResult(importedCount = 0, duplicateCount = 0, failedCount = 0)
        return photoRepository.importPhotos(uris)
    }
}
