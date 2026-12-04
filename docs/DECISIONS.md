# 决策登记

所有影响架构、数据或交互的选择都记在这里。状态三档：**已定**（可执行，改动需重新登记）、**待确认**（阻塞对应模块开工）、**已否决**（记录原因，避免反复讨论）。

改状态时同步更新日期与依据。第 1 列编号供引用，例如 `见 D05`。

---

## 一、已定

| 编号 | 决策 | 结论 | 依据 |
| --- | --- | --- | --- |
| D01 | 视觉方向 | 管理页：白色极简底 + 近黑文字 + 黑色实心按钮 + 悬浮半透明 Dock；编辑器：深色工作区。**照片永不被套黑白滤镜** | 策划书 §3.1 / §4.6 |
| D02 | 代码组织 | 单模块 + `data`/`domain`/`feature` 三层。策划书的 `feature-*` / `core-*` 映射为包名，不拆 Gradle 模块 | 见 §1.1 |
| D03 | 最低版本 | `minSdk 26`，`compileSdk 37` / `targetSdk 36` | V0.1.0 基线，已验证 |
| D04 | 本地数据库 | Room，禁破坏性迁移，ID 用 `Long` 自增 | `DATA_MODEL.md §7` |
| D05 | 导入方式 | 只用 Android Photo Picker，不申请全库媒体权限 | 策划书 §4.1 + 隐私红线 |
| D06 | HDR | 不进 MVP。先做真机能力 Spike，产出验证报告再决定是否实现 | 策划书 §4.7 |
| D07 | 编辑非破坏性 | 原图永不覆盖，编辑配方与渲染结果分开存 | 策划书 §4.6 |
| D08 | 库存建模 | `FilmStock`（型号）与 `InventoryBatch`（批次）分离，变动记 `StockMovement` 流水 | 策划书 §4.4 |
| **D09** | **产品名** | **统一为 `Filmto`**：UI 文案、应用名、代码实体名全部使用 Filmto。策划书原名《胶片档案 / Film Archive》仅作为来源文档名保留，不再作为对外名称 | 2026-12-03 确认 |
| **D10** | **视觉基线** | **按策划书重写**：废弃 V0.1.0 的暗房深色 + 琥珀色方案，改为浅色极简；编辑器单独深色 | 2026-12-03 确认 |
| **D11** | **首页滚动** | **整体倾斜的斜向瀑布流（D20 取代本条）**：~~先做正交双列~~ → 改为整个网格作为刚体旋转 `-8°`，两列共同构成斜轴，滚动方向随之倾斜。空闲自动斜向漂移仍不做（X07 维持否决） | 2026-12-03 确认 → 2026-12-03 由 D20 修订 |
| **D12** | **图片存储** | **复制到应用私有目录**（`filesDir/media/`），保留 `originalUri` 作溯源。设置页需提供存储占用统计 | 2026-12-03 确认 |
| **D17** | **底部导航** | **3 个入口：首页 / 胶卷 / 更多**。影集、设备库、库存、HDR 观片台、备份与设置收进「更多」。原 PRD 的 4 入口方案作废 | 2026-12-03 首页视觉稿确认 |
| **D18** | **卡片角标** | 照片卡片右下角数字是**帧号**（`photo.frameNo`），仅在已关联胶卷且帧号非空时显示 | 2026-12-03 首页视觉稿确认 |
| **D19** | **Dock 毛玻璃实现** | 引入 **Haze 2.2.0**，只引 `haze` + `haze-blur`（不引 `haze-glass` / `haze-blur-materials`）：Dock 用 **blur 24dp + 白霜 86%**，Android 11 及以下走 98% 白遮罩降级。理由见 `DESIGN_BASELINE §6.1 / §6.2` | 2026-12-03 主人批准新增依赖 |
| **D20** | **瀑布流倾斜方式** | ~~**旋转整个滚动容器**（`rotationZ = -8°`）~~ **已被 D24 取代**：整体旋转会让所有卡片倾角一致，观感是"拍歪的网格"而非"散落的照片"。保留本条仅为记录推导过程 | 2026-12-03 主人明确「我要的是整个斜着」→ 2026-12-04 由 D24 修订 |
| **D21** | **页面路由** | 用 `rememberSaveable` 单槽状态（`openedPhotoId: Long?`）+ `SaveableStateHolder` 在 `FilmtoApp.kt` 内切换首页/详情，**暂不引入 navigation-compose**。保存状态容器不是可选项：没有它，从详情返回会丢掉首页滚动位置。第三个页面出现时再引 navigation，届时集中声明路由表 | 2026-12-03 详情页开工；仅两级一参数，navigation 的深链/多返回栈收益用不上，依赖成本却是实付 |
| **D22** | **旋转容器边界** | **页面里不设任何旋转容器**。倾斜只发生在单张卡片上（D24）；顶部标题区、统计条、FAB、Dock、Snackbar 作为兄弟节点一律水平 | 2026-12-03 主人第二次澄清：「只有瀑布流是倾斜的，底部导航栏和顶部导航栏还是水平的，不要放入同一个容器」 |
| **D24** | **照片墙形态（修订 D20/D22）** | ~~**散落式卡片**~~ **已被 D25 取代**（骨架仍是两条竖直轨道，见 D25）：每张卡按 `photoId` 确定性派生一个 `±4.5°`（1.5° 一档）倾角 + `0–6dp` 垂直错位；按各自角度预留旋转外扩 `padding` 防压图；**取消整体旋转容器**。理由：整体旋转让所有卡片倾角一致，读起来像"拍歪的网格截图"；实体照片墙的关键是"每张角度都不同，又不是随机的"。稳定性靠"只依赖 id"，不靠下标或随机数 | 2026-12-04 主人给出视觉稿 + 真机截图，明确要求"每张照片允许独立轻微旋转、不要对整体施加统一旋转" |
| **D25** | **照片墙形态（取代 D20/D24）** | **斜向摄影拼贴**：`LazyColumn` 承载照片组（每组 2 张），每组用自定义 `Layout` 摆放，x 由算法给出而非网格列号。组级参数（横向漂移 0–24dp、接缝 44.5%–55.5%、纵向错位 0–20dp）由组序号驱动三角波，周期 6 组；照片级参数（倾角 `±4.8°`、比例吸附 3:4/4:5/1:1/3:2）由 `photoId` 经 lowbias32 混淆后决定。尺寸先定**旋转后包围盒宽**再反解 `W = 盒宽 / (\|cosθ\| + \|sinθ\|/aspect)`，保证零碰撞与组宽守恒。已知代价：组序号变化时组级相位会错开（C3，接受）；倾角越大卡片略小 8% | 2026-12-04 主人指出「是分散倾斜的，但瀑布流又变成垂直的了」，要求重构排列方式而非继续调角度 |
| **D26** | **照片画幅：原画幅、不裁切** | 照片墙的卡片比例**直接等于原图比例**，`ContentScale` 用 `Fit` 而不是 `Crop`。作废 D25 里的「比例吸附到 3:4/4:5/1:1/3:2」——吸附是"改画幅"，配 `Crop` 就是实打实的裁切。用 `Fit` 而非 `Crop` 的理由不是视觉：容器比例与图片比例严格一致时两者等价，但上游一旦算错，`Crop` 会静默吃掉画面，`Fit` 只会留白。**代价**：组高波动变大（平均 210→270dp，XPan 长条达 392dp、独占一屏），一屏少看约 20% 的照片 | 2026-12-04 主人：`不要裁切 原画幅效果比较好一点` |
| **D27** | **照片墙容器：二维可拖动画布** | ~~用自定义 `Layout` + `pointerInput` 双向拖动替代 `LazyColumn`。组按 **2 列**铺在约 **2 屏宽**的画布上（组宽 = 视口 × 0.96，360dp 视口算出 345.6dp，与单列版 340dp 相当，**换二维不牺牲照片尺寸**），只组合视口 ±300dp 内的组（矩形相交，自实现惰性）。斜向节奏从一层扩到三层：组内两张 + 行内两列错位 + 行间横移，另加**列间距摆动**（周期 3 与横移周期 5 互质，否则三角波峰值附近两行会完全对齐）。**照片有限，画布就有限**：拖到边界橡皮筋回弹，不循环复用图片——档案类 App 里同一张照片出现两次，用户会当成重复导入。未做惯性（`C6`，摩擦系数必须真机调）~~ **已被 D28/D29 取代** | 2026-12-04 主人：`首页能不能做成可以上下左右任意方向可以随意拖动的功能，类似于无尽模式一样` |
| **D28** | **无界画布：多列独立循环 + 多轮置换**（取代 D27 的边界设计） | 世界 = **4 列**横向循环（列距 = 组宽 + 10 + 2×(8+5)，约 1520dp ≈ 4 屏），**每列竖向独立循环**（12 组，组高之和 + 12dp×12）。三条关键设计：①**每列独立游标**——不再按行推进，竖图配横图时矮的一侧不用等，行对齐留下的 110–140dp 空带消失；②**多轮置换**而非 `photos[i % n]`——每轮是全量照片的一个置换（Fisher-Yates + 自写 LCG 保证跨会话稳定），同一张照片两次出现至少隔 n 个槽位，且换轮时周围内容全变；③**倾角由 `hash(photoId, 槽位号)` 决定**（`CollagePhoto.slotSeed`），否则照片一复用，每次出现的姿态像素级相同，重复感一眼看穿。各列带由列号决定的相位偏移（第 0 列为 0），否则四列在同一高度摆出同一组序号，横着看又是一条平线。可见性：横向 `floor(offset/世界宽)` 定候选周期，竖向二分定位，O(可见组数·log 组数)，与照片总数无关 | 2026-12-04 主人反馈「默认停在最左上角、只能下滑右滑、不跟手、没惯性、间隔过大」，并要求「有限图片也可以重复，以此实现无界」。拍板：接受重复 + 多轮置换打散 |
| **D29** | **双模式：普通 / 无界，默认普通** | 设置页提供两项单选：`STAGGERED`（两列 `LazyVerticalStaggeredGrid`，每张照片只出现一次、不旋转、可滚到底）与 `UNBOUNDED`（D28 的四向画布）。参数存 DataStore（`LayoutMode.storageKey` 存字符串而非 ordinal，将来插入枚举项不会让老用户的值串位）。**默认普通模式**：档案的第一需求是"看清全部"，沉浸是主动选择。**照片少于 6 张自动退回普通模式**：少图库下重复会挤在同一屏内，用户会以为重复导入。两种模式共用同一个 `PhotoCardItem`，切换时卡片视觉不变 | 2026-12-04 主人要求「设置里增加无界模式和普通模式」，并选定「接受重复 / 默认普通 / 内核与开关一起做」 |
| **D30** | **惯性：VelocityTracker + 双轴独立衰减** | `detectDragGestures` 不提供速度，自己用 `VelocityTracker` 记录轨迹，松手时把 px/s 换算成 dp/s 交给两条独立的 `animateDecay`（摩擦 1.6、停止阈值 2dp/s）。两轴各停各的，斜甩会画出弧线；合成一个二维衰减会让斜甩显得"太直"。**按下立即停**：外层 `awaitEachGesture{ awaitFirstDown }` 不消费事件、只取消 `flingJob`，否则用户点一下想停，结果点进了详情页、返回时画面还在飘。偏移用 dp 存、只除一次 density 不取整；横向每帧 `mod 世界宽` 折回一圈防 Float 精度退化（折回前后画面逐像素相同） | 2026-12-04 随 D28 一并定稿 |
| **D31** | **无界画布性能：偏移只在 measure 域读** | 真机报「掉帧、有点卡」。根因是 `CanvasLayer` 把 `worldX/worldY` 当普通参数传，偏移在**组合阶段**被读取 → 手指每移动一像素整棵画布重组（24 组 48 张卡的 `stringResource`/`AsyncImage` model/`Brush`/modifier 链全部重建），紧接着全量 measure。改为传 `FloatState`、在 measurement block 内读值：Compose 的 snapshot 观察按域分离，measure 域读值只触发 `invalidateMeasurement()`，**零重组**；且子节点 constraints 未变，`remeasure()` 复用上次 `MeasureResult`，实际只执行 `place()`（与 `LazyList` 滚动同一条路径）。配套：可见集合偏移按 `100dp` 量化（小于 160dp 预加载边距）；`OVERSCAN_DP` 240→160；`InfiniteGroupInstance` 去掉从未被渲染层使用的字符串 key 并手写 equals（group 用引用比较，避免每帧上百次字段深比较） | 2026-12-04 主人：`掉帧 有点卡怎么回事` |
| **D32** | **无界单元从「一对」改为「单张散布」** | 用户看真机后指出「不再是以两列，两列的去随机添加」，并要求全局均匀散布。诊断：D28 的单元是「一组两张并排」，组内贴死 3dp、组间松开 12dp 起步——眼睛对这种「紧贴/松开」交替极敏感，于是每对被读成两条轨道上的两个点，一屏三对就是两条竖轨。**这是结构问题，间距没救。**改为每单元 1 张照片：8 列横向循环（列距 = 卡宽 + 18dp）× 每列 16 单元竖向独立循环；单元横向抖 ±12dp（`hash(行,列)`，取代 D28 的整列摆动——整列平移本身就是竖轨）、纵向间距抖 14–30dp；列距只比卡宽多 18dp 而两侧各抖 12dp，因此**相邻照片允许压边 6–12dp**（用户拍板：保持照片尺寸，压边可接受）；叠一层 60dp 振幅的**低频斜向坡**（以本列循环高为正弦周期，接缝天然闭合；用固定周期会在循环点断裂几十 dp），同时满足用户「均匀散布」与「保留低频斜向坡」两项要求。槽位从 96 加到 128 抵消单元减半后的重复间隔缩短。配套：`computeCollageGroup` 与其成对几何（接缝滑动、组内错位、组级漂移、高差居中）全部删除，改为 `computeSoloCard`；`visibleGroupInstances` 在二分之后补精确相交判定——只靠二分会把落在单元间隙里的上一个单元算进来，实测 42 个/屏（正确值约 20） | 2026-12-04 主人：`无界模式现在是不是还是以两列为基准进行随机排布的？如果是的话，能不能改为全局均匀排布` |
| **D33** | **拖动流畅度与位置记忆** | 真机报「拖动掉帧很严重」「点开大图返回后回到默认位置」「希望每次启动随机分布」。三处根因：① `visible` 列表没有稳定 key——它的顺序是「横周期→列→竖周期→行」，视口一动前半段被剔除、后面整体前移，Compose 按**索引**错位复用，20 张卡同时换 `card` 参数、`AsyncImage` 逐个重新解析 model；② **量化没生效**——`quantize()` 写在 `visibleGroupInstances` 的 lambda 内部，每帧都要跑完整函数才知道结果没变；③ 偏移用 `remember` 而非 `rememberSaveable`，被销毁后必然是 0。修法：`InfiniteGroupInstance` 增加 `instanceKey`（两周期 + 列 + 行的 Long 位域）并在 content 里 `key(...)`；量化拆成两层派生（第一层只算取整、第二层依赖量化值），拖动 100dp 以内不进可见性计算；新增 `WorldCanvasState`（种子 + 两个 `MutableFloatState`，自定义 Saver）由首页 `rememberWorldCanvasState()` 持有——放首页是因为画布在模式分支里，切模式会连内部状态一起丢；种子冷启动随机、会话内稳定。另：拖动与惯性期间 Dock 模糊 30→14dp、噪点归零（画布一动 `hazeSource` 每帧重绘，模糊就每帧重算）。顺手把「随机」做真：`cellDriftDp`/`cellGapDp` 异或种子——只换照片分配的话每次启动位置一模一样、只是内容不同；同时把抖动与坡偏移预存到 `InfiniteGroup`，可见性计算里剩纯加法（原来每帧几十次哈希 + `sin`）。单测 34→38（新增 key 唯一性、key 不随偏移变、换种子换骨架、坡偏移跨副本一致） | 2026-12-04 主人：`拖动的时候掉帧很严重，卡卡的。滑到某个位置之后点开大图再返回，它会重新回到默认的位置。我希望的是每次启动软件，它都是随机分布的…但是…还能保留在那个位置` |
| **D34** | **Dock 改折射玻璃 + 可拖动选中胶囊** | 主人要求「用 Haze 2.2 给 Dock 做 regular 效果，按下显示 clear 小胶囊，可拖动，长按或拖动时变大」。这是对 **D24「不引 haze-glass」的反转**：D24 的理由是「折射会把长条上的照片吸成弧，那是镜片不是半透明表面」——当时要的只是白半透明长条，blur 就够；现在要的是 iOS 26 liquid glass，选中态是一块独立浮起的 clear 玻璃 + 边缘高光 + 按压反馈，这些 blur 给不出来。反转风险已登记：regular 在 64dp 长条上仍可能看到弧变，真机上若显得假，**第一顺位是只关折射 `refractionStrength(0f)`**，而不是退回 blur——高光与 specular 才是玻璃感主体。实现：① 引 `haze-glass:2.2.0`；② Dock 本体现 `GlassStyle.regular` + 白霜 0.86（沿用 D24 的对比度倒推表）；③ 选中胶囊 `GlassStyle.clear` + 白霜 0.62（另一张对照表，承载 `onSurface` 得 6.47:1）；④ 胶囊位置由**浮点索引**驱动、在 `graphicsLayer` 的 lambda 里读 → 拖动零重组零重排（D31 同一教训）；⑤ `dragIndex` 与 `Animatable` 分开，共用会每帧互相 cancel；⑥ 手势由 `pointerInput` 接管，入口改用 `semantics{role,selected,onClick}`——`selectable` 在 down 就消费事件，父级拿不到移动；⑦ 拖动期间所有入口内容色提到 `onSurface`，否则 clear 胶囊滑过未选中项时只有 3.4:1；⑧ 拖动/惯性中关 `specularIntensity` 与色散，不降模糊半径（改 `optics` 要重建整份 `GlassOptics`，跳变可感知）；⑨ 形状用 `ContinuousRoundedCornerShape`（超椭圆），正圆弧在 52dp 上能看出直线段接圆角的过渡 | 2026-12-04 主人：`帮我为这个app的地步导航栏进行优化…使用 haze 2.2 版本…导航栏整体请使用 regular 效果 但是按下会有显示一个小胶囊（使用 clear）的选中效果 这个小胶囊是可以拖动的 并且长按或者拖动的时候会适当变大` |
| **D35** | **覆盖 haze-glass 默认黑描边** | 主人看真机：「Dock 大胶囊本体是不是加了黑色边框，很丑」。代码里没有任何 `border` 或 `Color.Black`——反编译 `haze-glass-2.2.0` 的 `GlassStyle$Companion` 找到真凶：浅色内置样式显式写入 `edgeOutline = Black @ 0.58f, 0.7dp, topAndBottomStrength 0.42` 与 `edgeShadow = Black @ 0.14f`（`clear` 为 0.10f）。**`GlassStyle.regular` / `clear` 是完整配方，不是基底**——用 `.then{}` 只覆盖想改的项，没提到的全部继承默认值，所以这两条一直是库给的黑色轮廓。该默认值服务于「深色壁纸上的液体玻璃」（边缘背光 → 暗线表达厚度），而本项目 Dock 被 86% 白霜压成 `#DBDBDB`，58% 黑描边读起来就是一条没删掉的 `1dp Black border`，外面再叠 12dp `Modifier.shadow` 灰晕，形成「黑线 + 灰晕」双层脏边。修法：`edgeOutline` 改 `White @ 72%` / `0.9dp` / `topAndBottomStrength 0.9`（浅色玻璃的边缘应由受光高光表达；`#DBDBDB` 底上合成约 `#F2F2F2`，与纯白照片仍留 13 级差；0.7dp 在 xxhdpi 上不足 2px 会发脏，0.9dp 稳定落 2–3px；光在顶部所以顶弧最亮），`edgeShadow` 改 `Transparent`（外轮廓区分交给已有的 ambient + spot 投影，玻璃不再自压内暗边）。两层样式同时覆盖——只改 Dock 不改胶囊的话，胶囊会比 Dock 多一圈更深的边，看起来像「陷进去了」。**拖动期不动 edgeOutline**：描边若随 compact 跳变，比高光消失更显眼；`compact` 仍只关 `specularIntensity`，并删掉原 `chromaticAberrationStrength(0f)`（`regular` 浅色默认本就是 0，是条无效设置）。已知未覆盖：**深色主题未处理**，`surface` 变深后白色描边会成亮框，需另推一套值（推测 `White @ 30%` + `Black @ 20%` edgeShadow），**待真机验证** | 2026-12-04 主人：`dock大胶囊本题 是不是加了边框黑色的 很丑` |
| **D36** | **顶栏改渐变玻璃浮层，容器重构** | 主人问「顶部导航栏能不能做模糊渐变，filmto 标题附近还是白的，越往下越透明模糊」，并明确「我不知道当前导航栏和数据显示区域是不是一个容器」。答案是**同一 `Column` 的三个兄弟节点**（`HomeHeader` / `HomeStatsBar` / 照片墙），共用外层 `Box` 的 `#FAFAFA`——所以照片墙的可用高度被顶栏吃掉，**照片永远滚不到标题后面**，光加渐变底下没东西可透，画不出该效果。必须先重构容器：内容层铺满整屏，顶栏改成浮层盖在上面。技术路线上有个必须讲清的能力边界——**Haze 的 `blurRadius` 是常量，没有「模糊强度沿 y 递减」一半的参数**；能渐变的是 `tint(Brush)`（白霜渐变）与 `progressive(verticalGradient)`（模糊强度衰减）两个的组合。反编译 `haze-blur-2.2.0` 确认：`Modifier.hazeBlur(input, style, performanceMode, expandLayerBounds)`、`HazeBlurStyle { blurRadius / colorEffects / fallbackColorEffect / progressive / mask }`、**`HazeColorEffect.tint` 有 `Brush` 重载**、`HazeProgressive.verticalGradient(easing, startY, startIntensity, endY, endIntensity)` 的 start/end 是**像素**。组合取值：`blurRadius 24dp`（比 Dock 30dp 小，大面积同半径会糊成噪声）、白霜 `0.92` 且前 `0.42` 段保持满强度（覆盖状态栏+标题，状态栏图标是系统画的必须实白）、`progressive` 从 1.0 衰减到 **0.0**。**衰减到 0 是这套方案的核心**：只做「恒定模糊 + 白色遮罩」会在顶栏下沿留一条「糊/不糊」的硬切边，让强度归零才能与下方清晰照片无缝。统计条也必须一起改（`Surface` 实心 → 0.90 白霜），否则它会在渐变中间横插一块纯白卡，把渐变截断；0.90 是按最坏情况（背后纯黑照片 + 该位置顶栏白霜剩 0.5）倒推的，合成 `#F2F2F2`，`onSurfaceVariant` 5.74:1，11sp `labelSmall` 仍达标。顶栏高度用 `onSizeChanged` 实测、**一条数据供两处**（内容层让位 + progressive 像素长度），不能用常量：`fontScale 2.0` 时统计条会从 68dp 涨到 90dp+，分别估算会差出 20dp，表现为「第一排照片被顶栏盖住一条边」。新增 `core/ui/glass/TopBarGlass.kt` 与 `feature/home/component/HomeTopBar.kt`；`StaggeredPhotoGrid` 增加 `contentTopPadding`；`HomeScreen` 去掉 `Column(statusBarsPadding)`，改内容层 `fillMaxSize` + 顶栏 `align(TopCenter)` 浮层。三态（载入/失败/空）同样走浮层，顶栏高度随 `summary == null` 自动变矮，不需要额外状态标志 | 2026-12-04 主人：`当前顶部导航栏（就是长条数据栏下方的那个地方）一整块白色的导航栏，你能做出来模糊渐变吗 就是filmto标题附近的还是白色的 越往下越透明模糊` |
| **D37** | **抽出通用状态组件与顶栏，仓库按聚合根拆文件** | 主人问「架构是否清晰、有没有多个可复用组件挤在一个文件里」。实测：`PhotoDetailScreen.kt` 578 行 / 11 个 Composable，其中 `LoadingContent` 与 `HomeScreen` 的**逐字重复**，`CenterMessage` 与首页空态/失败态是同构的三份；`OfflineRepositories.kt` 一个文件装 3 个实现，与 `AGENTS.md` 的标准命名（`OfflineRollRepository.kt`）不一致——**文档指向一个不存在的文件**。处置：① 新增 `core/ui/component/StateViews.kt`（`LoadingState` + `MessageState`，用 `MessageEmphasis.PRIMARY/TEXT` 区分「空库要你做一个动作」与「出错了，重试是次要动作」，避免在失败页上放一个比正文更抢眼的实心按钮）；② 新增 `ScreenTopBar.kt`（返回 + 标题 + `actions` 槽）；③ `OfflineRepositories.kt` 拆成三个文件。**边界必须说清**：`ScreenTopBar` 目前只有详情页**一个**使用方，抽它的理由是「与业务语义无关 + 从 578 行文件里搬走」，**不是「已经在复用」**——若胶卷详情页不用它，就退回 `feature/detail`。设置页**不**改用 `ScreenTopBar`：它刻意用文字「返回」+ 下方大标题，换成箭头图标是另一种设计。**不拆** `InfiniteCollageGeometry.kt`（611 行）：职责单一、有 28 条单测锁定，拆文件只增加跳转成本。**不做** dp token 化：尺寸是版式参数，过度抽象后每次调视觉都要绕两层 | 2026-12-04 主人：`项目代码当前架构清晰吗 有没有出现多个可以共用的组件全部挤在一个文件里面吧` |
| **D38** | **删除档案：默认保留原图，先删记录后删文件** | 按 PRD F1「删档案与删原图是两个独立动作、分别确认」落地。五条规则：① **默认不删原始图片副本**，用户显式勾选才删——档案类产品的承诺是"记录不丢"，替用户默认删文件是不可逆越权；② **顺序与导入相反：先删数据库记录、后删文件**。导入时怕"有记录没文件"所以先落文件；删除时若先删文件而删记录失败，会留下同一种坏档（有记录、文件已没），所以事务内的记录删除必须成功、文件清理尽力而为；③ **没有外键，也不能靠级联**（DATA_MODEL §4）——删照片必须手工清 `album_photos` 与 `albums.coverPhotoRecordId`，漏掉会让影集里留下点不开的空位、封面永远加载失败；④ **不删帧记录**——帧属于胶卷，照片只是它的一张扫描版本（F5「一帧可挂多个扫描版本」），删扫描图不等于这一帧没拍过；⑤ **主版本必须补位**：删掉的若是某帧的主版本，把同帧最早的副版本提为主版本，否则这一帧的照片会从照片墙整体消失，用户会以为删一张连累了一整帧。缩略图无论是否保留原图都删（档案没了之后它没有使用方，留着是孤儿文件）。实现：新建 `AlbumDao`（只含两条清理语句）、`PhotoAssetDao`/`PhotoRecordDao` 补 `findById`/`deleteById`/`findEarliestSecondary`/`markPrimary`、`OfflinePhotoRepository.deletePhoto` 在一个事务内完成，返回值区分 `NOT_REQUESTED/DELETED/FAILED`（用 boolean 无法区分「没要求删」与「要求删但失败」）。**无字段变更，`version = 1` 不需要 Migration** | 2026-12-04 随主人提供的开发提示词落地；范围经主人裁剪为「只做删除，编辑留后」 |
| **D39** | **档案编辑只开五个自由字段** | 主人拍板 M1 收尾。标题 / 备注 / 拍摄日期 / 冲洗日期 / 拍摄地点可写；**胶卷、设备、帧号不开放**——`film_rolls` 与 `camera_devices` 是空表且没有建卷建相机功能，做出来会是两个永远点不开的空下拉，而为了填满下拉先做两套建表单，范围直接翻倍（D14 也没定案）。空串与纯空格一律落成 `null`：`title = ""` 会让卡片画一行看不见的空文本。日期存**本地当天 00:00**——DatePicker 返回的是 UTC 零点，直接存会在东八区显示成 `08:00` 的假时辰（详情页靠"时分都为 0"决定只显示日期）。校验只拦**确定性错误**（字段超长、拍摄在未来、冲洗早于拍摄），不拦"只填冲洗不填拍摄"这类可疑但合法的组合——凭这点拦下来等于逼用户编一个拍摄日期。编辑页打开时取一次快照而不跟随 Flow：跟着 Flow 走会让用户每敲一个字就丢一次输入。 |
| **D40** | **胶卷最小闭环：建卷时一次生成整卷的帧** | 主人拍板做 M2 的第一段，范围收到「照片能挂上卷」：型号快建（内联在建卷表单）、建卷、卷次列表、编辑页加「所属胶卷 / 帧号」。**帧记录在建卷时按标称张数一次生成**，不是等挂照片时按需创建——`(filmRollId, frameNo)` 上有唯一约束，按需创建就得先判断「这帧存在吗」，而判存在与建帧之间没有任何锁，并发挂帧会撞约束或插出重号。代价是建卷要写 36 行，相对一次用户点击可忽略。三步（查或建型号 → 建卷 → 批量插帧）放进**同一个 `withTransaction`**：中途失败会留下「有卷无帧」，而唯一约束让补救只能靠逐帧判断。型号冲突（同品牌型号但 ISO/画幅不同）**不静默通过也不改型号行**，而是返回 `StockConflict` 带出库里现值——前者是「我填的东西被改了」，后者会连带改掉所有引用该型号的旧卷。范围外明确不做：`RollStatus` 五态流转、记帧页与曝光参数、设备库、库存（D14 未定案）、影集。**`version = 1` 无字段变更，不需要 Migration**——13 张表早就建好，这次只是往空表插行。 |
| **D41** | **建卷页改「设置式」版式：预览块 + 图标行 + 步进器 + 底部主按钮** | 主人给 `docs/reference/design/roll-create-v2-preview.jpg` 并要求「UI 设计适配一下」。**设计稿有三处元素在当前数据模型里没有落脚点，按实际裁剪而不是画假控件**：① **封面 / 更换封面**——`film_rolls` 没有 `coverPhotoId` 列，也没有"选一张照片当封面"的复制链路，画一个点了没反应的按钮属于假控件；顶部那个视觉位置改放**实时预览块**（名字 + 规格，名字拼法复用 `FilmRollSummary.displayName` 的规则），它承诺的就是这卷建好之后在列表里长什么样。② **相机设备**——`camera_devices` 是空表且没有建设备的入口（D-2 已登记），下拉点开什么都没有，等设备库一起做。③ **冲洗日期（可选）**——实体里有 `sentAt`，但建卷时填它等于宣布"这卷已送洗"，与 `RollStatus` 五态冲突，属胶卷详情的状态流转。**顶栏「保存」删除**：设计稿顶栏有保存、底部有创建，同一个动作不出现两次（D39 对详情页底栏的同一条结论），主按钮留在拇指区。**张数从文本输入改步进器**：99% 的取值是 12/24/36/120，文本输入要额外处理空串、字母、越界三种错并弹一次数字键盘；步进器把三种错误变成不可达状态（按钮在 1 与 120 上禁用），边界夹取放在纯函数 `framesStepped` 里而不是按钮的 `enabled` 上——旋屏恢复、将来的草稿导入都可能绕过按钮。**新增 `core/ui/component/SettingRows.kt` 而不改 `FormRows.kt`**：两者是同一件事的两种读法——`FormRows` 是**编辑式**（标签在左、值紧贴、无图标，档案编辑页），本文件是**摘要式**（图标 + 标签 + 右对齐值 + 可进入行给 chevron），判断依据是「这一页的值是不是挑进来的」。不动 `FormRows` 是为了让 D39 的编辑页保持原样（那一页每个字段都要现敲，右对齐反而不顺手），两套要合并时以「编辑页是否迁到摘要式」为判据，而不是现在一起改。**图标全部自绘**（10 个 1.6dp 线稿矢量，`res/drawable/ic_field_*` 等）：`material-icons-core` 是实心 2dp，与线稿并排像两套字体，且它**没有 `Remove`**；`material-icons-extended` 按项目既有结论不引。**品牌图标从「暗盒」改成「吊牌」**：按 20dp 实尺寸渲染核对过，竖长盒 + 轴芯在 20dp 被读成瓶子，吊牌轮廓只有一种读法。**两处有意偏离设计稿的数值**：页面边距用 `16.dp`（基线 §4）而不是稿面的 20；备注上限仍是 `500`（稿面 200）——改上限要动 `RollLimits` + 校验 + 已有单测，属数据约束变更，不塞进版式任务。**触控一律 48dp**（步进器两枚按钮、日期清除按钮），行高由 48 + 上下 4dp 得到 56dp，与 `FormRows` 的行高一致。**状态逻辑三个纯函数**（`frameCount` / `framesStepped` / `displayName`）+ 15 条纯 JVM 单测，总 **97 条全绿**；`assembleDebug` + `lintDebug` 0 error、7 warning（与改动前同一批既有项）。**未验证**：真机观感、图标在 xxhdpi 上的清晰度、键盘弹出时底部按钮与当前输入行的关系，全部待真机 | 2026-12-04 主人给设计稿并要求「新建胶卷的 UI 设计适配一下」 |
| **D42** | **建卷改为「先选型号，再建卷」：预置型号库 + 选择器 + 封面资源 + 胶卷详情页** | 主人给了一份完整的重构需求（含 10 张胶卷封面图）并要求「冻结基线」。**根本问题**：D40/D41 的表单要用户为每一卷重抄品牌 / 型号 / ISO / 画幅，而这四项是型号的固有属性；抄错一次 ISO 就永久写进卷档案，之后挂在这卷上的所有照片都带着错误的感光度。现在 `FilmStockOption` 是这些属性的**唯一来源**，用户只填"这一卷独有"的三件事（相机 / 装卷日期 / 冲洗日期）。**数据层**：`film_stocks` 加 `coverKey`（封面标识）、`film_rolls` 加 `developedAt`（冲洗完成日期），写 `Migration(1,2)`（`ALTER TABLE ... ADD COLUMN`，不用 `fallbackToDestructiveMigration`），schema 导出到 `app/schemas/.../2.json`。**预置型号不进数据库**：10 条是代码常量（`PresetFilmStocks`），改一条规格不该变成一次迁移；选择器把"常量 + 库里用户自建过"合并去重（`mergeFilmStocks`，预置优先），建卷时才按需落库。**冲洗日期的落库语义**：填了就以 `RETURNED` 落库，`returnedAt = completedAt = 冲洗日期`、`sentAt` 留空不编造——这是"补录一卷已经洗好的旧卷"，属初始状态而非状态流转，页面上有一行灰字说明。**封面 10 张**：1080×720 JPG q82 放 `drawable-nodpi`（合计 686 KB），原图 1920×1280 PNG 留 `docs/reference/design/covers/`；`FilmCover` 枚举 → 资源的映射是穷尽 `when`（漏分支编译报错）。**新增页面**：型号选择 Sheet（搜索 + 四分类 + 缩略图 + 自定义表单）、相机选择 Sheet（空态就地加一台）、胶卷详情页（`LazyVerticalGrid` 3 列 + 头部跨列，整页只滚一次）。**入口调整**：列表页新建入口从右下 FAB 移到顶栏「＋」（首页右下也有一个「＋」，位置相同行为不同是最坏组合）；首页 FAB 改三选一菜单（导入照片 / 新建胶卷 / 新建影集，影集点了给真实提示而不是空页面）；列表卡片从"不挂 clickable"改为可点进详情。**创建成功后跳详情页而不是回列表**：用户刚建完一卷，接下来要看的是这卷本身。**验证**：`assembleDebug` + `lintDebug` + `testDebugUnitTest` 全绿，**113 条单测**（+16：`FilmStockFilterTest` 12、`RollCreateFormTest` 重写），0 error / 7 warning（与改动前同一批既有项）。**真机未验证**：adb 无设备，观感、帧网格滚动性能、`ModalBottomSheet` 与键盘的交互、1080×720 封面在 xxhdpi 上的清晰度全部待实测 |
| **D23** | **EXIF 拍摄时间不落库** | 导入时**不**把 `TAG_DATETIME_ORIGINAL` 写成 `PhotoRecord.shotAt`。Filmto 处理的是**扫描件**，扫描仪 EXIF 的时间是扫描日期，落成拍摄时间会把 2019 年的底片排到列表最前面。拍摄时间只能来自「胶卷 + 帧」或用户手动填写，属 F4 胶卷建档范畴。EXIF 目前只用于方向校正与尺寸 | 2026-12-03 撞上「读 EXIF 补拍摄时间」这条待办时复核 PRD F1：只要求读取尺寸/格式/大小，未要求拍照时间；按追溯链语义否决自动写入 |

