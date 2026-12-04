package com.filmto.app.data.repository

import com.filmto.app.data.local.dao.CameraDeviceDao
import com.filmto.app.domain.repository.CameraRepository
import kotlinx.coroutines.flow.Flow

/**
 * 相机设备库的数据层实现。
 *
 * 目前只有统计条需要的「在用设备数」。设备的增删改与归档（F3）在 M2 接入，
 * 归档规则（被引用后禁止物理删除）届时写在 UseCase 里，不写在这里——
 * 这条规则同时约束照片与胶卷两侧，放在任一 Repository 都会变成半条规则。
 */
class OfflineCameraRepository(
    private val cameraDeviceDao: CameraDeviceDao,
) : CameraRepository {

    override fun observeActiveDeviceCount(): Flow<Int> = cameraDeviceDao.observeActiveCount()
}
