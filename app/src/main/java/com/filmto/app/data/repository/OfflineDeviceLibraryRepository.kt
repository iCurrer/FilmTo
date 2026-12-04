package com.filmto.app.data.repository

import com.filmto.app.data.local.dao.CameraDeviceDao
import com.filmto.app.data.local.entity.CameraDeviceEntity
import com.filmto.app.data.local.model.CameraDeviceDetailRow
import com.filmto.app.domain.model.CameraDeviceDetail
import com.filmto.app.domain.model.DeviceArchiveResult
import com.filmto.app.domain.model.DeviceFormError
import com.filmto.app.domain.model.DeviceLimits
import com.filmto.app.domain.model.DeviceSaveResult
import com.filmto.app.domain.model.DeviceType
import com.filmto.app.domain.repository.DeviceLibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 设备库的读写实现（F3，D51）。
 *
 * ## 校验只拦「确定性错误」
 *
 * 与照片档案、建卷同一条口径：只拦**名字为空**与**字段超长**。
 * 不拦"没填品牌"、"没填卡口"这类可疑但合法的组合——用户完全可能只写
 * "爸爸的 FM2"，然后用十年。硬拦等于逼他编一个品牌。
 *
 * ## 同名判定为什么在这里而不是界面
 *
 * 同名两台在设备页里无法区分（列表两行字一模一样），而界面手里只有当前列表快照。
 * 查库才是唯一可靠判据，所以它必须在数据层、且在写入同一次调用里做——
 * 分成"界面先查→再写"会让两次操作之间的并发插入漏过去。
 *
 * ## 为什么没有 delete
 *
 * PRD F3 的硬约束：设备被历史记录引用后**禁止物理删除**，只能归档。
 * 提供 `delete` 就等于留了一个能造出"历史照片失去设备名"的入口，
 * 而那个状态无法修复（名字已经没了，重建一台也不是同一台）。
 */
class OfflineDeviceLibraryRepository(
    private val cameraDeviceDao: CameraDeviceDao,
) : DeviceLibraryRepository {

    override fun observeDevices(): Flow<List<CameraDeviceDetail>> =
        cameraDeviceDao.observeDeviceDetails().map { rows -> rows.map { it.toModel() } }

    override suspend fun saveDevice(
        id: Long?,
        displayName: String,
        brand: String?,
        model: String?,
        deviceType: DeviceType,
        format: String?,
        note: String?,
    ): DeviceSaveResult = withContext(Dispatchers.IO) {
        val name = displayName.trim()
        val cleanBrand = brand.normalized()
        val cleanModel = model.normalized()
        val cleanFormat = format.normalized()
        val cleanNote = note.normalized()

        if (name.isEmpty()) return@withContext DeviceSaveResult.Invalid(DeviceFormError.NAME_BLANK)
        if (name.length > DeviceLimits.MAX_NAME_LENGTH ||
            (cleanBrand != null && cleanBrand.length > DeviceLimits.MAX_BRAND_LENGTH) ||
            (cleanModel != null && cleanModel.length > DeviceLimits.MAX_MODEL_LENGTH) ||
            (cleanFormat != null && cleanFormat.length > DeviceLimits.MAX_FORMAT_LENGTH) ||
            (cleanNote != null && cleanNote.length > DeviceLimits.MAX_NOTE_LENGTH)
        ) {
            return@withContext DeviceSaveResult.Invalid(DeviceFormError.TEXT_TOO_LONG)
        }

        // 查重与写入之间有一个窗口，本项目没有 `displayName` 唯一约束能兜住它。
        // 窗口极小（一次内存查询到一次 INSERT），后果只是"多了两台同名"——
        // 用户能自己看错再改。加唯一约束的代价是导入重名历史数据会整批失败，
        // 那比两台同名严重得多
        cameraDeviceDao.findByName(name, excludeId = id ?: -1L)?.let { existing ->
            return@withContext DeviceSaveResult.NameTaken(existing.displayName)
        }

        val now = System.currentTimeMillis()

        if (id == null) {
            val newId = cameraDeviceDao.insert(
                CameraDeviceEntity(
                    displayName = name,
                    brand = cleanBrand,
                    model = cleanModel,
                    deviceType = deviceType,
                    format = cleanFormat,
                    note = cleanNote,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            return@withContext DeviceSaveResult.Saved(newId)
        }

        val updated = cameraDeviceDao.updateProfile(
            id = id,
            displayName = name,
            brand = cleanBrand,
            model = cleanModel,
            deviceType = deviceType.name,
            format = cleanFormat,
            note = cleanNote,
            now = now,
        )

        // 0 行 = 记录在编辑期间被删掉了，不假装成功（同 D39 的 updateProfile 口径）
        if (updated == 0) DeviceSaveResult.NotFound else DeviceSaveResult.Saved(id)
    }

    override suspend fun archiveDevice(id: Long): DeviceArchiveResult =
        withContext(Dispatchers.IO) {
            // 先确认存在：0 行有两种含义（不存在 / 已经归档过），而用户要做的事不同
            val device = cameraDeviceDao.findById(id) ?: return@withContext DeviceArchiveResult.NotFound
            if (device.archivedAt != null) return@withContext DeviceArchiveResult.Archived

            val rows = cameraDeviceDao.archive(id = id, now = System.currentTimeMillis())
            if (rows == 0) DeviceArchiveResult.Failed else DeviceArchiveResult.Archived
        }

    /**
     * 归档前的引用数查询。
     *
     * 放在仓储而不是界面：界面手里的 `usedRollCount` 是列表快照，
     * 可能已经过期；归档确认语要写"这卷被 3 卷用过"就必须取当前值。
     */
    suspend fun countRollsUsing(id: Long): Int = cameraDeviceDao.countRollsUsing(id)

    /** 空串与纯空白一律落成 null：设备名不填就是不填，留空串会让界面画一行高度为零的文本。 */
    private fun String?.normalized(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * 行 → 领域模型。
 *
 * `deviceType` 的容错：存储里是枚举名，若哪天枚举改过名（或行是外部导入的），
 * `valueOf` 会抛异常而整个列表打不开。退回 `CAMERA` 是安全的默认——
 * 它不改数据，只影响第二行标签。
 */
private fun CameraDeviceDetailRow.toModel(): CameraDeviceDetail = CameraDeviceDetail(
    id = id,
    displayName = displayName,
    brand = brand?.takeIf { it.isNotBlank() },
    model = model?.takeIf { it.isNotBlank() },
    deviceType = runCatching { DeviceType.valueOf(deviceType) }.getOrDefault(DeviceType.CAMERA),
    format = format?.takeIf { it.isNotBlank() },
    note = note?.takeIf { it.isNotBlank() },
    usedRollCount = usedRollCount,
    isArchived = archivedAt != null,
)