| **D43** | **底部导航分两级：Dock 上移到 shell，胶卷库成为一级目的地** | 主人给出 12 条需求并要求「先检查 Navigation / NavHost / Scaffold 结构，再改路由和页面布局；不要通过在胶卷页面单独加一个仿制底栏来解决问题」。**根因不是胶卷页缺一条底栏，而是 Dock 被硬编码在 `HomeScreen` 的 `Box` 里**——`FilmtoDock.kt` 当时在 `feature/home/component/`，胶卷页要显示它只有两条路：把 `HomeScreen` 整棵内容树搬过去（等于复制首页），或照着写一条"看起来一样"的（白霜、投影、胶囊弹簧、拖动、`liftContrast` 五项必不一致）。两条都会被一眼看穿，所以把 **Dock 提升为 shell 级组件**：`FilmtoApp` 的 `Box` 渲染唯一实例，`isTopLevelRoute`（`home` / `film`）时显示，二级页面（`photo-detail` / `photo-edit` / `settings` / `roll-create` / `roll-detail`）不显示。**收益不在"少写一个组件"**：切 tab 时胶囊从旧格滑到新格、Dock 本体不重建，玻璃不会先白一帧；返回栈与 tab 栈天然分开。**配套三处必须同源**：① `HazeState` 由 shell 持有、下发给一级页面做 `hazeSource`——各持一个的话 Dock 采的是没人写过的 state，玻璃退化成白板；② `dockInteraction`（"内容正在动"）也上移，否则首页无界画布拖动时 Dock 的高光/色散不会收紧（C7-b 的性能开关会失效）；③ `rememberDockOccupiedHeight()` 成为唯一的"底栏占用高度"算法（首页 FAB / Snackbar 让位、胶卷列表底部留白都读它）。**胶卷页三处改动**：顶栏去掉返回箭头（`ScreenTopBar(onBack: (() -> Unit)?)` 改可空，"回首页"是切 tab 不是退栈）；新增状态筛选条（全部 / 拍摄中 / 已冲洗，数字写进 chip label）；卡片改为「封面 + 三行」。**筛选桶不是五态**：`SHOOTING = {NOT_STARTED, SHOOTING, SHOT}`（还在手上）、`DEVELOPED = {RETURNED}`；**`DEVELOPING`（冲洗中）不属于任何桶**，只出现在「全部」——它在冲洗店，既不是拍摄中也不是已冲洗，硬塞进任一边都是错的，而且当前没有任何写链路能产出它（`RollStatus` 五态流转未做）。真做流转时要加第四个桶，`FilmRollFilterTest` 有一条断言会因此失败，这是故意的。**名字统一**：`filmDisplayName` 成为唯一实现（参数改可空），修掉两处漏网——`FilmRollSummary.displayName` 曾自己拼 `"$brand $model"`、`OfflinePhotoRepository` 的照片卡片/详情标签也曾自己拼，用户手打 `Kodak` + `Kodak Gold 200` 会显示成 `Kodak Kodak Gold 200`。**列表卡片多要两个字段**：`film_stocks.filmType` / `coverKey` 加进 `observeSummaries` 的投影（只加 SELECT 列，无 schema 变更，`version` 仍是 2，不需要 Migration）。**`HomeEvent.TabSelect` 删除**：切 tab 是导航，ViewModel 不该知道；「更多」的提示改由 shell 的 Snackbar 承担（首页那个 SnackbarHost 只管导入结果）。**首页视觉零改动**：只交出了 Dock，`dockOccupiedHeight` 算法与 FAB / 顶栏 / 照片墙的数值全部不动。**验证**：`assembleDebug` + `lintDebug` + `testDebugUnitTest` 全绿，**123 条单测**（+10 `FilmRollFilterTest`），0 error / 7 warning（与改动前同一批既有项）；新增两个 `@Preview`（有内容 / 桶为空）供 Studio 核对版式。**真机未验证**：`adb devices` 仍为空，切 tab 的胶囊动画、Dock 在胶卷列表上的玻璃采样、进详情再返回的滚动位置还原全部待实测 |

