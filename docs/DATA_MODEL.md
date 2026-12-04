# 数据模型基线

> 来源：策划书 §6。本文在其基础上做了**关联完整性修正**（§2）并补齐工程约定（§3–§7）。
> 落地位置：`data/local/`（Room）。字段若与本文不一致，以本文为准；改字段须同步改本文件。

---

## 1. 实体关系

```
FilmStock ──1:n── InventoryBatch ──1:n── StockMovement
    │                  │
    │                  └──n:1(linkedRollId)──┐
    └──────────────1:n────────────────────┐ │
                                   FilmRoll ◄┘
                                      │
                    ┌─────────────────┼──────────────────┐
                  n:1               n:1               1:n
             CameraDevice          Lens           FrameRecord
                                                       │
                                                     n:1(frameId, 可空)
                                                       ▼
CameraDevice ◄──n:1──────────────────────────────  PhotoRecord ──1:1── PhotoAsset
                                                       │                  │
                                                     n:1               1:n│
                                                       │                  ▼
                                                     Album          PhotoVersion
                                                       │
                                                    1:n│
                                                       ▼
                                                   AlbumPhoto
```

## 2. 对原文档的三处修正

| # | 原文问题 | 修正 | 原因 |
| --- | --- | --- | --- |
| C1 | `PhotoRecord` 同时带 `filmRollId` + `frameNo`，与 `FrameRecord` 的 `filmRollId` + `frameNo` 形成两条平行路径，可能互相矛盾 | `PhotoRecord` 保留 `filmRollId?` + `frameNo?`（弱关联，供**无拍摄记录**的历史照片补档），新增 `frameId?` 强关联到 `FrameRecord`。两者共存时以 `frameId` 为准 | 原文要求"允许稍后关联"，但没定义没有 FrameRecord 时怎么表达归属 |
| C2 | 原文称"一帧可关联多张扫描版本"，但 `PhotoRecord` 与 `PhotoAsset` 是 1:1，无法标记哪个是主版本 | `PhotoRecord` 新增 `isPrimaryForFrame: Boolean`；同一 `frameId` 下**有且仅有一条**为 true，由 UseCase 维护 | 否则瀑布流会把同一帧的多个扫描版本当成多张不同照片展示 |
| C3 | `StockMovement.batchId` 必填，但型号级盘点/赠送并不落在某一批次 | `batchId` 改为可空，新增必填 `filmStockId` | 否则盘点类流水无法录入 |

## 3. 字段定义

> 所有实体统一带 `createdAt: Long` / `updatedAt: Long`（毫秒时间戳），下表不再重复列出。

| 实体 | 字段 | 说明 |
| --- | --- | --- |
| **PhotoAsset** | id, originalUri, localPath, thumbnailPath, mimeType, width, height, fileSize, checksum, importedAt | 原始文件引用。`localPath` 必填（D12 私有目录副本），`originalUri` 仅作溯源，UI 不依赖它加载 |
| **PhotoRecord** | id, assetId, title?, note?, shotAt?, developedAt?, locationText?, filmRollId?, frameId?, frameNo?, cameraId?, isPrimaryForFrame | 用户可见档案。除 `id`/`assetId` 外全部可空 |
| **Album** | id, title, description?, coverPhotoRecordId?, createdAt, updatedAt | `coverPhotoRecordId` 必须属于本影集，移出时置空 |
| **AlbumPhoto** | albumId, photoRecordId, sortOrder | 联合主键 `(albumId, photoRecordId)`；同一照片可入多个影集 |
| **CameraDevice** | id, brand?, model?, displayName, deviceType, format?, note?, imagePath?, archivedAt? | `displayName` 必填；被引用后只归档不删除 |
| **Lens** | id, brand?, model?, mount?, note?, archivedAt? | MVP 可延后，但先占位以免后续迁移 |
| **FilmStock** | id, brand, model, filmType, format, iso, nominalFrames | `filmType` = 彩色负片/黑白负片/彩色反转片等枚举 |
| **InventoryBatch** | id, filmStockId, quantity, purchaseDate?, expiryDate?, unitPriceCents? | `quantity` 为**当前可用量**，历史变动不在此表；金额以「分」为单位的 `Long` 存储，不用 Double |
| **StockMovement** | id, filmStockId, batchId?, changeQty, reason, linkedRollId? | `changeQty` 带符号；`reason` 枚举：购入/消耗/盘点/损坏/过期/赠送 |
| **FilmRoll** | id, filmStockId, cameraId?, loadedAt?, status, nominalFrames, labName?, sentAt?, returnedAt?, completedAt?, note? | `status` 见 §5 状态机 |
| **FrameRecord** | id, filmRollId, frameNo, shotAt?, aperture?, shutter?, exposureComp?, lensId?, locationText?, note? | 唯一约束 `(filmRollId, frameNo)`；曝光三项存**带单位的文本**（"f/2.8" / "1/125" / "+1EV"），拆成数值会在 1/125 上产生歧义 |
| **PhotoVersion** | id, photoRecordId, parentVersionId?, editParamsJson, renderedPath?, createdAt | 非破坏编辑配方；原图永不被覆盖 |
| **ExportJob** | id, albumId, format, templateId, optionsJson?, outputPath?, status, createdAt | `outputPath` 可能被外部删除，**不作为文件存在性依据** |

