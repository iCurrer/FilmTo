# AGENTS.md

给 AI 编程 Agent（WorkBuddy / Claude Code / Codex 等）在本仓库施工时的约束。

## 开工前必读

1. `README.md` — 环境与命令
2. `docs/ARCHITECTURE.md` — 分层与硬性规则 R1–R7（**最重要**）
3. `docs/CODING_STYLE.md` — 代码规范与提交前自检
4. `docs/DESIGN_BASELINE.md` — 改界面前必读
5. `docs/GIT_WORKFLOW.md` — 提交信息格式

## 当前项目状态

- 阶段：**M1 代码实现已闭合，M2 进行中**。口径以 `README.md` / `PRD §8` / 最新 Notion 进度页为准；
  真机与持久化验收证据按实际记录，不因为"M1 闭合"就假定已验收。
- **已实现**：`data/local`（13 表 + 7 DAO）· `data/media/PhotoImporter`（副本复制、SHA-256 摘要、EXIF 方向校正的缩略图）· `data/repository` 三个实现（按聚合根各一个文件，D37）· `domain`（模型/接口/十一个 UseCase；状态流转**故意不建 UseCase**，规则在纯函数 `planRollAdvance` 里，见 D47）· `feature/home` 首页五区块（标题区、统计条、**双模式照片墙**、FAB、空/错/载入三态；Dock 已于 D43 上移）· `feature/detail` 照片详情（四态 + 拍摄/胶卷/文件分组 + 横竖屏两套版式 + **删除档案**）· `feature/edit` 档案编辑（七个字段：五个自由字段 + **所属胶卷 + 帧号**）· `feature/film` 胶卷库（一级目的地，带**四桶**状态筛选）/ 新建胶卷 / 胶卷详情（D40 / D42 / D43，D46 起帧格可点、可关联扫描照片，D47 起可送洗与取回）· `core/ui/component` **全局 Dock**（D43）、通用状态组件、顶栏（`onBack` 可空）、状态胶囊、行式表单原子件（D37 / D40）、设置式行与字段图标（D41）、型号选择器与封面资源（D42）· `core/time/CalendarDate` 日历日期时区换算（D39）· `data/media/MediaPaths` 相对路径 → 绝对路径的唯一实现（D46）· Photo Picker 导入链路 · `FilmtoApp.kt` 两级路由 + 全局 Dock 的 shell（D21 / D43）。
- **照片墙是双模式（D29）：普通模式是两列瀑布流，无界模式是四向无限画布。默认普通。** 普通模式用 `LazyVerticalStaggeredGrid`（整齐、可穷尽、**不旋转**）；无界模式用自定义 `Layout` + `pointerInput`，世界几何全在 `core/ui/layout/InfiniteCollageGeometry.kt`（纯函数 + 28 条单测），单张落位在 `CollageGeometry.kt`（10 条单测）。九条铁律：① **尺寸必须先定旋转后包围盒宽，再反解卡片宽高**——反过来必然在某屏宽下压图；② **倾角 = `hash(photoId, 槽位号)`、画幅取原图比例**——照片没有槽位种子的话，复用后每次出现姿态像素级相同，重复一眼看穿；③ **世界单元是「1 张照片」，绝不能改回「一对」（D32）**——成对结构里两张贴死 3dp、组间松开 12dp，眼睛会把它读成两条竖轨，用户已经因此报过一次「还是两列两列地加」；④ **打散靠单元独立抖动，不靠整列平移**——整列摆动本身就在强化竖轨；⑤ **斜向坡必须以本列循环高为正弦周期**——换固定周期会在循环接缝处断裂几十 dp，拖动到那里画面会「错一下」；⑥ **二分定位之后必须再做精确相交判定**——`top` 落在单元间隙时，二分会返回上一个已经结束的单元，视口边缘会多算一整排（实测多一倍）⑦ **可见实例必须带稳定 key（D33）**——`key(instance.instanceKey)`，key 取「两周期 + 列 + 行」的 Long 位域。没有 key 时 Compose 按索引错位复用，跨格一次就有 20 张卡同时换 model。⑧ **量化必须是独立的派生状态（D33）**——`quantize()` 单独一层 `derivedStateOf`，可见性计算依赖量化后的值。把量化写进可见性函数的 lambda 里等于没量化，每帧都要跑完整计算。⑨ **世界种子与画布偏移由首页的 `rememberWorldCanvasState()` 持有，不能放在画布内部（D33）**——画布在模式分支里，切一次模式就离开组合，放里面会连位置带种子一起丢。
- **照片不裁切是 D26：别再引入比例吸附或 `ContentScale.Crop`。** 卡片比例由原图反解，图片用 `Fit`。要把画幅"凑整齐"就得裁掉画面，等于把胶片档案的原始信息当噪音。真觉得长条打断节奏，只能收 `MAX_RAW_ASPECT`（有留白代价），不能改 `Crop`。
- **Dock 是两层 glass（D34）：本体 `GlassStyle.regular`，选中指示器 `GlassStyle.clear`，两者都采样同一个 backdrop。** 四条铁律：① **胶囊位置只有一个来源——浮点索引，且必须在 `graphicsLayer` 的 lambda 里读**，写成 `Modifier.offset` 的参数会变成拖动时每帧 relayout；② **`dragIndex` 与 `Animatable` 不能合并**，共用会每帧互相 cancel，拖动直接卡死不动；③ **`selectable` 不能用在 Dock 入口上**——它在 down 就消费事件，父级拿不到后续移动，拖动就做不出来，改用 `semantics { role = Tab; selected; onClick }`；④ **拖动期间所有入口内容色必须提到 `onSurface`**——clear 胶囊白霜只有 0.62，未选中的 `onSurfaceVariant` 在它上面只有 3.4:1，这是可读性底线不是风格选择。另：D24 曾判「不引 haze-glass」，D34 已反转，**不要再按 D24 的理由把 Dock 改回 blur**；玻璃看着假的第一顺位是关折射（`refractionStrength(0f)`），不是退回 blur。**第⑤条铁律（D35）：`GlassStyle.regular` / `clear` 是完整配方不是基底——`.then{}` 没写到的项全部继承库默认值，而默认里 `edgeOutline` 是 `Black @ 58%`、`edgeShadow` 是 `Black @ 14%`，在 86% 白霜的 Dock 上就是一条黑边框。任何用 glass 的地方都必须显式覆盖这两项（本项目取 `White @ 72%` / `0.9dp` / 顶底强度 0.9 + `edgeShadow(Transparent)`），且两层样式一起改；`compact` 只关 `specularIntensity`，不许动描边。**
- **顶栏是渐变玻璃浮层（D36），照片墙铺满整屏从它底下穿过。** 容器关系改动过一次，**不要再改回 `Column` 三兄弟**：那会让照片墙的可用高度被顶栏吃掉，照片永远滚不到标题后面，「标题实白、越往下越透明」根本画不出来（底下没东西可透）。三条铁律：① **`Haze BlurStyle` 的 `blurRadius` 是常量，没有「模糊强度沿 y 递减」这种参数**——渐变必须靠 `colorEffects(tint(Brush))`（白霜）+ `progressive(verticalGradient)`（模糊强度）两件组合，**且 `progressive` 的 `endIntensity` 必须衰减到 `0f`**：只做「恒定模糊 + 白色遮罩」会在顶栏下沿留一条「糊/不糊」的硬切边，衰减到 0 才能与下方清晰照片无缝衔接；② **顶栏高度只能实测（`onSizeChanged`），不能估算**——`fontScale 2.0` 时统计条从 68dp 涨到 90dp+，而 `HazeProgressive.verticalGradient` 的 `startY`/`endY` 是**像素**不是比例；同一份高度必须同时喂给「内容层顶部让位」和「progressive 长度」，分别估算会差出 20dp，表现为第一排照片被顶栏盖住一条边；③ **统计条必须跟顶栏一起做成 90% 白霜**——它落在顶栏的退场段上，保持实心会在渐变中间横插一块纯白卡，把渐变截断；0.90 是按下表倒推的下限，别再降。降级态（无模糊设备）顶栏是 98% 白、**没有渐变**，这是刻意取舍。
- **删除档案是「删记录优先、删文件尽力」（D38）**：五条不许改动。① **顺序与导入相反**——导入先落文件后写记录（怕"有记录没文件"），删除必须**先删记录、后删文件**：反过来一旦删记录失败，就留下同一种坏档（有记录、文件已没）；② **默认不删原始图片副本**，`DeletePhotoUseCase` 的参数默认值**不得改成 true**，删文件只能由用户在对话框里显式勾选；③ **不建外键、也不能靠级联**（DATA_MODEL §4）——删照片必须手工清 `album_photos` 与 `albums.coverPhotoRecordId`，漏掉会让影集里留下点不开的空位、封面永远加载失败；④ **不删帧记录**——帧属于胶卷，照片只是它的一张扫描版本（F5），删扫描图不等于这一帧没拍过；⑤ 删掉的若是某帧的**主版本**，必须把同帧最早的副版本提为主版本，否则这一帧的照片会从照片墙整体消失。另：删除结果走 `PhotoDetailEffect` 而不是 `UiState`，放进状态会让旋屏重放成「又删一次 / 又返回一次」。
- **档案编辑的五条铁律（D39）**：① **日期一律存「本地时区当天 00:00」**，`DatePicker` 返回的是 **UTC 零点**，两者换算只能走 `core/time/CalendarDate`——直接存会在东八区变成当天 `08:00`，而详情页靠「时分都为 0」决定只显示日期，于是每张填过日期的照片都显示成 `08:00` 的假时辰；② **空串与纯空格必须落成 `null`**，不许写 `""`——`title = ""` 会让卡片画一行看不见的空文本，而 `null` 让详情页整行不画，用户点「清空」的预期是「这一行消失」；③ **`open()` 与 `leave()` 必须配对**，`open` 在同一 photoId 上直接返回（这是旋屏保留输入的关键），所以离开页面不清 `openedPhotoId` 的话，第二次进入会看到上次的残留表单；④ **编辑页取一次快照，不跟随 Room 的 Flow**——跟着走会让用户每敲一个字就被数据库旧值覆盖一次；⑤ ~~**只做五个自由字段，不许顺手把胶卷/设备/帧号加进来**~~ **← 本条已被 D40 修订，不要照此回退功能**：当时 `film_rolls` 与 `camera_devices` 都是空表，写了也是空下拉。D40 起 `film_rolls` 有建卷链路，编辑页已开放**所属胶卷 + 帧号**（共七个字段，见上方「已实现」）；仍未开放的是 **`cameraId`**（设备库未做），以及**帧号必须有卷、帧号必须属于该卷**的校验（`UpdatePhotoProfileUseCase` 负责，当前数据库层没有任何约束阻止非法态）。另：写库用**单条 UPDATE** 覆盖那几列，不许改成「读实体 → `@Update` 整行写回」——读与写之间 `isPrimaryForFrame`/`frameId`/`assetId` 可能被并发改掉，整行写回等于静默撤销别人的修改。
- **胶卷与帧的五条铁律（D40）**：① **帧记录在建卷时一次性生成**，不是挂照片时按需创建——`(filmRollId, frameNo)` 上有唯一约束，按需创建要先判断「这帧存在吗」，而判存在与建帧之间没有锁，并发挂帧会撞约束或插出重号；② **建卷三步必须在同一个 `withTransaction` 里**（查或建型号 → 建卷 → 批量插帧），中途失败会留下「有卷无帧」，而唯一约束让补救只能靠逐帧判断；③ **型号冲突不许静默处理**：同 `(brand, model)` 但 ISO/画幅不同时必须返回 `StockConflict` 带出库里现值，既不能以库里为准（用户填的 ISO 200 被存成 400），也不能以表单为准改型号行（会连带改掉所有引用该型号的旧卷）；④ **换卷必须同时清空帧号**：第 30 帧在 A 卷存在、在 B 卷可能只有 24 帧，不清就保存会被 `FRAME_NOT_IN_ROLL` 拦下，而用户想不起自己只是换了卷；⑤ **`frameId` 与 `frameNo` 同进同退**：只挂卷不挂帧时两个一起写 null，不能只清 `frameId` 而留着帧号——那就是「有帧号没帧记录」，详情页会显示一个永远点不开的帧号。另：`RollStatus` 五态流转、记帧页、库存都不在本轮范围内，**不要顺手加进来**。
- **建卷页的版式铁律（D41）**：① **不许出现假控件**——设计稿里的封面 / 相机设备 / 冲洗日期在当前数据模型里没有落脚点（`film_rolls` 无 `coverPhotoId` 列、`camera_devices` 空表、`sentAt` 与五态冲突），这三块一律不做，也不要拿"占位按钮"凑视觉；② **同一个动作只出现一次**：底部「创建胶卷」是唯一提交，顶栏不得再放「保存」，也不恢复 D40 的顶栏「创建」；③ **张数只能加减**，边界夹取在 `RollCreateForm.framesStepped`（1–120），**不许把边界判断搬到按钮的 `enabled` 上**——旋屏恢复、将来的草稿导入都会绕过按钮；④ **`SettingRows.kt`（摘要式行）与 `FormRows.kt`（编辑式行）不得合并**，除非同时决定把档案编辑页迁到摘要式，否则合并会改掉 D39 那页的输入手感；日期对话框只许用 `FilmtoDatePickerDialog`（时区换算只写一份）；⑤ 字段图标必须是 1.6dp 线稿自绘矢量，禁止引 `material-icons-extended`，也不要把 core 的实心 24dp 图标混进行内（两套线重并排像两种字体）。

