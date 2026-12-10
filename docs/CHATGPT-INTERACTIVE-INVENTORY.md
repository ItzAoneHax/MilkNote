# ChatGPT 互动教学内容巡检清单

> 巡检时间：2026-12-10
> 巡检工具：Kimi Code 内置浏览器 `kimi.browser/1.0.0`
> 巡检对象：ChatGPT 已登录会话（AoneHax / Plus）
> 截图目录：`design-review/chatgpt-inventory/`
> 用途：为 MilkNote「AI 课程与交互内容 Phase 2」确定块类型、交互模板与缺口。

## 0. 方法与限制

- 先完成工具自检：`browser.get_state`、`browser.create_tab`、`tab.navigate` 均真实返回；`example.com` 正常加载；代理 `127.0.0.1:7890` 下 `chatgpt.com` 返回 200。工具注入未退化为 echo。
- 每个会话使用 `browser.get_state` → `page.text.snapshot`（document，24k 字符）→ `page.elements.snapshot` → `page.visual.snapshot` / `page.visual.scroll`。长会话通过滚动与 Ctrl+F 定位组件。
- **DOM 限制**：会话页的 `page.elements.snapshot` 会被 KaTeX 生成文本中的未配对代理字符（U+D835）打断，返回 `INTERNAL_ERROR: Cannot encode string value containing an unpaired surrogate`。因此组件角色主要依据可点击行为、可读文本与截图判定；能确认的 ARIA 角色会写明，不能确认的标为「未暴露」。
- 截图由内置浏览器视觉快照落盘，尺寸为 929×1019；只作为形态证据，不代表完整长图。
- 未读到的会话不会猜测内容，统一写「未读取 + 原因」。

---

## 1. 概率论与数理统计 /「求二维分布密度函数」

| 对话 | 消息位置 | 组件名 | DOM 角色/控件 | 绘制技术 | 状态模型 | 截图路径 | MilkNote 对应块 |
|---|---|---|---|---|---|---|---|
| 求二维分布密度函数 | 第 1 条回答，「三、求联合分布函数」后 | 交互式分布函数区域演示 | 5 个标签页（情况 1–5，选中项为胶囊底；accessibility tree 未暴露 tab 角色），下方为图形区与公式 | 内联矢量图：坐标系、三角形、蓝色多边形填充、橙色虚线边界、端点/交点圆点、图例；公式为 KaTeX | `selectedCase: 1..5`；切换后填充区域、`(x,y)` 点位置、`F(x,y)` 同步变化 | `design-review/chatgpt-inventory/probability-2d-region-tabs.png` | `milkinteractive`（新增 `region_tabs` 模板，P1）；图形能力由 `milkplot` 的区域填充/参考线/点标注覆盖 |
| 求二维分布密度函数 | 第 3 条回答，第 10 题解析后 | D 选项函数图像 | 静态图，无控件 | 内联矢量图：坐标轴、x=1/2 端点、x≤1 绿色区域、1<x≤2 红色负值区域、「出现负值，不合法」红色标注 | 无状态 | `design-review/chatgpt-inventory/probability-2d-answer-grid.png` | `milkplot`：负值区间填充 + 标注 + 端点 |
| 求二维分布密度函数 | 末条回答 | 全部 10 道题答案汇总 | 2×5 网格卡片，无交互 | DOM 卡片（非 SVG）；题号 + 绿色选项字母 | 无状态（结果快照） | `design-review/chatgpt-inventory/probability-2d-answer-grid.png` | `milkstats` 逐题网格；`milkquiz` 提交后的结果网格 |

补充：本对话还有「答案速查」表格、分布律表格、解题过程长文；无滑块、步进器、开关。

---

## 2. 概率论与数理统计 /「习题答案解析」

