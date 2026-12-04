package com.filmto.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query

/**
 * 影集相关的数据访问。
 *
 * 本阶段只包含**删除照片时的引用清理**（D38），不包含影集的建/读/改：
 * 影集管理（F2）还没有界面，先把"避免悬空引用"这一半做掉——
 * 因为删除功能一上线，`album_photos` 与 `albums.coverPhotoRecordId` 就会开始产生
 * 指向已删除照片的悬空值，等 F2 再做就要先写一次数据修复。
 *
 * 为什么不靠外键级联：本项目刻意不使用外键（DATA_MODEL §4），
 * 级联删除会连带删掉档案记录，风险不可接受。参照完整性由 Repository 在事务内维护。
 */
@Dao
interface AlbumDao {

    /**
     * 把照片从所有影集中移除。
     *
     * 不区分影集：一张照片可能同时在多个影集里，删照片时必须全部清掉，
     * 否则影集里会留下一张点不开、加载不出缩略图的空位。
     */
    @Query("DELETE FROM album_photos WHERE photoRecordId = :photoId")
    suspend fun removePhotoFromAllAlbums(photoId: Long)

    /**
     * 清空把这张照片当封面的影集引用。
     *
     * 置空而不是换成别的照片：封面是用户的选择，程序替他挑一张"大概合适"的
     * 等于篡改了他的影集。留空让影集列表显示占位，用户下次进影集自己定。
     */
    @Query(
        """
        UPDATE albums
        SET coverPhotoRecordId = NULL, updatedAt = :updatedAt
        WHERE coverPhotoRecordId = :photoId
        """,
    )
    suspend fun clearCoverReference(photoId: Long, updatedAt: Long)
}
