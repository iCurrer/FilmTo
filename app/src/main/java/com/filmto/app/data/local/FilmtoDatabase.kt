package com.filmto.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.filmto.app.data.local.dao.AlbumDao
import com.filmto.app.data.local.dao.CameraDeviceDao
import com.filmto.app.data.local.dao.FilmRollDao
import com.filmto.app.data.local.dao.FilmStockDao
import com.filmto.app.data.local.dao.FrameRecordDao
import com.filmto.app.data.local.dao.InventoryDao
import com.filmto.app.data.local.dao.PhotoAssetDao
import com.filmto.app.data.local.dao.PhotoRecordDao
import com.filmto.app.data.local.entity.AlbumEntity
import com.filmto.app.data.local.entity.AlbumPhotoEntity
import com.filmto.app.data.local.entity.CameraDeviceEntity
import com.filmto.app.data.local.entity.ExportJobEntity
import com.filmto.app.data.local.entity.FilmRollEntity
import com.filmto.app.data.local.entity.FilmStockEntity
import com.filmto.app.data.local.entity.FrameRecordEntity
import com.filmto.app.data.local.entity.InventoryBatchEntity
import com.filmto.app.data.local.entity.LensEntity
import com.filmto.app.data.local.entity.PhotoAssetEntity
import com.filmto.app.data.local.entity.PhotoRecordEntity
import com.filmto.app.data.local.entity.PhotoVersionEntity
import com.filmto.app.data.local.entity.StockMovementEntity

/**
 * 应用自有的元数据库。
 *
 * 迁移规则（DATA_MODEL §7，违反即视为破坏档案）：
 * 1. **禁止** `fallbackToDestructiveMigration()`；
 * 2. 每次升版本必须写 `Migration(n, n+1)`，并在 `app/schemas/` 留下导出的 schema；
 * 3. 加字段一律可空或带默认值，不允许要求旧数据补齐新必填列。
 *
 * schema 导出到 `app/schemas/`，用于生成迁移测试与代码审查时比对表结构变化。
 */
@Database(
    entities = [
        PhotoAssetEntity::class,
        PhotoRecordEntity::class,
        PhotoVersionEntity::class,
        CameraDeviceEntity::class,
        LensEntity::class,
        FilmStockEntity::class,
        InventoryBatchEntity::class,
        StockMovementEntity::class,
        FilmRollEntity::class,
        FrameRecordEntity::class,
        AlbumEntity::class,
        AlbumPhotoEntity::class,
        ExportJobEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(EnumConverters::class)
abstract class FilmtoDatabase : RoomDatabase() {

    abstract fun photoAssetDao(): PhotoAssetDao

    abstract fun photoRecordDao(): PhotoRecordDao

    abstract fun filmStockDao(): FilmStockDao

    abstract fun filmRollDao(): FilmRollDao

    /** 最简库存（D55）：一个型号一条数量行，变动同时写流水。 */
    abstract fun inventoryDao(): InventoryDao

    /** 帧记录（D40）。建卷时按标称张数一次生成整卷的帧，之后挂照片只挑不建。 */
    abstract fun frameRecordDao(): FrameRecordDao

    abstract fun cameraDeviceDao(): CameraDeviceDao

    abstract fun albumDao(): AlbumDao

    companion object {
        private const val DATABASE_NAME = "filmto.db"

        /**
         * 建库入口。只在 `AppContainer` 调用一次，禁止在别处再建实例——
         * 多实例会绕过 Room 的单例锁，导致写冲突与内存翻倍。
         */
        fun build(context: Context): FilmtoDatabase =
            Room.databaseBuilder(context, FilmtoDatabase::class.java, DATABASE_NAME)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
