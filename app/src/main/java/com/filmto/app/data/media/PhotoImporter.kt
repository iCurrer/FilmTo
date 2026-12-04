package com.filmto.app.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import androidx.core.graphics.scale
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * 导入单个图片文件：复制到**临时文件**、计算摘要、生成缩略图。
 *
 * ## 生命周期（D45）
 *
 * ```
 * stage()           → mediaRoot/.tmp/ 下的临时原图 + 临时缩略图，只算摘要，不定正式路径
 * commit()          → 提升到唯一的正式路径（冲突换名，绝不覆盖）
 * discardStaged()   → 判重命中时调用，只删临时文件
 * discardCommitted()→ 写库失败时调用，删本次独占的正式文件
 * ```
 *
 * **旧实现没有这个分层**：`stage()` 直接把文件放到按「日期 + 摘要前缀」算出的
 * 正式路径上，判重却在之后，于是重复导入时 `discard()` 删掉的是既有档案
 * 正在引用的那个文件——记录还在，原图没了，且重新导入无法自愈。
 *
 * ## 为什么临时文件必须与正式文件同盘
 *
 * `renameTo` 在同一文件系统内才是原子的。早期有一条「临时目录创建失败就回退
 * cacheDir」的分支，那会把改名退化成跨盘复制，中途失败就留下半截文件。
 * 该分支已删除：宁可让这一张导入失败，也不要留下无法判断完整性的文件。
 *
 * 本类只做文件层的事，不碰数据库——「哪些该入库、重复了怎么办」属于 Repository。
 */
class PhotoImporter(
    private val context: Context,
    /** `filesDir/media/`。 */
    mediaRoot: File,
) : PhotoStager {

    private val store = ImportFileStore(mediaRoot)
    private val committer = PhotoCommitter(store)

    /**
     * 复制并分析一张图，**只写临时文件**。
     *
     * @return null 表示该文件不是可解码的图片（例如选择器返回了损坏文件）。
     * @throws java.io.IOException 读取失败时抛出，由调用方计入失败数。
     */
    override suspend fun stage(uri: String): StagedPhoto? = withContext(Dispatchers.IO) {
        val parsedUri = uri.toUri()
        val mimeType = context.contentResolver.getType(parsedUri) ?: DEFAULT_MIME_TYPE
        val extension = extensionFor(mimeType)

        val tempFile = store.newTempFile(extension)
        val (checksum, fileSize) = try {
            copyAndDigest(parsedUri, tempFile)
        } catch (io: Exception) {
            tempFile.delete()
            throw io
        }

        val bounds = readBounds(tempFile)
        if (bounds == null) {
            tempFile.delete()
            Log.w(TAG, "无法解码为图片，跳过：$uri")
            return@withContext null
        }

        val orientation = readOrientation(tempFile)
        val (width, height) = applyOrientationToSize(bounds, orientation)
        val tempThumbnail = writeThumbnail(tempFile, orientation)

        StagedPhoto(
            tempOriginal = tempFile,
            tempThumbnail = tempThumbnail,
            mimeType = mimeType,
            width = width,
            height = height,
            fileSize = fileSize,
            checksum = checksum,
        )
    }

    override suspend fun commit(staged: StagedPhoto): CommittedPhoto = withContext(Dispatchers.IO) {
        committer.commit(staged)
    }

    override suspend fun discardStaged(staged: StagedPhoto) = withContext(Dispatchers.IO) {
        committer.discardStaged(staged)
    }

    override suspend fun discardCommitted(committed: CommittedPhoto) = withContext(Dispatchers.IO) {
        committer.discardCommitted(committed)
    }

    /** 流式复制并同时计算 SHA-256，避免为了算摘要把整张图再读一遍。 */
    private fun copyAndDigest(source: Uri, target: File): Pair<String, Long> {
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L

        val input = context.contentResolver.openInputStream(source)
            ?: throw java.io.IOException("无法打开输入流：$source")
        input.use { inStream ->
            target.outputStream().use { outStream ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    val read = inStream.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    outStream.write(buffer, 0, read)
                    totalBytes += read
                }
            }
        }
        val hex = digest.digest().joinToString(separator = "") { byte -> "%02x".format(byte) }
        return hex to totalBytes
    }

    private fun readBounds(file: File): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        return if (options.outWidth > 0 && options.outHeight > 0) {
            options.outWidth to options.outHeight
        } else {
            null
        }
    }

    private fun readOrientation(file: File): Int = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    /**
     * 旋转 90/270 度时交换宽高。
     *
     * 不交换会让竖拍照片在瀑布流里被算成一个横版的宽高比，
     * 卡片高度随之错误，滚动时出现跳动。
     */
    private fun applyOrientationToSize(bounds: Pair<Int, Int>, orientation: Int): Pair<Int, Int> =
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_ROTATE_270,
            ExifInterface.ORIENTATION_TRANSPOSE,
            ExifInterface.ORIENTATION_TRANSVERSE,
            -> bounds.second to bounds.first

            else -> bounds
        }

    /**
     * 生成缩略图，写入**临时文件**。
     *
     * 卡片只需要几百像素，直接用原图解码会在滚动时把内存打满（ARGB_8888 下
     * 一张 4000×3000 就是 48MB）。先按 inSampleSize 降采样再缩放。
     *
     * @return 临时缩略图文件；失败返回 null（调用方回退原图），
     *   失败时**不留半截文件**——那会变成永不回收的垃圾。
     */
    private fun writeThumbnail(source: File, orientation: Int): File? {
        val bitmap = runCatching {
            val sampled = decodeSampled(source, THUMBNAIL_MAX_EDGE)
            rotate(sampled, orientation)
        }.getOrElse { error ->
            Log.w(TAG, "缩略图解码失败", error)
            return null
        }

        val targetFile = runCatching { store.newTempFile(THUMBNAIL_EXTENSION) }.getOrNull()
        if (targetFile == null) {
            bitmap.recycle()
            return null
        }

        val saved = runCatching {
            targetFile.outputStream().use { outStream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, THUMBNAIL_QUALITY, outStream)
            }
        }.getOrDefault(false)
        bitmap.recycle()

        if (!saved || targetFile.length() <= 0L) {
            store.delete(targetFile)
            return null
        }
        return targetFile
    }

    private fun decodeSampled(file: File, maxEdge: Int): Bitmap {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)

        var sampleSize = 1
        while (max(options.outWidth, options.outHeight) / (sampleSize * 2) >= maxEdge) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
            ?: throw IllegalStateException("解码返回 null: ${file.name}")

        val longEdge = max(decoded.width, decoded.height)
        if (longEdge <= maxEdge) return decoded

        val scale = maxEdge.toFloat() / longEdge
        val scaled = decoded.scale(
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
        )
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    private fun rotate(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }

            else -> return source
        }
        val rotated = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (rotated !== source) source.recycle()
        return rotated
    }

    private companion object {
        const val TAG = "PhotoImporter"
        const val DEFAULT_MIME_TYPE = "image/jpeg"
        const val THUMBNAIL_MAX_EDGE = 720
        const val THUMBNAIL_QUALITY = 85
        const val THUMBNAIL_EXTENSION = "jpg"
        const val COPY_BUFFER_SIZE = 64 * 1024
    }
}