| 对话 | 消息位置 | 组件名 | DOM 角色/控件 | 绘制技术 | 状态模型 | 截图路径 | MilkNote 对应块 |
|---|---|---|---|---|---|---|---|
| 习题答案解析 | 第 1 条回答，第 1 题（2）后 | 密度函数与分布函数图像 | 静态双面板，无控件 | 内联图：上panel 蓝色 `f(x)` 对称尖峰曲线；下panel 绿色 `F(x)` S 曲线；虚线 `y=1`/`y=0.5`；`(0,0.5)` 点；x 轴刻度 | 无状态 | `design-review/chatgpt-inventory/probability-density-cdf-panels.png` | `milkplot` 多曲线/多面板 + 参考线 + 点标注 |
| 习题答案解析 | 第 3 题（2）后 | 正态分布区间图 | 静态图，无控件 | 内联图：蓝色钟形曲线、60–84 蓝色区间填充、`μ=72` 虚线、36–108 刻度、`68.26%` 标注、虚线边界 | 无状态 | `design-review/chatgpt-inventory/probability-normal-shaded.png` | `milkplot` `type="density"` + `shade` + 标注 |
| 习题答案解析 | 第 4 题后 | 二项分布概率图 | 静态横向条形图，无控件 | DOM/内联图：`X=0..4` 横向条，0/1 蓝色、2/3/4 绿色；右侧百分比；底部说明「绿色部分表示至少有两台设备需要维修的概率」 | 无状态 | `design-review/chatgpt-inventory/probability-binomial-bars.png` | `milkchart type="bar"` + 按阈值分组着色 + annotation |
| 习题答案解析 | 分布律表后 | 概率分布图 | 静态竖向柱图，无控件 | 内联图：竖向柱、0.4/0.6 参考虚线、纵轴 `P(X=x)` | 无状态 | `design-review/chatgpt-inventory/probability-distribution-bars.png` | `milkchart type="bar"` + reference 线 |
| 习题答案解析 | 「本节核心公式速记」 | 密度函数 ⇄ 分布函数推导链 | 静态双色卡 + 箭头，无控件 | HTML/SVG：蓝色圆角框 `f(x)`、绿色圆角框 `F(x)`；蓝色「积分」右箭头、绿色「求导」左箭头；下方 KaTeX 公式 | 无状态 | `design-review/chatgpt-inventory/probability-density-distribution-flow.png` | `milkcards`（tone=accent/success）+ `milkderivation`（⇕ 链） |

补充：本对话还有「红色阴影为成绩达到 90 分以上的概率」等文字说明，未单独截图；现场确认均是无控件的区间填充图。

---

## 3. 离散数学 /「生成互动教学课程」（基线）