- **建卷的字段来源铁律（D42）**：① **型号属性只有一个来源**——`brand / model / iso / format / filmType / cover`
  必须由 `RollCreateForm.stock` 经 `toDraft()` 带入，**禁止在 Composable 或 ViewModel 里重新拼一遍**，
  也禁止恢复"手填品牌型号"的输入框（D40/D41 那版的教训：抄错 ISO 会永久写进卷档案）；
  ② **预置型号不许 seed 进 `film_stocks`**，它们留在 `PresetFilmStocks` 常量里，选择器用 `mergeFilmStocks` 合并，
  建卷时按 `(brand, model)` 查或建；③ **封面图只能放 `drawable-nodpi` 且文件名 `film_cover_<slug>.jpg`**，
  `FilmCover → 资源`的映射必须是穷尽 `when`（不许换成 `mapOf`：漏键只会在真机上静默画成占位）；
  ④ **型号 / 相机选择器必须是 `ModalBottomSheet`，不许改成路由页面**——它们是建卷页里的一步，
  出栈会让表单状态要靠 saveable 硬保；⑤ **胶卷详情页不许挂「送洗 / 取回」按钮**，
  状态流转要同时有日期字段与前置条件校验（`DATA_MODEL §5`），没做流转就先别放按钮，
  点了没反应比没有按钮更糟；⑥ **`DESIGN_BASELINE §13` 已冻结**：改版式先改文档并记 `DECISIONS`，
  不许在代码里单方面调结构、尺寸或字段来源。