| **D44** | **全高 Sheet 内嵌滚动列表时必须关掉拖拽手势** | 主人真机报「在内置胶卷选择页面上滑，整个画面窗口疯狂抖动」。**根因不是渲染性能，是两条滚动通道打架**：`DESIGN_BASELINE §13.3` 冻结的组合是 `ModalBottomSheet` + `fillMaxHeight(0.92f)` + 内部 `LazyColumn` + `skipPartiallyExpanded = true`，而这一版在冻结时**从未真机跑过**。列表滚到顶部后，剩余位移经 nested scroll 交给 Sheet；`skipPartiallyExpanded` 取消了中间锚点，Sheet 只剩「展开」与「隐藏」两处，位移一进入 Sheet 就在「被拖动 / 回弹 / 判隐藏」之间反复切换锚点，偏移量逐帧来回跳。**遮罩透明度按 Sheet 偏移插值**，所以偏移抖 → 遮罩明暗抖，观感是「整个弹窗连背景一起闪」——一个根因的两个表现，不需要分别修。**结论**：「全高 Sheet + 内部可滚动列表」是固有冲突，**拖拽手势与列表滚动只能保一个**，本产品保列表。改法是一个参数：`sheetGesturesEnabled = false`，`FilmStockPickerSheet` 与 `CameraPickerSheet`（`0.7f`，同一缺陷类）一起改，无重构、无新依赖、无 schema 变更。**关闭路径仍有三条**：点遮罩、系统返回键、`onDismissRequest`。**约束**：不许为"手感"把该参数改回默认值，症状会原样回来；真要恢复下拉关闭，前提是把高度从分数填充改成显式像素高度并重设 `positionalThreshold`，且必须真机验证。**验证**：`assembleDebug` + `lintDebug` + `testDebugUnitTest` 全绿（123 条，0 error / 7 warning / 2 hint，与改动前同批）；**主人已真机确认抖动消失** |

