# Agent 视觉创作能力工程设计(示意图 / 出卷)

> **定位**:在现有 AI 面板(框选 → 视觉模型 → Markdown/KaTeX → 贴回纸面)之上,增加两条“看得见、改得动、落得下”的创作能力:① 通用示意图;② 完整试卷。核心不是让模型直接生成一张图,而是让模型输出**结构化源**,由本地确定性渲染、预览、插入页面。
>
> **版本**:V1(2026-12-08)
> **状态**:设计定稿;Phase 1 待实现
> **实现交接**:[AGENT-VISUAL-HANDOFF.md](./AGENT-VISUAL-HANDOFF.md)(给下一个 Agent 的可执行提示词)
> **关联**:[AGENT-BACKEND.md](./AGENT-BACKEND.md) §3 Provider / §6 意图与提示词 / §8 UI 契约 / §9 结果动作 · [DESIGN-V0.md](./DESIGN-V0.md) §2.2 Agent 层 / §4 框选 / §5.4 抽屉 · [PEN-ADAPTATION.md](./PEN-ADAPTATION.md) §4.3 框选入口
> **范围**:`agent` 模块 + `app` 装配层 + `app/ui/agent`。`note-domain` 的页面模型不改,继续用 `PageSpec` + `ImageElement` + 现有 `.img.json` sidecar。

---

## 1. 目标与非目标

### 1.1 目标

| 编号 | 目标 | 判定 |
|---|---|---|
| G1 | 用户说“画一个斜面上的受力分析图”,面板内先出现示意图卡 | 示意图卡可预览、可重生成、可插入 |
| G2 | 示意图插入当前页后清晰、透明底、位置合理、可撤销 | 插入后可选中/删除/撤销,放大不糊 |
| G3 | 用户说“根据本章出一份 60 分钟 100 分的物理卷,含答案” | 生成多页试卷卡,总分/题号/答案/图注正确 |
| G4 | 试卷可插入当前笔记本为新页,并能在上面手写作答 | 新页为整页图片,笔迹正常落在图片上 |
| G5 | 整个流程不阻塞书写,离线可渲染,坏格式不落纸 | 渲染/排版在后台;失败有明确回退 |

### 1.2 非目标

- **不做“图像生成模型”作为示意图/试卷配图的主路径**。纯扩散模型对中文标注、公式、坐标轴、几何比例不可靠;只保留后期“插画/装饰图”可选项。
- **不在本期把页面元素改成矢量图元**(可单条选中/改色的 `ShapeElement`)。示意图以高清 PNG + 源 sidecar 落纸,后续再评估图元化。
- 不做跨应用框选(M3 的 `ProjectionSnipSource`)。
- 不做在线协作、云端题库、自动阅卷。
- 不引入 Mermaid / TikZ / 第三方排版库作为核心依赖。

### 1.3 成功标准

| 指标 | 目标 |
|---|---|
| 示意图首次预览(本地渲染) | <300ms(1600px 长边,中端平板) |
| 示意图插入 | <600ms(含落盘与缩略图刷新) |
| 4 页 A4 试卷生成(不含模型耗时) | <10s(含 PDF 打印与逐页栅格化) |
| 试卷插入每页 | <2s |
| 错误格式落纸 | 0(校验不通过不插入) |
| 书写被打断 | 无(生成/排版全部后台,不阻塞落墨) |

---

## 2. 现状与约束

### 2.1 可复用能力

| 能力 | 现有实现 | 复用方式 |
|---|---|---|
| 页面插图 | `AgentBridge.insertFunctionGraph` / `WriterViewModel.insertFunctionGraphInternal` | 抽出“渲染 → 内容寻址存图 → `ImageElement` → 撤销栈”公共方法 |
| 函数图渲染 | `app/graph/FunctionGraphRenderer.kt` | 同一套 Android Canvas 渲染范式;示意图渲染器放同层 |
| Markdown/KaTeX 渲染 | `app/ui/agent/MilkMarkdownView.kt`、`MarkdownHtmlRenderer.kt` | 消息卡与试卷 HTML 共用解析/公式资产 |
| 生成文档卡 | `MarkdownLite.Block.GeneratedDocument` + `GeneratedDocumentCard` | 新块类型沿用同一卡片范式 |
| PDF 导入 | `app/ui/bookshelf/DocumentImporter.kt` | 抽出“PDF → 逐页 PNG + `PageSpec` + `img.json`”写入器,支持追加到已有笔记本 |
| 预览中心 | `AgentPreviewTarget.Image/Document/Markdown`、`AgentFloatingPreviewDialog` | 示意图用 `Image`,试卷用 `Document`(逐页 PNG) |
| 工具/技能 | `BuiltinTools.kt`、`BuiltinSkills.kt`、`Intents.systemPrompt` | 新增 `insert_diagram` 与两个内置技能,继续渐进式披露 |
| 会话持久化 | `AgentMessage.text` + `.milk/agent/sessions/*.json` | 块原文随消息落盘,不新增会话 schema |

### 2.2 模块边界

```
:feature:agent UI（不单独存在，当前在 app/ui/agent）
      │
:app 装配层
  ├─ app/diagram   示意图 SVG 校验/渲染/资产
  ├─ app/paper     试卷 DSL 解析/lint/HTML/PDF/页面写入
  └─ app/agent     AgentBridge / WorkspacePort 实现
      │
:agent 纯后端
  ├─ 提示词契约、工具声明、SVG 安全校验
  ├─ DiagramBlock / PaperBlock 的文字协议
  └─ NotebookWorkspacePort（纯 Kotlin 端口）
      │
:ink-engine / :note-domain
  └─ 页面、笔迹、ImageElement、PageSpec（不改）
```

**硬规则**:`:agent` 不依赖 Android Canvas / WebView / `note-domain`;所有渲染、排版、页面写入经 `app` 端口实现。视觉动作(插入、导出、打印)由 UI 层调用 `app` 服务,不塞进 `AgentController`。

### 2.3 硬约束

- Kotlin 2.1 / Compose BOM 2025.05 / minSdk 31 / JDK 17。
- 项目保持**零第三方网络依赖**(`:agent` 用系统 `HttpURLConnection`);本设计不新增网络库。
- WebView 只加载本地 asset;KaTeX、MathQuill 已 vendor 在 `app/src/main/assets/`。
- 生成/渲染不得占用主线程;WebView 创建与打印在 Main,重活切后台。
- 所有新资产写入笔记本目录,随 `.milk` 备份/导出走。
- 任何插入失败必须回滚,不留半成品页。

### 2.4 术语

| 术语 | 含义 |
|---|---|
| 示意图块 | ` ```milkdiagram ` 围栏,内容是受控 SVG |
| 试卷块 | ` ```milkpaper ` 围栏,内容是结构化 Markdown 试卷 DSL |
| 源 sidecar | 与 PNG 同名的 `.diagram.json`,保存 SVG、风格、生成 prompt |
| 试卷源 | `agent/papers/<id>.milkpaper` + `<id>.pdf` + `<id>.meta.json` |
| 预览卡 | 消息流里的 `DiagramCard` / `PaperCard`,不直接改纸 |

---

## 3. 产品与 UI 契约

### 3.1 入口

| 入口 | 行为 | 初始上下文 |
|---|---|---|
| Composer 回形针旁 `+ 创作` | 底部弹层:出试卷 / 画示意图 / 函数图像 / 生成文档 | 当前页 + 已附加附件 |
| Slash `/示意图` | 把输入转为绘图请求并发送 | 当前草稿 |
| Slash `/试卷` | 打开试卷参数面板 | 当前页/附件 |
| 框选后说“画成受力分析图” | 走普通对话,模型输出 `milkdiagram` 块 | 选区图 |
| 空态行动卡 | “画示意图”“出一份练习卷” | 当前页 |
| 顶栏 Agent | 保持现状,不新增 tab | 当前页 |

