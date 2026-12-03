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
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * 导入单个图片文件：复制到私有目录、计算摘要、生成缩略图。
 *
 * **为什么先写临时文件再改名**：摘要要在读完整个文件之后才知道，而落库需要摘要。
 * 直接写入最终文件名会先占一个错误的文件名，失败后留下难以识别的半截文件。
 *
 * 本类只做文件层的事，不碰数据库——"哪些该入库、重复了怎么办"属于 Repository 的职责。
 */
class PhotoImporter(
    private val context: Context,
    /** `filesDir/media/`。 */
    private val mediaRoot: File,
) {

    /** 临时文件目录。放在 mediaRoot 下保证与最终文件同盘，改名是原子的。 */
    private val tempDir: File = File(mediaRoot, TEMP_DIR_NAME)

    /**
     * 复制并分析一张图。
     *
     * @return 暂存结果；返回 null 表示该文件不是可解码的图片（例如选择器返回了损坏文件）。
     * @throws java.io.IOException 读取失败时抛出，由调用方计入失败数。
     */
    suspend fun stage(uri: String): StagedPhoto? = withContext(Dispatchers.IO) {
        val parsedUri = uri.toUri()
        val mimeType = context.contentResolver.getType(parsedUri) ?: DEFAULT_MIME_TYPE
        val extension = extensionFor(mimeType)

        val tempFile = prepareTempFile()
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

        val dateDir = LocalDate.now().format(DIR_DATE_FORMATTER)
        val baseName = checksum.take(CHECKSUM_NAME_LENGTH)
        val relativePath = "$dateDir/$baseName.$extension"
        val targetFile = File(mediaRoot, relativePath).apply { parentFile?.mkdirs() }
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }

        val thumbnailRelativePath = writeThumbnail(targetFile, "$dateDir/${baseName}_thumb.jpg", orientation)
            // 缩略图生成失败时退回原图：卡片会加载得慢一些，但不至于整张空白
            ?: relativePath

        StagedPhoto(
            relativePath = relativePath,
            thumbnailRelativePath = thumbnailRelativePath,
            mimeType = mimeType,
            width = width,
            height = height,
            fileSize = fileSize,
            checksum = checksum,
        )
    }

    /** 丢弃已暂存的文件（判定为重复时调用），避免私有目录堆积无主文件。 */
    suspend fun discard(staged: StagedPhoto) = withContext(Dispatchers.IO) {
        File(mediaRoot, staged.relativePath).delete()
        if (staged.thumbnailRelativePath != staged.relativePath) {
            File(mediaRoot, staged.thumbnailRelativePath).delete()
        }
    }

    private fun prepareTempFile(): File {
        if (!tempDir.exists() && !tempDir.mkdirs()) {
            Log.w(TAG, "临时目录创建失败，回退到 cacheDir")
            return File.createTempFile("import_", TEMP_SUFFIX, context.cacheDir)
        }
        return File.createTempFile("import_", TEMP_SUFFIX, tempDir)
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
     * 生成缩略图。
     *
     * 卡片只需要几百像素，直接用原图解码会在滚动时把内存打满（ARGB_8888 下
     * 一张 4000×3000 就是 48MB）。先按 inSampleSize 降采样再缩放。
     *
     * @return 缩略图相对路径；失败返回 null，由调用方回退原图。
     */
    private fun writeThumbnail(source: File, relativePath: String, orientation: Int): String? {
        val bitmap = runCatching {
            val sampled = decodeSampled(source, THUMBNAIL_MAX_EDGE)
            rotate(sampled, orientation)
        }.getOrElse { error ->
            Log.w(TAG, "缩略图解码失败", error)
            return null
        }

        val targetFile = File(mediaRoot, relativePath).apply { parentFile?.mkdirs() }
        val saved = runCatching {
            targetFile.outputStream().use { outStream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, THUMBNAIL_QUALITY, outStream)
            }
        }.getOrDefault(false)
        bitmap.recycle()

        return if (saved && targetFile.length() > 0L) relativePath else null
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

    private fun extensionFor(mimeType: String): String = when (mimeType.lowercase()) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        else -> "jpg"
    }

    /** 暂存结果，字段与 `PhotoAssetEntity` 一一对应。 */
    data class StagedPhoto(
        val relativePath: String,
        val thumbnailRelativePath: String,
        val mimeType: String,
        val width: Int,
        val height: Int,
        val fileSize: Long,
        val checksum: String,
    )

    private companion object {
        const val TAG = "PhotoImporter"
        const val TEMP_DIR_NAME = ".tmp"
        const val TEMP_SUFFIX = ".part"
        const val DEFAULT_MIME_TYPE = "image/jpeg"
        const val CHECKSUM_NAME_LENGTH = 16
        const val THUMBNAIL_MAX_EDGE = 720
        const val THUMBNAIL_QUALITY = 85
        const val COPY_BUFFER_SIZE = 64 * 1024
        val DIR_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM")
    }
}