### 1.1 D02 补充：模块映射

| 策划书模块 | 本项目包 |
| --- | --- |
| feature-discover / photo / film / library / album / editor / hdr | `feature/discover` `feature/photo` `feature/film` `feature/library` `feature/album` `feature/editor` `feature/hdr` |
| core-database | `data/local` |
| core-media | `data/media` |
| core-designsystem | `core/ui/theme` + `core/ui/component` |

理由：单模块在 1–2 人开发下构建更快、约束更少；模块化的收益（编译隔离、并行开发）在本项目不成立。触发拆分条件见 `docs/ARCHITECTURE.md §8`。

### 1.2 D12 的连带约束

| 约束 | 内容 |
| --- | --- |
| 存储占用 | 导入即占用约 2 倍空间（原图 + 副本），设置页必须可见 |
| 导入耗时 | 大图复制在 IO 线程进行，需有进度与取消 |
| 备份边界 | 卸载即丢失，`D15`（导出档案包）在 M3 之后必须补上，否则换机即失档 |
| 相册解耦 | 用户删除相册原图不影响档案；这是选 B 的核心收益，需写进验收测试 |

---

## 二、待确认

以下不阻塞 M1，但阻塞各自模块开工。

### D13 负片编辑的输入类型

| 项 | 内容 |
| --- | --- |
| 选项 | A. 只处理未反相负片（自动反相 + 去色罩）· B. 只处理已反相正片（仅调色）· C. 两者都支持，按用户选择分流 |
| 我的推荐 | **A 优先，C 为最终形态**。胶片用户的真实痛点在"扫描出来是橙色负像"，A 的边际价值最高；B 只是普通调色，替代品很多 |
| 阻塞 | M4 编辑器开工 |