首版**不新增“创作”tab**。现有 `AI | Markdown | 关联` 三段足够;创作入口放 Composer,减少顶栏拥挤。若后续历史试卷/示意图模板增多,再加“创作”tab。

### 3.2 示意图卡(`DiagramCard`)

状态:

| 状态 | UI | 允许操作 |
|---|---|---|
| 生成中 | 骨架 + “正在绘图…” | 停止 |
| 可预览 | 缩略图 + 标题 + 尺寸 | 预览 / 插入当前页 / 插入新页 / 复制 / 重新生成 / 查看源 |
| 校验失败 | 错误图标 + 行号/原因 | 让 AI 修正 / 查看源 / 删除 |
| 已插入 | “已插入”状态胶囊 | 再次插入(需确认)/ 定位 |
| 插入失败 | 错误条 | 重试 / 复制源 |

### 3.3 试卷卡(`PaperCard`)

卡片信息:首页缩略图、标题、科目/年级、题量、总分、时长、页数、学生版/教师版、lint 结果(通过/警告/错误)、知识点 chips。

操作:

| 操作 | 行为 |
|---|---|
| 预览 | 打开逐页预览;可缩放、翻页、切换学生/教师版 |
| 插入当前笔记本 | 确认后新建 N 页,整页图片;默认学生版 |
| 新建练习册 | 用现有 PDF 导入流程创建新笔记本;默认学生版 |
| 导出 PDF | 分享学生版/教师版 PDF |
| 打印 | `PrintManager` 打印当前版本 |
| 调整 | 打开参数面板(难度/题量/题型/答案/纸型) |
| 换一题 | 发送定向修改请求;首版整卷重生成 |
| 查看源 | 展示 `milkpaper` DSL,可复制 |

### 3.4 预览

新增预览目标(或复用现有):

```kotlin
AgentPreviewTarget.Paper(
    title: String,
    pages: List<ByteArray>,       // 逐页 PNG
    edition: PaperEdition,        // STUDENT / TEACHER
    source: String,               // DSL
)
```

- 示意图直接用 `AgentPreviewTarget.Image(bytes)`;已有缩放/分享/编辑图片能力可复用。
- 试卷逐页 PNG 走 `AgentPreviewTarget.Document(pageBytes=...)` 也能显示;但专用 `Paper` 目标可带“插入/导出/切换版本”工具栏,建议新增。

### 3.5 状态机与错误

- 生成中允许取消;取消后不落资产。
- 校验失败不进入“可插入”状态。
- 插入中禁用重复点击;失败回滚并提示。
- 试卷 lint 错误时,预览可看,插入禁用;“让 AI 修复”只自动重试一次,避免死循环。

### 3.6 设置

| 设置项 | 默认 | 说明 |
|---|---|---|
| 示意图风格 | 印刷线稿 | `print` / `ink`(墨线) |
| 示意图默认宽度 | 0.55 页宽 | 可被模型参数覆盖 |
| 试卷默认纸型 | 跟随当前笔记本 | 可强制 A4 / B5 / 16K |
| 试卷默认版本 | 学生版 | 教师版单独导出 |
| 自动配图 | 开 | 出卷参数可关 |
| 图像生成插画 | 关(后期) | 独立 Provider,默认不启用 |

---

## 4. 总体架构

### 4.1 分层

```
┌──────────────────────── 用户 ────────────────────────┐
│ ④ 框选 / ⑤ AI 面板 / + 创作 / Slash                  │
└───────────────────────┬──────────────────────────────┘
                        │ 自然语言 + 附件
┌───────────────────────▼──────────────────────────────┐
│ :agent  AgentController / PromptEngine / ToolRegistry │
│  - 普通回答: Markdown + KaTeX                         │
│  - ```milkdiagram / ```milkpaper 输出契约             │
│  - insert_diagram 工具                                │
└───────────────────────┬──────────────────────────────┘
                        │ 消息文本(块原文)
┌───────────────────────▼──────────────────────────────┐
│ app/ui/agent  MarkdownLite → DiagramCard / PaperCard │
│  - 预览、重生成、插入、导出                            │
└───────────┬──────────────────────────┬────────────────┘
            │                          │
┌───────────▼───────────┐   ┌──────────▼────────────────┐
│ app/diagram           │   │ app/paper                  │
│ MiniSvgSanitizer      │   │ PaperDslParser             │
│ MiniSvgRenderer       │   │ PaperLint                  │
│ DiagramAsset          │   │ PaperHtmlBuilder           │
└───────────┬───────────┘   │ PaperPrinter (WebView)     │
            │               │ PdfPageWriter              │
            │               └──────────┬────────────────┘
            │                          │
┌───────────▼──────────────────────────▼────────────────┐
│ app/agent AgentBridge / NotebookWorkspacePort          │
│  - insertDiagram → ImageElement + 撤销栈               │
│  - appendPaperPages → 新页 + 整页 ImageElement         │
└───────────────────────────────────────────────────────┘
```

### 4.2 事实来源

| 数据 | 事实来源 | 说明 |
|---|---|---|
| 示意图源 | 消息文本中的 `milkdiagram` 块 | 会话重开可重新渲染 |
| 示意图资产 | `images/diagram_<hash>.png` + `.diagram.json` | 插入后的扁平图 + 可再编辑源 |
| 试卷源 | 消息文本中的 `milkpaper` 块;另存 `agent/papers/<id>.milkpaper` | 便于再次导出/修改 |
| 试卷 PDF | `agent/papers/<id>.pdf` | 导出/打印/再导入 |
| 试卷页面 | `images/pdf/<pageId>.png` + `<pageId>.img.json` | 与 PDF 导入同款 |
| 会话 | `.milk/agent/sessions/*.json` | 不新增字段 |

### 4.3 错误处理原则

1. **校验先于渲染**:坏 SVG / 坏 DSL 不进渲染器。
2. **渲染先于插入**:预览失败不插入。
3. **插入原子化**:先写页/图,全部成功再更新元数据;失败删临时产物。
4. **可回退**:WebView 打印失败 → 导出 Markdown/图片;示意图渲染失败 → 显示错误卡,不落纸。
5. **不静默**:所有失败给用户可读原因与下一步。

---

## 5. 示意图管线

### 5.1 `milkdiagram` 块

````markdown
```milkdiagram title="斜面上的物块" style="print"
<svg viewBox="0 0 640 420" xmlns="http://www.w3.org/2000/svg">
  <polygon points="90,340 590,340 430,150 230,150"
           fill="#F4F1E8" stroke="#1F2328" stroke-width="2.5"/>
  <line x1="330" y1="255" x2="330" y2="90"
        stroke="#2563EB" stroke-width="3" marker-end="url(#arrow)"/>
  <text x="345" y="95" font-size="22">N</text>
</svg>
```
````

- 围栏属性:`title`(可选)、`style`(`print|ink`,可选)、`caption`(可选)。
- 内容必须是单个 `<svg>`;允许 XML 声明,解析时忽略。
- 流式未闭合时:按代码块降级,不渲染;闭合后再出卡。
- 一条消息可含多个 `milkdiagram` 块;每块独立成卡。

### 5.2 安全 SVG 子集

**允许元素**

