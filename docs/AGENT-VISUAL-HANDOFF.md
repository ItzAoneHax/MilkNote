# 交接:Agent 视觉创作能力(Phase 1)

> **交接对象**:下一个实现 Agent
> **当前状态**:工程文档已完成,**没有任何代码改动**;本仓库工作区应保持干净(除新增文档/README 链接外)。
> **主文档**:[AGENT-VISUAL.md](./AGENT-VISUAL.md) —— 先完整读它,再读本文件。
> **任务范围**:只做 Phase 1(示意图闭环),不要一次做完试卷/模板/图像生成。

---

## 1. 你的任务

实现 `docs/AGENT-VISUAL.md` 的 **Phase 1:示意图闭环**:

1. `milkdiagram` 块能被解析、校验、渲染成预览卡;
2. 用户点“插入当前页”后,页面出现一张高清透明 PNG,可撤销;
3. 不支持/非法 SVG 不落纸,给可读错误;
4. 端到端验收:框选或对话生成“斜面上的受力分析图”→ 卡片预览 → 插入 → 撤销。

**不要做**:试卷、几何/电路模板、图像生成、页面模型改造、跨应用截图。

---

## 2. 先读这些

按顺序:

1. `docs/AGENT-VISUAL.md`
   - §2 现状与约束
   - §5 示意图管线(重点)
   - §7 Agent 与 UI 集成
   - §8 工程落点
   - §9 Phase 1
   - §10 验收 V1/V2/V3/V8
2. 现有实现:
   - `agent/src/main/kotlin/com/milknote/agent/BuiltinTools.kt`(工具注册/`ToolSpec`/`ToolContext`)
   - `agent/src/main/kotlin/com/milknote/agent/BuiltinSkills.kt`(只读内置技能)
   - `agent/src/main/kotlin/com/milknote/agent/Intents.kt`(系统提示拼接)
   - `agent/src/main/kotlin/com/milknote/agent/Ports.kt`(`NotebookWorkspacePort`)
   - `app/src/main/kotlin/com/milknote/app/agent/AgentBridge.kt`(`insertFunctionGraph` 的现成链路)
   - `app/src/main/kotlin/com/milknote/app/ui/writer/WriterViewModel.kt`(`insertFunctionGraphInternal`、`editOffscreenPage`)
   - `app/src/main/kotlin/com/milknote/app/graph/FunctionGraphRenderer.kt`(Canvas 渲染范式/资产管理)
   - `app/src/main/kotlin/com/milknote/app/ui/agent/MarkdownLite.kt`(块解析/围栏)
   - `app/src/main/kotlin/com/milknote/app/ui/agent/MilkMarkdownView.kt`(卡片渲染)
   - `app/src/main/kotlin/com/milknote/app/ui/agent/AgentDrawer.kt`(Composer/消息操作栏)
   - `app/src/main/kotlin/com/milknote/app/ui/agent/AgentFloatingPreview.kt`(预览目标)
3. 测试范式:
   - `agent/src/test/kotlin/com/milknote/agent/AgentUnitTests.kt`
   - `agent/src/test/kotlin/com/milknote/agent/FunctionGraphTest.kt`
   - `app/src/test/kotlin/com/milknote/app/ui/agent/MarkdownLiteTest.kt`

---

## 3. 当前代码事实(避免走弯路)

