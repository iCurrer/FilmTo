package com.filmto.app.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.filmto.app.data.local.FilmtoDatabase
import com.filmto.app.data.local.dao.CameraDeviceDao
import com.filmto.app.data.local.dao.FilmRollDao
import com.filmto.app.data.local.dao.PhotoAssetDao
import com.filmto.app.data.local.dao.PhotoRecordDao
import com.filmto.app.data.local.entity.PhotoAssetEntity
import com.filmto.app.data.local.entity.PhotoRecordEntity
import com.filmto.app.data.local.model.PhotoCardRow
import com.filmto.app.data.local.model.PhotoDetailRow
import com.filmto.app.data.media.PhotoImporter
import com.filmto.app.domain.model.ImportResult
import com.filmto.app.domain.model.PhotoCard
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.repository.CameraRepository
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.repository.PhotoRepository
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 数据层的 Repository 实现。
 *
 * 三个实现都很薄，这是**有意的**：这一层只做两件事——
 * 1. 实体/投影 → 领域模型的映射；
 * 2. 把存储细节（相对路径、SQL 口径、文件操作）挡在领域层之外。
 * 业务规则（什么算已拍摄、什么算主版本）不写在这里，写在 DAO 查询或 UseCase 中，
 * 因为放在这里会让"同一规则两处实现"的概率变高。
 */

/**
 * @param mediaRoot 私有媒体目录（`filesDir/media/`）。数据库只存相对路径，
 *   读出时在此拼成绝对路径——换机、换存储目录、备份还原都不需要改数据。
 */
class OfflinePhotoRepository(
    private val database: FilmtoDatabase,
    private val photoRecordDao: PhotoRecordDao,
    private val photoAssetDao: PhotoAssetDao,
    private val importer: PhotoImporter,
    private val mediaRoot: File,
) : PhotoRepository {

    override fun observeCards(limit: Int): Flow<List<PhotoCard>> =
        photoRecordDao.observeCards(limit).map { rows -> rows.map { it.toDomain() } }

    override fun observeVisibleCount(): Flow<Int> = photoRecordDao.observeVisibleCount()

    /**
     * 详情读取。注意 `map` 的返回值是可空的：空行要保留成 null 传上去，
     * 不能在这里 `?: return@map 占位对象`——那会让「照片已删除」看起来像正常照片。
     */
    override fun observeDetail(photoId: Long): Flow<PhotoDetail?> =
        photoRecordDao.observeDetail(photoId).map { row -> row?.toDomain() }

    /**
     * 逐张导入，单张失败不影响其余。
     *
     * 顺序很重要：**先落文件，再写数据库**。反过来会留下"有记录但没有文件"的坏档，
     * 那是最难修的一类数据；而"有文件没有记录"只是孤儿文件，可被清理任务回收
     * （DATA_MODEL §6）。
     *
     * 去重靠 `photo_assets.checksum` 的唯一索引兜底：这里的先查后插存在竞态，
     * 并发导入同一张图时唯一索引会让后一次插入失败，被计入失败数而不是产生两条记录。
     */
    override suspend fun importPhotos(uris: List<String>): ImportResult = withContext(Dispatchers.IO) {
        var importedCount = 0
        var duplicateCount = 0
        var failedCount = 0

        for (uri in uris) {
            try {
                val staged = importer.stage(uri)
                if (staged == null) {
                    failedCount++
                    continue
                }

                if (photoAssetDao.findByChecksum(staged.checksum) != null) {
                    importer.discard(staged)
                    duplicateCount++
                    continue
                }

                val now = System.currentTimeMillis()
                database.withTransaction {
                    val assetId = photoAssetDao.insert(
                        PhotoAssetEntity(
                            originalUri = uri,
                            localPath = staged.relativePath,
                            thumbnailPath = staged.thumbnailRelativePath,
                            mimeType = staged.mimeType,
                            width = staged.width,
                            height = staged.height,
                            fileSize = staged.fileSize,
                            checksum = staged.checksum,
                            importedAt = now,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    photoRecordDao.insert(
                        PhotoRecordEntity(
                            assetId = assetId,
                            // 独立导入的照片没有帧关联，标记为主版本才能在瀑布流里展示
                            isPrimaryForFrame = true,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                }
                importedCount++
            } catch (cancelled: CancellationException) {
                // 页面销毁导致的取消不是失败，必须原样抛出，否则会被计成"导入失败"
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "导入失败：$uri", error)
                failedCount++
            }
        }

        ImportResult(
            importedCount = importedCount,
            duplicateCount = duplicateCount,
            failedCount = failedCount,
        )
    }

    private fun PhotoCardRow.toDomain(): PhotoCard = PhotoCard(
        id = id,
        thumbnailPath = resolve(thumbnailPath),
        width = width,
        height = height,
        // 品牌可能为空（用户只填型号），只用型号也能显示；两者都空则不显示该行。
        filmStockLabel = listOfNotNull(filmBrand, filmModel)
            .takeIf { it.isNotEmpty() }
            ?.joinToString(separator = " "),
        shotAt = shotAt,
        locationText = locationText,
        frameNo = frameNo,
    )

    /** 空路径原样返回，避免 `File(root, "")` 拼出目录本身导致加载器去读一个目录。 */
    private fun resolve(relativePath: String): String =
        if (relativePath.isBlank()) "" else File(mediaRoot, relativePath).absolutePath

    /**
     * 详情投影映射。
     *
     * 型号用「品牌 + 型号」拼接后去空白：用户可能只填品牌或只填型号，
     * 两者都空时给 null，让界面整行不渲染。`iso` 同理——`0` 或负数不是合法感光度，
     * 视为未填。
     */
    private fun PhotoDetailRow.toDomain(): PhotoDetail = PhotoDetail(
        id = id,
        imagePath = resolve(localPath),
        width = width,
        height = height,
        fileSizeBytes = fileSize,
        mimeType = mimeType,
        title = title?.takeIf { it.isNotBlank() },
        note = note?.takeIf { it.isNotBlank() },
        shotAt = shotAt,
        developedAt = developedAt,
        locationText = locationText?.takeIf { it.isNotBlank() },
        frameNo = frameNo,
        filmStockLabel = listOfNotNull(filmBrand, filmModel)
            .filter { it.isNotBlank() }
            .takeIf { it.isNotEmpty() }
            ?.joinToString(separator = " "),
        filmFormat = filmFormat?.takeIf { it.isNotBlank() },
        filmIso = filmIso?.takeIf { it > 0 },
        rollId = rollId,
        rollStatus = rollStatus,
        cameraName = cameraName?.takeIf { it.isNotBlank() },
        aperture = aperture?.takeIf { it.isNotBlank() },
        shutter = shutter?.takeIf { it.isNotBlank() },
        exposureComp = exposureComp?.takeIf { it.isNotBlank() },
    )

    private companion object {
        const val TAG = "OfflinePhotoRepository"
    }
}

class OfflineFilmRollRepository(
    private val filmRollDao: FilmRollDao,
) : FilmRollRepository {

    override fun observeShotRollCount(): Flow<Int> = filmRollDao.observeShotRollCount()
}

class OfflineCameraRepository(
    private val cameraDeviceDao: CameraDeviceDao,
) : CameraRepository {

    override fun observeActiveDeviceCount(): Flow<Int> = cameraDeviceDao.observeActiveCount()
}