### D14 库存管理深度

| 项 | 内容 |
| --- | --- |
| 选项 | A. 只做型号 + 现有量 + 已用量（策划书建议）· B. 加批次/价格/有效期 · C. 完整采购管理 |
| 我的推荐 | **A**。B/C 会让 MVP 膨胀成进销存系统，与"照片优先"的定位冲突 |
| 阻塞 | M2 库存模块的字段定稿 |

### D15 档案备份与换机恢复

| 项 | 内容 |
| --- | --- |
| 现状 | 策划书列为待确认；`D12` 选 B 后此项从"可选"变为"必须" |
| 我的推荐 | M3 之后提供"导出档案包"：Room 数据 + 图片 + JSON 清单打包 zip，不做云同步 |
| 阻塞 | M3 收尾 |

### D16 作品集模板自定义范围

| 项 | 内容 |
| --- | --- |
| 我的推荐 | 首版不做自定义尺寸与字体。2–3 套固定模板 + 固定 A4/方形两种比例，控住 PDF 渲染复杂度 |
| 阻塞 | M3 模板实现 |

---

| 2026-12-04 | 主人反馈「默认在最左上角、只能下滑右滑、不跟手、没惯性、有时照片间隔过大」，并问「有限图片重复能否实现无界」。诊断：前四个现象同源（有边界→单向→阻尼→无惯性），第五个是**行对齐**的必然代价（行高取较高者，竖图配横图留 110–140dp 空带）。D28 定稿：世界改为 4 列横向循环 + 每列竖向独立循环（列独立游标消灭空带）+ 多轮置换取图 + 倾角掺入槽位号。D29 双模式（默认普通，<6 张自动降级），D30 惯性。新增 `InfiniteCollageGeometry.kt`（纯函数，20 条单测）、`StaggeredPhotoGrid.kt`、`LayoutMode`/`SettingsRepository`/`DataStoreSettingsRepository`/`SettingsScreen`；重写 `InfinitePhotoCanvas.kt`（四向无边界 + 惯性 + 世界坐标）；删除 `CollageCanvas.kt` 与其 14 条单测（被取代的死代码）。路由扩到三页，仍不引 navigation（D21 复核） |

