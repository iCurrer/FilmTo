package com.filmto.app.feature.search

import com.filmto.app.domain.model.BatchAttachResult
import com.filmto.app.domain.model.FileDeletionOutcome
import com.filmto.app.domain.model.FrameAttachResult
import com.filmto.app.domain.model.FrameSlot
import com.filmto.app.domain.model.ImportResult
import com.filmto.app.domain.model.PhotoCard
import com.filmto.app.domain.model.PhotoChoice
import com.filmto.app.domain.model.PhotoDetail
import com.filmto.app.domain.model.PhotoProfile
import com.filmto.app.domain.model.PhotoSearchHit
import com.filmto.app.domain.repository.PhotoRepository
import kotlinx.coroutines.flow.Flow

/**
 * 只实现搜索的假仓储基类（D49）。
 *
 * 为什么要有它：`PhotoRepository` 有九个方法，而搜索页只用一个。每个搜索相关测试
 * 都把另外八个写成桩，会让测试文件里九成是噪音，且每给仓储加一个方法就要在这里补一次。
 *
 * **非搜索方法一律抛异常而不是返回空值**：万一搜索页哪天偷偷调了 `deletePhoto`，
 * 测试会当场炸掉；返回空值则会让这种越权安静地通过——那正是最该被测出来的东西。
 * 所以搜索页"只读"这件事不是靠注释保证，是靠这个类。
 */
abstract class SearchOnlyRepository : PhotoRepository {

    abstract override fun search(query: String): Flow<List<PhotoSearchHit>>

    override fun observeCards(limit: Int): Flow<List<PhotoCard>> = notSearch("observeCards")

    override fun observeVisibleCount(): Flow<Int> = notSearch("observeVisibleCount")

    override fun observeDetail(photoId: Long): Flow<PhotoDetail?> = notSearch("observeDetail")

    override fun observeUnassignedPhotos(): Flow<List<PhotoChoice>> = notSearch("observeUnassignedPhotos")

    override suspend fun importPhotos(uris: List<String>): ImportResult = notSearch("importPhotos")

    override suspend fun updateProfile(photoId: Long, profile: PhotoProfile): Boolean =
        notSearch("updateProfile")

    override suspend fun attachToFrame(
        photoId: Long,
        rollId: Long,
        frameId: Long,
        frameNo: Int,
    ): FrameAttachResult = notSearch("attachToFrame")

    override suspend fun attachBatchToFrames(
        rollId: Long,
        slots: List<FrameSlot>,
        photoIds: List<Long>,
    ): BatchAttachResult = notSearch("attachBatchToFrames")

    override suspend fun deletePhoto(photoId: Long, deleteOriginalFile: Boolean): FileDeletionOutcome =
        notSearch("deletePhoto")

    private fun <T> notSearch(name: String): T = error("搜索页不该调用 $name（D49：搜索是只读页面）")
}
