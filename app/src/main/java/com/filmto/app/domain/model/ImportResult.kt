package com.filmto.app.domain.model

/**
 * 一次批量导入的结果。
 *
 * 三个计数分开返回而不是只给"成功/失败"：重复导入不是错误，它是用户最常见的行为
 * （同一批扫描图选了两次），提示语必须能区分"跳过"和"失败"。
 *
 * @param importedPhotoIds 本次**真正入库**的照片 id，按导入顺序（D56）。
 *   导入后归卷靠它把「这一批」精确送到某一卷——用"所有未归帧照片"代替会把
 *   上一批没归卷的照片也一起卷进来。重复与失败的不进这个列表。
 */
data class ImportResult(
    val importedCount: Int,
    val duplicateCount: Int,
    val failedCount: Int,
    val importedPhotoIds: List<Long> = emptyList(),
) {
    val totalCount: Int
        get() = importedCount + duplicateCount + failedCount
}