| 2026-12-04 | 主人追问「无界模式是不是还是以两列为基准，能不能改成全局均匀散布」。确认：是——D28 的单元是「一组两张并排」，组内 3dp、组间 12dp，被读成两条竖轨。D32 定稿：每单元 1 张，8 列 × 16 单元，横向抖 ±12dp + 纵向间距抖 14–30dp + 60dp 低频斜向坡；允许压边 6–12dp（用户拍板「保持尺寸、压边可接受」）；槽位 96→128。删除 `computeCollageGroup` 与成对几何；新增 `computeSoloCard`。修 `visibleGroupInstances`：二分后补精确相交判定（此前多算一倍）。单测 21→22（Infinite）+ 10（Collage），全绿 |

| 2026-12-04 | 主人要求 Dock 改 iOS 26 风格：整体 regular + 可拖动 clear 胶囊。D34 定稿。核对 Haze 2.2.0 真实 API（下载 `haze-glass` aar 反编译确认）：`GlassStyle.regular/clear`、`Modifier.hazeGlass(input, style, performanceMode)`、`GlassStyleScope{ shape/tint/fallbackColor/specularIntensity/chromaticAberrationStrength }`、`GlassInteractionScope{ scale/lightingIntensity }`、`ContinuousRoundedCornerShape(percent, smoothing)`、`HazePerformanceMode.{Default,Balanced,Performance,Quality}`。**没有凭记忆写 API**。新增依赖 `haze-glass:2.2.0`（同库同版本，806KB aar，无新增第三方）。新文件改动：`DockGlass.kt` 重写（blur→glass）、`FilmtoDock.kt` 重写（胶囊 + 手势 + 语义）。assembleDebug 通过。**视觉与帧率均未实测**：双层 glass 的白度是否与旧单层 blur 一致、`clear` 胶囊能否看出比 Dock 更透、长条上的折射弧变是否可接受，三项都要真机 |

| 2026-12-04 | 主人报「Dock 大胶囊有黑色边框，很丑」。D35 定稿：不是自写 `border`，而是 `GlassStyle.regular` / `clear` 的库默认值——反编译 AAR 确认两者都硬写 `edgeOutline = Black @ 58%` 与 `edgeShadow = Black @ 14%/10%`，`.then{}` 没覆盖到的项一律继承。改为白色受光描边（`White @ 72%` / `0.9dp` / 顶底强度 0.9）+ `edgeShadow(Transparent)`，外轮廓交给已有投影。两层同时改；`compact` 不再动描边（避免拖动瞬间跳变），顺带删掉无效的 `chromaticAberrationStrength(0f)`。compileDebugKotlin 通过。**深色主题未处理，待真机验证** |

| 2026-12-04 | 主人问「顶部导航栏能不能做模糊渐变，标题附近白、越往下越透明」，并问顶栏与数据区是否同一容器。答复：**不是父子，是同一 `Column` 的三兄弟**，所以照片滚不到标题后面，光加渐变无效。D36 定稿：内容层铺满整屏 + 顶栏改浮层。技术核心是 `tint(Brush)` 白霜渐变 + `progressive` 模糊强度衰减到 0（衰减到 0 才能消除下沿硬切边，只做「恒定模糊 + 白遮罩」会留一条糊/不糊的分界线）。反编译 `haze-blur-2.2.0` 确认 `tint` 有 Brush 重载、`HazeProgressive.verticalGradient` 的 start/end 是像素。统计条同步降到 0.90 白霜（0.90 由最坏情况对比度倒推，5.74:1）。新增 `TopBarGlass.kt` / `HomeTopBar.kt`，`StaggeredPhotoGrid` 加 `contentTopPadding`。compileDebugKotlin + lintDebug 通过。**视觉效果与顶栏下沿是否真无缝完全未实测**；`progressive` 强度 0 的运行期校验、三态高度变化的跳动风险，都要真机 |

