# 架构基线

本文件是 Filmto 的架构契约。**任何违反以下规则的代码都不应合入主干**；确需突破时，先在本文档登记例外并说明理由。

---

## 1. 总览

单模块、三层、按功能垂直切分。选择依据见 `README.md §5`。

```
        依赖方向（只能向下）
   ┌──────────────────────────────┐
   │  feature/   UI 层             │  Compose + ViewModel
   └──────────────┬───────────────┘
                  ↓ 只依赖 domain 的接口与模型
   ┌──────────────────────────────┐
   │  domain/    领域层            │  纯 Kotlin，无 Android 依赖
   └──────────────▲───────────────┘
                  │ 实现 domain 定义的接口
   ┌──────────────┴───────────────┐
   │  data/      数据层            │  MediaStore / Room / DataStore
   └──────────────────────────────┘

   core/  横切关注点（DI 容器、主题、通用工具），可被各层使用，但它不得反向依赖任何层
```

## 2. 硬性规则

| 编号 | 规则 | 违反后果 |
| --- | --- | --- |
| R1 | `domain/` 不得 import 任何 `android.*`、`androidx.*`（除 `androidx.annotation`） | 领域逻辑无法在 JVM 单测中运行 |
| R2 | `data/` 不得 import `feature/` 或 `core.ui` | 数据层被 UI 细节污染 |
| R3 | `feature/` 之间不得互相 import；共享内容上移到 `core/` 或 `domain/` | feature 退化为隐形耦合 |
| R4 | ViewModel 不得持有 `Context`、`Activity`、`View`；需要 Context 时一律注入 `AppContainer.appContext` 的包装类 | 内存泄漏 |
| R5 | 界面代码不得直接访问 MediaStore / Room / DataStore，必须经 Repository | 数据来源不可替换、无法测试 |
| R6 | 只在 `FilmtoApp.kt` 声明页面跳转，页面内部不得自行导航 | 返回栈不可控 |
| R7 | 依赖版本只允许在 `gradle/libs.versions.toml` 修改 | 版本冲突无法排查 |

## 3. 分层职责

### 3.1 UI 层 `feature/<name>/`

每个 feature 一个包，固定四个文件（命名不得变化）：

| 文件 | 职责 | 禁止 |
| --- | --- | --- |
| `XxxUiState.kt` | 用 sealed interface / data class 表达**互斥**的完整可见状态 | 多个 Boolean 并存的标志位（`isLoading` + `isEmpty` + `hasError`） |
| `XxxEvent.kt` | 用户意图（点击、滑动、输入） | 在事件里携带业务判断结果 |
| `XxxViewModel.kt` | 事件 → 状态转换；调用 domain 用例 | 持有 Context、拼 SQL、写文件系统 |
| `XxxScreen.kt` | 纯函数式 Composable，`(state, onEvent)` 入参 | 发请求、`LaunchedEffect` 里做业务、使用 `mutableStateOf` 保存业务状态 |

一次性副作用（弹 Snackbar、跳转、请求权限）用 `Channel<UiEffect>` + `receiveAsFlow()`，不要用 UiState 字段传递，否则旋转屏幕会重复触发。

### 3.2 领域层 `domain/`

- `model/`：不可变数据类，只含业务字段，不含数据库注解与序列化注解。
- `repository/`：**只有接口**，是 data 层与 ui 层的唯一契约。
- `usecase/`：一个用例一个类，`operator fun invoke(...)`，单职责。
  仅当逻辑可被复用、或需要组合多个 Repository 时才建 UseCase；简单转发不要建（避免为分层而分层）。

### 3.3 数据层 `data/`

| 子包 | 负责 | 关键约定 |
| --- | --- | --- |
| `media/` | Photo Picker 读取、副本复制、EXIF 解析、缩略图生成 | 只**读取**相册原文件，绝不移动或覆盖；副本写入 `filesDir/media/` |
| `local/` | Room 数据库与 DAO | 只存应用自有元数据；13 张表结构见 `DATA_MODEL.md` |
| `settings/` | DataStore 偏好 | 只存轻量配置，不存业务实体 |
| `repository/` | 实现 `domain/repository` 接口 | 负责把 IO 异常转换成领域可理解的结果；跨表写入必须在事务内 |

**数据归属原则（D12 修订）**：相册原图**永不移动、永不覆盖**；Filmto 在私有目录保存一份副本，
副本才是档案的实体——用户清理相册不影响档案。代价是卸载即失档，因此 `D15`（导出档案包）
从可选变必须。删除分两级：**删档案记录**（只删数据库行）与**删图片副本**（删文件），必须分别确认。

## 4. 依赖注入

`core/di/AppContainer.kt` 是整个应用唯一的装配点：

