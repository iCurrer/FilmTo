package com.filmto.app.data.repository

import androidx.room.withTransaction
import com.filmto.app.data.local.FilmtoDatabase
import com.filmto.app.data.local.dao.FilmRollDao
import com.filmto.app.data.local.dao.FilmStockDao
import com.filmto.app.data.local.dao.FrameRecordDao
import com.filmto.app.data.local.entity.FilmRollEntity
import com.filmto.app.data.local.entity.FilmStockEntity
import com.filmto.app.data.local.entity.FrameRecordEntity
import com.filmto.app.data.media.absoluteMediaPath
import com.filmto.app.domain.model.FilmRollDetail
import com.filmto.app.domain.model.FilmRollSummary
import com.filmto.app.domain.model.FilmStockOption
import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.FrameCell
import com.filmto.app.domain.model.FrameOption
import com.filmto.app.domain.model.RollCreation
import com.filmto.app.domain.model.RollPersistResult
import com.filmto.app.domain.model.RollStatus
import com.filmto.app.domain.model.filmCoverOf
import com.filmto.app.domain.repository.FilmRollRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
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
 *
 * @param mediaRoot 私有媒体目录（`filesDir/media/`）。帧网格要画缩略图，而库里
 *   `photo_assets.thumbnailPath` 存的是**相对路径**（D12），必须在这里拼成绝对路径
 *   再交给界面。拼路径的规则只有一份：[absoluteMediaPath]。
 */
class OfflineFilmRollRepository(
    private val database: FilmtoDatabase,
    private val filmRollDao: FilmRollDao,
    private val filmStockDao: FilmStockDao,
    private val frameRecordDao: FrameRecordDao,
    private val mediaRoot: File,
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
                    // 与详情页同一套降级规则：未知枚举名退回 UNKNOWN / null，
                    // 让列表还能画出来，而不是让整条流断掉
                    filmType = FilmType.entries.firstOrNull { it.name == row.filmType }
                        ?: FilmType.UNKNOWN,
                    cover = row.coverKey?.let(::filmCoverOf),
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
     * 库里"用户自己建过"的型号（D42）。
     *
     * 与 `PresetFilmStocks` 合并后才是选择器的完整列表，合并逻辑在 domain 的
     * [mergeFilmStocks] 里——为什么不在 SQL 里 `UNION` 由那次实现说明：
     * 预置库根本不在数据库里。
     */
    override fun observeStockOptions(): Flow<List<FilmStockOption>> =
        filmStockDao.observeAll().map { rows -> rows.map(FilmStockEntity::toOption) }

    /**
     * 单卷详情（D42）。
     *
     * 两条流 combine 成一份状态：卷的档案行与帧网格必须同时到达，否则界面会出现
     * "标题写着 36 张、网格还是空的"那一帧。用 `combine` 而不是在 VM 里拼两个 StateFlow，
     * 是因为"两个都到了才算加载完成"这件事只能在数据层用一个值表达。
     *
     * 卷被删掉时第一路发 null，整体发 null——页面安静地切到「已不存在」。
     */
    override fun observeDetail(rollId: Long): Flow<FilmRollDetail?> =
        combine(
            filmRollDao.observeDetail(rollId),
            frameRecordDao.observeCells(rollId),
        ) { row, cells ->
            row ?: return@combine null
            FilmRollDetail(
                id = row.id,
                brand = row.brand,
                model = row.model,
                iso = row.iso,
                format = row.format,
                // 枚举按名字匹配而不是 valueOf：库里出现未知值只可能是降级安装，
                // 那时退回 UNKNOWN 也比让整页崩掉好（同列表流的处理）
                filmType = FilmType.entries.firstOrNull { it.name == row.filmType }
                    ?: FilmType.UNKNOWN,
                cover = row.coverKey?.let(::filmCoverOf),
                status = RollStatus.entries.firstOrNull { it.name == row.status }
                    ?: RollStatus.NOT_STARTED,
                nominalFrames = row.nominalFrames,
                loadedAt = row.loadedAt,
                developedAt = row.developedAt,
                note = row.note,
                cameraName = row.cameraName,
                photoCount = row.photoCount,
                frames = cells.map { cell ->
                    FrameCell(
                        frameNo = cell.frameNo,
                        photoId = cell.photoId,
                        // 空帧的 thumbnailPath 是 null（子查询没有命中），不是空串；
                        // 非空时拼成绝对路径，界面直接交给 File 就能读（D46）
                        thumbnailPath = cell.thumbnailPath?.let { absoluteMediaPath(mediaRoot, it) },
                    )
                },
            )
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
                        // D42 起类型由用户选择（预置型号自带），不再是 UNKNOWN。
                        // 自定义型号留 UNKNOWN 是诚实的默认值：从品牌型号猜"彩色/黑白"会猜错
                        filmType = creation.filmType,
                        format = creation.format,
                        iso = creation.iso,
                        nominalFrames = creation.nominalFrames,
                        coverKey = creation.cover?.name,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )

                // 复用已有型号时补上缺失的展示属性（D42）：用户可能在建卷前手打过同一型号，
                // 那时既没有封面也不知道胶片类型。`fillPresentation` 只补空值，
                // 不会覆盖任何已有内容，所以对"属性齐全的老型号"是一次空操作
                if (existing != null &&
                    (existing.coverKey == null || existing.filmType == FilmType.UNKNOWN)
                ) {
                    filmStockDao.fillPresentation(
                        id = stockId,
                        coverKey = creation.cover?.name,
                        filmType = creation.filmType.name,
                        now = now,
                    )
                }

                val rollId = filmRollDao.insert(
                    FilmRollEntity(
                        filmStockId = stockId,
                        // 相机可以为空（D42）：用户被允许先建卷、之后再补设备
                        cameraId = creation.cameraId,
                        loadedAt = creation.loadedAt,
                        status = creation.initialStatus,
                        nominalFrames = creation.nominalFrames,
                        sentAt = null,
                        developedAt = creation.developedAt,
                        returnedAt = creation.returnedAt,
                        completedAt = creation.completedAt,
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

/**
 * 型号实体 → 选择器选项（D42）。
 *
 * `key` 用 `custom:` 前缀：它只做 Compose 列表的 `key` 与"选中了哪一条"的判断，
 * 不落库。预置型号的 key 是常量里的 slug，两套不会撞。
 *
 * `isPreset = false` 一律——即使这条是"选中预置后落库"的那一条，它也已经是用户数据了。
 * 界面上"是不是预置"只影响分组与封面，而封面从 [FilmStockEntity.coverKey] 取，
 * 与这个标记无关，所以合并时被预置那条吸收掉不会丢任何信息。
 */
private fun FilmStockEntity.toOption(): FilmStockOption = FilmStockOption(
    key = "custom:$brand|$model",
    brand = brand,
    model = model,
    iso = iso,
    filmType = filmType,
    format = format,
    defaultFrameCount = nominalFrames,
    cover = coverKey?.let(::filmCoverOf),
    isPreset = false,
)