| 对话 | 消息位置 | 组件名 | DOM 角色/控件 | 绘制技术 | 状态模型 | 截图路径 | MilkNote 对应块 |
|---|---|---|---|---|---|---|---|
| 生成互动教学课程 | 第 10 讲「一、1.3 阶段学情分析」 | 成绩卡（原始 / 修正） | 两张并排卡片，无控件 | DOM 卡片：左侧中性「原始试卷成绩 70 分 / 答对 7/10 题」，右侧绿色「修正后参考成绩 80 分 / 第 7 题争议性失分补回」 | 无状态（结果快照） | `design-review/chatgpt-inventory/discrete-score-trend.png` | `milkstats` 大分数卡 + 较上次变化 |
| 生成互动教学课程 | 同段 | 历次成绩趋势 | 静态折线图，无控件 | 内联图：6 次成绩折线 + 圆点；60/70/80/90/100 虚线网格；旋转 x 标签（基础模拟…1.3 修正） | 无状态 | `design-review/chatgpt-inventory/discrete-score-trend.png` | `milkstats` 趋势；`milkchart type="line" source="quizHistory"` |
| 生成互动教学课程 | 同段 | 模块掌握表 | 8 行表格，无控件 | DOM 表格：知识模块 × 掌握情况（良好 / 仍需强化） | 无状态 | `design-review/chatgpt-inventory/discrete-score-trend.png` | `milkstats` 模块正确率 / 薄弱点对比 |
| 生成互动教学课程 | 第 10 讲「十、第一章学习进度」 | 课程进度卡 | 静态卡 + 进度条 + 4 条 checklist，无控件 | DOM/SVG：大号绿色 `100%`、`10/10 份课件已完成讲解`、满格绿色进度条、绿色勾选圆点；1.1–1.4.1 状态 | 进度由完成数/总数推导；逐讲状态来自课程数据 | `design-review/chatgpt-inventory/discrete-lesson-progress.png` | `milklesson`：进度、逐讲状态、门控 |
| 生成互动教学课程 | 「九、第 10 讲互动通关测试」 | 8 题内联测验 | 表单：作答进度 `0/8`、每题「第 N 题 · 模块 · 12.5 分」、A–D 单选 radio；提交后判分 | DOM 表单 + 进度条 | `answers: Map<题号, 选项>`、`submitted`、`score`；进度 = 已答/总题数 | `design-review/chatgpt-inventory/discrete-quiz-inline.png` | `milkquiz v2`：整卷提交、模块标签、通过线 |
| 生成互动教学课程 | 「第一章期末综合模拟卷」 | 20 题分页考试 | 表单：`1/20`、上一题/下一题、交卷并自动评分 `(0/20)`、清除本题答案、A–D 单选 | DOM 表单；题号导航 | `currentIndex`、`answers`、`submitted`；提交按钮在未答完时置灰 | `design-review/chatgpt-inventory/discrete-exam-widget.png` | `milkquiz v2` `mode="exam"`（分页/题号跳转为待补细节） |
| 生成互动教学课程 | 「课件例题 3：砝码称重」 | 所有重量的可称量情况 | 24 个可点击格（1–24），三态：灰=不可称量、浅蓝=1 种、深蓝=2 种；选中项绿色描边；图例；点击后上方显示「方案 1/2…」 | DOM grid + 状态 | `selectedWeight`、`solutionsByWeight`；点击切换选中与方案列表 | `design-review/chatgpt-inventory/discrete-weight-grid.png` | `milkinteractive`（新增 `weight_grid` 模板，P1）；也可由 `milkchart` 网格近似 |
| 生成互动教学课程 | 「十、第一章学习进度」末 | 开始第一章综合考试 | 单个 CTA 按钮 | DOM 按钮 | 静态（点击后生成考试） | 未单独截图（与 `discrete-lesson-progress.png` 同区域） | `milklesson` `::: gate` 的按钮与禁用态 |

补充：还有「多项式乘法与选取方案的对应关系」表格、绿色区域说明、成绩趋势列表；无滑块/步进器/开关。

---

## 4. 离散数学 /「图论题解答」

| 对话 | 消息位置 | 组件名 | DOM 角色/控件 | 绘制技术 | 状态模型 | 截图路径 | MilkNote 对应块 |
|---|---|---|---|---|---|---|---|
| 图论题解答 | 解题过程，「原图与补图对照」 | 原图 / 补图双画布 | 静态双图，无控件 | 内联图：左原图白色边、右补图绿色边；节点圆点 + 字母标签；下方题注「原图 G」「补图（答案）」 | 无状态 | `design-review/chatgpt-inventory/graph-complement-pair.png` | `milkinteractive`（新增 `graph_pair` 模板，P1） |
| 图论题解答 | （1）邻接矩阵前 | 图 + 邻接矩阵组合卡 | 静态；矩阵格为 `0/1`，1 为浅蓝、0 为深灰；题注「蓝色单元格表示两个顶点相邻」 | 内联图 + DOM 网格 | 无状态 | `design-review/chatgpt-inventory/graph-adjacency-matrix.png` | `milkinteractive`（`matrix_highlight`，P1） |
| 图论题解答 | （4）关联矩阵 | 关联矩阵网格 | 静态；4×5，1 浅蓝 / 0 深灰；行 `v1..v4`，列 `e1..e5`；题注「4 个顶点，5 条边，所以是 4×5 矩阵」 | DOM 网格 / 内联图 | 无状态 | `design-review/chatgpt-inventory/graph-incidence-matrix.png` | `milkinteractive`（`matrix_highlight`） |
| 图论题解答 | 有向图部分（1） | 行/列高亮选项 | 文本确认的选项按钮：「v₃ 的出度 / v₁ 的入度 / v₂ 的总度」；点击后高亮对应行或列，并显示求和 | DOM 按钮 + 矩阵高亮 | `selectedMetric`；高亮行/列；同步显示 `deg+ / deg− / deg` | 未单独截图（正文明确「点击上方选项，观察对应的行与列」） | `milkinteractive`（`matrix_focus`，待做） |
| 图论题解答 | （3）路径与回路 | 全部路径 / 仅回路切换 | 文本确认的切换控件；对应矩阵全部元素求和 / 主对角线求和；结果 66 / 12 | DOM 按钮 + 公式 | `mode: allPaths | cycles`；同步高亮与求和 | 未单独截图（正文明确） | `milkinteractive` / `milkstats`（待做） |

