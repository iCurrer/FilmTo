package com.filmto.app.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.filmto.app.data.local.FilmtoDatabase
import com.filmto.app.data.local.dao.AlbumDao
import com.filmto.app.data.local.dao.PhotoAssetDao
import com.filmto.app.data.local.dao.PhotoRecordDao
import com.filmto.app.data.local.entity.PhotoAssetEntity
import com.filmto.app.data.local.entity.PhotoRecordEntity
import com.filmto.app.data.local.model.PhotoCardRow
import com.filmto.app.data.local.model.PhotoDetailRow
import com.filmto.app.data.media.PhotoImporter
import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.model.ImportResult
import com.filmto.app.domain.model.PhotoCard
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.model.PhotoProfile
import com.filmto.app.domain.repository.PhotoRepository
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 照片档案的数据层实现。
 *
 * 这一层只做两件事，**有意保持薄**：
 * 1. 实体/投影 → 领域模型的映射；
 * 2. 把存储细节（相对路径、SQL 口径、文件操作）挡在领域层之外。
 *
 * 业务规则（什么算已拍摄、什么算主版本）不写在这里，写在 DAO 查询或 UseCase 中，
 * 因为放在这里会让「同一规则两处实现」的概率变高。
 *
 * @param mediaRoot 私有媒体目录（`filesDir/media/`）。数据库只存相对路径，
 *   读出时在此拼成绝对路径——换机、换存储目录、备份还原都不需要改数据。
 */
class OfflinePhotoRepository(
    private val database: FilmtoDatabase,
    private val photoRecordDao: PhotoRecordDao,
    private val photoAssetDao: PhotoAssetDao,
    private val albumDao: AlbumDao,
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

    /**
     * 覆盖五个可编辑字段（D39）。
     *
     * 走单条 UPDATE 而不是「读实体 → 改字段 → `@Update` 整行写回」：
     * 读与写之间 `isPrimaryForFrame`、`frameId`、`assetId` 都可能被导入关联或
     * 删除补位改掉，整行写回会把它们覆盖回旧值，等于静默撤销了别人的修改。
     *
     * 不开事务：单条 UPDATE 本身是原子的，外面再包一层事务只是多一次 begin/commit。
     */
    override suspend fun updateProfile(photoId: Long, profile: PhotoProfile): Boolean =
        withContext(Dispatchers.IO) {
            photoRecordDao.updateProfile(
                id = photoId,
                title = profile.title,
                note = profile.note,
                shotAt = profile.shotAt,
                developedAt = profile.developedAt,
                locationText = profile.locationText,
                filmRollId = profile.filmRollId,
                frameId = profile.frameId,
                frameNo = profile.frameNo,
                updatedAt = System.currentTimeMillis(),
            ) > 0
        }

    /**
     * 删除一条照片档案（D38）。
     *
     * ## 为什么必须先删记录、后删文件
     *
     * 导入的顺序是「先文件后记录」，删除正好相反。理由是对称的：导入时怕留下
     * "有记录没文件"的坏档，所以先把文件落好；删除时如果先删文件、再删记录失败，
     * 就会留下"有记录但文件已没"的坏档——那是同一种最难修的数据，只是从另一端进来。
     * 因此：数据库事务内的删除是**必须成功**的一步，文件清理是**尽力而为**的一步。
     *
     * ## 不使用的级联删除
     *
     * 本项目刻意不使用外键（DATA_MODEL §4），所以照片被删后，影集关联行与影集封面
     * 引用会变成悬空指针。必须在这里手工清理，否则：
     * - `album_photos` 残留行会让影集显示一张点不开的缩略图；
     * - `albums.coverPhotoRecordId` 悬空会让影集列表的封面永远加载失败。
     *
     * 反过来，**帧记录（FrameRecord）不删**：它是胶卷自己的数据，照片只是某一帧的
     * 一个扫描版本。删扫描图不等于这一帧没拍过——这条边界是 PRD F5「一帧可挂多个
     * 扫描版本」的直接推论。
     *
     * ## 主版本补位
     *
     * 一帧有多张扫描版本时只有主版本出现在照片墙。如果用户删掉的正好是主版本，
     * 剩下的副版本若不补位，这一帧的照片会从照片墙整体消失——用户会以为删一张
     * 连带删了一整帧。所以删除后要把该帧最早的一条副版本提为主版本。
     */
    override suspend fun deletePhoto(
        photoId: Long,
        deleteOriginalFile: Boolean,
    ): FileDeletionOutcome = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()

        // 事务内完成所有记录级改动：任何一步失败都整体回滚，不会出现"档案删了但影集还挂着"
        val asset = database.withTransaction {
            val record = photoRecordDao.findById(photoId) ?: return@withTransaction null
            val target = photoAssetDao.findById(record.assetId)

            albumDao.removePhotoFromAllAlbums(photoId)
            albumDao.clearCoverReference(photoId = photoId, updatedAt = now)

            photoRecordDao.deleteById(photoId)
            target?.let { photoAssetDao.deleteById(it.id) }

            // 只对"挂在帧上的主版本"补位；独立照片的 frameId 为 null，
            // 它自己删掉就结束了，不存在"同一帧的其它版本"
            val frameId = record.frameId
            if (frameId != null && record.isPrimaryForFrame) {
                photoRecordDao.findEarliestSecondary(frameId)?.let { next ->
                    photoRecordDao.markPrimary(id = next.id, updatedAt = now)
                }
            }

            target
        }

        // 记录已经不存在：可能是并发删了两次，按"已经是目标状态"返回，不报错
        if (asset == null) {
            return@withContext FileDeletionOutcome.NOT_REQUESTED
        }

        // 缩略图是派生文件，无论用户是否保留原图都要清理——档案没了之后它再没有使用方，
        // 留着只会变成孤儿文件
        deleteQuietly(resolve(asset.thumbnailPath))

        if (!deleteOriginalFile) {
            return@withContext FileDeletionOutcome.NOT_REQUESTED
        }

        val deleted = deleteQuietly(resolve(asset.localPath))
        if (deleted) FileDeletionOutcome.DELETED else FileDeletionOutcome.FAILED
    }

    /**
     * 删除单个文件，**不抛异常**。
     *
     * 返回 true 也包含"文件本来就不在"：对调用方来说目标状态已经达成，
     * 把它当成失败会让用户收到一条没有意义的错误提示。
     */
    private fun deleteQuietly(path: String): Boolean {
        if (path.isBlank()) return true
        return try {
            val file = File(path)
            !file.exists() || file.delete()
        } catch (error: SecurityException) {
            // 外置存储上的残留在个别 ROM 上会抛这个；记录下来，让界面按失败处理
            Log.e(TAG, "删除文件失败：$path", error)
            false
        }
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
