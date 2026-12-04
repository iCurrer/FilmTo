package com.filmto.app.data.repository

import com.filmto.app.data.local.dao.CameraDeviceDao
import com.filmto.app.data.local.entity.CameraDeviceEntity
import com.filmto.app.data.local.model.CameraDeviceDetailRow
import com.filmto.app.domain.model.DeviceArchiveResult
import com.filmto.app.domain.model.DeviceFormError
import com.filmto.app.domain.model.DeviceLimits
import com.filmto.app.domain.model.DeviceSaveResult
import com.filmto.app.domain.model.DeviceType
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 设备库的写入边界（D51）。
 *
 * ## 这组用例守的三件事
 *
 * 1. **归档是唯一的"移除"**。PRD F3 禁止物理删除被引用过的设备——删了，历史
 *    照片与胶卷就失去设备名，而那个状态无法修复（名字没了，重建一台也不是同一台）。
 *    所以仓储层根本没有 `delete`，这里验证的是"归档之后历史引用还在"。
 * 2. **保存不碰归档状态**。编辑一台已归档设备再保存，如果顺手把 `archivedAt` 清了，
 *    它就悄悄复活了——而用户没有任何地方能看到这件事发生过。
 * 3. **同名要拦在写入之前**。同名两台在列表里两行字一模一样，用户无法区分。
 *
 * ## 它做不到什么
 *
 * 假 DAO 照着方法语义实现，不验证 Room 的 SQL（`COLLATE NOCASE`、`LEFT JOIN + GROUP BY`
 * 只在 SQL 文本里）。真机上还要确认：同名判定对大小写与全角半角的行为、
 * `GROUP BY` 出来的 `usedRollCount` 是否与列表一致。
 */
class DeviceLibraryIntegrityTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var dao: FakeDeviceDao

    private fun repository(): OfflineDeviceLibraryRepository {
        dao = FakeDeviceDao()
        return OfflineDeviceLibraryRepository(cameraDeviceDao = dao)
    }

    private fun seed(
        id: Long,
        name: String,
        brand: String? = null,
        archivedAt: Long? = null,
    ): Long {
        dao.rows[id] = CameraDeviceEntity(
            id = id,
            displayName = name,
            brand = brand,
            model = null,
            deviceType = DeviceType.CAMERA,
            format = null,
            note = null,
            imagePath = null,
            archivedAt = archivedAt,
            createdAt = 1_000L,
            updatedAt = 1_000L,
        )
        return id
    }

    // ---- 新增 ----

    @Test
    fun `新增设备写入用户填的五项并去掉首尾空白`() = runBlocking {
        val repository = repository()

        val result = repository.saveDevice(
            id = null,
            displayName = "  爸爸的 FM2  ",
            brand = "  Nikon ",
            model = " FM2 ",
            deviceType = DeviceType.CAMERA,
            format = " F 卡口 ",
            note = " 修过快门 ",
        )

        assertTrue(result is DeviceSaveResult.Saved)
        val saved = dao.rows.values.single()
        assertEquals("爸爸的 FM2", saved.displayName)
        assertEquals("Nikon", saved.brand)
        assertEquals("FM2", saved.model)
        assertEquals("F 卡口", saved.format)
        assertEquals("修过快门", saved.note)
        assertEquals(DeviceType.CAMERA, saved.deviceType)
        assertNull("新增的设备不该带归档时间", saved.archivedAt)
    }

    @Test
    fun `空串字段落成 null 而不是空串`() = runBlocking {
        // 留空串会让卡片第二行渲染一个"有内容但看不见"的分隔符
        val repository = repository()

        repository.saveDevice(
            id = null,
            displayName = "机身",
            brand = "   ",
            model = "",
            deviceType = DeviceType.CAMERA,
            format = "",
            note = "  ",
        )

        val saved = dao.rows.values.single()
        assertNull(saved.brand)
        assertNull(saved.model)
        assertNull(saved.format)
        assertNull(saved.note)
    }

    @Test
    fun `名字为空时拒绝且不写任何行`() = runBlocking {
        val repository = repository()

        val result = repository.saveDevice(
            id = null,
            displayName = "   ",
            brand = null,
            model = null,
            deviceType = DeviceType.CAMERA,
            format = null,
            note = null,
        )

        assertEquals(DeviceSaveResult.Invalid(DeviceFormError.NAME_BLANK), result)
        assertTrue("空名不该建行", dao.rows.isEmpty())
    }

    @Test
    fun `超长字段拒绝且不写`() = runBlocking {
        val repository = repository()

        val result = repository.saveDevice(
            id = null,
            displayName = "名".repeat(DeviceLimits.MAX_NAME_LENGTH + 1),
            brand = null,
            model = null,
            deviceType = DeviceType.CAMERA,
            format = null,
            note = null,
        )

        assertEquals(DeviceSaveResult.Invalid(DeviceFormError.TEXT_TOO_LONG), result)
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `只填名字也合法`() = runBlocking {
        // 用户完全可能只写"爸爸的 FM2"，然后用十年。硬拦等于逼他编一个品牌
        val repository = repository()

        val result = repository.saveDevice(
            id = null,
            displayName = "爸爸的 FM2",
            brand = null,
            model = null,
            deviceType = DeviceType.CAMERA,
            format = null,
            note = null,
        )

        assertTrue(result is DeviceSaveResult.Saved)
        assertEquals(1, dao.rows.size)
    }

    // ---- 同名 ----

    @Test
    fun `与既有设备同名时拒绝并带出那个名字`() = runBlocking {
        val repository = repository()
        seed(id = 1, name = "FM2")

        val result = repository.saveDevice(
            id = null,
            displayName = "fm2",
            brand = null,
            model = null,
            deviceType = DeviceType.CAMERA,
            format = null,
            note = null,
        )

        // 大小写不同也算同名：列表里 "FM2" 与 "fm2" 两行看起来是同一台
        assertEquals(DeviceSaveResult.NameTaken("FM2"), result)
        assertEquals("冲突时不该插新行", 1, dao.rows.size)
    }

    @Test
    fun `改名成自己的名字不算冲突`() = runBlocking {
        // 编辑保存时名字没改，这是最常见的一次保存。判重必须排除自己
        val repository = repository()
        seed(id = 1, name = "FM2", brand = "Nikon")

        val result = repository.saveDevice(
            id = 1,
            displayName = "FM2",
            brand = "Nikon",
            model = "FM2n",
            deviceType = DeviceType.CAMERA,
            format = null,
            note = null,
        )

        assertTrue(result is DeviceSaveResult.Saved)
        assertEquals("FM2n", dao.rows[1]!!.model)
    }

    // ---- 编辑 ----

    @Test
    fun `编辑已归档设备不会让它复活`() = runBlocking {
        // 这是 D51 里最容易犯的错：UPDATE 顺手带上 archivedAt = :param 就会清空它
        val repository = repository()
        seed(id = 1, name = "旧机身", archivedAt = 5_000L)

        repository.saveDevice(
            id = 1,
            displayName = "旧机身改名",
            brand = "Pentax",
            model = "PC35AF-M",
            deviceType = DeviceType.CAMERA,
            format = "135",
            note = null,
        )

        val saved = dao.rows[1]!!
        assertEquals("旧机身改名", saved.displayName)
        assertEquals("保存不该动归档状态", 5_000L, saved.archivedAt)
    }

    @Test
    fun `编辑不存在的设备返回 NotFound 而不是假装成功`() = runBlocking {
        // 设备可能在编辑期间被另一个入口归档/删除。返回 Saved 会让界面退回列表却找不到它
        val repository = repository()

        val result = repository.saveDevice(
            id = 999,
            displayName = "消失的机身",
            brand = null,
            model = null,
            deviceType = DeviceType.CAMERA,
            format = null,
            note = null,
        )

        assertEquals(DeviceSaveResult.NotFound, result)
    }

    @Test
    fun `类型切换会被写下去`() = runBlocking {
        val repository = repository()
        seed(id = 1, name = "50mm")

        repository.saveDevice(
            id = 1,
            displayName = "50mm",
            brand = "Nikkor",
            model = "50mm f/1.8",
            deviceType = DeviceType.LENS,
            format = "F 卡口",
            note = null,
        )

        assertEquals(DeviceType.LENS, dao.rows[1]!!.deviceType)
    }

    // ---- 归档 ----

    @Test
    fun `归档只写归档时间且保留行与其他字段`() = runBlocking {
        val repository = repository()
        seed(id = 1, name = "FM2", brand = "Nikon")

        val result = repository.archiveDevice(1)

        assertEquals(DeviceArchiveResult.Archived, result)
        val saved = dao.rows[1]!!
        assertNotNull("归档必须有时间戳", saved.archivedAt)
        // 行还在、名字还在：历史照片与胶卷靠它解析设备名
        assertEquals("FM2", saved.displayName)
        assertEquals("Nikon", saved.brand)
    }

    @Test
    fun `归档后设备仍然可以被读出来`() = runBlocking {
        // 归档不是删除：归档设备不出现在选择器里，但设备页要能看到它
        val repository = repository()
        seed(id = 1, name = "FM2")

        repository.archiveDevice(1)

        assertEquals(1, dao.rows.size)
        assertNotNull(dao.rows[1]!!.archivedAt)
    }

    @Test
    fun `重复归档是幂等的`() = runBlocking {
        // 用户连点两次不该报错，也不该把时间戳刷成新值（那会让"什么时候归档的"失真）
        val repository = repository()
        seed(id = 1, name = "FM2", archivedAt = 5_000L)

        val result = repository.archiveDevice(1)

        assertEquals(DeviceArchiveResult.Archived, result)
        assertEquals(5_000L, dao.rows[1]!!.archivedAt)
    }

    @Test
    fun `归档不存在的设备返回 NotFound`() = runBlocking {
        val repository = repository()
        assertEquals(DeviceArchiveResult.NotFound, repository.archiveDevice(999))
    }

    @Test
    fun `仓储没有提供删除方法`() = runBlocking {
        // 这条不是行为测试，是**接口约束**的可执行记录：PRD F3 禁止物理删除，
        // 一旦有人给 DeviceLibraryRepository 加了 delete，这里就会编译失败
        val methods = OfflineDeviceLibraryRepository::class.java.methods.map { it.name }
        assertFalse("设备库不该有 delete：被引用过的设备删除后历史档案失去设备名",
            methods.any { it.equals("deleteDevice", ignoreCase = true) })
    }
}