- **底部导航的层级铁律（D43）**：① **Dock 只由 `FilmtoApp` 的 shell 渲染一个实例**——`isTopLevelRoute`
  （`home` / `film`）时显示，二级页面（照片详情 / 编辑 / 设置 / 新建胶卷 / 胶卷详情）一律不显示。
  **任何页面都不许自己再摆一条 Dock**，也不许为了"底栏消失"在页面里画一个仿制条：复制品在白霜、
  投影、胶囊弹簧、拖动、`liftContrast` 五项上必不一致，而这些正是用户一眼能看穿的东西；
  ② **一级页面的顶栏不许有返回箭头**——`ScreenTopBar(onBack = null)`。「回首页」是切 tab，不是退栈，
  画个返回箭头是在骗用户"这里能退回上一级"；③ **`HazeState` 与 `dockInteraction` 由 shell 持有**，
  一级页面只负责用（`hazeSource` / 写"内容在动"）。各页各造一个的话，Dock 采的是没人写过的 state，
  玻璃退化成白板；无界画布拖动时的高光收紧（C7-b）也会失效；④ **底栏占用高度只有一处算法**
  （`rememberDockOccupiedHeight()`）：首页 FAB / Snackbar 让位、胶卷列表底部留白都读它，
  抄成常量就是在赌「最后一张卡不会被压住」；⑤ **切 tab 不许重建 Dock**——路由切换靠
  `SaveableStateProvider(key = 路由名)` 保住各自页面的滚动位置，Dock 与 `HazeState` 留在 shell 上，
  胶囊才能从旧格滑到新格；⑥ **胶卷名只能由 `filmDisplayName` 拼**（参数可空），
  包括照片卡片与照片详情上的型号标签——别再出现 `"$brand $model"`；⑦ **`pointerInput` /
  `LaunchedEffect(key)` 的 block 里不许直接读组合参数**（`selected`、`onSelect`、当前路由……）：
  这类 block 只在 key 变化时重建，读到的是**捕获瞬间**的值，不是当前值。实测代价——Dock 的点击判定
  把 `selected` 冻在首次组合的 `HOME` 上，于是「首页→胶卷」成立、「胶卷→首页」不成立，导航单向可去不可回。
  要读当前值就用 `rememberUpdatedState`，**不要**把可变参数塞进 `pointerInput` 的 key
  （那会在每次变化时重建 block，进行中的手势被中途打断）。
