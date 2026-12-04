package com.filmto.app.data.media

import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * 一张图的**暂存结果**（D45）。
 *
 * 与旧实现的区别只有一处，但它是这次修复的核心：**这里没有正式路径**。
 * 暂存阶段只产生临时文件，正式路径要等判重通过、由 [PhotoCommitter.commit]
 * 提升时才确定。旧实现把「最终路径」写进暂存结果，于是判重失败（= 重复）时
 * 只能删那个已经是正式路径的文件——而那个文件可能早被别的档案记录引用着。
 */
data class StagedPhoto(
    val tempOriginal: File,
    val tempThumbnail: File?,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val fileSize: Long,
    val checksum: String,
)

/**
 * 一张图的**落盘结果**：文件已经在私有目录里，路径唯一且尚未被任何记录引用。
 *
 * 「尚未被引用」是 [PhotoCommitter.discardCommitted] 敢直接删的依据——
 * 路径由 [ImportFileStore.promote] 保证唯一，所以这份文件只可能属于本次导入。
 */
data class CommittedPhoto(
    val relativePath: String,
    val thumbnailRelativePath: String,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val fileSize: Long,
    val checksum: String,
)

/**
 * 导入的文件层契约。
 *
 * 抽成接口的唯一目的是让 `importPhotos` 能在纯 JVM 里跑：真正读相册的
 * `stage()` 依赖 `ContentResolver` 与 `BitmapFactory`，不可能在单测里调用，
 * 而「判重后该删哪个路径」这个出过事故的判断必须被测试覆盖。
 *
 * 生产实现是 [PhotoImporter]，测试实现只伪造「从 URI 读字节」那一步，
 * `commit` / `discard*` 走的是**同一份真实逻辑**（[PhotoCommitter]）。
 */
interface PhotoStager {
    /** @return null 表示不是可解码的图片；抛 IOException 表示读取失败。 */
    suspend fun stage(uri: String): StagedPhoto?

    /** 把临时文件提升为唯一的正式路径。**只能调用一次**。 */
    suspend fun commit(staged: StagedPhoto): CommittedPhoto

    /** 丢弃暂存文件。**只删临时文件**，不碰任何正式路径。 */
    suspend fun discardStaged(staged: StagedPhoto)

    /** 回滚一次已提交但未写库的文件。调用方必须确认它没被任何记录引用。 */
    suspend fun discardCommitted(committed: CommittedPhoto)
}

/**
 * 暂存 / 提交 / 回滚的**路径策略**（D45）。
 *
 * 全是纯 `java.io` + `java.time`，没有 Android 依赖，因此可以在 JVM 单测里
 * 用真实文件系统验证「重复导入不删原图」这条性质。
 *
 * ## 为什么 `today` 是构造参数
 *
 * 正式路径按 `yyyy/MM/` 分目录，跨月导入会落到不同目录。把时钟注进来，
 * 测试才能确定性地构造「同月重复」与「跨月重复」两种场景，而不是等真实时间。
 */
class PhotoCommitter(
    private val store: ImportFileStore,
    private val today: () -> LocalDate = { LocalDate.now() },
) {

    /**
     * 提升到正式路径。
     *
     * 文件名用 checksum 前 16 位：既足够避免日常重名，又比全 64 位短。
     * **但这只是命名习惯，不再是唯一性保证**——唯一性由
     * [ImportFileStore.promote] 的「目标已存在就换名字」负责。两者分开的意义：
     * 换命名规则不会让唯一性失去保障，反之亦然。
     */
    fun commit(staged: StagedPhoto): CommittedPhoto {
        val dateDirectory = today().format(DIR_DATE_FORMATTER)
        val baseName = staged.checksum.take(CHECKSUM_NAME_LENGTH)
        val extension = extensionFor(staged.mimeType)

        val relativePath = store.promote(staged.tempOriginal, "$dateDirectory/$baseName.$extension")

        // 缩略图失败时退回原图：卡片会加载得慢一些，但不至于整张空白
        val thumbnailRelativePath = staged.tempThumbnail
            ?.let { store.promote(it, "$dateDirectory/${baseName}_thumb.jpg") }
            ?: relativePath

        return CommittedPhoto(
            relativePath = relativePath,
            thumbnailRelativePath = thumbnailRelativePath,
            mimeType = staged.mimeType,
            width = staged.width,
            height = staged.height,
            fileSize = staged.fileSize,
            checksum = staged.checksum,
        )
    }

    /**
     * 丢弃暂存文件。
     *
     * **这是 9.2 事故的修复点。** 判重命中时只能走到这里，而这里只删
     * `mediaRoot/.tmp/` 下的临时文件。旧实现删的是 `staged.relativePath`，
     * 那是正式路径，也就是既有档案记录指向的文件。
     */
    fun discardStaged(staged: StagedPhoto) {
        store.delete(staged.tempOriginal)
        store.delete(staged.tempThumbnail)
    }

    /**
     * 回滚已提交的文件（数据库写入失败时调用）。
     *
     * 安全性来自 [ImportFileStore.promote] 的唯一性保证：这份路径不可能
     * 被别的记录引用，所以删它不会伤到任何人。
     */
    fun discardCommitted(committed: CommittedPhoto) {
        store.delete(committed.relativePath)
        if (committed.thumbnailRelativePath != committed.relativePath) {
            store.delete(committed.thumbnailRelativePath)
        }
    }

    private companion object {
        const val CHECKSUM_NAME_LENGTH = 16
        val DIR_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM")
    }
}

/**
 * 扩展名只由 MIME 推，不看原文件名。
 *
 * 原文件名可能是 `IMG_0001.HEIC` 而内容已经被选择器转码成 JPEG，
 * 用原名会把 jpg 存成 `.heic`，缩略图与分享都会出错。
 */
internal fun extensionFor(mimeType: String): String = when (mimeType.lowercase()) {
    "image/png" -> "png"
    "image/webp" -> "webp"
    else -> "jpg"
}
