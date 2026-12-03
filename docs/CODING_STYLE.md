# 代码规范

基线：Kotlin 官方编码约定 + Android 官方 Compose 指南。本文件只写**本项目额外强制**或**容易做错**的部分；官方已有说明的一律遵从，不重复抄录。

---

## 1. 通用

| 项 | 规定 |
| --- | --- |
| 缩进 | 4 空格，禁止 Tab（`.editorconfig` 已约束） |
| 行宽 | 120 字符 |
| 换行符 | LF |
| 文件编码 | UTF-8，无 BOM |
| 尾随逗号 | 多行参数、多行集合一律保留（便于 diff） |
| 通配符 import | 禁止 |
| 未使用代码 | 提交前删除，禁止用注释保留「以后可能用到」的代码 |

## 2. 命名

| 对象 | 规则 | 示例 |
| --- | --- | --- |
| 包名 | 全小写，无下划线 | `feature.gallery` |
| 类 / 接口 | 大驼峰，名词 | `GalleryViewModel` |
| 接口实现 | `接口名 + 实现方式` | `OfflineFilmRepository` |
| 函数 | 小驼峰，动词开头 | `observeRolls()`、`calculateExposure()` |
| Compose 可组合函数 | 大驼峰，名词；返回 Unit | `GalleryScreen`、`FilmCard` |
| 常量 | 大写下划线 | `MAX_GRID_COLUMNS` |
| 状态流 | `xxxStateFlow` / 私有可变 `_xxx` | `_uiState` / `uiState` |
| 资源文件 | 小写下划线，前缀表类型 | `ic_launcher`、`gallery_empty_title` |
| 测试 | 被测对象 + Test | `ExposureCalculatorTest` |

禁止的命名：`Manager`、`Util`、`Helper`、`Data`、`Info`（无信息量）。确实需要工具类时按领域命名，如 `ExifReader`、`DateFormat`。

## 3. Kotlin

```kotlin
// ✅ 优先不可变
val items: List<FilmRoll> = emptyList()

// ❌ 禁止 !!，用 ?: return / ?.let / requireNotNull(带说明)
val name = roll.name!!

// ❌ 禁止 GlobalScope、runBlocking
GlobalScope.launch { }

// ✅ 作用域明确
viewModelScope.launch { }

// ✅ when 必须穷尽，禁止 else 兜底 sealed 类型
when (state) {
    Loading -> Unit
    Empty -> Unit
}

// ✅ 单个表达式函数直接用 = 
fun isEmpty(): Boolean = items.isEmpty()
```

其他要求：
- 公开 API 必须有 KDoc；`internal` / `private` 只在逻辑不直观时写行内注释。
- 注释解释**为什么**，不解释**做了什么**。`// 遍历列表` 属于噪音。
- 空安全优先用 `?.`、`?:`、`takeIf`，不用 `if (x != null)` 包裹大段代码。
- 集合操作链超过 4 个算子时拆成命名中间变量。
- 扩展函数不得修改接收者的语义（不写 `fun String.toFileName(): String` 这类隐式副作用）。

## 4. Compose

| 规则 | 说明 |
| --- | --- |
| Modifier 参数位置 | Composable 的 `modifier: Modifier = Modifier` 必须是**第一个可选参数**，且默认值为 `Modifier` |
| 状态提升 | Screen 无状态：状态从外部传入、事件向外抛。只有纯视觉动画状态（展开/折叠）可留在内部 |
| 参数顺序 | 必填参数 → `modifier` → 可选参数 → 尾随 lambda（`content` 最后） |
| 颜色 | 只能取 `MaterialTheme.colorScheme.*`，禁止在 Composable 内写 `Color(0xFF...)` |
| 字体 | 只能取 `MaterialTheme.typography.*`，禁止内联 `fontSize` |
| 间距 | 复用 `4.dp` 的倍数；同一屏内相同的语义间距必须用同一个值 |
| 文案 | 一律 `stringResource(R.string.xxx)`，禁止中文/英文字面量硬编码 |
| 预览 | 每个 Screen 至少一个 `@Preview`，覆盖空态与有数据态 |
| 重组优化 | 列表项使用 `key`；可变对象不进 `remember` 依赖；`derivedStateOf` 用于高频派生计算 |

## 5. 资源与清单

- 字符串按 feature 前缀分组：`gallery_*`、`roll_*`、`settings_*`。
- 新增权限必须在 `AndroidManifest.xml` 注释说明用途与申请时机。
- 不引入 `.png` 位图图标，优先矢量 `VectorDrawable`。
- 新增 Activity 需在评审中说明理由（默认单 Activity）。

## 6. 错误处理

```kotlin
// ✅ 数据层把异常转为领域可理解的结果，不吞异常
suspend fun loadRoll(id: Long): FilmRoll? = withContext(Dispatchers.IO) {
    runCatching { dao.findById(id)?.toDomain() }
        .onFailure { Log.w(TAG, "loadRoll failed: id=$id", it) }
        .getOrNull()
}
```

规则：
1. 禁止空 `catch {}`；至少记录日志并给出可观测的降级行为。
2. 用户可见错误走 UiState（失败状态），不要靠 Toast 传递关键信息。
3. 日志只在 debug 输出用户无关的技术信息；**禁止打印 URI 之外的任何用户数据**。

## 7. 提交前自检

- [ ] `./gradlew assembleDebug` 通过
- [ ] `./gradlew lintDebug` 无新增 warning（既有 warning 见 `docs/ARCHITECTURE.md §8`）
- [ ] 新增 UseCase 有对应单测
- [ ] 无硬编码文案 / 颜色 / 尺寸魔法数
- [ ] 无 `!!`、`GlobalScope`、`runBlocking`、注释掉的死代码
- [ ] 新增依赖已写入 `libs.versions.toml` 并说明用途
