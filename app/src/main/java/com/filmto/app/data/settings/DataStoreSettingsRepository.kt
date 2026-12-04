package com.filmto.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.filmto.app.domain.model.LayoutMode
import com.filmto.app.domain.repository.SettingsRepository
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * 设置存储文件名。
 *
 * **不要改名**：改名等于让所有老用户的设置在升级后丢失（会静默退回默认值，
 * 用户只会觉得「我的设置自己变回去了」）。
 */
private const val SETTINGS_FILE_NAME = "filmto_settings"

/** 用属性委托挂在 Context 上：DataStore 要求**全进程单实例**，多实例会互相覆盖写入。 */
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = SETTINGS_FILE_NAME,
)

/**
 * 基于 Preferences DataStore 的设置实现（D29）。
 *
 * ## 为什么用 Preferences 而不是 Room
 *
 * 设置项是「少量、扁平、读多写少」的键值，DataStore 的 Flow 天然把「写到哪」
 * 变成「谁在读」，不需要自己维护表结构、迁移和 DAO。Room 留给真正的业务实体。
 *
 * ## 三个必须处理的边角
 *
 * 1. **IOException 不能让首页崩**：设置文件的读取是首页的前置条件，
 *    一个损坏的偏好文件不该让整个应用起不来。这里降级成空偏好（即默认值），
 *    用户在设置页重新选一次就恢复。
 * 2. **枚举按字符串存**：存 ordinal 的话，将来在枚举中间插入一个模式，
 *    老用户的「无界」会变成别的模式。字符串键至少是稳定的。
 * 3. **未知值回落到默认**：见 [LayoutMode.fromStorageKey]。
 */
class DataStoreSettingsRepository(context: Context) : SettingsRepository {

    // 只持有 application context：Repository 是单例，持有 Activity 会泄漏整棵视图树
    private val dataStore = context.applicationContext.settingsDataStore

    override val layoutMode: Flow<LayoutMode> = dataStore.data
        .catch { throwable ->
            // 读失败（文件损坏 / 磁盘不可读）时退回空偏好：首页照常显示默认排布，
            // 而不是进入 Failed 态——「照片墙用哪种排布」没重要到值得拦下整个首页
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { preferences ->
            LayoutMode.fromStorageKey(preferences[KEY_LAYOUT_MODE])
        }

    override suspend fun setLayoutMode(mode: LayoutMode) {
        dataStore.edit { preferences ->
            preferences[KEY_LAYOUT_MODE] = mode.storageKey
        }
    }

    private companion object {
        val KEY_LAYOUT_MODE = stringPreferencesKey("home_layout_mode")
    }
}
