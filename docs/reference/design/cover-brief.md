> **状态：已交付（2026-12-04）**。10 张按本规格出图，已压成 1080×720 JPG 入
> `app/src/main/res/drawable-nodpi/film_cover_*.jpg`，原图在 `covers/`。
> 本文件保留下来作为**再换图时的验收标准**——要重出哪张，直接对照第八节的 7 条。
>
> 实际交付里有三张背景与其余七张不一致（HP5 / Delta 100 偏暗，Fujifilm 400 是花册台面），
> 已按原样入库；统一场景这一条在下次重出时再收。

# 胶卷封面图出图规格（D42 配图）

给外部出图方（AI 绘图 / 设计师）看的订单。**照这份做，不需要了解项目代码。**

同目录下的 `cover-template.png` 是形态基准，唯一模板。

---

## 一、要几张

**10 张**。每张对应一个预置胶卷型号，配色不同、形态完全相同。

---

## 二、唯一正确的形态（最容易错的地方）

要画的是 **35mm 胶卷暗盒（film cartridge）**，不是：
- ❌ 塑料圆罐 / 药瓶 / 保温杯
- ❌ 纸盒包装
- ❌ 铁皮糖果罐
- ❌ 一卷盘起来的胶片

正确形态必须同时有这 5 个特征：

| # | 特征 | 说明 |
| --- | --- | --- |
| 1 | 细长圆柱金属暗盒 | 直径约 4.5cm、高约 5cm，**高略大于直径**。粗矮的罐子一眼就假 |
| 2 | 上下黑色金属卷边 | 顶部和底部各一圈黑色收边，把标签纸夹在中间 |
| 3 | 顶部中央凸起的黑色塑料轴芯 | 一个短的圆柱凸台，中心有小圆孔 |
| 4 | **右侧伸出一段棕红色胶片** | 已显影的片头，弯成弧形向外翻，带上下两排方形齿孔。**这是识别"胶卷"最关键的一个元素，不能省** |
| 5 | 中间环绕的彩色标签纸 | 纸质感，有轻微卷边和接缝，覆盖罐身约 70% 高度 |

## 三、统一场景（10 张必须一致）

- 台面：浅色大理石或水泥，冷白偏灰，表面有细颗粒质感
- 背景：白墙 / 浅色墙面，深度虚化，左上角可带一小片模糊的绿植散景
- 光线：柔和自然窗光，从左上打来，主体左下亮、右下投影，影子柔和不硬
- 焦段：中长焦微距感，主体实、背景糊，浅景深
- 颗粒：轻微胶片颗粒（不要重）
- 构图：**3:2 横构图**；主体高约占画面 **55–65%**；水平居中略偏左，右侧留给片头；四周留白，不要顶到边

## 四、尺寸与交付

| 项 | 要求 |
| --- | --- |
| 像素 | `1536 × 1024`（3:2）或等比更大 |
| 格式 | PNG 或高质量 JPG |
| 命名 | `film_cover_<slug>.jpg`（slug 见下表，**必须一致**，我要按名入库） |
| 水印 | **不要任何水印**。AI 工具的角标请关掉或用无水印档位，右下角有角标我会退回 |
| 后期 | 不要加暗角、不要加边框、不要加文字排版本 |

## 五、10 个型号与配色

配色是**设计建议，用于让 10 卷互相区分**，不要求还原官方印刷。每行只改「罐身主色」和「标签装饰带」，其余全同。

| 文件名 | 品牌 | 型号 | ISO | 类型 | 罐身主色 | 标签装饰带 |
| --- | --- | --- | --- | --- | --- | --- |
| `film_cover_gold_200` | Kodak | Gold 200 | 200 | 彩色负片 | 金黄 `#F2C111` | 无（整片黄） |
| `film_cover_portra_400` | Kodak | Portra 400 | 400 | 彩色负片 | 象牙白 `#EDE3CF` | 芥末黄 `#C9A227` |
| `film_cover_colorplus_200` | Kodak | ColorPlus 200 | 200 | 彩色负片 | 橙黄 `#F5A623` | 近黑 `#222222` |
| `film_cover_ultramax_400` | Kodak | Ultramax 400 | 400 | 彩色负片 | 深靛蓝 `#1F3A6E` | 砖红 `#C8342C` |
| `film_cover_ektar_100` | Kodak | Ektar 100 | 100 | 彩色负片 | 纯白 `#F7F5F0` | 正红 `#D2321E` |
| `film_cover_fujifilm_200` | Fujifilm | 200 | 200 | 彩色负片 | 正绿 `#12813C` | 白 `#FAFAFA` |
| `film_cover_fujifilm_400` | Fujifilm | 400 | 400 | 彩色负片 | 深橄榄绿 `#2E4A34` | 砖红 `#C0392B` |
| `film_cover_hp5_400` | Ilford | HP5 Plus 400 | 400 | 黑白负片 | 近黑 `#141414` | 紫红 `#7A1F3D` |
| `film_cover_delta_100` | Ilford | Delta 100 | 100 | 黑白负片 | 近黑 `#141414` | 青蓝 `#1E7A78` |
| `film_cover_trix_400` | Kodak | Tri-X 400 | 400 | 黑白负片 | 石墨灰 `#2B2B2B` | 橙 `#E4761B` |

