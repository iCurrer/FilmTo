package com.filmto.app.data.repository

import android.util.Log
import com.filmto.app.data.local.TransactionRunner
import com.filmto.app.data.local.dao.AlbumDao
import com.filmto.app.data.local.dao.PhotoAssetDao
import com.filmto.app.data.local.dao.PhotoRecordDao
import com.filmto.app.data.local.entity.PhotoAssetEntity
import com.filmto.app.data.local.entity.PhotoRecordEntity
import com.filmto.app.data.local.model.PhotoCardRow
import com.filmto.app.data.local.model.PhotoDetailRow
import com.filmto.app.data.media.CommittedPhoto
import com.filmto.app.data.media.PhotoStager
import com.filmto.app.data.media.StagedPhoto
import com.filmto.app.data.media.absoluteMediaPath
import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.model.FrameAttachResult
import com.filmto.app.domain.model.FrameSlot
import com.filmto.app.domain.model.ImportResult
import com.filmto.app.domain.model.PhotoCard
import com.filmto.app.domain.model.PhotoChoice
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.model.PhotoProfile
import com.filmto.app.domain.model.PhotoSearch
import com.filmto.app.domain.model.PhotoSearchHit
import com.filmto.app.domain.model.filmDisplayName
import com.filmto.app.domain.repository.PhotoRepository
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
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
 * @param transactions 事务边界（D45）。抽成接口是为了让本类能在纯 JVM 单测里跑，
 *   否则 `FilmtoDatabase` 这个 Room 子类一出现，整条导入链路就一行测试都写不了。
 * @param stager 导入的文件层契约（D45）。生产实现是 `PhotoImporter`；
 *   测试只伪造「从 URI 读字节」那一步，提交与丢弃走同一份真实逻辑。
 */
