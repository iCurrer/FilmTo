package com.filmto.app.domain.repository

import com.filmto.app.domain.model.LayoutMode
import kotlinx.coroutines.flow.Flow

/**
 * 用户偏好设置的读写入口（D29）。
 *
 * 只暴露**领域概念**，不暴露 DataStore 的键名、类型与文件位置：
 * 上层关心的是「照片墙用哪种排布」，不是「preferences 里存了个什么字符串」。
 * 将来要换成 Room 表或后端同步，只换实现，接口不动。
 */
interface SettingsRepository {

    /**
     * 照片墙排布方式。
     *
     * 用 Flow 而不是一次性读取：设置页改完，首页要**立刻**跟着变，
     * 不该等用户返回首页再重新读一次。
     */
    val layoutMode: Flow<LayoutMode>

    /** 写入排布方式。调用方不需要关心是否成功——失败时旧值保留，界面自然回退。 */
    suspend fun setLayoutMode(mode: LayoutMode)
}