```kotlin
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // 数据 → 仓储 → 用例，只能向下组装
    val database: FilmtoDatabase by lazy { FilmtoDatabase.build(appContext) }
    val mediaRoot: File by lazy { File(appContext.filesDir, "media") }
    val photoImporter: PhotoImporter by lazy { PhotoImporter(appContext, mediaRoot) }
    val transactionRunner: TransactionRunner by lazy { RoomTransactionRunner(database) }
    val photoRepository: PhotoRepository by lazy { OfflinePhotoRepository(...) }
    // 胶卷仓储同样注入 transactions：状态流转要「读行 → 判定 → 带乐观锁写入」同事务（D47）
    // 并要 mediaRoot：帧网格的缩略图是库里的相对路径，必须在这一层拼成绝对路径（D46）
    val filmRollRepository: FilmRollRepository by lazy {
        OfflineFilmRollRepository(transactions = transactionRunner, ..., mediaRoot = mediaRoot)
    }

    val observeHomeFeedUseCase: ObserveHomeFeedUseCase by lazy { ... }
    val importPhotosUseCase: ImportPhotosUseCase by lazy { ... }
    val observePhotoDetailUseCase: ObservePhotoDetailUseCase by lazy { ... }
    val observeUnassignedPhotosUseCase: ObserveUnassignedPhotosUseCase by lazy { ... }  // D46
    val attachPhotoToFrameUseCase: AttachPhotoToFrameUseCase by lazy { ... }            // D46
}
```

ViewModel 通过 `ViewModelProvider.Factory` 取得依赖，Factory 与 feature 同包声明：

```kotlin
class GalleryViewModel(private val repository: FilmRepository) : ViewModel() {

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { GalleryViewModel(container.filmRepository) }
        }
    }
}
```

规则：
1. 所有单例依赖在容器内 `by lazy` 声明，禁止在容器外 `new` 数据源。
2. 依赖只允许在容器内向下组装（ui ← domain ← data）。
3. `applicationScope` 只用于必须活过单个页面的任务；页面内异步一律 `viewModelScope`。
4. 新增依赖时同步更新本文档 §4 的清单与 `AppContainer` 注释。

## 5. 线程与异步

| 场景 | 正确做法 |
| --- | --- |
| IO（MediaStore / 文件 / 数据库） | `withContext(Dispatchers.IO)`，在 Repository 内部完成 |
| CPU 密集（缩略图解码、批量 EXIF 解析） | `Dispatchers.Default` |
| 页面状态更新 | 在 `viewModelScope` 内更新 `MutableStateFlow` |
| UI 收集 | `collectAsStateWithLifecycle()`，禁止 `collectAsState()` |

## 6. 测试分层

| 层 | 方式 | 要求 |
| --- | --- | --- |
| domain | 纯 JVM 单测（`app/src/test/`） | **每个 UseCase 必须至少一个用例**，无 Android 依赖 |
| data | Fake 实现 + 内存数据库 | 只测映射与异常转换，不测框架本身 |
| ui | 暂不强制 | 状态渲染逻辑抽成纯函数后单测，优于截图对比 |

**data 层用什么替换框架（D45）**：DAO 都是接口，可直接写内存实现；唯一 fake 不掉的是
`FilmtoDatabase`（Room 子类），所以事务经 `TransactionRunner` 注入。文件生命周期
（`ImportFileStore` / `PhotoCommitter`）刻意不依赖 Android，可在真实临时目录上跑。
`app/src/test` 目前只有 JUnit4，**不引入 Robolectric**——为了一条测试加一整套运行时，
与本项目「依赖只进版本目录、一次只升一组」的口径冲突，代价高于收益。

禁止为了覆盖率写「调用即通过」的空测试。

## 7. 依赖升级流程

当前版本组合已在本机完成完整验证（Debug / Release / Lint 全绿），构成**可复现基线**，不追最新版。

升级步骤：

1. 只改 `gradle/libs.versions.toml`，一次只升一个坐标组；
2. 本地跑全量：`./gradlew clean assembleDebug assembleRelease lintDebug testDebugUnitTest`；
3. 若有 `compileSdk` 要求提升，同步修改 `app/build.gradle.kts` 并在本文件记录；
4. 单独一个 commit，信息格式 `build: upgrade androidx.room to 2.9.0`；
5. 升级失败直接 revert，不在主干上尝试修补。

## 8. 已登记例外

| 日期 | 例外内容 | 理由与复审条件 |
| --- | --- | --- |
| 2026-12-03 | `targetSdk = 36`，低于 `compileSdk = 37` | 避免提前接受 Android 17 运行时行为变更；稳定版本发布前必须评估提升 |
| 2026-12-03 | 自适应图标放在 `mipmap-anydpi-v26/`，触发 `ObsoleteSdkInt` 提示 | 实测改为 `mipmap-anydpi/` 后 AAPT2 无法解析该资源（`resource mipmap/ic_launcher not found`），故保留标准模板写法，接受该提示 |
| 2026-12-03 | Room 实体**不使用外键**，参照完整性由 Repository 事务维护 | 级联删除在档案类应用里风险过高（删影集会连带删照片记录）。若后续出现孤儿数据，再评估改为外键 + `ON DELETE RESTRICT` |
