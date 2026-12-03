package com.filmto.app.domain.repository

import kotlinx.coroutines.flow.Flow

/** 相机设备的读取契约。 */
interface CameraRepository {

    /** 未归档（可选用）的设备数。归档设备不计入统计。 */
    fun observeActiveDeviceCount(): Flow<Int>
}