- **Sheet 的手势铁律（D44）**：`ModalBottomSheet` 里放**可滚动列表**时，必须 `sheetGesturesEnabled = false`。
  理由不是性能：`skipPartiallyExpanded` 取消了中间锚点，列表滚到顶后剩余位移交给 Sheet，会在
  「被拖动 / 回弹 / 判隐藏」之间逐帧反复切换锚点；而遮罩透明度按 Sheet 偏移插值，于是呈现为
  **整个弹窗连背景一起高频震颤**（用户原话「整个画面窗口疯狂抖动」）。**手势与列表滚动只能保一个，
  本项目保列表**，关闭路径是点遮罩 / 系统返回键 / `onDismissRequest` 三条。
  **不许为"手感"把该参数改回默认值**——症状会原样回来（`FilmStockPickerSheet` 0.92f、
  `CameraPickerSheet` 0.7f 两处已改）。真要恢复下拉关闭，前提是把高度从分数填充改为显式像素高度
  并重设 `positionalThreshold`，且**必须真机验证**，不能只靠读代码判断。
- **导入的生命周期铁律（D45）**：`stage() → 判重 → commit() → 写库`，四段不许合并或换序。
  ① **`stage()` 只能写 `mediaRoot/.tmp/` 下的临时文件，不许在判重之前确定正式路径**——旧实现就是
  这么干的，判重命中后 `discard()` 删掉的是既有 `PhotoAsset.localPath` 指向的文件，记录还在、
  原图没了，而且重新导入会再删一次、**无法自愈**；② **判重命中的分支只能调 `discardStaged()`**，
  它只删临时文件。任何"按 checksum 或日期重新拼出正式路径再删"的写法都是同一个 bug 换皮；
  ③ **`ImportFileStore.promote()` 永不覆盖已存在的文件**（撞名换 `-1`/`-2`），唯一性由文件系统在
  提交时保证，`checksum.take(16)` 只是命名习惯、不再承担唯一性。`discardCommitted()` 敢直接删
  文件，前提就是这条；④ **临时目录必须在 `mediaRoot` 下**，跨盘改名不是原子操作，不许再加
  "临时目录建失败就回退 cacheDir"这类分支；⑤ 写库失败必须调用 `discardCommitted()`，
  不许只 `failedCount++` 了事——那会留下无人回收的孤儿。对应测试在
  `ImportFileStoreTest` / `PhotoCommitterTest` / `PhotoImportIntegrityTest`（25 条），
  **改动这段逻辑必须同步跑它们**；把 `discardStaged` 改回删正式路径会让其中 5 条变红。