| 元素 | 说明 |
|---|---|
| `svg` | 必须有 `viewBox`;可带 `width/height`(忽略,按 viewBox 缩放) |
| `g` | 支持 `transform="translate(...) scale(...) rotate(...)"`;样式可继承 |
| `path` | `d` 用 `androidx.core.graphics.PathParser` 解析 |
| `line` / `polyline` / `polygon` | 基本形状 |
| `rect` | 支持 `rx/ry`(可选) |
| `circle` / `ellipse` | 基本形状 |
| `text` | 纯文本;不支持 `tspan`、`foreignObject` |
| `title` / `desc` | 可忽略 |

**禁止**:`script`、`foreignObject`、`image`、`a`、`use`、`style`、`defs`、`marker`、`filter`、`mask`、`clipPath`、`pattern`、`linearGradient`、`radialGradient`、外部 `href`、CSS `url()`。

**允许属性**(白名单):`viewBox`、`x/y/x1/y1/x2/y2`、`points`、`cx/cy/r/rx/ry`、`d`、`width/height`、`fill`、`fill-opacity`、`fill-rule`、`stroke`、`stroke-width`、`stroke-opacity`、`stroke-dasharray`、`stroke-linecap`、`stroke-linejoin`、`opacity`、`transform`、`font-size`、`font-family`、`font-weight`、`font-style`、`text-anchor`、`dominant-baseline`、`marker-start`、`marker-end`、`id`、`class`(仅用于分组,不解析 CSS)。

**颜色**:`#RGB`、`#RRGGBB`、`none`、`currentColor`(映射为墨色)。不支持 `rgb()`/`hsl()`/`url()`。

**箭头**:只支持内置 `url(#arrow)` / `url(#arrow-start)` / `url(#arrow-open)`。渲染器按最后一段/第一段的方向画箭头,不解析自定义 marker。

**限制**:

| 项 | 上限 |
|---|---|
| SVG 字节 | 200 KB(base64 前) |
| 元素数 | 1500 |
| 嵌套深度 | 12 |
| 单条文本 | 256 字符 |
| 文本节点总数 | 200 |
| 坐标 | 视图框内;越界裁剪 |

### 5.3 校验与清洗

`MiniSvgSanitizer`(建议放 `:agent`,纯 Kotlin,`javax.xml` 解析):

1. **安全解析**:`DocumentBuilderFactory` 关闭 DTD/外部实体/XInclude,防 XXE。
2. **结构检查**:根节点 `svg`;`viewBox` 存在且宽高 > 0;不允许未知元素/属性。
3. **归一化**:颜色转 `#RRGGBB`;去掉注释/空白;`transform` 解析为矩阵。
4. **限制检查**:元素数、深度、文本长度、字节数。
5. **输出**:规范化 SVG 字符串 + `DiagramValidation`(errors/warnings)。
6. **失败**:返回 `DiagramValidationError(line, code, message)`,不进入渲染器。

错误码建议:`SVG_PARSE`、`SVG_ROOT`、`SVG_VIEWBOX`、`SVG_TAG`、`SVG_ATTR`、`SVG_SIZE`、`SVG_TEXT`、`SVG_COORD`。

> 安全边界:SVG 不是 HTML,不执行脚本;但仍要防 XXE、外部实体、超大文件、超深嵌套。渲染器只接受清洗后的字符串。

### 5.4 渲染器

`MiniSvgRenderer`(app 层,Android Canvas):

| SVG | Canvas 映射 |
|---|---|
| `viewBox` | 计算 scale/translate,目标宽高按比例 |
| `g transform` | `canvas.save()/concat(matrix)` |
| `path d` | `PathParser.createPathFromPathData` |
| `line/polyline/polygon` | `Path` + `drawPath` / `drawLine` |
| `rect/circle/ellipse` | `drawRect/drawOval` |
| `text` | `Paint` + `drawText`;`text-anchor` 调整 x;`dominant-baseline` 调整 y |
| `fill/stroke` | `Paint.Style.FILL/STROKE`;`DashPathEffect` |
| `marker-end` | 用 `PathMeasure` 取末端切线,画实心/空心三角箭头 |
| `opacity` | `Paint.alpha` / `canvas.saveLayerAlpha` |

渲染参数:

- 默认长边 1600px;插入时按页面宽度 2x 渲染(最多 2400px)。
- 透明底;预览卡铺纸色底,便于看清。
- 字体:`sans-serif`;中文用系统字体;数学符号用 Unicode(`θ`、`α`、`⊥`、`∥`、`∠`、`Δ`、`→`、`×`、`·`)。
- 线宽:按 viewBox 坐标缩放;`print` 默认 2.5(640 宽),`ink` 2.8 + 圆头。
- 颜色 token:`ink #1F2328`、`muted #5A5F68`、`accent #2563EB`、`red #D2483C`、`fill #F3F0E8`。
- 文本溢出:测量宽度;超出 viewBox 时缩字号并返回 warning;严重溢出拒绝插入。

输出:

```kotlin
data class RenderedDiagram(
    val png: ByteArray,
    val widthPx: Int,
    val heightPx: Int,
    val warnings: List<String>,
)
```

### 5.5 资产与 sidecar

- PNG:`images/diagram_<sha256-24>.png`(内容寻址,重复图自动去重)。
- 源 sidecar:`images/diagram_<sha256-24>.diagram.json`:

```json
{
  "version": 1,
  "kind": "diagram",
  "title": "斜面上的物块",
  "style": "print",
  "svg": "<svg viewBox=\"0 0 640 420\">...</svg>",
  "sourcePrompt": "画一个斜面上的受力分析图",
  "renderer": "milk-minisvg/1",
  "widthPx": 1600,
  "heightPx": 1050,
  "createdAt": 1760000000000
}
```

- 查找:由 `ImageElement.src` 的 `.png` 替换为 `.diagram.json`。
- 备份:随 `.milk` 目录走;删除图片资产时,若 sidecar 存在一并清理(引用计数=0)。
- 重生成:优先用 sidecar 里的 `svg` + 用户修改指令,而不是重新识别整页截图。

### 5.6 插入

端口(放 `agent/Ports.kt`):

```kotlin
data class DiagramInsertRequest(
    val svg: String,
    val title: String? = null,
    val style: String = "print",
    val xPx: Float? = null,
    val yPx: Float? = null,
    val widthPx: Float? = null,
)

interface NotebookWorkspacePort {
    // ...现有方法
    suspend fun insertDiagram(page: PageRef, request: DiagramInsertRequest): String?
}
```

实现:

1. `MiniSvgSanitizer` 再次校验(端口侧防御)。
2. `MiniSvgRenderer` 渲染 PNG(后台线程)。
3. `DiagramAsset.savePng` 存 `images/`,写 sidecar。
4. 宽度默认 `0.55 × 页宽`,高度按图比例;x/y 默认 `0.08/0.12` 比例;若传了绝对像素则直接用。
5. 位置裁剪到页面内;高度超过页面时缩宽。
6. 当前页/分屏页走 `InkController.addImageElement`(撤销栈);离屏页走 `editOffscreenPage` + `saveImages`。
7. 刷新缩略图;返回 `ImageElement.id`。
8. 失败不留下 PNG/sidecar(或保留内容寻址资产但不上页面;建议失败时清理本次新资产)。

自动找位(Phase 2):用 `listElements` 的包围盒找最大空白带;优先选区正下方,其次右缘,最后底部。

### 5.7 工具、技能与提示词

**工具** `insert_diagram`:

```kotlin
ToolSpec(
    id = "insert_diagram",
    defaultDisplayName = "插入示意图",
    defaultDescription = "把一张受控 SVG 示意图插入当前页。用户明确要求画到纸上时使用;" +
        "只想先给用户看时,输出 ```milkdiagram 块,不要调用本工具。" +
        "SVG 规范先 read_skill('diagram_authoring')。",
    category = ToolCategory.CANVAS,
    parameters = listOf(
        ToolParameter("svg", "string", "受控 SVG 源码;必须含 viewBox", required = true),
        ToolParameter("title", "string", "图标题(可选)"),
        ToolParameter("style", "string", "print 或 ink,默认 print", enumValues = listOf("print", "ink")),
        ToolParameter("x", "number", "水平位置:0..1 比例或 >1 像素"),
        ToolParameter("y", "number", "垂直位置:0..1 比例或 >1 像素"),
        ToolParameter("width", "number", "宽度:0.15..0.95 比例或 >1 像素"),
        ToolParameter("page_id", "string", "目标页,默认当前页"),
    ),
    defaultRequireConfirmation = false,
)
```

**内置技能** `diagram_authoring`(只读,放 `BuiltinSkills`):

- 坐标系与 viewBox 规则;
- 允许元素/属性/箭头 id;
- 文字与数学符号写法;
- 线宽/颜色/风格;
- 5 类示例:几何、受力、电路、流程图、统计图;
- 自检清单:文字不越界、箭头方向正确、中文不旋转、线不穿过文字。

**系统提示词**(在 `Intents.systemPrompt(spec, skills, tools)` 追加):

```
- 用户要“先看看图/可调整的示意图”时,输出 ```milkdiagram 块,不要直接改纸。
- 用户明确说“画到这一页/插到纸上”时,才调用 insert_diagram。
- 画图前如需完整规范,先 read_skill('diagram_authoring')。
- 图中文字用简体中文与 Unicode 数学符号;不要用 <foreignObject>/<style>/外部图片。
```

### 5.8 高频图模板(Phase 2)

| 模板 | 输入 | 输出 | 优先级 |
|---|---|---|---|
| `milkgeometry` | 点/线/圆/角/平行/垂直/等长/尺寸 | 自动拟合视口的精确几何图 | 高 |
| `milkchart` | 柱/折线/饼/散点 + 数据数组 | 坐标轴、刻度、图例 | 高 |
| `milkfreebody` | 物体/斜面/滑轮 + 力/角度 | 受力图 | 高 |
| `milkcircuit` | 元件 + 连接网表 | 电路符号图 | 中 |
| `milkflow` | 节点/边 + 方向 | 分层/径向布局 | 中 |
| `milkmolecule` | 原子/键/坐标 | 2D 化学结构 | 低 |

模板仍由 `:agent` 校验、`app` 渲染;不改变上面的块/端口设计。模板块可与 `milkdiagram` 共存,由解析器分发。

### 5.9 测试

**纯 JVM**

- 合法 SVG:基本形状/路径/文本/transform/箭头;
- 恶意 SVG:`script`、`foreignObject`、外部实体、超深嵌套、超大文件、`url(...)`;
- 越界/超长文本 warning;
- 颜色/数字归一化;
- 资源 hash 稳定。

**Android/Robolectric 或仪器测试**

- 渲染 fixture 非空、尺寸正确、四角透明;
- 文本不越界(用 `Paint.measureText` 断言);
- 插入当前页后 `listElements` 能看到 image;撤销后消失;
- 离屏页插入后 `.img.json` 有且只有一张整页/定位图。

---

## 6. 试卷管线

### 6.1 `milkpaper` 块

````markdown
```milkpaper title="高一物理·牛顿运动定律" subject="物理" duration="60" total="100" paper="A4" edition="student"
## 一、选择题（每题 4 分，共 8 分）
### 1. [选择][4分] 如图，物块沿斜面匀速下滑，下列说法正确的是（ ）
::: figure f1 | 图 1 | 36%
<svg viewBox="0 0 640 420" xmlns="http://www.w3.org/2000/svg">
  <polygon points="90,340 590,340 430,150 230,150" fill="#F4F1E8" stroke="#1F2328" stroke-width="2.5"/>
</svg>
:::
A. 物块所受合力为零
B. 斜面对物块的支持力大于重力
C. 物块所受摩擦力沿斜面向下
D. 物块重力沿斜面向下的分力为 mg sin θ
::: answer
A
:::
::: analysis
匀速下滑 ⇒ 沿斜面方向合力为零。
:::

## 二、解答题（每题 10 分，共 20 分）
### 2. [解答][10分] 一物体从斜面顶端由静止释放……
::: answer
……
:::
```
````

**围栏属性**:

| 属性 | 必填 | 说明 |
|---|---|---|
| `title` | 是 | 试卷标题 |
| `subject` / `grade` | 否 | 科目/年级 |
| `duration` | 否 | 分钟,默认 60 |
| `total` | 否 | 总分,默认 100 |
| `paper` | 否 | `A4|B5|16K`,默认跟随笔记本 |
| `edition` | 否 | `student|teacher`,默认 student |

**正文结构**:

| 语法 | 含义 |
|---|---|
| `## 一、选择题（每题 4 分，共 32 分）` | 题型区;括号内分值用于 lint |
| `### 1. [选择][4分] 题干` | 题目;`[选择|填空|解答|实验|作图]` 可选;`[N分]` 可选 |
| `A.` / `A、` / `(A)` 开头 | 选项;连续行归入本题 |
| `::: figure <id> \| <题注> \| <宽度>` … `:::` | 图形定义;宽度可为 `36%` 或 `80mm` |
| `![[<id>]]` | 在题干中指定插图位置;不写则自动放在题干后 |
| `::: answer` … `:::` | 答案;学生版不渲染 |
| `::: analysis` … `:::` | 解析;学生版不渲染 |
| `::: meta` … `:::` | 知识点/难度,例如 `知识点: 受力分析, 平衡` / `难度: 0.6` |
| `::: pagebreak` | 强制分页 |
| 其他行 | 题干/答案的普通 Markdown + LaTeX |

**解析规则**:

- 按行扫描;`## ` / `### ` 只在行首且不在 `:::` 块内生效。
- 题干支持完整 Markdown(列表/公式/表格);禁止在题干里再写 `###`(lint warning)。
- 选项识别为行首 `A.`/`A、`/`(A)`;至少 2 项才视为选择题。
- 图形定义内的 `<svg>` 原文保存;交给 `MiniSvgSanitizer` 校验。
- 试卷块未闭合(流式)时:按普通 Markdown 显示,不解析。
- 无法解析的行:作为题干/答案文本保留,并记 warning,不丢弃内容。

### 6.2 解析器

建议 `app/paper/PaperDslParser.kt`,纯 Kotlin(无 Android),输入字符串,输出:

```kotlin
data class ExamPaper(
    val meta: PaperMeta,
    val sections: List<PaperSection>,
    val figures: Map<String, PaperFigure>,
    val issues: List<PaperIssue>,
)

data class PaperMeta(
    val title: String, val subject: String, val grade: String,
    val durationMin: Int, val totalScore: Int,
    val paperSize: PaperSize, val edition: PaperEdition,
)

data class PaperQuestion(
    val number: Int, val type: QuestionType, val score: Int,
    val stem: String, val options: List<String>,
    val figureIds: List<String>, val answer: String, val analysis: String,
    val knowledge: List<String>, val difficulty: Double?,
)
```

- `PaperIssue(line, severity, code, message)`;行号从 1 开始。
- 解析器不抛异常;坏行降级为文本并记 issue。
- 解析结果可缓存:按 DSL 字符串 hash。

### 6.3 Lint