## 4. 索引与约束

| 位置 | 约束类型 | 目的 |
| --- | --- | --- |
| `PhotoAsset.checksum` | UNIQUE | 重复导入拦截的唯一依据 |
| `FrameRecord(filmRollId, frameNo)` | UNIQUE | 一帧一号，禁止重号 |
| `AlbumPhoto(albumId, photoRecordId)` | PK | 防止重复加入 |
| `PhotoRecord.shotAt` | INDEX | 默认排序与日期筛选 |
| `PhotoRecord.filmRollId`, `cameraId`, `frameId` | INDEX | 详情页反查 |
| `StockMovement.filmStockId`, `createdAt` | INDEX | 库存流水按型号按时间翻页 |
| `FilmRoll.status` | INDEX | 列表按状态分组 |
| 外键 | **不使用** | 级联删除会连带删除档案记录，风险不可接受；参照完整性由 Repository 在事务内维护（`ARCHITECTURE §8` 例外） |

## 5. 状态机

**FilmRoll**：`NOT_STARTED → SHOOTING → SHOT → DEVELOPING → RETURNED`

| 约束 | 说明 |
| --- | --- |
| 单向流转 | 禁止跳过中间态；`RETURNED` 后不可回退（需"重新冲洗"另起一卷） |
| 时间字段联动 | 进入 `DEVELOPING` 要求 `sentAt` 非空；进入 `RETURNED` 要求 `returnedAt` 与 `completedAt` 非空 |
| 与库存联动 | 创建 FilmRoll 时若选择了 InventoryBatch，扣减与建卷在**同一事务**内，任一失败全部回滚 |

### 5.1 流转的落地口径（D47）

**对外只暴露「推进一格」**：`advanceStatus(rollId, date)`，目标状态由 `current.nextTransition()`
算。没有 `setStatus(任意状态)` 这种入口——跳级与回退在类型上就不存在，而不是靠调用方自觉。

| 步 | 写入的列 | 日期要求 |
| --- | --- | --- |
| `NOT_STARTED → SHOOTING` | 只改 `status` | 无。**不补 `loadedAt`**：点「开始拍摄」时卷可能早装好了，拿今天当装卷日是编记录 |
| `SHOOTING → SHOT` | 只改 `status` | 无 |
| `SHOT → DEVELOPING` | `status` + `sentAt` | 必填；不能晚于今天、不能早于 `loadedAt` |
| `DEVELOPING → RETURNED` | `status` + `returnedAt` + `completedAt` +（`developedAt` 空时）`developedAt` | 必填；不能晚于今天、不能早于 `loadedAt` 与 `sentAt` |

三条实现约束：

1. **判定是纯函数**（`planRollAdvance`），不带时钟、不碰 IO。它接收 `todayStart` 而不是
   自己读时间，否则「不能是未来」这条规则没法用固定日期测。
2. **读行、判定、写入必须同事务**。判定依赖当前状态与三个日期；分两次查询的话，
   读到「已拍完」之后、写入之前另一处可能已推到「冲洗中」，本次写入会再推一格。
   UPDATE 另带 `AND status = :from` 做乐观锁，条件不命中返回「状态已变」而不是重试——
   重试等于替用户决定「既然你点了就再往前一格」。
3. **`developedAt` 只在为空时补成取回日**。这一步必须在算计划时判断，
   **不能交给 SQL 的 `COALESCE(:值, 原值)`**：`COALESCE` 只在参数为 null 时保留原值，
   参数有值照样覆盖，等于把用户补录的冲洗日期改成取回日。

**「取回即归档」是刻意的简化**：`completedAt` 的字段语义是「归档完成」，而 MVP 里
没有独立的归档动作（实质上的归档是导入扫描图，那件事不产生显式标记），所以这一步
把它写成取回日。将来若做「扫描完成」标记，应由那一步写这一列，**不要给本节的
前置条件开后门**（放宽成可空会让 `RETURNED` 的判据失效）。

## 6. 图片存储策略（已定 D12：复制到私有目录）