黑白负片的封面**仍然是彩色产品照**（拍的是包装，不是画面风格），只是罐身偏黑、装饰带用冷色或橙色区分。

### 2026-12-05 追加两款（用户提供实物图，不遵守「无文字」一条）

| 文件名 | 品牌 | 型号 | ISO | 类型 | 图源 |
| --- | --- | --- | --- | --- | --- |
| `film_cover_lucky_shd400` | 乐凯 | SHD400 | 400 | 黑白负片 | 用户提供的实物产品照（乐凯黑白胶卷） |
| `film_cover_lucky_color_200` | 乐凯 | 彩色 200 | 200 | 彩色负片 | 用户提供的实物产品照（乐凯彩色胶卷，C-41） |

这两张是用户指定的真实标签照片：标签上**有可读品牌与型号文字**，与上面 10 张「无文字插画」不同源。
按用户要求原样使用，不重出、不抹字；后续若统一成插画风格再单独替换。原图 1920×1280 留在 `covers/`。

## 六、文字：一律不要

标签上**不出现任何可读文字**（没有品牌名、没有型号、没有 "35mm"、"36 EXP"、没有 ISO 数字）。

理由：
1. AI 出字母错率高（`Kodak` 变 `Kodsk`），10 张要逐张核对，错的得重生成
2. 真实品牌 logo 有商标问题，这批发的是"插画"不是"官方产品摄影"
3. 型号名在 App 里由文字承担（选择器、卡片标题都会显示 "Kodak Gold 200"），封面上重复一次是冗余

所以标签是**纯色块 + 装饰带**，可以有极简几何（一条横带、一道细线、一个纯色圆点），但不能有字母和数字。

## 七、可复制的 Prompt

### A. 有参考图（image-to-image，推荐，形态最稳）

把 `cover-template.png` 作为底图上传，fidelity 调到高档，然后：

```text
Keep the exact same object shape, proportions, camera angle, lens perspective,
lighting direction, marble surface and blurred background as the reference photo.
Replace only the printed paper label wrapped around the 35mm film cartridge:
make it a clean plain label of <罐身主色> with <一条 <装饰带颜色> 横带 / 无装饰带>.
Absolutely no text, no letters, no numbers, no logos, no brand marks anywhere.
Keep the black metal top and bottom rims, the black plastic spool hub protruding
from the top center, and the brown 35mm negative film strip with sprocket holes
curling out to the right side exactly as in the reference.
Photorealistic product still life, soft natural window light, slight film grain.
```

例（Portra 400）：

```text
... make it a clean plain label of warm ivory cream (#EDE3CF) with one muted
mustard (#C9A227) horizontal band across the middle. ...
```

### B. 只有文生图（没有参考图）

```text
Macro product photograph of a single 35mm film cartridge standing upright on
a pale marble countertop. The cartridge is a slim cylinder, slightly taller than
its diameter, about 4.5cm wide by 5cm tall: black metal rims at the top and
bottom edges, a colored paper label wrapped around the middle 70% of the body,
and a short black plastic spool hub protruding from the center of the top with a
small hole in it. A strip of developed brown negative film with square sprocket
holes along both edges curls out from the right side of the cartridge.
The label is plain <罐身主色> paper with <一条 <装饰带颜色> 横带 / no extra band>.
Absolutely no text, no letters, no numbers, no logos anywhere.
Background: blurred white wall with a hint of green plant bokeh in the upper left.
Soft natural window light from the upper left, gentle soft shadow to the lower
right, shallow depth of field, faint analog grain, warm neutral color grading.
Composition: 3:2 horizontal, cartridge occupies 55-65% of the frame height,
slightly left of center, comfortable negative space around it.
```

**注意**：写 `35mm film cartridge`，不要写 `film canister` / `film roll` —— 这两个词会被画成塑料圆罐或盘起来的胶卷，就是上一版失败的原因。

## 八、验收（我会逐张看这 7 条）

1. 是细长暗盒，不是粗罐 / 盒子
2. 右侧有伸出的带齿孔片头
3. 顶部有凸起的轴芯
4. 无文字、无水印
5. 与其余 9 张同一光线、同一角度、同一背景
6. 主体高占 55–65%，四周留白
7. 3:2 横构图，不糊（1536 宽下主体边缘清晰）

## 九、位图不够时的兜底

10 张里如果有几张过不了，只交能过的即可。项目里 `FilmCover` 枚举到 drawable 的映射会做空值兜底——没有封面图的型号画一个纯色占位（罐身主色 + 型号首字母），功能不受影响。
