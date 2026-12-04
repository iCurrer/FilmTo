package com.filmto.app.feature.search

import com.filmto.app.domain.model.PhotoSearchHit

/**
 * 搜索页状态的唯一来源（D49）。
 *
 * 抽取原因与 `RollCreateForm` 相同：**"还没输入 / 搜了没结果 / 搜索失败"是三种不同的界面**，
 * 把它们压成 `List<PhotoSearchHit>` 一个字段，界面就不得不靠"列表为空"去猜当前是哪种，
 * 于是"清空输入框"和"搜了个不存在的词"会被画成同一屏——前者应该什么都不显示，
 * 后者必须说"没找到"，否则用户分不清是没搜还是搜丢了。
 */
sealed interface PhotoSearchUiState {

    /** 关键词为空。这一态**不发查询**，界面给一句提示而不是空白。 */
    data class Idle(val query: String) : PhotoSearchUiState

    data class Searching(val query: String) : PhotoSearchUiState

    /**
     * 有关键词、有结果。
     *
     * @param capped 结果被截断（到达仓储上限）。界面据此把「200 张」改成「前 200 张」，
     *   否则用户会以为全库只有 200 张。截断而不分页是刻意的：搜索的用途是定位一张，
     *   不是浏览全库（分页是另一个入口的事）。
     */
    data class Results(
        val query: String,
        val hits: List<PhotoSearchHit>,
        val capped: Boolean,
    ) : PhotoSearchUiState

    data class Empty(val query: String) : PhotoSearchUiState

    data class Failed(val query: String) : PhotoSearchUiState
}

/**
 * 结果上限。与 `OfflinePhotoRepository.SEARCH_LIMIT` 必须同值——
 * 两处显式耦合是有意的：这里变了而仓储没变，表现只是副标题少一个「前」字，
 * 不构成数据问题；反过来让上游把存储细节传下来，ViewModel 会多知道一件它不该知道的事。
 *
 * 200 条足够覆盖"按型号搜出一整卷"（36 张）与"按地点搜出一趟旅行"。
 */
const val SEARCH_RESULT_LIMIT = 200