- **帧关联的四条铁律（D46）**：① **只允许挂到空帧**——有图帧再挂一张会变成副版本，而首页瀑布流（`isPrimaryForFrame = 1 OR frameId IS NULL`）与帧网格（子查询取 `isPrimaryForFrame DESC` 第一条）都只画主版本，副版本在两处都不显示，用户看到的是「提示关联成功但那一格还是空的」。要支持「一帧多扫描版本」的**添加**，前提是先有「看这一帧的全部版本」入口，否则就是制造永远看不见的记录。② **判空与写入必须在同一个事务里**（`countByFrame` + `attachToFrame`）——界面上的空帧是点击那一刻的快照，两次点击之间可能有别的入口把它填上；`photo_records` 上**没有任何约束**能保证「同帧至多一条主版本」（`DATA_MODEL §2 C2` 把这条不变量交给 UseCase），判空放在事务外等于没有判空。③ **候选只含 `frameId IS NULL` 的照片**——允许从胶卷详情页拉走别的帧上的照片，等于在这一页就能悄悄拆掉另一卷的关联，而那个页面不会留下任何痕迹；换帧回照片自己的档案编辑页。④ **入口是「卷 + 帧号」而不是 `frameId`**，翻译与归属校验只在 `AttachPhotoToFrameUseCase` 里做一次；写入用**单条 UPDATE 只改关联三列 + `isPrimaryForFrame`**，不许 `@Update(entity)` 整行写回。另：挂帧结果走 `SharedFlow` 副作用而不是 `UiState`，否则旋屏会重放成「又提示一次关联成功」。