补充：还有邻接矩阵、关联矩阵、路径计数表格与「考试速记」表；无滑块、步进器。

---

## 5. 最近 /「填空答案解析」

| 对话 | 消息位置 | 组件名 | DOM 角色/控件 | 绘制技术 | 状态模型 | 截图路径 | MilkNote 对应块 |
|---|---|---|---|---|---|---|---|
| 填空答案解析 | 两条回答 | 答案表格 / 「显示更多」 | 表格；长文折叠按钮 | DOM 表格 | 无 | 未截图（无交互组件） | 普通 Markdown 表格 / `milkdoc`；无需新块 |

结论：本对话没有滑块、标签页、图表、得分卡；只有答案表格与原文对照。

---

## 6. 最近 /「生成自学讲义」

| 对话 | 消息位置 | 组件名 | DOM 角色/控件 | 绘制技术 | 状态模型 | 截图路径 | MilkNote 对应块 |
|---|---|---|---|---|---|---|---|
| 生成自学讲义 | 1.1「字符长度不等于字节长度」 | 字符/字节卡 | 字符卡 + 字节数；`len(s)=5`、`len(s.encode())=9` | DOM 卡片 | 无状态 | 未单独截图（正文确认） | `milkinteractive`（`encoding` 模板，待做） |
| 生成自学讲义 | 1.1「encode 与 decode」 | 编码/解码流程图 | str 框 → `encode()` → bytes 框 → `decode()` → str 框 | HTML/SVG 箭头 | 无状态 | 未单独截图（正文确认） | `milkderivation` / `milkcards` |
| 生成自学讲义 | 1.5「互动实验：strip 是怎样删除字符的？」 | strip 字符染色实验 | `strip / lstrip / rstrip` 标签；字符 chip 红=删除、绿=保留；结果 `"ccddeeeff"` | DOM chips + 状态 | `mode`、`removeSet`、结果 | 未单独截图（正文确认） | `milkinteractive`（`strip` 模板，P1） |
| 生成自学讲义 | 1.6「互动实验：指定分隔符与默认分隔符」 | split 实验 | 3 个 radio：`split()` / `split(" ")` / `split(",")`；结果 chip 与 `["a","b","c"]` | DOM form | `selectedSplit`；结果列表 | `design-review/chatgpt-inventory/python-split-experiment.png` | `milkinteractive`（segmented + chips） |
| 生成自学讲义 | 1.7「互动切片模拟器」 | 切片模拟器 | `s="Python"` 索引卡 0..5 / -6..-1；选中区间绿色；start/end/step 输入；整体倒置 / 隔位取值 / 重置；结果 `s[1:5:1]="ytho"`、访问顺序 `1→2→3→4` | DOM form + 高亮 | `start/end/step`、选中索引集合、结果 | `design-review/chatgpt-inventory/python-slice-simulator.png` | `milkinteractive`（`slice` 模板，P0/P1） |
| 生成自学讲义 | 2.3「拆解格式控制表达式」+「互动格式化实验」 | 格式控制拆解 + 格式化实验 | 字符 chip `* > 10 . 2 f` + 标签「填充/对齐/宽度/精度/类型」；数值输入、最小宽度滑块、小数位数滑块、左/中/右分段按钮、填充字符 `*`/空格；实时表达式与输出 | DOM form + Slider + SegmentedButton | 数值、宽度、精度、对齐、填充字符；实时生成 `f"{...}"` 与结果 | `design-review/chatgpt-inventory/python-format-lab.png`、`python-format-lab-controls.png` | `milkinteractive`（`format_lab` 模板，P1，正好对应 P0 控件要求） |
| 生成自学讲义 | 1.8 后「小温故 01」 | 3 题随堂自测 | 3 题单选；`已完成 3/3`；答题后显示「回答正确」与解析 | DOM form | 每题答案、正确/错误、完成数 | 未单独截图（正文确认） | `milkquiz`（随堂模式） |
| 生成自学讲义 | 末段「知识掌握清单」 | 掌握清单 / 提交试卷 | `0%`、10 项 checkbox、`提交试卷并查看成绩` 按钮 | DOM checklist | 勾选集合；百分比 = 已勾/总数 | `design-review/chatgpt-inventory/python-handout-checklist.png` | `milklesson` checklist + `milkstats` 进度 |
| 生成自学讲义 | 5.4「findall 遇到分组」 | 正则分组可视化 | 彩色括号标出第 0/2/3 组，右侧列出 `第0组: ABC`、`第2组: BC`、`第3组: C` | 内联图 + 彩色文本 | 无状态 | 未单独截图（正文确认） | 无对应块（已确认缺口） |
| 生成自学讲义 | 多处代码块 | 可运行 Python 代码块 | 代码块 + 「运行」按钮 + 输入/输出 | 代码执行环境 | 运行状态/输出 | 未截图 | 不跟进：MilkNote 不执行模型生成的代码 |