class OfflinePhotoRepository(
    private val transactions: TransactionRunner,
    private val photoRecordDao: PhotoRecordDao,
    private val photoAssetDao: PhotoAssetDao,
    private val albumDao: AlbumDao,
    private val stager: PhotoStager,
    private val mediaRoot: File,
) : PhotoRepository {

    override fun observeCards(limit: Int): Flow<List<PhotoCard>> =
        photoRecordDao.observeCards(limit).map { rows -> rows.map { it.toDomain() } }

    override fun observeVisibleCount(): Flow<Int> = photoRecordDao.observeVisibleCount()

    /**
     * 搜索（D49）：先判空、再交给 DAO，最后在内存里做多词收紧。
     *
     * 空关键词在这里就短路成空列表，**不发给 DAO**——空串会让 SQL 变成
     * `LIKE '%%'`，把全库当成命中，界面看起来就是"搜索没生效"。
     */
    override fun search(query: String): Flow<List<PhotoSearchHit>> {
        val term = PhotoSearch.sqlTerm(query)
        if (term.isEmpty()) return flowOf(emptyList())
        return photoRecordDao.searchCards(term, SEARCH_LIMIT)
            .map { rows ->
                // **必须在这里 resolve**（真机验收 D49 补）：
                // 库里 `thumbnailPath` 存的是**相对** `mediaRoot` 的路径（`2026/12/xxx_thumb.jpg`），
                // 而界面用 `File(hit.thumbnailPath)` 直接构造。
                // 漏掉这一步的后果不是报错，而是**搜索页缩略图全灰**——
                // 照片墙有图、搜索结果没图，看着像搜索没查到"真"的照片。
                //
                // 与 `toDomain()` 的卡片映射同一个口径：绝对路径只在仓储边界产生。
                rows.mapNotNull { it.toSearchHit(query, resolvers = ::resolve) }
            }
    }

    /**
     * 详情读取。注意 `map` 的返回值是可空的：空行要保留成 null 传上去，
     * 不能在这里 `?: return@map 占位对象`——那会让「照片已删除」看起来像正常照片。
     */
    override fun observeDetail(photoId: Long): Flow<PhotoDetail?> =
        photoRecordDao.observeDetail(photoId).map { row -> row?.toDomain() }

    /**
     * 逐张导入，单张失败不影响其余。
     *
     * ## 三段生命周期（D45）
     *
     * ```
     * stage()   → 只写 .tmp/ 下的临时原图与临时缩略图，算出 checksum；此时没有正式路径
     * 判重      → 命中则 discardStaged()，**只删临时文件，绝不碰正式路径**
     * commit()  → 提升到唯一正式路径（冲突换名、不覆盖），然后才写库
     * 写库失败  → discardCommitted() 删本次独占的正式文件
     * ```
     *
     * 旧实现缺这三段：`stage()` 在判重之前就把文件搬到按「日期 + 摘要前缀」算出的
     * 正式路径上，判重命中后 `discard()` 删掉的正是既有档案引用的那个文件，
     * 结果是「记录还在、原图没了」，而且重新导入会再删一次，无法自愈。
     * 另一头，写库失败时没人清理本次文件，留下无法回收的孤儿。
     *
     * 「先落文件、后写数据库」的顺序本身没变：反过来会留下"有记录没文件"，
     * 那是比孤儿文件难修得多的一类数据（DATA_MODEL §6）。
     *
     * 去重仍靠 `photo_assets.checksum` 的唯一索引兜底。先查后插之间的竞态依然存在，
     * 但失败方的文件是 `promote` 出来的**唯一**路径（不覆盖任何已有文件），
     * 所以回滚删它不会伤到别人——这是修复前后在并发场景上的关键差别。
     */
    override suspend fun importPhotos(uris: List<String>): ImportResult = withContext(Dispatchers.IO) {
        var importedCount = 0
        var duplicateCount = 0
        var failedCount = 0
        // 入库的记录 id 按导入顺序（D56）：导入后归卷的「这一批」就是它
        val importedPhotoIds = ArrayList<Long>(uris.size)

        for (uri in uris) {
            var staged: StagedPhoto? = null
            var committed: CommittedPhoto? = null
            try {
                staged = stager.stage(uri)
                if (staged == null) {
                    failedCount++
                    continue
                }

                if (photoAssetDao.findByChecksum(staged.checksum) != null) {
                    // 只丢暂存文件。删到这里为止，正式路径一个字都不能碰。
                    stager.discardStaged(staged)
                    duplicateCount++
                    continue
                }

                val ready = stager.commit(staged)
                committed = ready

                val now = System.currentTimeMillis()
                transactions.inTransaction {
                    val assetId = photoAssetDao.insert(
                        PhotoAssetEntity(
                            originalUri = uri,
                            localPath = ready.relativePath,
                            thumbnailPath = ready.thumbnailRelativePath,
                            mimeType = ready.mimeType,
                            width = ready.width,
                            height = ready.height,
                            fileSize = ready.fileSize,
                            checksum = ready.checksum,
                            importedAt = now,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    val recordId = photoRecordDao.insert(
                        PhotoRecordEntity(
                            assetId = assetId,
                            // 独立导入的照片没有帧关联，标记为主版本才能在瀑布流里展示
                            isPrimaryForFrame = true,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                    importedPhotoIds += recordId
                }
                importedCount++
            } catch (cancelled: CancellationException) {
                // 页面销毁导致的取消不是失败，必须原样抛出，否则会被计成"导入失败"。
                // 抛出前先回滚：已提交的文件没有任何记录引用，不删就是孤儿。
                rollback(staged, committed)
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "导入失败：$uri", error)
                rollback(staged, committed)
                failedCount++
            }
        }

        ImportResult(
            importedCount = importedCount,
            duplicateCount = duplicateCount,
            failedCount = failedCount,
            importedPhotoIds = importedPhotoIds,
        )
    }

    /**
     * 回滚本次导入产生的文件。
     *
     * 按「走到了哪一步」决定删什么：已提交的删正式文件（路径唯一，必属本次），
     * 只暂存的删临时文件。**永远不按猜测去删正式路径**——那正是原缺陷的做法。
     */
    private suspend fun rollback(staged: StagedPhoto?, committed: CommittedPhoto?) {
        if (committed != null) {
            stager.discardCommitted(committed)
        } else if (staged != null) {
            stager.discardStaged(staged)
        }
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
     * 帧关联选择器的候选照片（D46）。
     *
     * 只映射四列，路径在这一层拼成绝对路径——界面拿到的 `thumbnailPath` 必须是
     * 能直接交给加载器的形式（`PhotoChoice` 的契约），否则就会出现"帧网格画不出图"
     * 那类问题（D46 的修复对象）。
     */
    override fun observeUnassignedPhotos(): Flow<List<PhotoChoice>> =
        photoRecordDao.observeUnassigned().map { rows ->
            rows.map { row ->
                PhotoChoice(
                    id = row.id,
                    thumbnailPath = resolve(row.thumbnailPath),
                    width = row.width,
                    height = row.height,
                    shotAt = row.shotAt,
                )
            }
        }

    /**
     * 把一张照片挂到某一帧上（D46）。
     *
     * ## 为什么判空与写入必须在同一个事务里
     *
     * 界面上的"这一帧是空的"是点击那一刻的快照。用户点开选择器、挑了一张图，
     * 这中间可能有另一个入口（或者将来的一次批量关联）把这一帧填上了。
     * 若不做事务内的二次判空，两张照片会同时成为这一帧的主版本——
     * 而 `photo_records` 上没有任何约束能阻止它（DATA_MODEL §2 C2 明确把这条
     * 不变量交给 UseCase 维护）。结果是网格里显示一张、首页里显示另一张。
     *
     * ## 为什么"后到者变副版本"不是更好的选择
     *
     * 首页瀑布流与帧网格都只取主版本（`isPrimaryForFrame = 1`）。副版本挂上去之后
     * 在两处都看不见，用户看到的是"提示关联成功，但那一格还是空的"。
     * 宁可返回 `FrameOccupied` 让他重新看一眼，也不制造一条看不见的记录。
     */
    override suspend fun attachToFrame(
        photoId: Long,
        rollId: Long,
        frameId: Long,
        frameNo: Int,
    ): FrameAttachResult = withContext(Dispatchers.IO) {
        try {
            transactions.inTransaction {
                if (photoRecordDao.countByFrame(frameId) > 0) {
                    return@inTransaction FrameAttachResult.FrameOccupied
                }
                val updated = photoRecordDao.attachToFrame(
                    id = photoId,
                    filmRollId = rollId,
                    frameId = frameId,
                    frameNo = frameNo,
                    // 挂上去的这张就是这一帧的代表图：帧网格与瀑布流都只画主版本
                    isPrimary = true,
                    updatedAt = System.currentTimeMillis(),
                )
                if (updated == 0) FrameAttachResult.PhotoMissing else FrameAttachResult.Attached(frameNo)
            }
        } catch (cancelled: CancellationException) {
            // 页面销毁导致的取消不是失败，必须原样抛出（同导入链路）
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "挂帧失败：photo=$photoId frame=$frameId", error)
            FrameAttachResult.Failed
        }
    }

    /**
     * 批量挂帧（D56）：整批一个事务，冲突即整批回退。
     *
     * ## 为什么判空要在这里再做一遍
     *
     * 落点是调用方按「此刻的空位」规划的，规划到写入之间有一段窗口：
     * 用户在另一个入口（帧网格手动挂）刚好把某一格填了。事务内逐格 `countByFrame`
     * 二次判空，把这段时间差挡在事务里——单张挂帧用的也是同一招（见上方 attachToFrame）。
     * 发现任何一格被占就整体回退，理由见 [BatchAttachResult.FrameOccupied]。
     *
     * ## 照片被删/已被归帧时不回退
     *
     * `attachToFrameByNo` 自带 `AND frameId IS NULL` 过滤，受影响行数为 0 说明
     * 这张照片动不了了。这不是冲突（那一帧还是空的），跳过它、继续挂其余的，
     * 差额交给界面报数。回退整批会让「有人在 300 毫秒前删了一张照片」
     * 毁掉另外 35 张的归档。
     */
    override suspend fun attachBatchToFrames(
        rollId: Long,
        slots: List<FrameSlot>,
        photoIds: List<Long>,
    ): BatchAttachResult = withContext(Dispatchers.IO) {
        if (photoIds.isEmpty()) return@withContext BatchAttachResult.NothingToAttach
        if (slots.isEmpty()) return@withContext BatchAttachResult.NoEmptyFrames
        try {
            transactions.inTransaction {
                for (slot in slots) {
                    if (photoRecordDao.countByFrame(slot.frameId) > 0) {
                        return@inTransaction BatchAttachResult.FrameOccupied(slot.frameNo)
                    }
                }
                val now = System.currentTimeMillis()
                var assigned = 0
                for ((index, photoId) in photoIds.withIndex()) {
                    if (index >= slots.size) break // 这卷装不下全部，剩下的不挂
                    val slot = slots[index]
                    val updated = photoRecordDao.attachToFrameByNo(
                        photoId = photoId,
                        filmRollId = rollId,
                        frameId = slot.frameId,
                        frameNo = slot.frameNo,
                        updatedAt = now,
                    )
                    if (updated > 0) assigned++
                }
                if (assigned == 0) {
                    BatchAttachResult.PhotoMissing
                } else {
                    BatchAttachResult.Attached(
                        assigned = assigned,
                        requested = photoIds.size,
                        firstFrameNo = slots.first().frameNo,
                        lastFrameNo = slots[minOf(slots.size, photoIds.size) - 1].frameNo,
                    )
                }
            }
        } catch (cancelled: CancellationException) {
            // 页面销毁导致的取消不是失败，必须原样抛出（同导入链路）
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "批量归卷失败：roll=$rollId", error)
            BatchAttachResult.Failed
        }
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
        val asset = transactions.inTransaction {
            val record = photoRecordDao.findById(photoId) ?: return@inTransaction null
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
        // 走 filmDisplayName 而不是自己拼"品牌 + 型号"（D43）：用户手打型号时可能
        // 把品牌一起写进去（brand=Kodak、model=Kodak Gold 200），直接拼会显示成
        // "Kodak Kodak Gold 200"。品牌或型号为空时它自己会只留另一半，两者都空给 null。
        filmStockLabel = filmDisplayName(filmBrand, filmModel),
        shotAt = shotAt,
        locationText = locationText,
        frameNo = frameNo,
    )

    /** 空路径原样返回，避免 `File(root, "")` 拼出目录本身导致加载器去读一个目录。 */
    private fun resolve(relativePath: String): String = absoluteMediaPath(mediaRoot, relativePath)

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
        filmStockLabel = filmDisplayName(filmBrand, filmModel),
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

        /**
         * 搜索结果上限（D49）。
         *
         * 搜索页的用途是"找到那一张"，不是浏览全库；而且 `LIKE` 走不了索引，
         * 结果集越大，主线程之外的这次扫描就越久。200 条足够覆盖"型号搜出一整卷"的场景。
         */
        const val SEARCH_LIMIT = 200
    }
}