- **媒体路径只有一个拼接入口（D46）**：数据库（`photo_assets.localPath` / `thumbnailPath`）只存**相对 `mediaRoot`** 的路径（D12），任何要交给图片加载器的地方都必须先过 `absoluteMediaPath(mediaRoot, path)`。这条曾经漏在胶卷详情页——帧网格把相对路径直接给 `File`，而 Android 上相对路径相对的是进程工作目录 `/`，于是**每一格有照片的位置都加载失败、画成灰块**，页面上分不清「照片丢了」还是「路径没拼」。所以：UI 层不许自己 `File(相对路径)`，Repository 也不许再写第二份 `resolve`；领域模型里凡是给加载器用的路径字段，KDoc 必须标明「绝对路径」。空串返回空串，不许拼出目录（`File(root, "")` 等于 `root` 本身）。

- **状态流转的五条铁律（D47）**：`RollStatus` 五态（`DATA_MODEL §5`）只允许**一格一格往前走**。
  ① **接口只暴露「推进一格」**（`advanceStatus(rollId, date)`），目标状态由 `nextTransition()` 算。
  不许加 `setStatus(任意状态)` / 不许在界面层传目标状态——跳级与回退在数据上无法事后分辨，
  因为 `status` 只有一个值。② **判定是纯函数 `planRollAdvance`，读行、判定、写入必须同一个事务**，
  UPDATE 另带 `AND status = :from` 做乐观锁；条件不命中返回 `StatusChanged` 并**不重试**——
  重试等于替用户决定「既然你点了就再往前一格」，而他可能只是想确认上一步成没成功。
  ③ **`developedAt` 只在库里为空时补成取回日，且这个判断必须在计划阶段做**：`COALESCE(:值, 原值)`
  只在参数为 null 时保留原值，参数有值照样覆盖，等于把用户补录的冲洗日期改成取回日——
  这条已经用测试钉住（`取回不覆盖已有的冲洗日期`）。④ **前两步不写任何日期，不许替用户补 `loadedAt`**：
  点「开始拍摄」时卷可能已装了半个月，拿今天当装卷日是编一条没发生过的记录（同 D23）。
  ⑤ **没有撤销、也不许加**：误操作靠确认框挡（需要日期的两步弹日历，前两步弹确认框），
  不回滚——回滚会造出与正常路径无法区分的历史。另：`RollListFilter` 是**四个桶**
  （全部 / 拍摄中 / 冲洗中 / 已冲洗），`DEVELOPING` 必须独占一桶，
  `shooting + developing + developed == all` 是恒等式，不许改回三桶。

