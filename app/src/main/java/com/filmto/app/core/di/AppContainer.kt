package com.filmto.app.core.di

import android.content.Context
import com.filmto.app.data.local.FilmtoDatabase
import com.filmto.app.data.local.RoomTransactionRunner
import com.filmto.app.data.local.TransactionRunner
import com.filmto.app.data.media.PhotoImporter
import com.filmto.app.data.repository.OfflineCameraRepository
import com.filmto.app.data.repository.OfflineFilmRollRepository
import com.filmto.app.data.repository.OfflineInventoryRepository
import com.filmto.app.data.repository.OfflinePhotoRepository
import com.filmto.app.data.settings.DataStoreSettingsRepository
import com.filmto.app.data.repository.OfflineDeviceLibraryRepository
import com.filmto.app.domain.repository.CameraRepository
import com.filmto.app.domain.repository.DeviceLibraryRepository
import com.filmto.app.domain.repository.FilmRollRepository
import com.filmto.app.domain.repository.InventoryRepository
import com.filmto.app.domain.repository.PhotoRepository
import com.filmto.app.domain.repository.SettingsRepository
import com.filmto.app.domain.usecase.AttachPhotoToFrameUseCase
import com.filmto.app.domain.usecase.AttachPhotosToRollUseCase
import com.filmto.app.domain.usecase.CreateFilmRollUseCase
import com.filmto.app.domain.usecase.DeletePhotoUseCase
import com.filmto.app.domain.usecase.ImportPhotosUseCase
import com.filmto.app.domain.usecase.ObserveFilmRollDetailUseCase
import com.filmto.app.domain.usecase.ObserveFilmRollsUseCase
import com.filmto.app.domain.usecase.ObserveFilmStocksUseCase
import com.filmto.app.domain.usecase.ObserveHomeFeedUseCase
import com.filmto.app.domain.usecase.ObservePhotoDetailUseCase
import com.filmto.app.domain.usecase.ObserveUnassignedPhotosUseCase
import com.filmto.app.domain.usecase.UpdatePhotoProfileUseCase
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * 手动依赖容器（Application-scoped）。
 *
 * 采用构造器注入而非注解框架，理由见 docs/ARCHITECTURE.md §4：
 * 单模块应用无需编译期插桩，依赖关系在代码里显式可见，便于审计与测试。
 *
 * 使用规则：
 * 1. 所有单例依赖在此以 `by lazy` 暴露，禁止在容器外自行 new；
 * 2. 依赖只允许「向下」流动（UI → Domain → Data），容器本身不感知 UI；
 * 3. 新增依赖时同步更新 docs/ARCHITECTURE.md 的依赖清单。
 */
class AppContainer(context: Context) {

    /** 应用级 Context，禁止在此持有 Activity 引用。 */
    val appContext: Context = context.applicationContext

    /**
     * 进程级协程作用域：用于必须活过单个页面的工作（缓存清理、索引重建等）。
     * 页面级工作一律使用 viewModelScope，不得借用此作用域。
     */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // ---------------------------------------------------------------------
    // 数据层装配位：按「数据库 → Repository → UseCase」顺序向下组装。
    // 新增依赖时同步更新 docs/ARCHITECTURE.md §4 的清单。
    // ---------------------------------------------------------------------

    /** 元数据库单例。全进程唯一入口，禁止在别处再建实例。 */
    val database: FilmtoDatabase by lazy { FilmtoDatabase.build(appContext) }

    /** 私有媒体目录（D12）：照片副本与缩略图的根，数据库只存它下面的相对路径。 */
    val mediaRoot: File by lazy { File(appContext.filesDir, MEDIA_DIR_NAME) }

    /** 导入器：复制副本、算摘要、生成缩略图。只做文件层，不碰数据库。 */
    val photoImporter: PhotoImporter by lazy { PhotoImporter(appContext, mediaRoot) }

    /**
     * 事务边界（D45）。抽成接口是为了让照片仓储能在纯 JVM 单测里跑——
     * `FilmtoDatabase` 是 Room 子类，没有真机就构造不出来。
     */
    val transactionRunner: TransactionRunner by lazy { RoomTransactionRunner(database) }

    val photoRepository: PhotoRepository by lazy {
        OfflinePhotoRepository(
            transactions = transactionRunner,
            photoRecordDao = database.photoRecordDao(),
            photoAssetDao = database.photoAssetDao(),
            albumDao = database.albumDao(),
            stager = photoImporter,
            mediaRoot = mediaRoot,
        )
    }

