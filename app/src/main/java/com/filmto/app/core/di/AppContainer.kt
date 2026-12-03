package com.filmto.app.core.di

import android.content.Context
import com.filmto.app.data.local.FilmtoDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * 手动依赖容器（Application-scoped）。
 *
 * 采用构造器注入而非注解框架，理由见 docs/ARCHITECTURE.md §4：
 * 单模块应用无需编译期插桩，依赖关系在代码里显式可见，便于审计与测试。
 *
 * 使用规则：
 * 1. 所有单例依赖在此以 `by lazy` 暴露，禁止在容器外自行 new；
 * 2. 依赖只允许「向下」流动（UI → Domain → Data），容器本身不感知 UI；
 * 3. 新增依赖时同步更新 docs/ARCHITECTURE.md 的依赖清单。
 */
class AppContainer(context: Context) {

    /** 应用级 Context，禁止在此持有 Activity 引用。 */
    val appContext: Context = context.applicationContext

    /**
     * 进程级协程作用域：用于必须活过单个页面的工作（缓存清理、索引重建等）。
     * 页面级工作一律使用 viewModelScope，不得借用此作用域。
     */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // ---------------------------------------------------------------------
    // 数据层装配位
    //
    // 目前只装配数据库本身；Repository 与 UseCase 在 M1 导入链路落地时接入，
    // 避免先写空实现的接口（那是假抽象，比没有更难维护）。
    // ---------------------------------------------------------------------

    /** 元数据库单例。全进程唯一入口，禁止在别处再建实例。 */
    val database: FilmtoDatabase by lazy { FilmtoDatabase.build(appContext) }

    /** 进程终止时释放长生命周期资源，避免协程泄漏。 */
    fun shutdown() {
        applicationScope.cancel()
    }
}
