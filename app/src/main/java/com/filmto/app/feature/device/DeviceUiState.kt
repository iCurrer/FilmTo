package com.filmto.app.feature.device

import com.filmto.app.domain.model.CameraDeviceDetail
import com.filmto.app.domain.model.DeviceType

/**
 * 设备库列表的状态（D51）。
 *
 * 与胶卷库同构：Loading / Failed / Content。**没有筛选条**——
 * 设备通常个位数，分桶只会让每桶都只剩一两项。
 */
sealed interface DeviceListUiState {

    data object Loading : DeviceListUiState

    data object Failed : DeviceListUiState

    data class Content(
        val active: List<CameraDeviceDetail>,
        val archived: List<CameraDeviceDetail>,
    ) : DeviceListUiState {
        val isEmpty: Boolean get() = active.isEmpty() && archived.isEmpty()
    }
}

/**
 * 编辑页的表单（D51）。
 *
 * 与 `RollCreateForm` 同一个思路：UI 状态是纯数据 + 纯函数，校验规则能单测。
 * 但**校验放在数据层**（同名要查库），这里只做"拼一个 draft、判断能不能点保存"。
 */
data class DeviceEditForm(
    /** null 表示新增。 */
    val id: Long?,
    val name: String = "",
    val deviceType: DeviceType = DeviceType.CAMERA,
    val brand: String = "",
    val model: String = "",
    val format: String = "",
    val note: String = "",
    /** 已归档的设备进来编辑时提示"归档不随保存改动"，避免用户以为保存会复活它。 */
    val isArchived: Boolean = false,
    val usedRollCount: Int = 0,
    val isLoading: Boolean = true,
) {
    val isNew: Boolean get() = id == null

    /**
     * 保存按钮能不能点。
     *
     * **只拦"名字为空"**：其余字段都可选，而超长在输入处就被截断了
     * （`SettingTextRow` 的 `maxLength`）。在这里再拦一次超长等于
     * "明明输入框不让打，按钮却说内容不对"，两处判断打架。
     */
    val canSubmit: Boolean get() = !isLoading && name.isNotBlank()
}