补充：本会话是长讲义，不是统计报告；有章节知识地图（星级）、对照表、陷阱提示。滑块只有格式化实验的 2 个；步进器未发现，start/end/step 为输入框。

---

## 7. 最近 /「实验步骤总结热在线精品」

| 对话 | 消息位置 | 组件名 | DOM 角色/控件 | 绘制技术 | 状态模型 | 截图路径 | MilkNote 对应块 |
|---|---|---|---|---|---|---|---|
| 实验步骤总结热在线精品 | 顶部「实验仪器及原理」 | 三线摆装置图 | 静态 3D 风格示意图；上/下圆盘、悬线、转轴、待测圆环、H/R/r 标注、扭转方向弧形箭头 | 位图/生成图（非受控 SVG） | 无状态 | `design-review/chatgpt-inventory/physics-torsion-apparatus.png` | `milkdiagram` 可做 2D 近似；3D 插画属于 imagegen（P1，不默认） |
| 实验步骤总结热在线精品 | 追问「2d 是要测量什么」后 | 2d 测量俯视图 | 静态图：下圆盘俯视、圆柱 1/2、圆心 O、`d`/`d`、红色 `2d（需要测量的距离）` | 内联矢量图 | 无状态 | `design-review/chatgpt-inventory/physics-2d-measurement.png` | `milkinteractive`（`measurement` 模板，待做）/ `milkdiagram` |
| 实验步骤总结热在线精品 | 「八、剩余数据补充及自动计算」 | 三线摆剩余数据计算器 | 3 个输入：`L`、`D₁`、`D₂`；`H` 显示「待计算」；表格：对象 / 实验值 / 理论值 / 相对误差；输入后实时更新 | DOM form + 计算 | `L/D1/D2`；派生 `H`、`I0/I1/Id`、相对误差 | `design-review/chatgpt-inventory/physics-three-wire-calculator.png` | `milkinteractive`（`lab_calculator` 模板，P1） |
| 实验步骤总结热在线精品 | 「七、目前实验数据的合理性分析」 | 平均周期对比 | 3 个指标卡：空载 1.4106 s / 圆盘+圆环 1.4019 s / 圆盘+双圆柱 1.3199 s | DOM 卡片 | 无状态 | 未单独截图（正文确认） | `milkcards`（指标卡） |
| 实验步骤总结热在线精品 | 六、数据分析 | 实验值/理论值/相对误差表 | 表格；`4.6290e-3` / `4.7111e-3` / `1.74%` 等 | DOM 表格 | 无状态 | 未单独截图（正文确认） | `milkstats` 或普通表格；无需新块 |

补充：无滑块、步进器、标签页；输入框 + 实时计算是核心交互。

---