- **EXIF 不作为拍摄时间（D23）**：Filmto 处理扫描件，扫描仪 EXIF 时间是扫描日期，写进 `shotAt` 会把老照片排到最前面。拍摄时间只能来自胶卷+帧或用户手填。
- **未实现**（不要假装存在）：胶卷的**帧参数编辑**（卷内网格与详情页已有，D42；状态流转 D47 已做）、结构化筛选（按日期/设备/影集；关键词搜索 D49 已做）、**照片挂设备的入口**（`photo_records.cameraId` 有列但档案编辑页没有这一项，§13.7 D-14）、记帧与曝光参数、一帧挂多个扫描版本的**添加**入口、设备库页面、库存（D14 未定案）、影集、批量删除、更多页、导入进度与取消、相机与档案的关联、冲洗店（`labName` 无输入入口）。已实现的写链路里**只有导入（D45）、挂帧（D46）与状态流转（D47）有自动化测试**（`app/src/test/.../data/` + 设备库：真实文件系统 + 假 DAO + 假事务；**假事务没有回滚能力**，只能证明写在事务内，见 D50）；搜索（D49）的只读链路有 36 条覆盖（`PhotoSearchTest` / `PhotoSearchMapperTest` / `PhotoSearchViewModelTest`，其中 ViewModel 用注入的 `TestScope` + `backgroundScope` 收集，节流只能用真实时间验证——见 D49）；删除、档案编辑含胶卷帧号、建卷**仍无测试**（项目无 `androidTest/`，Room DAO 与 `FilmtoDatabase` 不可直接构造）。测试基础设施以 JUnit4 纯 JVM 为主（假 DAO + 假事务）；**D52 起对 `core/ui` 的绘制回归引了 Robolectric**（`DockRenderTest`，`GraphicsMode.NATIVE` 截图断言），限域使用，不替代数据层单测。量化帧率基准仍缺：三层 glass 与无界画布的**观感**已由主人在真机手动确认，但**没有帧率数据**，PERF 类论断按「无数据」处理。
- 首页视觉以 `DESIGN_BASELINE §5 / §10` 为准；`docs/reference/design/home-v1-preview.jpg` 是**参考图，不是规格**（图上标题「胶片档案」已作废，卡片出界已作废）。
- 新增页面的接入方式：feature 四件套 → 用例进 `AppContainer` → 在 `FilmtoApp.kt` 挂载。禁止在页面内部自行导航。
- **卡片叠层（D48）**：首页卡片只画「日期 · 地点」一行，胶卷型号与帧号**不再上图**但仍进 `contentDescription`。不要因为「看不见」就把它们从读屏里删掉；也不要再把文字加回照片上——那是主人真机确认过的观感问题。`FrameBadge` 组件已删除，`MediaInk` / `MediaBadgeScrim` 两个 token 保留但当前无使用。
- **Dock 填充 vs 边界（D54）**：小胶囊是 `GlassStyle.clear` 白霜 **0.55**（下限 0.50，低于此文字不可读），Dock 本体是雾面 `#F0F0F0`。**“选中”由纯白 rim 描边表达，不由填充表达**——填充对本体只差 1.036:1，永远撑不起层次。想让选中更明显就加粗描边，不要调白霜。
- **Dock 只靠色阶（D52·5）**：`shadow` / 内阴影 / 外圈光晕 / `border` **一律不画**。`#F0F0F0` 对页面 `#FAFAFA` 的 1.092:1 就是全部。这条是试过 5 种手段（投影、内阴影、三种光晕、模糊描边）全部失败后的结论——不要加第六种，先读 `DESIGN_BASELINE §6.0`。
- **Dock 不用阴影（D52·4）**：大胶囊与小胶囊都**不画任何 `shadow` / 内阴影**。边界靠 `DockHaloBackdrop`（贴合圆角矩形四段边的渐变，外扩 8dp、8% 黑）。光晕**不能**用 `radialGradient`——圆渐变在同一条边上衰减不一致、椭圆化又因圆角半径超过半高而完全不可见（都实测过）。改 Dock 绘制后跑 `DockRenderTest`。
- **Dock 绘制（D52 补）**：Dock 外层必须有 `clip(shape)`——`background(shape)` 只剪背景、**不剪子节点**，曾经因此让内阴影层在胶囊外露出黑直角。内阴影层用 `drawBehind` 只画两条窄带，**不依赖外层裁剪**。三个一级页面（home / film / more）都必须注册 `hazeSource`，漏一个那个页面的小胶囊就会采到空 state、Dock 看起来变形。改 Dock 绘制后跑 `DockRenderTest`（Robolectric 位图断言），不要只靠肉眼。
- **Dock（D52）**：大胶囊是**雾面**（白→`#F7F7F7` 渐变 + 上下内阴影 + 16dp 外投影），**不采样背景、不加任何 `border`**；小胶囊仍是 `GlassStyle.clear`。Dock 显示与否由 `DockRoutes.isSecondary()` 判定，**不要改回 shell 里的一串 `||`**——`roll-detail-<id>` 就是那样漏掉的，表现为「详情页多出一条 Dock」。「阴阳」指三笔：顶部白高光（阳）、上下 12/18dp 内阴影（阴·内，不是边框）、16dp 外投影（阴·外），删任一笔都会退回「贴了一张纸」。
- **设备（D51）**：`DeviceLibraryRepository` **没有 delete**，并且有一条用例（`仓储没有提供删除方法`）守着接口形状。移除设备只能走归档；`updateProfile` 不写 `archivedAt`（写了会让编辑把归档设备复活）。设备卡片与编辑页的视觉**照抄**胶卷库 §13.1，不要"另设计一套像的"。
- **搜索（D49）**：`Idle / Empty / Failed` 三态必须分开画；空关键词**不发查询**（`LIKE '%%'` 会把全库当命中）；SQL 只按 `PhotoSearch.sqlTerm`（最长的一个词）过滤、多词由 `PhotoSearch.matches` 在内存收紧，**两条路共用同一个纯函数**，改一处必须改另一处。多词跨字段**有意不命中**（§13.7 D-10），不要「顺手改成模糊匹配」。

