package com.filmto.app.data.repository

import androidx.room.withTransaction
import com.filmto.app.data.local.FilmtoDatabase
import com.filmto.app.data.local.dao.FilmRollDao
import com.filmto.app.data.local.dao.FilmStockDao
import com.filmto.app.data.local.dao.FrameRecordDao
import com.filmto.app.data.local.entity.FilmRollEntity
import com.filmto.app.data.local.entity.FilmStockEntity
import com.filmto.app.data.local.entity.FrameRecordEntity
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.FrameOption
import com.filmto.app.domain.model.RollCreation
import com.filmto.app.domain.model.RollPersistResult
import com.filmto.app.domain.model.RollStatus
import com.filmto.app.domain.repository.FilmRollRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 胶卷档案的数据层实现。
 *
 * 胶卷与帧是两个聚合根，但它们**在同一个事务里被创建**（D40），
 * 所以实现类同时持有三个 DAO。这不违反"一个实现类一个聚合根"的初衷：
 * 拆开后"建卷要同时建帧"这件事就必须跨两个实现类用外层事务协调，
 * 反而更难保证原子性。等帧有独立的写入方（记帧页、曝光参数编辑）时，
 * 再把帧的部分拆成 `OfflineFrameRepository`——那时它们才真的该分开。
 */
class OfflineFilmRollRepository(
    private val database: FilmtoDatabase,
    private val filmRollDao: FilmRollDao,
    private val filmStockDao: FilmStockDao,
    private val frameRecordDao: FrameRecordDao,
) : FilmRollRepository {

    override fun observeShotRollCount(): Flow<Int> = filmRollDao.observeShotRollCount()

    /**
     * 列表投影 → domain 模型。
     *
     * 枚举转换在这里做一次，用 `entries` 而不是 `valueOf`：
     * `valueOf` 遇到未知名字会抛 `IllegalArgumentException`，让整个列表流中断；
     * 而库里出现未知状态值只可能是"降级安装"或"枚举改名但没写迁移"，
     * 那时列表退化成 `NOT_STARTED` 也比直接崩掉好。
     */
    override fun observeRolls(): Flow<List<FilmRollSummary>> =
        filmRollDao.observeSummaries().map { rows ->
            rows.map { row ->
                FilmRollSummary(
                    id = row.id,
                    brand = row.brand,
                    model = row.model,
                    format = row.format,
                    iso = row.iso,
                    nominalFrames = row.nominalFrames,
                    status = RollStatus.entries.firstOrNull { it.name == row.status }
                        ?: RollStatus.NOT_STARTED,
                    loadedAt = row.loadedAt,
                    sentAt = row.sentAt,
                    returnedAt = row.returnedAt,
                    photoCount = row.photoCount,
                )
            }
        }

    override fun observeFrameOptions(rollId: Long): Flow<List<FrameOption>> =
        frameRecordDao.observeChoices(rollId).map { rows ->
            rows.map { row ->
                FrameOption(
                    frameId = row.frameId,
                    frameNo = row.frameNo,
                    occupied = row.photoId != null,
                )
            }
        }

    /**
     * 建卷（D40）。
     *
     * ## 型号的处理
     *
     * `(brand, model)` 上有唯一索引，所以"用户建一卷 Kodak Portra 400"这件事
     * 可能撞上型号库里已有的同一条记录。三种情况：
     *
     * 1. 型号不存在 → 新建，用表单里的 ISO / 画幅 / 标称张数；
     * 2. 型号存在且 ISO、画幅都一致 → 复用，**不修改型号行**；
     * 3. 型号存在但属性不一致 → 返回 [RollPersistResult.StockConflict]，什么都不写。
     *
     * 第 3 种不能"以库里为准"静默通过：用户在表单里填了 ISO 200，结果存成 400，
     * 是"我填的东西被改了"这类最难察觉的错；也不能"以表单为准"改型号行，
     * 那会连带改掉所有引用这个型号的旧卷的显示内容。
     *
     * ## 标称张数
     *
     * 即使复用型号，卷自己的 `nominalFrames` 也用表单值——型号给的是"标称值"，
     * 而这一卷可能自己分装过、只有 24 张，这是卷级属性而不是型号级属性。
     */
    override suspend fun createRoll(creation: RollCreation): RollPersistResult =
        withContext(Dispatchers.IO) {
            database.withTransaction {
                val now = System.currentTimeMillis()

                val existing = filmStockDao.findByBrandAndModel(creation.brand, creation.model)
                if (existing != null &&
                    (existing.iso != creation.iso || existing.format != creation.format)
                ) {
                    return@withTransaction RollPersistResult.StockConflict(
                        existingIso = existing.iso,
                        existingFormat = existing.format,
                    )
                }

                val stockId = existing?.id ?: filmStockDao.insert(
                    FilmStockEntity(
                        brand = creation.brand,
                        model = creation.model,
                        // 类型不在这里推断：从品牌型号猜"彩色负片/反转"会猜错，
                        // 而猜错的后果是整卷的色彩描述错误。UNKNOWN 是诚实的默认值。
                        filmType = FilmType.UNKNOWN,
                        format = creation.format,
                        iso = creation.iso,
                        nominalFrames = creation.nominalFrames,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )

                val rollId = filmRollDao.insert(
                    FilmRollEntity(
                        filmStockId = stockId,
                        // 相机本轮不做：camera_devices 还是空表，没有建相机功能（D40）
                        cameraId = null,
                        loadedAt = creation.loadedAt,
                        status = RollStatus.NOT_STARTED,
                        nominalFrames = creation.nominalFrames,
                        note = creation.note,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )

                // 一次生成整卷的帧：之后挂照片只是"挑一条已存在的帧"，
                // 不存在"判存在 → 建帧"之间被并发插重的窗口（见 FrameRecordDao 注释）
                val frames = (1..creation.nominalFrames).map { frameNo ->
                    FrameRecordEntity(
                        filmRollId = rollId,
                        frameNo = frameNo,
                        createdAt = now,
                        updatedAt = now,
                    )
                }
                frameRecordDao.insertAll(frames)

                RollPersistResult.Created(
                    rollId = rollId,
                    frameCount = creation.nominalFrames,
                    reusedStock = existing != null,
                )
            }
        }

    override suspend fun findFrame(rollId: Long, frameNo: Int): FrameOption? =
        withContext(Dispatchers.IO) {
            val frame = frameRecordDao.findByRollAndFrame(rollId, frameNo) ?: return@withContext null
            // 这里不再查"有没有照片"：调用方（保存档案）只关心这条帧是否存在、
            // id 是多少。多一次查询只为了填一个没人看的字段。
            FrameOption(frameId = frame.id, frameNo = frame.frameNo, occupied = false)
        }
}