## 8. 未读取的对话

| 对话 | 原因 |
|---|---|
| Python程序设计 / 正则分组解析 | 用户标为「可选」；本轮已通过「生成自学讲义」覆盖 Python 字符串与正则的交互形态，未再打开该项目。 |
| Python程序设计 / Python字符计数伪代码 | 同上，未读取。 |
| 创建每日简报 | 用户明确要求跳过（与图形无关）。 |
| 创建API密钥 | 用户明确要求跳过。 |
| Humanize Writing | 用户明确要求跳过。 |
| 生成群主形象 | 用户明确要求跳过。 |
| 函数选项判断、定位生成树课件章节 | 不在本次巡检目标内，未读取。 |

---

## 9. 已确认缺口

### 9.1 课程与学情层

- 没有课程块：无法表达讲次列表、逐讲状态、课程进度条、下一讲、门控按钮。
- 没有学情存储：测验成绩只按单卡保存，无法跨卡/跨会话汇总最近一次、多次趋势、模块正确率与薄弱点。
- 没有「达到通过线才解锁下一讲」的本地门控；ChatGPT 的「开始第一章综合考试」「提交试卷并查看成绩」都是内联 CTA，MilkNote 需要 store 驱动的禁用态与原因。
- 没有逐题网格、模块正确率条、历次趋势、薄弱点对比的统计卡。

### 9.2 测验

- 现有 `milkquiz` 是单卡作答；缺 `mode="exam"` 的整卷提交、总分、通过线、重测、模块标签。
- 缺分页/题号跳转/标记待检查/清除本题答案；ChatGPT 的 20 题考试是 1/20 分页。
- 缺提交后「大分数卡 + 逐题网格 + 题型统计 + 模块正确率 + 趋势 + 薄弱点」的组合报告。

### 9.3 参数化交互

- 没有 `milkinteractive`；模型只能输出静态 Markdown/SVG，无法让用户拖滑块、点标签、切换选项、点击矩阵行列。
- 已确认的高价值模板：切片模拟器、格式化实验、strip/split 实验、重量网格、邻接/关联矩阵行列高亮、补图对照、三线摆计算器。
- 缺本地重算与参数白名单；不能把 JS/HTML 交给 WebView 执行。

### 9.4 绘图

- 没有 `milkplot`：缺多曲线、区域填充、水平/垂直参考线、点/标注、参数滑块、密度图。
- 现有 `milkchart` 只有 bar/line；缺 pie/area/stacked、reference、annotation、`source="quizHistory"`。
- 缺「预览 / 插入当前页 / 复制 DSL / 查看源」的统一绘图卡操作；插入链路已有 `FunctionGraphRenderer` 可复用。

### 9.5 富卡片与推导

- 没有 `milkcards` / `milkderivation`：得分卡、模块卡、对比卡、下一讲预览卡、双色推导链都无处表达。
- 现有 Markdown 表格无法做 tone、图标、并排卡、箭头流。

### 9.6 其他

- 没有课程/报告的 PDF 胶囊或导出入口。
- 没有正则分组可视化、图结构（节点/边）模板、3D 装置图（可选用 imagegen，非默认）。
- 不跟进：可运行 Python 代码块、任意 JS/HTML 执行。

---

## 10. 待确认缺口

1. **图论行/列高亮与「全部路径/仅回路」切换**：正文明确存在，但未单独截图；具体高亮是整行/整列还是单元格集合，需要后续再抓一次 DOM 或截图确认。
2. **生成自学讲义的正则分组可视化**：只读到分组文本与颜色语义，未截到组件本体；括号绘制方式（SVG 还是 CSS 边框）待确认。
3. **Python程序设计项目**：未读取；如果后续需要代码题/正则题模板，再补巡检。
4. **所有 ChatGPT 组件的持久化行为**：未逐一刷新页面验证答案/勾选是否恢复；MilkNote 不依赖其持久化，统一由 LearningStore 负责。
5. **3D 装置图**：确认为位图/生成图，但未确认是 DALL·E 生成还是课件截图；MilkNote 侧只考虑 2D 受控 SVG，3D 插画列为可选。
