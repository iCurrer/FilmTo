package com.filmto.app.data.repository

import com.filmto.app.data.local.dao.CameraDeviceDao
import com.filmto.app.data.local.entity.CameraDeviceEntity
import com.filmto.app.domain.model.CameraDevice
import com.filmto.app.domain.model.DeviceType
import com.filmto.app.domain.repository.CameraRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * 相机设备库的数据层实现。
 *
 * 统计条要的「在用设备数」与建卷页要的「设备列表」都只读；写入目前只有一个
 * 最小入口（[addDevice]，D42）：建卷时必须能选到一台机器，而设备库页面（F3）还没做。
 *
 * 归档规则（被引用后禁止物理删除）不在这里：这条规则同时约束照片与胶卷两侧，
 * 放在任一 Repository 都会变成半条规则，属于 F3 的 UseCase。
 */
class OfflineCameraRepository(
    private val cameraDeviceDao: CameraDeviceDao,
) : CameraRepository {

    override fun observeActiveDeviceCount(): Flow<Int> = cameraDeviceDao.observeActiveCount()

    override fun observeActiveDevices(): Flow<List<CameraDevice>> =
        cameraDeviceDao.observeActive().map { rows -> rows.map(CameraDeviceEntity::toModel) }

    /**
     * 快速添加。
     *
     * 只写四个字段：`displayName`（用户输入）、`deviceType` 与两个时间戳。
     * `deviceType` 显式写 CAMERA 而不是依赖默认值：这个入口只用来加机身，
     * 将来加镜头应该另开一个入口——那时"加的是机身还是镜头"就得先问用户，
     * 那是设备页的事，不该让建卷页的调用方传类型进来。
     */
    override suspend fun addDevice(displayName: String): CameraDevice? =
        withContext(Dispatchers.IO) {
            val name = displayName.trim()
            if (name.isEmpty()) return@withContext null

            val now = System.currentTimeMillis()
            val id = cameraDeviceDao.insert(
                CameraDeviceEntity(
                    displayName = name,
                    deviceType = DeviceType.CAMERA,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            CameraDevice(id = id, displayName = name)
        }
}

private fun CameraDeviceEntity.toModel(): CameraDevice =
    CameraDevice(id = id, displayName = displayName)
