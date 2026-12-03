package com.filmto.app

import android.app.Application
import com.filmto.app.core.di.AppContainer

/**
 * 应用入口。
 *
 * 职责边界：只做「容器装配」，不承载任何业务逻辑、不启动后台任务。
 * 业务初始化统一由 [AppContainer] 内的懒加载对象在首次使用时完成。
 */
class FilmtoApplication : Application() {

    /** 依赖容器。构造顺序：Application.onCreate 早于任何 Activity，可安全取用。 */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
