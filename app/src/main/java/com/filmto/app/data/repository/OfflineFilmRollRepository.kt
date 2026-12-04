package com.filmto.app.data.repository

import com.filmto.app.data.local.dao.FilmRollDao
import com.filmto.app.domain.repository.FilmRollRepository
import kotlinx.coroutines.flow.Flow

/**
 * 胶卷档案的数据层实现。
 *
 * 目前只有首页统计条需要的「已拍摄卷数」。新建胶卷、状态流转、记帧都在 M2，
 * 届时方法加在这里，而不是落到 [OfflinePhotoRepository] 上——
 * 两个聚合根共用一个实现类，会让"修改胶卷会不会影响照片"变成需要读全文件才能回答的问题。
 */
class OfflineFilmRollRepository(
    private val filmRollDao: FilmRollDao,
) : FilmRollRepository {

    override fun observeShotRollCount(): Flow<Int> = filmRollDao.observeShotRollCount()
}