| 检查 | 级别 | 规则 |
|---|---|---|
| 标题/题目为空 | ERROR | 无 title 或无任何题目 |
| 总分不符 | ERROR | Σ题目分 ≠ `total`;或题型小计与标题不一致 |
| 题号不连续 | ERROR | 重复/跳号 |
| 选择题选项不足 | ERROR | <2 个选项 |
| 答案缺失 | ERROR(教师版)/WARN(学生版) | 每题应有 answer |
| 图形引用不存在 | ERROR | `![[f1]]` 无对应 figure |
| 未使用图形 | WARN | 定义了但没引用 |
| 公式未闭合 | ERROR | `$`/`$$` 数量为奇 |
| 题干含 `###` | WARN | 可能误判题号 |
| 重复题 | WARN | 归一化题干相似度 >0.92 |
| 难度偏离 | WARN | 平均难度与参数差 >0.2 |
| 页数超限 | WARN | 估算 >16 页 |
| 知识点覆盖不足 | INFO | 按参数列出缺口 |

自动修复:

- 仅对 `ERROR` 提供“让 AI 修复”;
- 把 `PaperIssue` 列表 + 原 DSL 发给模型,要求输出完整修正块;
- 最多 1 次;仍失败则显示问题,禁用插入。

### 6.4 排版

`PaperHtmlBuilder`(纯 Kotlin)输出自包含 HTML:

```html
<!DOCTYPE html>
<html><head><meta charset="utf-8">
<link rel="stylesheet" href="file:///android_asset/katex/katex.min.css">
<style>/* 见附录 D */</style>
</head><body>
<div class="paper">
  <header class="paper-head">
    <h1>高一物理·牛顿运动定律</h1>
    <div class="paper-meta"><span>时间:60 分钟</span><span>满分:100 分</span><span>姓名:______</span></div>
  </header>
  <section class="section">
    <h2>一、选择题（每题 4 分，共 8 分）</h2>
    <article class="question" data-no="1">
      <div class="stem"><span class="qno">1.</span> 如图……</div>
      <figure><svg viewBox="...">……</svg><figcaption>图 1</figcaption></figure>
      <ol class="options"><li>A. ……</li><li>B. ……</li></ol>
      <div class="answer-box teacher-only">答案:A<br>解析:……</div>
    </article>
  </section>
</div>
<script src="file:///android_asset/katex/katex.min.js"></script>
<script src="file:///android_asset/katex/auto-render.min.js"></script>
<script>/* 渲染公式并设置 window.__milkReady */</script>
</body></html>
```

CSS 要点:

- `@page { size: A4; margin: 14mm 16mm; }`(B5/16K 同理)。
- 正文 `font-family: "Noto Serif SC", "Source Han Serif SC", "Songti SC", serif; font-size: 10.5pt; line-height: 1.65; color: #111;`。
- 标题 18pt/700;题型标题 12pt/700;题号加粗。
- `.question { break-inside: avoid; margin: 0 0 4mm; }`;`.section > h2 { break-after: avoid; }`。
- 选项:短选项两栏 `display:grid; grid-template-columns:1fr 1fr;`;长选项单栏(按平均字数切换)。
- 解答横线:`.answer-line { border-bottom:1px solid #bbb; height:8mm; }`;行数按分值:2 分 2 行、4 分 4 行、6 分 6 行、10 分 10 行,可用 `::: answerlines N` 覆盖(Phase 2)。
- 教师版:`.teacher-only { display:none }` 在 student edition 隐藏;教师版浅灰底 + 左侧细线。
- 图形:`figure { break-inside: avoid; text-align:center; } svg { max-width:100%; height:auto; }`;图注 9pt 灰色。
- 页眉页脚:首版只在第一页放卷头;页码后续用后处理加,不阻塞 v1。
- 中文断行:`word-break: normal; overflow-wrap: anywhere;` 避免公式撑破。

### 6.5 打印为 PDF

`PaperPrinter`(app 层):

1. 创建离屏 `WebView`(Main 线程),`settings.javaScriptEnabled=true`、`blockNetworkLoads=true`、`allowFileAccess=true`、`domStorageEnabled=false`。
2. `loadDataWithBaseURL("file:///android_asset/", html, "text/html", "utf-8", null)`。
3. `onPageFinished` 后轮询 `window.__milkReady === true`(每 50ms,超时 5s);脚本内 `document.fonts.ready` → `renderMathInElement` → `requestAnimationFrame` 置位。
4. `createPrintDocumentAdapter("MilkNote 试卷")`。
5. `PrintAttributes.Builder()`:
   - `setMediaSize(ISO_A4 / ISO_B5 / 16K 自定义)`;
   - `setMinMargins(Margins.NO_MARGINS)`(页边距由 CSS 控制);
   - `setResolution(new Resolution("300dpi", 300, 300))`。
6. `onLayout` 后 `onWrite` 到临时 PDF(`ParcelFileDescriptor.open`),`suspendCancellableCoroutine` 等待 `onWriteFinished`。
7. 校验 PDF:页数 1..16、文件 >0;失败抛 `PaperPrintException`。
8. 清理 WebView(`destroy()`),临时 HTML 不落盘。

回退:

- 打印失败 → 卡片显示“排版失败”,提供“重试”“导出 Markdown”“仅预览文本”;**不插入空白页**。
- 若目标设备 WebView 打印不稳定,Phase 3 可加原生 Canvas 排版作为回退(工作量较大,不阻塞 v1)。

### 6.6 PDF → 页面

抽公共 `PdfPageWriter`(从 `DocumentImporter` 提取):

```kotlin
class PdfPageWriter(private val repository: NotebookRepository) {
    suspend fun append(
        notebookId: String,
        pdfFile: File,
        afterPageId: String?,
        maxPages: Int = 16,
    ): List<String>
}
```

流程:

1. `PdfRenderer` 打开 PDF;页数 > `maxPages` → 拒绝。
2. 逐页读 `pageWidth/Height`(pt)→ `PageSpec`(mm);A4/B5/16K 归一化。
3. 在当前页后循环 `repository.insertPage(notebookId, AFTER, anchor)`;anchor 更新为新页;没有锚点时用 `END`。
4. 每页 `PdfRenderer.Page.render` 到白底 Bitmap → PNG 写 `images/pdf/<pageId>.png`。
5. `repository.saveImages(notebookId, pageId, listOf(fullPageImage))`;等 `.img.json` 落盘。
6. 更新 `NotebookMeta.pageOrder` / `pageSpecs` / `updatedAt`;`repository.updateMeta`。
7. 失败:删除本次创建的页(以及 PNG),恢复原 meta;不留半成品。
8. 成功:返回新页 id;通知书写页刷新缩略图/页列表。

**当前笔记本已打开时**:通过 `WriterViewModel` 的刷新方法重新加载页列表与缩略图;不要直接重建 Activity。若无现成方法,新增 `refreshPageStructure()`。

**新练习册**:复用 `DocumentImporter`,但改为接受本地 `File`/字节(现在只接受 `content://` Uri)。抽 `importPdf(file, options)` 重载,内部走同一个 `PdfPageWriter`。

### 6.7 版本与操作

| 操作 | 行为 |
|---|---|
| 插入当前笔记本 | 默认学生版;确认“新建 N 页,插到第 X 页之后”;失败回滚 |
| 新建练习册 | 用 PDF 导入流程;名称默认 `标题·学生版`;教师版单独 |
| 导出 PDF | 写 `cache/export/` + FileProvider 分享;学生/教师版分开 |
| 打印 | `PrintManager.print` 提供 PDF;无打印服务时提示 |
| 撤销插入 | 删除本次新建页(页面级,不进笔迹撤销栈),需确认 |