Photo Picker 返回的是指向系统相册原文件的 URI。两种策略的取舍：

| 方案 | 优点 | 缺点 |
| --- | --- | --- |
| A. 只存 URI | 零额外空间；照片与相册天然一致 | 用户清理相册/换机/清除媒体库后档案全部失效；`takePersistableUriPermission` 仍有失效风险 |
| B. 复制到私有目录 | 档案自洽，相册变动不影响；备份边界清晰 | 占用约 2 倍空间；导入耗时增加；卸载即丢失（需 D15 导出档案包补足） |

**结论：采用 B。** 档案类产品的核心承诺是"记录不丢"，A 与这一承诺根本冲突。

落地约定：
- 副本落在 `filesDir/media/`，按 `yyyy/MM/` 分目录，文件名取 `checksum` 前 16 位。
  **这只是命名习惯，不是唯一性保证**（见下条）。
- `PhotoAsset.localPath` 必填且唯一；`originalUri` 仅作溯源，UI 不依赖它加载图片。
- 导入在 IO 线程复制，完成后才写入数据库记录（先文件后记录，失败不留孤儿记录）。
- 定期清理无记录引用的孤儿文件（设置页或应用启动时的后台任务）。

### 6.1 导入的三段生命周期（D45）

```
stage()   → 只写 mediaRoot/.tmp/ 下的临时原图 + 临时缩略图，算出 checksum；此时没有正式路径
判重      → 命中则 discardStaged()，只删临时文件，绝不碰正式路径
commit()  → 提升到唯一正式路径（目标已存在就换 -1 / -2，绝不覆盖），然后写库
写库失败  → discardCommitted() 删本次独占的正式文件
```

三条硬约束：

1. **判重必须在提升到正式路径之前**。反过来（旧实现）会让重复导入的 `discard()`
   删掉既有 `PhotoAsset.localPath` 指向的文件——记录还在、原图没了，而且重新导入
   会再删一次，无法自愈。
2. **`promote` 永不覆盖已存在的文件**，唯一性由它在提交时保证，与
   `photo_assets.localPath` 的唯一索引同口径。这样「这份文件是不是本次导入建的」
   永远有确定答案，`discardCommitted` 才敢直接删。
3. **临时目录必须在 `mediaRoot` 下**（`.tmp/`），跨盘改名不是原子操作。
   孤儿清理任务扫描时应跳过 `.tmp/`，不由它来回收暂存文件。

### 6.2 挂帧的四条约束（D46）

`PhotoRecord` 的关联三列（`filmRollId` / `frameId` / `frameNo`）不是普通的可空列，
它们和 `isPrimaryForFrame` 一起构成一条**库层无法表达**的不变量。约束写在调用方：

1. **`frameId` 与 `frameNo` 同进同退**：只挂卷不挂帧时两个一起写 `null`。
   「有帧号没帧记录」的非法态在数据库里没有任何约束能阻止，只能靠调用方。
2. **同一 `frameId` 下 `isPrimaryForFrame = 1` 至多一条**（§2 C2）。没有部分唯一索引，
   靠「判空 + 写入」在同一个事务里保证；判空在事务外做等于没有判空。
3. **只挂到空帧**：有图帧再加一张会变成副版本，而首页瀑布流（`isPrimaryForFrame = 1
   OR frameId IS NULL`）与帧网格（子查询取 `isPrimaryForFrame DESC` 的第一条）
   都只画主版本，副版本在两处都不显示。要支持一帧多版本，前提是先有「看这一帧的
   全部版本」的入口，否则就是制造用户永远看不到的记录。
4. **写入只改这五列**（关联三列 + `isPrimaryForFrame` + `updatedAt`）。用
   `@Update(entity)` 整行写回会把读与写之间被并发改掉的 `assetId` / 标题 / 日期
   一起覆盖回旧值。

## 7. 迁移与版本

| 约定 | 内容 |
| --- | --- |
| ID 类型 | `Long` 自增（本地单机，无分布式需求，自增比 UUID 省索引空间） |
| 初始版本 | `version = 1` |
| 破坏性迁移 | **禁止** `fallbackToDestructiveMigration()`——档案类应用丢数据不可接受 |
| 变更流程 | 每加一版写 `Migration(n, n+1)` + 对应 `androidTest` 迁移测试，不允许手改 schema 后忽略 |
| 枚举存储 | 用 `String` 存枚举名，不存 `ordinal`（否则枚举顺序一变全部数据错位） |
| 时间 | 一律存 UTC 毫秒 `Long`，展示层按设备时区格式化 |
| JSON 字段 | `editParamsJson` / `optionsJson` 存字符串，读取时用 `ignoreUnknownKeys = true` 反序列化，便于后续加字段 |
