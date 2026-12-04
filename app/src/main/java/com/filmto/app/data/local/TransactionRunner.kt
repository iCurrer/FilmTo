package com.filmto.app.data.local

import androidx.room.withTransaction

/**
 * 事务边界（D45）。
 *
 * ## 为什么不是直接调 `database.withTransaction { }`
 *
 * 仓储层的 DAO 全是接口，本来就能在纯 JVM 单测里用假的实现替换；
 * 唯一 fake 不掉的就是 `FilmtoDatabase` —— 它是 `RoomDatabase` 的子类，
 * 没有真机/模拟器就创建不出来，`withTransaction` 也就无从调用。
 *
 * 结果是一条出过真实数据事故的链路（重复导入删原图）**一行测试都写不了**。
 * 把事务收成一个接口后，测试传入「直接执行 block」的实现即可，
 * 业务逻辑与事务实现的耦合降到一处。
 *
 * ## 为什么不放在 domain
 *
 * 事务是存储细节，domain 不该知道「有没有事务」这件事。接口留在 data 层，
 * 仓储实现与容器都在同一层，依赖方向不变（`ARCHITECTURE §1`）。
 */
interface TransactionRunner {
    suspend fun <T> inTransaction(block: suspend () -> T): T
}

/** Room 的真实实现。全应用只应有一处构造（`AppContainer`）。 */
class RoomTransactionRunner(
    private val database: FilmtoDatabase,
) : TransactionRunner {
    override suspend fun <T> inTransaction(block: suspend () -> T): T =
        database.withTransaction { block() }
}