**注意**:不要把答案页插进学生版;教师版默认只导出/单独插入,避免学生看到答案。

### 6.8 技能与提示词

**内置技能** `exam_authoring`(只读):

- DSL 语法与完整示例;
- 分值/题量/难度/知识点规则;
- 选择题选项要求、答案与解析写法;
- 配图规则(优先 `milkdiagram`/模板;图不要依赖外部图片);
- 自检清单(总分、题号、答案、公式闭合、图引用);
- 出卷范围:只基于用户提供的页面/附件,不编造未给章节。

**系统提示词**:

```
- 用户要“出一份完整试卷/练习卷”时,输出 ```milkpaper 块,不要直接调用插入工具。
- 试卷先给用户预览;插入/导出由用户点击卡片按钮完成。
- 总分、题号、答案必须自洽;数值题优先用 calculate 验算。
- 配图用 ```milkdiagram 或受控 SVG;不要引用外部图片。
- 用户要求“学生版”时不输出答案;教师版输出答案与解析。
```

**出卷参数**由 UI 组装成用户消息,不新增 tool:

```
请根据以下范围出一份试卷:
- 科目:物理;年级:高一
- 难度:标准;题量:18;题型:选择 8 / 填空 4 / 解答 6
- 总分:100;时长:60 分钟;纸型:A4
- 版本:学生版(不含答案)
- 配图:自动
范围:当前页 p0012 + 本章 p0012-p0018
```

### 6.9 测试

**纯 JVM**

- DSL 解析:正常卷/缺答案/重复题号/未闭合公式/坏 figure/缺 title;
- Lint:总分、题号、选项、答案、图引用、重复、难度;
- HTML:转义、KaTeX 定界符、teacher/student 可见性、图注编号;
- 分页估算:题量 → 页数单调性。

**Android/仪器测试**

- WebView 打印 fixture:PDF 页数、页面尺寸、非空;
- PDF → 页:页数、`PageSpec`、`img.json`、失败回滚;
- 当前笔记本插入后页序/缩略图正确;
- 教师版不出现 answer 文本(可用 HTML 断言)。

---

## 7. Agent 与 UI 集成

### 7.1 MarkdownLite 新块

```kotlin
sealed interface Block {
    // ...现有
    data class Diagram(
        val svg: String,
        val title: String?,
        val style: String?,
        val caption: String?,
    ) : Block

    data class Paper(
        val dsl: String,
        val title: String?,
    ) : Block
}
```

- 在 `parseFence` 中识别 `milkdiagram` / `milkpaper`;围栏属性解析复用 `parseDocumentHeader` 的属性扫描。
- `milkdiagram` 内容原样保存;`milkpaper` 内容原样保存。
- 流式未闭合:保持 `CodeBlock` 或新增 `PendingVisual` 占位;闭合后再出卡。
- 旧会话无新块,渲染路径不变。

### 7.2 卡片与操作

`MilkMarkdownView` 新增回调:

```kotlin
onPreviewDiagram: ((MarkdownLite.Block.Diagram) -> Unit)?
onInsertDiagram: ((MarkdownLite.Block.Diagram) -> Unit)?
onRegenerateDiagram: ((MarkdownLite.Block.Diagram) -> Unit)?
onPreviewPaper: ((MarkdownLite.Block.Paper) -> Unit)?
onInsertPaper: ((MarkdownLite.Block.Paper) -> Unit)?
onExportPaper: ((MarkdownLite.Block.Paper) -> Unit)?
onAdjustPaper: ((MarkdownLite.Block.Paper) -> Unit)?
```

`DiagramCard`:

- 用 `produceState` 在后台调用 `DiagramRepository.render(block)`;缓存 key = 清洗后 SVG 的 hash。
- 显示缩略图、标题、尺寸、风格;操作见 §3.2。
- “重新生成”把当前源 + 用户修改指令写进草稿,发送给模型;不清空历史。

`PaperCard`:

- 解析 DSL → `ExamPaper`;lint;若无错误,后台排版/打印 PDF,生成首页缩略图。
- 卡片操作见 §3.3。
- 预览用逐页 PNG;插入/导出由 `PaperStudio` 服务执行。

**关键**:`AssistantMessage` 的操作栏要识别“消息里是否有 `milkpaper` 块”。有则:
- 隐藏“贴回纸面”(否则会把 DSL 原文贴到页面);
- “存卡片”改为“存试卷源”或隐藏;
- “预览”打开 `Paper` 目标,而不是 Markdown。

### 7.3 Composer 与 Slash

- `Composer` 增加 `+` 按钮(回形针旁),打开 `MilkStudioSheet`。
- `MilkStudioSheet` 选项:
  - 出试卷 → 打开 `PaperSetupSheet`;
  - 画示意图 → 设置草稿 `请画一张示意图:` 并聚焦输入框;
  - 函数图像 → 复用现有 `FunctionGraphPanel` 或提示“用 /函数图”;
  - 生成文档 → 设置草稿 `请生成一份结构化的 Markdown 文档:`。
- Slash 建议列表追加:
  - `/试卷` → 打开 `PaperSetupSheet`;
  - `/示意图` → 设置草稿 `请画一张示意图:`;
  - `/函数图` → 提示打开工具栏函数图像面板(如果已有入口)。
- `PaperSetupSheet` 组装参数后调用 `agent.setDraftText(prompt)` + `agent.send()`(或 `sendWithIntent`);不需要新 controller 方法。

### 7.4 Controller 与会话

- **不改** `UiMessage` / `AgentMessage` schema;块在 `text` 里。
- **不改** `AgentController` 的渲染职责;视觉动作在 UI/`app` 服务。
- 会话重新打开:`MarkdownLite.parse` 重新识别块;示意图按 hash 重新渲染(缓存命中则秒开)。
- 消息编辑/撤回:沿用现有逻辑;块随文本一起截断。
- 会话摘要:摘要模型只读文本,可能读到 DSL;建议在摘要输入前剥离 `milkdiagram`/`milkpaper` 内容,只保留标题,避免 token 浪费(Phase 2)。

### 7.5 提示词接入点

- `Intents.BASE_SYSTEM`:增加“视觉创作”总则(短)。
- `PromptEngine.systemPrompt(spec, skills, tools)`:当 `insert_diagram` 可用时,追加示意图规则与技能目录。
- `BuiltinSkills`:新增 `diagram_authoring`、`exam_authoring`;保持只读、不可覆盖。
- `Intents.Id`:可新增 `EXAM` 仅用于 slash/系统提示,不加入框选意图条;若不想改枚举,用普通文本 + `milkpaper` 契约即可。**建议首版不加枚举**,减少迁移。

### 7.6 设置

在 `AgentSettings` 增加“创作”区:

- 示意图风格(print/ink)、默认宽度;
- 试卷默认纸型、默认版本、自动配图;
- 清空生成资产缓存(示意图 PNG/sidecar、试卷 PDF);
- 图像生成插画(后期,独立 Provider)。

---

## 8. 工程落点

### 8.1 新增/修改文件

