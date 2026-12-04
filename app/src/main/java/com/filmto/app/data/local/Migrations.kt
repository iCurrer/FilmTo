package com.filmto.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 数据库迁移（DATA_MODEL §7）。
 *
 * ## 为什么不用 `fallbackToDestructiveMigration()`
 *
 * 那是"升级即清库"。这个应用的全部价值就是用户攒下来的档案：一卷胶卷的帧号、
 * 一段备注、一张照片挂在第几帧。清库对用户是不可恢复的损失，所以每次升版本
 * 都必须写一段显式的迁移，并在 `app/schemas/` 留下导出的 schema 供比对。
 *
 * ## v1 → v2（D42）
 *
 * 两条 `ALTER TABLE ADD COLUMN`，都**可空**——规则是"加字段一律可空或带默认值"，
 * 因为旧数据里没有"这卷的封面是哪张""这卷哪天冲洗的"这两件事，
 * 要求旧行补齐就是逼出一个编造值。
 *
 * - `film_stocks.coverKey`：封面图的资源标识。v1 里的型号全是用户手打的，
 *   本来就没有封面，迁移后为 null，界面画占位，是正确的历史事实。
 * - `film_rolls.developedAt`：冲洗完成日期。同上。
 *
 * 两条语句不含任何业务数据插入：预置型号库是**代码里的常量**（`PresetFilmStocks`），
 * 不进表。理由见那个文件的 KDoc——把 10 条预置数据塞进迁移，等于让"改一条预置规格"
 * 变成一次 schema 变更。
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE film_stocks ADD COLUMN coverKey TEXT")
        db.execSQL("ALTER TABLE film_rolls ADD COLUMN developedAt INTEGER")
    }
}