## 硬性约束

| 禁止 | 说明 |
| --- | --- |
| 修改 `gradle/libs.versions.toml` 的版本号 | 当前组合已验证（Debug/Release/Lint 全绿），升级须走 `ARCHITECTURE.md §7` 流程并获得用户同意 |
| 升级 `compileSdk` / `targetSdk` / `minSdk` | 同上，属架构决策 |
| 引入新依赖 | 必须先在回复中说明「解决什么问题、有无替代方案」，得到确认后才写入 toml |
| 新建 Activity | 默认单 Activity；确有必要须说明理由 |
| 在 Screen 内直接访问 MediaStore / Room / DataStore | 违反 R5 |
| 硬编码中文文案、颜色值、随意尺寸 | 违反 `CODING_STYLE.md §4` |
| 使用 `!!`、`GlobalScope`、`runBlocking` | 违反 `CODING_STYLE.md §3` |
| 提交 `local.properties`、`build/`、签名文件 | 已在 `.gitignore` 排除，不要强行 `git add -f` |
| 执行 `git push`、打 tag、改远端 | 未经用户明确要求不做 |
| 安装/卸载本机软件、改系统或 IDE 配置 | 未经用户明确许可不做 |

## 新增一个 feature 的标准步骤

以 `feature:roll`（胶卷卷次）为例：

1. `domain/model/Roll.kt` — 不可变数据类，无 Android 注解。
2. `domain/repository/RollRepository.kt` — 只有接口，定义返回 `Flow` / `suspend`。
3. `data/repository/OfflineRollRepository.kt` — 实现接口，IO 在 `Dispatchers.IO`，异常转日志 + 降级。
4. `core/di/AppContainer.kt` — `val rollRepository: RollRepository by lazy { ... }`。
5. `feature/roll/RollUiState.kt` / `RollEvent.kt` / `RollViewModel.kt` / `RollScreen.kt` — 四件套，命名不得变化。
6. `FilmtoApp.kt` — 在这里接入页面，不在页面内部导航。
7. `app/src/test/` — 为新增 UseCase 补单测。
8. 校验：`./gradlew assembleDebug lintDebug testDebugUnitTest`。
9. 提交：`feat(roll): 胶卷卷次列表`。

## 交付前自检

- [ ] `assembleDebug` 通过且无新增 warning
- [ ] `lintDebug` 无新增 error / warning
- [ ] 新代码符合 R1–R7
- [ ] 未引入未经确认的依赖、权限、Activity
- [ ] 文档与实际代码一致（改了架构相关的东西要同步 `docs/`）
- [ ] 提交信息符合 `type(scope): 描述`

## 环境备忘（本机）

| 项 | 值 |
| --- | --- |
| SDK 路径 | `D:\software\Android\Sdk`（写入 `local.properties`，勿提交） |
| JDK | Android Studio 内置 JBR 21：`D:\software\Android\Android Studio\jbr` |
| 未设置 `JAVA_HOME` 时 | `export JAVA_HOME="D:\software\Android\Android Studio\jbr"` |
| 构建产物 | `app/build/outputs/apk/debug/app-debug.apk` |
| Gradle 镜像 | 腾讯云（wrapper 已配置），依赖优先走阿里云 |