| 路径 | 动作 | 说明 |
|---|---|---|
| `agent/src/main/kotlin/com/milknote/agent/VisualSpec.kt` | 新增 | `milkdiagram`/`milkpaper` 常量、块属性解析辅助、`DiagramInsertRequest` |
| `agent/src/main/kotlin/com/milknote/agent/MiniSvgSanitizer.kt` | 新增 | 安全子集校验/归一化(纯 Kotlin) |
| `agent/src/main/kotlin/com/milknote/agent/BuiltinTools.kt` | 修改 | 注册 `insert_diagram`;工具数 11 → 12 |
| `agent/src/main/kotlin/com/milknote/agent/BuiltinSkills.kt` | 修改 | 新增 `diagram_authoring`、`exam_authoring` |
| `agent/src/main/kotlin/com/milknote/agent/Intents.kt` | 修改 | 系统提示增加视觉创作规则 |
| `agent/src/main/kotlin/com/milknote/agent/Ports.kt` | 修改 | `insertDiagram` 端口 |
| `app/src/main/kotlin/com/milknote/app/diagram/MiniSvgRenderer.kt` | 新增 | Canvas 渲染 |
| `app/src/main/kotlin/com/milknote/app/diagram/DiagramAsset.kt` | 新增 | 内容寻址 PNG + sidecar |
| `app/src/main/kotlin/com/milknote/app/paper/PaperDsl.kt` | 新增 | 数据模型 |
| `app/src/main/kotlin/com/milknote/app/paper/PaperDslParser.kt` | 新增 | 行解析 + issue |
| `app/src/main/kotlin/com/milknote/app/paper/PaperLint.kt` | 新增 | 校验 |
| `app/src/main/kotlin/com/milknote/app/paper/PaperHtmlBuilder.kt` | 新增 | HTML/CSS |
| `app/src/main/kotlin/com/milknote/app/paper/PaperPrinter.kt` | 新增 | WebView → PDF |
| `app/src/main/kotlin/com/milknote/app/paper/PdfPageWriter.kt` | 新增 | PDF → 页面(从 DocumentImporter 抽) |
| `app/src/main/kotlin/com/milknote/app/ui/agent/MarkdownLite.kt` | 修改 | 新块 + 围栏识别 |
| `app/src/main/kotlin/com/milknote/app/ui/agent/MilkMarkdownView.kt` | 修改 | `DiagramCard` / `PaperCard` |
| `app/src/main/kotlin/com/milknote/app/ui/agent/AgentDrawer.kt` | 修改 | `+ 创作`、Sheet、卡片回调 |
| `app/src/main/kotlin/com/milknote/app/ui/agent/AgentFloatingPreview.kt` | 修改 | `Paper` 预览目标 |
| `app/src/main/kotlin/com/milknote/app/agent/AgentBridge.kt` | 修改 | `insertDiagram` 实现、PDF 页写入辅助 |
| `app/src/main/kotlin/com/milknote/app/ui/writer/WriterViewModel.kt` | 修改 | 端口实现、缩略图/页结构刷新 |
| `app/src/main/kotlin/com/milknote/app/ui/bookshelf/DocumentImporter.kt` | 修改 | 抽公共 `PdfPageWriter`;支持本地 File |
| `app/src/main/kotlin/com/milknote/app/ui/settings/AgentSettings.kt` | 修改 | 创作设置区 |
| `README.md` | 修改 | 文档链接 |
| `docs/AGENT-BACKEND.md` | 修改 | 关联新文档 |

### 8.2 端口变更

```kotlin
// agent/Ports.kt
data class DiagramInsertRequest(
    val svg: String,
    val title: String? = null,
    val style: String = "print",
    val xPx: Float? = null,
    val yPx: Float? = null,
    val widthPx: Float? = null,
)

interface NotebookWorkspacePort {
    // 现有方法...
    suspend fun insertDiagram(page: PageRef, request: DiagramInsertRequest): String? = null
}
```

默认实现返回 `null`,保持旧测试 Fake 兼容(与 `insertFunctionGraph` 同款策略);装配层必须实现真正渲染/插入。

### 8.3 复用重构

1. **插入公共方法**:从 `WriterViewModel.insertFunctionGraphInternal` 抽出:
   - 渲染 PNG;
   - `savePng` 到 `images/`;
   - 计算宽高/位置;
   - 当前页/分屏/离屏三条路径插入 `ImageElement`;
   - 刷新缩略图。
   函数图与示意图共用,只是渲染器不同。
2. **PDF 页写入公共方法**:从 `DocumentImporter.importWithRenderer` 抽出 `PdfPageWriter`;新笔记本导入与当前笔记本追加共用。
3. **预览目标**:`AgentFloatingPreviewDialog` 增加 `Paper` 分支;已有 `Document` 分支可先复用。

### 8.4 依赖

- 不新增第三方依赖。
- SVG 路径解析用 `androidx.core.graphics.PathParser`(已在 `core-ktx`)。
- XML 解析用 JDK `javax.xml.parsers`(Android 可用;`:agent` JVM 测试可用)。
- PDF 用 `android.graphics.pdf.PdfRenderer` / `PdfDocument`(系统)。
- 打印用 `android.print.PrintDocumentAdapter`(系统)。

### 8.5 构建与测试

```bash
./gradlew :agent:test
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
# 仪器测试(真机/模拟器)
./gradlew :app:connectedDebugAndroidTest
```

Windows 用 `gradlew.bat`。设备测试覆盖:SVG 渲染、插入/撤销、PDF 打印页数、追加页、教师版可见性。

---

## 9. 分期计划

### Phase 1:示意图闭环(1.5–2 周)

**交付**

1. `milkdiagram` 块解析 + `MiniSvgSanitizer` + 单元测试。
2. `MiniSvgRenderer` + `DiagramAsset`(PNG + sidecar)。
3. `NotebookWorkspacePort.insertDiagram` + WriterViewModel/AgentBridge 实现。
4. `DiagramCard`(预览/插入当前页/复制/查看源/错误态)。
5. Composer `+ 创作 → 画示意图`;系统提示与 `diagram_authoring` 技能。
6. 验收:框选/对话生成受力图 → 卡片预览 → 插入当前页 → 撤销。

**明确不做**:几何/电路模板、试卷、图像生成。

### Phase 2:高频图模板与工具(2 周)

1. `insert_diagram` 工具(用户明确“画到纸上”)。
2. 几何/统计/受力模板 + 渲染器。
3. 示意图风格切换、自动找位、重新生成基于 sidecar。
4. 错误修复回路(最多 2 次)。
5. 测试:模板几何、文本越界、箭头方向。

### Phase 3:试卷闭环(2.5–3 周)

1. `milkpaper` DSL + parser + lint + 测试。
2. `PaperHtmlBuilder` + KaTeX + WebView 打印 PDF。
3. `PdfPageWriter` + 当前笔记本追加页 + 新练习册导入 + 回滚。
4. `PaperCard` + `PaperSetupSheet` + 逐页预览 + 学生/教师版。
5. 导出/打印/撤销插入。
6. 验收:60 分钟 100 分物理卷,4 页,总分/答案/图注正确,插入后可写。

### Phase 4:扩展与打磨(1–2 周)

- 电路/流程图/化学式模板;
- 出卷蓝图(先知识点分布,再出题)、难度校准、历史去重;
- 页码/页眉页脚、答题卡;
- 可选图像生成插画(独立 Provider,默认关);
- 性能与缓存优化。

总计约 6–8 周(一名熟悉代码库的 Android 开发)。

---

## 10. 验收用例

| # | 场景 | 判定 |
|---|---|---|
| V1 | 框选斜面题,说“画受力分析图,标出 N/G/f” | 卡片出图;N 垂直斜面、G 竖直向下、f 沿斜面;文字不重叠 |
| V2 | 点“插入当前页” | 图出现在页面空白处;可选中/删除;撤销后消失 |
| V3 | 说“把 F 改成和斜面成 30°,重画” | 基于 sidecar 重绘;旧图不自动删除,新图可插入 |
| V4 | “出一份 60 分钟 100 分物理卷,含答案” | 试卷卡页数/总分/题号正确;lint 通过 |
| V5 | 点“插入当前笔记本” | 新建 N 页;页序在当前页后;每页整页图;可手写作答 |
| V6 | 导出教师版 PDF | 含答案解析;学生版不含 |
| V7 | 断网后打开旧会话 | 示意图/试卷卡片仍能渲染(资产已缓存) |
| V8 | 坏 SVG(含 script/foreignObject) | 卡片报错;不插入;页面无变化 |
| V9 | 试卷总分写成 90 但题目合计 100 | lint 报错;插入禁用;“让 AI 修复”可重生成 |
| V10 | 插入过程中杀进程 | 不出现半成品页;重开笔记页序正常 |