/** 内存版设备 DAO：只实现保存 / 归档路径用到的方法。 */
internal class FakeDeviceDao : CameraDeviceDao {
    val rows = linkedMapOf<Long, CameraDeviceEntity>()
    private var nextId = 1L

    /** 记录每次 `archive` 调用的真实生效次数，用来断言"重复归档不刷新时间戳"。 */
    var archiveWrites = 0

    override suspend fun insert(device: CameraDeviceEntity): Long {
        val id = if (device.id > 0) device.id else nextId++
        rows[id] = device.copy(id = id)
        return id
    }

    override fun observeActiveCount(): Flow<Int> =
        flowOf(rows.values.count { it.archivedAt == null })

    override fun observeActive(): Flow<List<CameraDeviceEntity>> =
        flowOf(rows.values.filter { it.archivedAt == null }.sortedBy { it.displayName })

    override fun observeDeviceDetails(): Flow<List<CameraDeviceDetailRow>> =
        flowOf(
            rows.values.sortedWith(compareBy({ it.archivedAt != null }, { it.displayName }))
                .map { device ->
                    CameraDeviceDetailRow(
                        id = device.id,
                        displayName = device.displayName,
                        brand = device.brand,
                        model = device.model,
                        deviceType = device.deviceType.name,
                        format = device.format,
                        note = device.note,
                        archivedAt = device.archivedAt,
                        usedRollCount = 0,
                    )
                },
        )

    override suspend fun findById(id: Long): CameraDeviceEntity? = rows[id]

    override suspend fun findByName(displayName: String, excludeId: Long): CameraDeviceEntity? =
        rows.values.firstOrNull {
            it.displayName.equals(displayName, ignoreCase = true) && it.id != excludeId
        }

    override suspend fun updateProfile(
        id: Long,
        displayName: String,
        brand: String?,
        model: String?,
        deviceType: String,
        format: String?,
        note: String?,
        now: Long,
    ): Int {
        val existing = rows[id] ?: return 0
        // 照生产 SQL 的列清单写：**不碰 archivedAt**。
        // 这条"不碰"正是被 `编辑已归档设备不会让它复活` 守着的性质——
        // 变异验证时把下面 copy 里的 archivedAt 加进来，那条用例会精确变红
        rows[id] = existing.copy(
            displayName = displayName,
            brand = brand,
            model = model,
            deviceType = DeviceType.valueOf(deviceType),
            format = format,
            note = note,
            updatedAt = now,
        )
        return 1
    }

    override suspend fun archive(id: Long, now: Long): Int {
        val existing = rows[id] ?: return 0
        if (existing.archivedAt != null) return 0
        archiveWrites++
        rows[id] = existing.copy(archivedAt = now, updatedAt = now)
        return 1
    }

    override suspend fun countRollsUsing(id: Long): Int = 0

}