| 2026-12-04 | 主人**手动真机验证** D28–D36 全部成果（双模式照片墙、三层 glass、顶栏渐变），反馈「当前效果很满意，还有细节后面再优化」。**观感确认通过**，未报掉帧。**但没有任何帧率数据**——`adb devices` 至今为空，PERF 类论断仍按「无数据」处理，不得据此写「帧率达标」。**下一步优先级已定**：先只做「删除」，档案编辑留后。取舍理由：删除针对的是当前唯一「误导入无法回退」的硬缺口（单次导入上限 30 张 < 一卷 36 张，第一次真实使用就会撞上），且体量最小、无新依赖；编辑依赖页面结构选型（独立页 vs 详情页内联）尚未定，先不锁。**共性前置成本**：现有 5 个 DAO 只有 `INSERT` + `SELECT COUNT`，**零 `UPDATE` / 零 `DELETE`**，任何写功能开工前都要先补通道；本次无字段变更，`version = 1` 不需要写 Migration |

| 2026-12-04 | 主人给了 4 屏开发预览图（胶卷列表 / 新建胶卷 / 胶卷详情 / 照片详情），存入 `docs/reference/design/roll-and-detail-v1-preview.jpg`。图与现有定稿有偏差：Dock 画了 **4 个入口**（首页/胶卷/影集/我的），D17 已定**三入口**；照片详情底栏是「删除 + 编辑」一对按钮。**图是参考不是规格**，Dock 仍按三入口，删除入口本轮放顶栏（§12.1 已登记理由）。同时收到一份 AI 生成的开发提示词，其中**五处与项目实际不符**，按实际裁剪：① 提示词以为 DAO 已有写能力，实际零 `UPDATE`/`DELETE`；② 要求「检查数据库外键行为」，项目刻意不用外键；③ 要求「帧号必须与胶卷关联」，而 `frameNo` 与 `filmRollId` 是两个独立可空列，**这种非法态目前没有任何约束阻止**，需在编辑功能里加校验；④ 要求「测试 36/72/100 张」，30 张上限是有意的耗时保护，放开需先做进度与取消；⑤ 入口数量。**范围按主人上轮拍板执行：删除 + 三项清障**，不做编辑/关联/批量导入进度 |

| 2026-12-04 | 删除功能落地（D38）+ 三项清障（D37）。新增 `core/ui/component/{StateViews,ScreenTopBar}.kt`、`data/local/dao/AlbumDao.kt`、`domain/usecase/DeletePhotoUseCase.kt`、`domain/model/FileDeletionOutcome.kt`、`feature/detail/PhotoDetailEffect.kt`；`OfflineRepositories.kt` 拆成三个文件；详情页顶栏接入删除入口 + 确认对话框（复选项默认关闭、确认按钮 `error` 色、整行 `toggleable` 满足 48dp）；删除结果走 **effect 通道而非 UiState**，避免旋屏重放成「又删一次」。`assembleDebug` + `lintDebug` + `testDebugUnitTest` 全绿（38 条）。**删除链路没有任何自动化测试**——项目无 `androidTest/`，Room DAO 无法单测，正确性目前只靠代码结构（事务内完成 + 手工清理引用）保证，**未经真机验证** |

## 三、已否决

| 编号 | 曾考虑的方案 | 否决原因 |
| --- | --- | --- |
| X01 | 引入 Hilt 做依赖注入 | 单模块 + 依赖数量有限，手动容器已足够；避免 KSP 与 Kotlin 2.3 的兼容风险 |
| X02 | 多模块化（`feature-*` 各为 Gradle 模块） | 1–2 人开发，构建配置成本大于收益；见 D02 |
| X03 | 用 `fallbackToDestructiveMigration()` 简化迁移 | 档案应用丢数据不可接受 |
| X04 | 用 UUID 作主键 | 本地单机无分布式需求，自增 Long 索引更省、翻页更快 |
| X05 | 上传云端做多设备同步 | 与"本地优先、不强制联网"的产品红线冲突 |
| X06 | 只存 Photo Picker URI 的存储方案 | 用户清相册/换机即断链，与"记录不丢"的核心承诺冲突；见 D12 |
| X07 | 空闲自动斜向漂移作为 M1 默认行为 | 与系统惯性滚动抢占，低端机易掉帧；降级为 Spike 课题；见 D11 |

---

## 四、决策日志

