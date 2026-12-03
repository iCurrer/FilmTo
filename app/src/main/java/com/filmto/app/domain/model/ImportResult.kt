package com.filmto.app.domain.model

/**
 * 一次批量导入的结果。
 *
 * 三个计数分开返回而不是只给"成功/失败"：重复导入不是错误，它是用户最常见的行为
 * （同一批扫描图选了两次），提示语必须能区分"跳过"和"失败"。
 */
data class ImportResult(
    val importedCount: Int,
    val duplicateCount: Int,
    val failedCount: Int,
) {
    val totalCount: Int
        get() = importedCount + duplicateCount + failedCount
}