性能:V1 预览 <300ms;V5 每页 <2s;生成期间手写不掉帧。

---

## 11. 风险与对策

| 风险 | 影响 | 对策 |
|---|---|---|
| 模型 SVG 质量不稳 | 图丑/文字越界 | 安全子集 + 示例技能 + 文本测量 + 自动修复 + 高频模板 |
| 模型不遵守块协议 | 卡片不出现 | 提示词明确 + 解析容错 + 坏块降级 Markdown + “让 AI 修正” |
| WebView 打印在个别设备失败 | 试卷无法落纸 | 功能开关 + 重试 + 导出 Markdown/图片回退;Phase 3 评估原生排版 |
| 试卷太长导致 token 爆炸 | 生成慢/贵 | 限制 16 页/题量;先蓝图后出题;历史只带摘要 |
| 中文字体不一致 | 排版不统一 | 统一 serif/sans 栈;必要时 vendor 子集字体(后续) |
| 页面插入不可撤销 | 误插 | 插入前确认;失败回滚;提供“撤销本次插入”删页 |
| 资产膨胀 | 存储变大 | 内容 hash 去重;清理未引用资产;设置页清缓存 |
| 安全 | XSS/XXE/外部请求 | SVG 白名单 + 禁脚本/外链 + HTML 转义 + WebView 禁网 |
| 出卷内容超纲/重复 | 质量差 | 范围显式 + 知识点/难度 lint + 历史去重 + 用户预览确认 |

---

## 12. 开放决策

| # | 决策 | 建议 |
|---|---|---|
| D1 | 通用示意图主路径:受控 SVG vs 图像生成 | **受控 SVG + 本地渲染**;图像生成只做插画 |
| D2 | 试卷落纸:整页图片 vs 可编辑文字卡 | **整页图片 + 新页**;快、稳、可手写 |
| D3 | 入口:Composer `+ 创作` + 消息卡 vs 新增“创作”tab | **先 Composer + 卡片**;历史多了再加 tab |
| D4 | 试卷 DSL:Markdown 超集 vs JSON | **Markdown 超集**;避免 LaTeX 双重转义,流式可读 |
| D5 | 试卷排版:WebView 打印 vs 原生 Canvas | **WebView 打印**;失败再考虑原生回退 |
| D6 | 示意图是否图元化 | **本期不做**;PNG + sidecar,后续评估 |

---

## 13. 附录

### A. 示意图 SVG 示例(几何)

```svg
<svg viewBox="0 0 640 400" xmlns="http://www.w3.org/2000/svg">
  <polygon points="80,320 560,320 560,120" fill="none" stroke="#1F2328" stroke-width="2.5"/>
  <path d="M 560 280 L 520 280 L 520 320" fill="none" stroke="#1F2328" stroke-width="2"/>
  <text x="300" y="355" font-size="22" text-anchor="middle">a</text>
  <text x="585" y="230" font-size="22">b</text>
  <text x="300" y="205" font-size="22" text-anchor="middle">c</text>
</svg>
```

### B. 试卷 DSL 示例(完整最小卷)

````markdown
```milkpaper title="一次函数小测" subject="数学" duration="30" total="20" paper="A4" edition="student"
## 一、选择题（每题 4 分，共 8 分）
### 1. [选择][4分] 一次函数 y=2x+1 的图像不经过（ ）
A. 第一象限
B. 第二象限
C. 第三象限
D. 第四象限
::: answer
B
:::
::: analysis
k>0,b>0,图像经过第一、二、三象限。
:::

## 二、解答题（每题 12 分，共 12 分）
### 2. [解答][12分] 已知一次函数经过点 (1,3) 与 (3,7),求解析式。
::: answer
y=2x+1
:::
::: analysis
设 y=kx+b,代入两点解得 k=2,b=1。
:::
```
````

### C. sidecar schema

```json
{
  "version": 1,
  "kind": "diagram",
  "title": "斜面上的物块",
  "style": "print",
  "svg": "<svg ...>...</svg>",
  "sourcePrompt": "画一个斜面上的受力分析图",
  "renderer": "milk-minisvg/1",
  "widthPx": 1600,
  "heightPx": 1050,
  "createdAt": 1760000000000
}
```

### D. 试卷 CSS 骨架

```css
@page { size: A4; margin: 14mm 16mm; }
* { box-sizing: border-box; }
body {
  margin: 0; color: #111; background: #fff;
  font-family: "Noto Serif SC", "Source Han Serif SC", "Songti SC", serif;
  font-size: 10.5pt; line-height: 1.65;
}
.paper-head { text-align: center; margin-bottom: 6mm; }
.paper-head h1 { font-size: 18pt; margin: 0 0 2mm; letter-spacing: 0.02em; }
.paper-meta {
  display: flex; justify-content: space-between;
  border-bottom: 1px solid #222; padding: 2mm 0; font-size: 10pt;
}
.section { margin-top: 6mm; }
.section h2 { font-size: 12pt; margin: 0 0 3mm; }
.question { break-inside: avoid; margin: 0 0 4mm; }
.stem { text-align: justify; overflow-wrap: anywhere; }
.qno { font-weight: 700; margin-right: 4px; }
.options { list-style: none; padding: 0; margin: 1.5mm 0 0 6mm; display: grid; grid-template-columns: 1fr 1fr; gap: 1mm 8mm; }
.options.long { grid-template-columns: 1fr; }
figure { margin: 2mm auto; text-align: center; break-inside: avoid; }
figure svg { max-width: 100%; height: auto; }
figcaption { font-size: 9pt; color: #555; margin-top: 1mm; }
.answer-line { border-bottom: 1px solid #bbb; height: 8mm; }
.teacher-only { display: none; }
body.teacher .teacher-only {
  display: block; background: #f6f6f3; border-left: 3px solid #999;
  padding: 2mm 3mm; margin-top: 2mm; font-size: 9.5pt;
}
.pagebreak { break-after: page; }
```

### E. 提示词片段

**系统提示(示意图片段)**

```
【视觉创作】
- 用户要“先看看图/可调整的示意图”时,输出 ```milkdiagram 块,不要直接改纸。
- 用户明确说“画到这一页/插到纸上”时,才调用 insert_diagram。
- 画图前如需完整规范,先 read_skill('diagram_authoring')。
- 图中文字用简体中文与 Unicode 数学符号;禁止脚本、外部图片、foreignObject、style。
```

**系统提示(试卷片段)**

```
【出卷】
- 用户要“出一份完整试卷/练习卷”时,输出 ```milkpaper 块,不要直接调用插入工具。
- 试卷先给用户预览;插入/导出由用户点击卡片按钮完成。
- 总分、题号、答案必须自洽;数值题优先用 calculate 验算。
- 配图用 ```milkdiagram 或受控 SVG;不要引用外部图片。
- 学生版不输出答案;教师版输出答案与解析。
```

---

*本文档对应 AI 面板“示意图 + 出卷”升级;实现中与真机/模型实测不符处随改随记。Phase 1 完成后升版 A1。*
