package com.filmto.app.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * 胶卷的读取契约。
 *
 * 目前只有首页统计需要的"已拍摄卷数"，不预置列表、详情等尚无调用方的方法——
 * 空实现的接口比没有接口更难维护，因为它会让人误以为能力已经具备。
 */
interface FilmRollRepository {

    /** 已开始拍摄的胶卷数（状态不为"未开始"）。 */
    fun observeShotRollCount(): Flow<Int>
}