    val filmRollRepository: FilmRollRepository by lazy {
        OfflineFilmRollRepository(
            // 状态流转（D47）要求「读当前状态 → 判定 → 写入」在同一个事务里：
            // 与照片仓储共用同一个事务边界实现
            transactions = transactionRunner,
            filmRollDao = database.filmRollDao(),
            filmStockDao = database.filmStockDao(),
            frameRecordDao = database.frameRecordDao(),
            // 建卷与自动扣库存必须共享同一个事务（D55）
            inventoryDao = database.inventoryDao(),
            // 帧网格要画缩略图，而库里存的是相对路径（D46）
            mediaRoot = mediaRoot,
        )
    }

    val cameraRepository: CameraRepository by lazy {
        OfflineCameraRepository(cameraDeviceDao = database.cameraDeviceDao())
    }

    /** 最简库存（D55）：手动入库/盘点与建卷自动扣减共用同一组 DAO。 */
    val inventoryRepository: InventoryRepository by lazy {
        OfflineInventoryRepository(
            transactions = transactionRunner,
            filmStockDao = database.filmStockDao(),
            inventoryDao = database.inventoryDao(),
        )
    }

    /**
     * 设备库的读写（D51）。与 [cameraRepository] 同一个 DAO，但接口不同：
     * 那边只给建卷页选择器，这边是设备页的编辑与归档——分开是为了不让
     * "选择一台相机"的调用方在类型提示里看到 `archive`。
     */
    val deviceLibraryRepository: DeviceLibraryRepository by lazy {
        OfflineDeviceLibraryRepository(cameraDeviceDao = database.cameraDeviceDao())
    }

    /**
     * 用户设置（D29）。只存少量键值，所以走 DataStore 而不是 Room：
     * 这里没有实体关系，只有「选了什么」。
     */
    val settingsRepository: SettingsRepository by lazy {
        DataStoreSettingsRepository(appContext)
    }

    // ---- UseCase ----

    val observeHomeFeedUseCase: ObserveHomeFeedUseCase by lazy {
        ObserveHomeFeedUseCase(
            photos = photoRepository,
            rolls = filmRollRepository,
            cameras = cameraRepository,
        )
    }

    val importPhotosUseCase: ImportPhotosUseCase by lazy {
        ImportPhotosUseCase(photoRepository = photoRepository)
    }

    val observePhotoDetailUseCase: ObservePhotoDetailUseCase by lazy {
        ObservePhotoDetailUseCase(photos = photoRepository)
    }

    val deletePhotoUseCase: DeletePhotoUseCase by lazy {
        DeletePhotoUseCase(photoRepository = photoRepository)
    }

    /**
     * 不传 `zone` / `now` 参数，走 UseCase 的默认值（系统时区 + 系统时钟）。
     * 两个参数存在只是为了让单测固定时区与时刻，生产装配不关心它们。
     */
    val updatePhotoProfileUseCase: UpdatePhotoProfileUseCase by lazy {
        UpdatePhotoProfileUseCase(
            photos = photoRepository,
            rolls = filmRollRepository,
        )
    }

    val createFilmRollUseCase: CreateFilmRollUseCase by lazy {
        CreateFilmRollUseCase(rolls = filmRollRepository)
    }

    val observeFilmRollsUseCase: ObserveFilmRollsUseCase by lazy {
        ObserveFilmRollsUseCase(rolls = filmRollRepository)
    }

    /** 单卷详情（D42）：档案行 + 帧网格。 */
    val observeFilmRollDetailUseCase: ObserveFilmRollDetailUseCase by lazy {
        ObserveFilmRollDetailUseCase(rolls = filmRollRepository)
    }

    /** 型号选择器的数据源（D42）：预置库 + 用户自建过。 */
    val observeFilmStocksUseCase: ObserveFilmStocksUseCase by lazy {
        ObserveFilmStocksUseCase(rolls = filmRollRepository)
    }

    /** 帧关联的候选照片（D46）：还没归帧的那些。 */
    val observeUnassignedPhotosUseCase: ObserveUnassignedPhotosUseCase by lazy {
        ObserveUnassignedPhotosUseCase(photos = photoRepository)
    }

    /** 把一张照片挂到某一帧（D46）：帧号 → frameId 的校验在这里做。 */
    val attachPhotoToFrameUseCase: AttachPhotoToFrameUseCase by lazy {
        AttachPhotoToFrameUseCase(
            photos = photoRepository,
            rolls = filmRollRepository,
        )
    }

    /** 把一批照片挂到某一卷（D56）：导入后归卷的批量入口。 */
    val attachPhotosToRollUseCase: AttachPhotosToRollUseCase by lazy {
        AttachPhotosToRollUseCase(
            photos = photoRepository,
            rolls = filmRollRepository,
        )
    }

    /** 进程终止时释放长生命周期资源，避免协程泄漏。 */
    fun shutdown() {
        applicationScope.cancel()
    }

    private companion object {
        /** 私有媒体目录名，与 DATA_MODEL §6 的落地约定一致，不要改名（会让历史副本全部失联）。 */
        const val MEDIA_DIR_NAME = "media"
    }
}