- `:agent` 不依赖 `note-domain` / `ink-engine`;页面操作全部经 `NotebookWorkspacePort`。
- 现有“函数图插入”已经完整跑通:渲染 PNG → 存 `images/` → 生成 `ImageElement` → 当前页/分屏/离屏三条路径 → 撤销栈。**优先抽公共方法,不要复制一套。**
- `MarkdownLite.Block` 是 `sealed interface`;新增 `Diagram` 块后,`MilkMarkdownView` 的 `when` 必须穷尽处理。
- `AssistantMessage` 的操作栏有“贴回纸面/预览/存卡片/复制”;含 `milkpaper` 的消息要隐藏“贴回纸面”。Phase 1 只涉及 `milkdiagram`,可先不动,但别把 SVG 原文贴到页面。
- UI 顶栏是 `AI | Markdown | 关联` 三段;Phase 1 不加新 tab,入口放 Composer 的 `+ 创作`。
- 预览已有 `AgentPreviewTarget.Image(bytes)`;示意图直接复用。
- 构建:**不新增第三方依赖**;SVG 路径解析用 `androidx.core.graphics.PathParser`(已存在)。
- 资产写入笔记本目录,随 `.milk` 备份;不要写到应用全局目录。
- 生成/渲染不要占主线程;WebView/Compose 相关才回 Main。

---

## 4. 实现顺序(建议)

1. **协议与块**
   - `MarkdownLite` 识别 ` ```milkdiagram `;新增 `Block.Diagram(svg, title, style, caption)`。
   - 未闭合围栏降级为代码块,不渲染。
2. **校验器**
   - `agent/.../MiniSvgSanitizer.kt`:安全 XML 解析 + 白名单 + 上限 + 归一化 + 行号错误。
   - 纯 JVM 测试:合法图、`script`、`foreignObject`、外部实体、超深嵌套、超大文件、`url(...)`。
3. **渲染器**
   - `app/.../diagram/MiniSvgRenderer.kt`:viewBox/transform/path/基本形状/text/虚线/内置箭头。
   - 输出透明 PNG;文本越界给 warning。
4. **资产**
   - `DiagramAsset`:内容 hash 命名 `diagram_<hash>.png`;写 `.diagram.json` sidecar。
5. **端口与插入**
   - `Ports.kt` 增加 `insertDiagram(page, DiagramInsertRequest)` 默认 `null`。
   - `AgentBridge` / `AppNotebookWorkspacePort` / `WriterViewModel` 实现;抽公共插图方法。
   - 当前页走 `controller.addImageElement`;离屏页走 `editOffscreenPage`;刷新缩略图。
6. **卡片**
   - `MilkMarkdownView` 增加 `DiagramCard`:预览/插入当前页/复制/查看源/错误态。
   - 渲染用 `produceState` + hash 缓存,不在重组时重复渲染。
7. **入口与提示词**
   - `AgentDrawer` Composer 增加 `+ 创作` 弹层(先只放“画示意图”,其余置灰或后续)。
   - `BuiltinSkills` 增加 `diagram_authoring`(只读,含 5 类示例与自检)。
   - `Intents.systemPrompt` 增加“先预览、明确要求才落纸”的规则。
8. **测试与验收**
   - 单元测试 + 真机/模拟器手动验收;跑构建。

---

## 5. 必须遵守

- **不新增依赖**;不引入 Mermaid/TikZ/第三方 SVG 库。
- **不改** `UiMessage` / `AgentMessage` schema;块原文放 `text`。
- **不改** 页面模型(`ImageElement`/`PageSpec`)。
- **不把** SVG 原文直接贴到页面;必须渲染成 PNG。
- **不静默失败**:校验/渲染/插入失败都要有可读提示。
- **不碰**无关的笔迹/渲染代码;保持工作区只含本任务改动。
- 代码风格跟随现有文件:注释只解释“为什么/契约”,不写流水账;中文文案与现有 UI 一致。
- 新增测试只在现有测试框架内;不创建报告/脚手架文件。

---

## 6. 验收

手动:

1. 框选一页斜面题,输入“画一个斜面上的物块受力分析图,N 垂直斜面,G 竖直向下,f 沿斜面向上”。
2. 面板出现示意图卡;图清晰、透明底、中文/符号不重叠。
3. 点“插入当前页”:图出现在空白处;可选中/删除;撤销后消失。
4. 输入含 `<script>` 的坏 SVG:卡片报错,页面无变化。
5. 断网后重开会话:卡片仍能渲染(缓存命中)。

命令:

```bash
./gradlew :agent:test
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Windows 用 `gradlew.bat`。若跑仪器测试:

```bash
./gradlew :app:connectedDebugAndroidTest
```

完成后报告:改了哪些文件、测试结果、手动验收截图/描述、未完成项。

---

## 7. 建议技能

- `mobile-app-building:android-app-building` —— Android 构建、APK、真机验证。
- `superpowers:test-driven-development` —— 校验器/解析器先写测试。
- `superpowers:verification-before-completion` —— 完成前跑构建与验收,不口头宣称。
- `mobile-app-building:app-ui-theme` —— `DiagramCard`/创作弹层的视觉一致性。

---

## 8. 可直接粘贴给下一个 Agent 的提示词

```text
你在 MilkNote(Android 手写笔记 App,Kotlin/Compose,模块 :app/:agent/:ink-engine/:note-domain)里实现“AI 面板示意图能力”的 Phase 1。

先读:
- docs/AGENT-VISUAL.md(主设计;重点 §2/§5/§7/§8/§9/§10)
- docs/AGENT-VISUAL-HANDOFF.md(本交接)
- agent/src/main/kotlin/com/milknote/agent/BuiltinTools.kt
- agent/src/main/kotlin/com/milknote/agent/BuiltinSkills.kt
- agent/src/main/kotlin/com/milknote/agent/Intents.kt
- agent/src/main/kotlin/com/milknote/agent/Ports.kt
- app/src/main/kotlin/com/milknote/app/agent/AgentBridge.kt
- app/src/main/kotlin/com/milknote/app/ui/writer/WriterViewModel.kt(insertFunctionGraphInternal)
- app/src/main/kotlin/com/milknote/app/graph/FunctionGraphRenderer.kt
- app/src/main/kotlin/com/milknote/app/ui/agent/MarkdownLite.kt
- app/src/main/kotlin/com/milknote/app/ui/agent/MilkMarkdownView.kt
- app/src/main/kotlin/com/milknote/app/ui/agent/AgentDrawer.kt

任务(只做这些):
1. MarkdownLite 识别 ```milkdiagram 块,新增 Block.Diagram。
2. 在 :agent 增加 MiniSvgSanitizer(安全 XML 解析、元素/属性白名单、尺寸/元素数/文本上限、viewBox 必填、内置 #arrow,输出错误行号),配 JVM 单测。
3. 在 app/diagram 增加 MiniSvgRenderer(Canvas:viewBox/transform/path/line/polyline/polygon/rect/circle/ellipse/text/虚线/箭头;透明 PNG;文本越界 warning)。
4. 增加 DiagramAsset:内容 hash 命名 images/diagram_<hash>.png + <hash>.diagram.json sidecar。
5. Ports.kt 增加 insertDiagram(page, DiagramInsertRequest) 默认 null;AgentBridge/WriterViewModel 实现,复用 insertFunctionGraph 的“渲染→存图→ImageElement→撤销栈”链路,抽出公共方法。
6. MilkMarkdownView 增加 DiagramCard:预览/插入当前页/复制/查看源/错误态;用 produceState + hash 缓存。
7. AgentDrawer Composer 增加“+ 创作”入口(先只做“画示意图”)。
8. BuiltinSkills 增加只读 diagram_authoring(规范+5 类示例+自检);Intents.systemPrompt 增加“先预览,明确要求才落纸”。
9. 测试并跑 ./gradlew :agent:test :app:testDebugUnitTest :app:assembleDebug(Windows 用 gradlew.bat)。

约束:
- 不新增第三方依赖;不改 UiMessage/AgentMessage schema;不改页面模型;不把 SVG 原文贴到页面;失败必须可读提示;不碰无关代码。
- 先只做示意图,不做试卷/模板/图像生成。
- 完成后报告改动文件、测试结果、手动验收、未完成项。
```

---

*本交接只覆盖 Phase 1;试卷与模板见 `AGENT-VISUAL.md` §6/§9,等 Phase 1 验收后再开。*