| 日期 | 事件 |
| --- | --- |
| 2026-12-03 | V0.1.0 基线建立，D01–D08 依据策划书定稿 |
| 2026-12-03 | 收到策划书 V1.0，登记 D09–D16；D09–D12 当场确认，D13–D16 留待模块开工前 |
| 2026-12-03 | 收到首页视觉稿 `home-v1-preview.jpg`。标题为「胶片档案」，复核 D09 后**维持 Filmto**（视觉稿属决策前产物，标题作废）；据此新增 D17（三入口）、D18（角标=帧号） |
| 2026-12-03 | 主人批准引入毛玻璃依赖，D19 定稿：Haze 2.2.0（blur 模块），白霜 86% 由对比度倒推。同轮 UI 审查修复 P0×4 / P1×5 |
| 2026-12-03 | 主人指出首页「斜」不对：原实现是每张卡 ±2° 各自旋转，看起来像两列分开歪。D20 定稿：改为旋转整个滚动容器 `-8°`，滚动方向随之倾斜。D11 相应修订，`±2°` 方案与「列间距补偿角部外扩」的说法一并作废 |
| 2026-12-03 | 主人二次澄清「只有瀑布流倾斜、顶栏与 Dock 保持水平、不要放同一个容器」→ D22 定稿，代码侧核对：`rotationZ` 仅在 `PhotoGrid`，其余为兄弟节点。同轮开工详情页：D21 路由方式、D23 否决「EXIF 当拍摄时间」，F1.1「点击进照片详情」判据补齐 |
| 2026-12-04 | 主人给出视觉稿 + 真机截图做 UI 还原：照片墙改为**散落式卡片**（D24，取代 D20 的整体旋转），旋转容器彻底取消（D22 随之改口径）。同轮把统计卡改为无描边 + 双层淡投影 + 22sp 数字 + 立体胶卷图标（`ic_film_canister`），Dock 模糊 24→30dp 并改渐变高光描边，FAB 56→48dp，标题区压缩 12dp 垂直空间。`RotatedGridGeometry` 与其单测随之删除（无引用即死代码），新增 `CardScatter` + 6 条单测 |
| 2026-12-04 | 主人指出「卡片倾斜了，但瀑布流又变成垂直的」→ 判定网格骨架做不出斜向构图，D25 重构为**斜向拼贴**：`CollageGeometry` 纯函数（包围盒反解尺寸、三角波驱动组级漂移/接缝/错位、lowbias32 驱动倾角）+ `DiagonalPhotoWall`（`LazyColumn` + 自定义 `Layout`），删除 `CardScatter`。卡片改「白边相纸」样式（4dp 白边 / 外框 8dp / 画面 4dp），`PhotoCard.aspectRatio` 换为 `rawAspectRatio`（比例吸附移交版式层）。9 条单测守边界、不撞、组高、稳定性、比例规律 |
| 2026-12-04 | 主人要求「不裁切，原画幅」。D26 定稿：删除 `resolvePairAspects`/`snapAspect`/`neighbourAspect` 与四个比例常量，`computeCollageGroup` 直接用 `rawAspectRatio`（仅 `saneAspect` 挡坏数据）；`PhotoCardItem` 的 `ContentScale.Crop` → `Fit`。单测「比例吸附到预设集合」改为「卡片比例等于原图比例」 + 新增「非法比例回退 3:4」。369dp 实测：平均组高 270dp，普通组 197–284dp，0.4 长条 392dp |
| 2026-12-04 | 主人反馈「图片尺寸看不清楚，稍微大一点点」。把被「页边距 + 漂移预留 + 组内间隙」吃掉的内容宽度收回来：页边距 12→10dp、`EDGE_DRIFT_DP` 12→6（漂移预留是从内容宽度里扣两倍的）、`PAIR_GAP_DP` 4→3、组间距 12→10dp。合计可用内容宽 +12dp，360dp 屏实测卡片宽 136.8–171.2 → 144.5–180.5dp（+5.5%），面积 +11%。**未动倾角与接缝摆幅**：那两项砍掉就不是放大了，是换一种版式 |
| 2026-12-04 | 主人要求「任意方向拖动、类似无尽模式」。D27：二维可拖动画布（自定义 `Layout` + `pointerInput`），2 列 × 约 2 屏宽，自实现可见性裁剪 + px 偏移 + 橡皮筋回弹。新增 `CollageCanvas.kt`（纯函数，14 条单测）与 `InfinitePhotoCanvas.kt`，删除 `DiagonalPhotoWall.kt`。设计取舍：画布不循环复用照片（档案场景会误导）；不做惯性（无真机无法调摩擦）。斜向节奏扩到三层，并给列间距加了周期 3 的摆动——实测发现三角波峰值附近行 2 与行 3 横移同为 25.6dp，两行左边缘完全对齐 |
| 2026-12-04 | 主人问「下一步呢」。按 M1 收尾做档案编辑，但先指出硬阻塞：`FilmRollDao`/`CameraDeviceDao` 只有 `insert`+`count`、**零列表查询**，且 `film_rolls`/`camera_devices` 都是空表——「所属胶卷」「相机设备」做出来会是两个永远打不开的空下拉。主人拍板：只做五个自由字段，关联字段等胶卷功能接入（D39）。同日先提交主人提供的启动图标（`e1b3193`）。新增 `core/time/CalendarDate`（原本放 core/ui 会构成 domain→ui 反向依赖）、`PhotoEditScreen/ViewModel/UiState/Effect`、`UpdatePhotoProfileUseCase`、DAO 单条 `updateProfile`；`version = 1` 无字段变更，**不需要 Migration**。新增 8 条日期时区单测 + 12 条校验单测。 |
| 2026-12-04 | 主人问「下一步开发哪个页面或者功能」。M1 三个出口条件已闭合，下一站是 M2「照片可追溯到胶卷/设备」。核查后发现一条比上轮更硬的阻塞：`FilmRollEntity.filmStockId` 是**非空列**（`cameraId` 才是可空的），所以建卷前必须先有型号记录，而 `film_stocks` 也是空表、也没有建型号界面——「建卷」这个动作实际包含「建型号」。主人拍板：胶卷最小闭环 + 建卷时生成帧记录（D40）。新增 `FrameRecordDao`、`FilmRollRow`/`FrameChoiceRow` 投影、`FilmRollSummary`/`FilmRollDraft`/`RollPersistResult`/`FrameOption` 模型、`CreateFilmRollUseCase`/`ObserveFilmRollsUseCase`、`OfflineFilmRollRepository` 重写（`withTransaction` 包住三步）、`feature/film` 两个页面（列表 + 建卷）、`core/ui/component/FormRows.kt`（把编辑页的行式表单三个原子件抽出来，建卷页复用，不复制 60 行注释过的边界）、`RollStatusLabel.kt`（详情页的私有映射上移为公共，避免两页显示不同状态名）。编辑页从 5 个字段扩到 7 个，`PhotoRecordDao.updateProfile` 从 5 列扩到 8 列。Dock 第二个入口自此有落点。新增 20 条建卷校验单测 + 4 条帧号校验单测，**总 82 条全绿**。 |
| 2026-12-04 | 主人给 `roll-create-v2-preview.jpg` 并要求「新建胶卷的 UI 设计适配一下」。D41 定稿：建卷页从「七个行式输入」改为「预览块 + 六个设置式行（图标 + 右对齐值）+ 备注卡 + 底部主按钮」。设计稿的**封面 / 相机设备 / 冲洗日期**三块在当前数据模型里没有落脚点，按实际裁剪并登记（封面位改放实时预览块；相机等设备库；冲洗日期属状态流转），**不画点了没反应的假控件**。顶栏「保存」删除（同一动作不出现两次），张数改步进器（边界夹取下沉到 `framesStepped`）。新增 `core/ui/component/SettingRows.kt`（摘要式行，与 `FormRows` 的编辑式行并存，各自 KDoc 写明分工）、10 个自绘 1.6dp 线稿矢量、`RollCreateForm` 的三个纯函数（`frameCount`/`framesStepped`/`displayName`）、`RollCreateFormTest` 15 条。`FormDateRow` 的日期对话框抽成 `FilmtoDatePickerDialog` 供两个页面共用（时区换算只许写一份）。`assembleDebug` + `lintDebug` + `testDebugUnitTest` 全绿（**97 条**，0 error / 7 warning，与改动前同一批既有项）。**真机未验证** |
| 2026-12-04 | 主人报「点击导航栏的胶卷之后就不能返回首页了」。**根因不在路由表，在 Dock 的手势闭包**：`pointerInput(tabWidthPx, tabCount) { ... }` 里判断 `entry.tab != selected`，而 key 里没有 `selected` —— 这个 block 从首次组合起就不再重启，`selected` 被**冻结在 `AppTab.HOME`**。于是「首页→胶卷」成立（`FILM != HOME`）、「胶卷→首页」不成立（`HOME != HOME`），表现为单向可去不可回，而且随手点「更多」还有反应（`MORE != HOME`），更像导航坏了而不是一条分支写错。修法：`rememberUpdatedState(selected)` / `rememberUpdatedState(onSelect)`，在手指抬起那一刻读当前值；**不把 `selected` 加进 `pointerInput` 的 key**——那会让 block 每次切 tab 重建，正在进行的拖动被中途打断。`DockTab` 的 semantics `onClick` 一并对齐到同一来源，避免 TalkBack 与手指走两套判定。**这类坑的通用形态**：`pointerInput` / `LaunchedEffect(key)` / 长生命周期监听器里直接读组合参数，读到的都是捕获瞬间的值。`compileDebugKotlin` + `assembleDebug` + `lintDebug` + `testDebugUnitTest` 全绿（123 条，0 error / 7 warning）。**仍未装机验证**：`adb` 只有一个残余的 offline 记录，重连后列表为空 |
| 2026-12-04 | 主人指出「胶卷库应该是底部导航的一级页面」，并给出 12 条验收要求。D43 定稿：**Dock 从 `HomeScreen` 上移到 `FilmtoApp` 的 shell**（唯一实例，`isTopLevelRoute` 才渲染），`AppTab` / `FilmtoDock` 从 `feature/home` 搬进 `core`；`ScreenTopBar` 的 `onBack` 改可空（一级页面没有返回箭头）；胶卷列表加状态筛选条与封面卡片，`FilmRollSummary` 补 `filmType` / `cover`。名字拼法收敛到 `filmDisplayName` 一处，修掉 `FilmRollSummary` 与 `OfflinePhotoRepository` 里两处自拼品牌的漏网（`Kodak Kodak Gold 200`）。`HomeEvent.TabSelect` 删除，「更多」的提示改由 shell 承担。`assembleDebug` + `lintDebug` + `testDebugUnitTest` 全绿（**123 条**，0 error / 7 warning 与改动前同批）。**真机未验证**：`adb devices` 仍为空 |
| 2026-12-04 | 主人给重构需求与 10 张封面图，要求「可以的话继续开发，记得冻结基线」。D42 定稿：建卷页从「七字段手填」改为「选型号驱动」；`DESIGN_BASELINE §13` 整体重写并**标注冻结**（结构/尺寸/字段来源不再单方面改）；新增型号选择 Sheet、相机选择 Sheet、胶卷详情页；建卷成功跳详情；列表入口移顶栏、首页 FAB 改三选一菜单。封面 10 张（1080×720 JPG / 686 KB）入 `drawable-nodpi`，映射为穷尽 `when`。`assembleDebug` + `lintDebug` + `testDebugUnitTest` 全绿（**113 条**，0 error / 7 warning 与改动前同批）。**真机未验证** |
| 2026-12-05 | 主人真机报「内置胶卷选择页面上滑，整个画面窗口疯狂抖动」，**随即确认修复有效**。D44 定稿：根因是「全高 Sheet + 内部 `LazyColumn` + `skipPartiallyExpanded`」的两条滚动通道打架，遮罩透明度随 Sheet 偏移插值，故表现为整窗抖动；改 `sheetGesturesEnabled = false`（型号选择 0.92f、相机选择 0.7f 两处同改），关闭路径保留遮罩 / 返回键 / `onDismissRequest` 三条。`assembleDebug` + `lintDebug` + `testDebugUnitTest` 全绿（123 条，0 error / 7 warning / 2 hint，与改动前同批）。**这是本项目第一个「先真机复现、改完再真机确认」闭环的 UI 缺陷**——§13 冻结时该版从未上过真机 |
