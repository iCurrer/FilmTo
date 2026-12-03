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
import com.filmto.app.data.media.PhotoImporter
import com.filmto.app.domain.model.ImportResult
import com.filmto.app.domain.model.PhotoCard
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
