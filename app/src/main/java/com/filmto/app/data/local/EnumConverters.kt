package com.filmto.app.data.local

import androidx.room.TypeConverter
import com.filmto.app.domain.model.DeviceType
import com.filmto.app.domain.model.ExportFormat
import com.filmto.app.domain.model.ExportStatus
import com.filmto.app.domain.model.FilmType
import com.filmto.app.domain.model.RollStatus
import com.filmto.app.domain.model.StockChangeReason

/**
 * 枚举 <-> 文本的转换器。
 *
 * 统一存枚举名而不是序号（DATA_MODEL §7）：枚举成员顺序一旦调整，序号存储会让历史数据
 * 静默错位，而文本存储最多只在读取时报错，能被立即发现。
 *
 * 未知值处理：读取到无法识别的名称时回退到安全默认值而不是抛异常，
 * 避免旧版本应用打开新版本数据库时整页崩溃。
 */
class EnumConverters {

    @TypeConverter
    fun fromFilmType(value: FilmType): String = value.name

    @TypeConverter
    fun toFilmType(value: String): FilmType = enumValueOrDefault(value, FilmType.UNKNOWN)

    @TypeConverter
    fun fromRollStatus(value: RollStatus): String = value.name

    @TypeConverter
    fun toRollStatus(value: String): RollStatus =
        enumValueOrDefault(value, RollStatus.NOT_STARTED)

    @TypeConverter
    fun fromStockChangeReason(value: StockChangeReason): String = value.name

    @TypeConverter
    fun toStockChangeReason(value: String): StockChangeReason =
        enumValueOrDefault(value, StockChangeReason.INVENTORY)

    @TypeConverter
    fun fromDeviceType(value: DeviceType): String = value.name

    @TypeConverter
    fun toDeviceType(value: String): DeviceType =
        enumValueOrDefault(value, DeviceType.CAMERA)

    @TypeConverter
    fun fromExportFormat(value: ExportFormat): String = value.name

    @TypeConverter
    fun toExportFormat(value: String): ExportFormat =
        enumValueOrDefault(value, ExportFormat.PDF)

    @TypeConverter
    fun fromExportStatus(value: ExportStatus): String = value.name

    @TypeConverter
    fun toExportStatus(value: String): ExportStatus =
        enumValueOrDefault(value, ExportStatus.FAILED)
}

/**
 * 按名称查找枚举，找不到时返回 [fallback]。
 *
 * 用 [java.lang.Enum.valueOf] 而非 `entries.firstOrNull`，避免每次读取都分配迭代器。
 */
private inline fun <reified T : Enum<T>> enumValueOrDefault(value: String, fallback: T): T =
    runCatching { enumValueOf<T>(value) }.getOrDefault(fallback)
