package com.milknote.agent

/**
 * 内置学习技能:始终按此规范定义提供(只读投影,不回写;文件里的旧记录原样保留但不生效)。
 * 只读 —— 用户不能编辑、关闭、删除或覆盖;自定义方法请建为用户技能。
 */
object BuiltinSkills {

    val mathSolutionSteps = AgentSkill(
        id = "math_solution_steps",
        name = "分步解题规范",
        summary = "按已知/思路/推导/验算四段式讲解,公式严格用 $ 与 $$ 排版",
        content = """
            # 分步解题规范

            1. **复述题目**:用一行写出已知条件与所求,不要漏掉隐含条件。
            2. **分析思路**:说明为什么选择该解法,列出用到的关键公式(公式独占行用 $$...$$)。
            3. **分步推导**:每一步单独成行,行内公式用 $...$;多行推导用 aligned 环境;公式内中文用 \text{...}。
            4. **验算**:代入检验或换一种方法核对;复杂算式必须调用 calculate 工具验算,不要心算。
            5. **结论**:用 2-3 句中文总结答案与易错点。

            约束:
            - 不跳步,不省略关键变形。
            - 公式不要放进围栏块,也不要用行内反引号包裹。
            - 用户要求「写到页面上」时,可调用 insert_markdown 把完整过程插入当前页。
        """.trimIndent(),
        enabled = true,
        builtin = true,
    )

    val cornellNotes = AgentSkill(
        id = "cornell_notes",
        name = "康奈尔笔记整理",
        summary = "把内容整理为线索、核心要点、总结三区,可沉淀为页面卡片",
        content = """
            # 康奈尔笔记整理

            把内容整理成三区:

            - **线索栏**:3-6 个问题或关键词,短句,便于自测。
            - **笔记栏**:核心要点逐条列出,每条一行;公式用 $...$ 行内排版。
            - **总结栏**:3 句以内概括本页主题、方法与结论。

            约束:
            - 不编造原文没有的内容;不确定处标注「待确认」。
            - 需要沉淀到页面时,先调用 list_page_elements 了解当前版面,再用 insert_markdown 生成一张卡片。
            - 输出保持 Markdown 结构,不要使用 #标签。
        """.trimIndent(),
        enabled = true,
        builtin = true,
    )

    val formulaSheet = AgentSkill(
        id = "formula_sheet",
        name = "公式速查卡片",
        summary = "提炼公式、适用条件与符号说明,输出适合卡片展示的 KaTeX 表格",
        content = """
            # 公式速查卡片

            输出结构:

            1. **主题**:用一行说明本章/本题涉及的公式范围。
            2. **速查表**:三列表格——公式、适用条件、符号说明。公式用独占行 $$...$$ 或表格内的 $...$。
            3. **易错提示**:2-3 条,指出定义域、符号或适用范围的陷阱。

            格式要求:
            - 使用 KaTeX 标准语法;多行公式用 aligned / cases / pmatrix 等环境。
            - 公式内中文一律用 \text{...} 包裹。
            - 不要输出 LaTeX 源码围栏,也不要解释排版语法。
            - 需要数值示例时用 calculate 工具验算后再写入。
        """.trimIndent(),
        enabled = true,
        builtin = true,
    )

    val diagramAuthoring = AgentSkill(
        id = "diagram_authoring",
        name = "示意图绘制规范",
        summary = "受控 SVG 示意图（几何/受力/电路/流程）;函数曲线用 milkplot,禁止用折线近似",
        content = """
            # 示意图绘制规范

            示意图用围栏块输出,由 App 本地校验并渲染;先给用户看预览,不要直接改纸。

            ```milkdiagram title="斜面上的物块" style="print"
            <svg viewBox="0 0 640 420" xmlns="http://www.w3.org/2000/svg">
              <polygon points="90,340 590,340 430,150 230,150" fill="#F3F0E8" stroke="#1F2328" stroke-width="2.5"/>
              <line x1="330" y1="255" x2="330" y2="90" stroke="#2563EB" stroke-width="3" marker-end="url(#arrow)"/>
              <text x="345" y="95" font-size="22">N</text>
            </svg>
            ```

            ## 1. 坐标系与 viewBox

            - 根元素必须是唯一的 `<svg>`,必须写 `viewBox="minX minY 宽 高"`;宽高必须大于 0。
            - 推荐 `0 0 640 420` 或 `0 0 640 400`;原点在左上角,x 向右,y 向下。
            - 所有坐标都用 viewBox 单位,不要混用像素、百分比、`em`。
            - 画面四周至少留 24 单位空白,避免文字贴边或箭头被裁掉。

            ## 2. 允许的元素与属性

            元素:`svg`、`g`、`path`、`line`、`polyline`、`polygon`、`rect`、`circle`、`ellipse`、`text`、`title`、`desc`。

            属性:`viewBox`、`x/y/x1/y1/x2/y2`、`points`、`cx/cy/r/rx/ry`、`d`、`width/height`、`fill`、`fill-opacity`、`fill-rule`、`stroke`、`stroke-width`、`stroke-opacity`、`stroke-dasharray`、`stroke-linecap`、`stroke-linejoin`、`opacity`、`transform`、`font-size`、`font-family`、`font-weight`、`font-style`、`text-anchor`、`dominant-baseline`、`marker-start`、`marker-end`、`id`、`class`。

            禁止:`script`、`foreignObject`、`image`、`a`、`use`、`style`、`defs`、`marker`、`filter`、`mask`、`clipPath`、`pattern`、渐变、外部 `href`、CSS `url()`。

            颜色只写 `#RGB`、`#RRGGBB`、`none`、`currentColor`;不要写 `rgb()`、`hsl()`、颜色名。

            ## 3. 箭头、文字与样式

            - 箭头只用内置 id:`marker-end="url(#arrow)"`、`marker-start="url(#arrow-start)"`、`marker-end="url(#arrow-open)"`;不要自定义 marker/defs。
            - 文字只能放在 `<text>` 内,不支持 `tspan`;一条文字不超过 256 字。
            - 常用:`font-size="22"`、`text-anchor="middle"`、`dominant-baseline="middle"`;中文不要旋转。
            - 数学符号用 Unicode:`θ α β ⊥ ∥ ∠ Δ → × · ≈ ≤ ≥`。
            - 线宽:印刷线稿 `stroke-width="2.5"`,墨线 `stroke-width="2.8"`。
            - 颜色 token:墨色 `#1F2328`、弱化 `#5A5F68`、强调 `#2563EB`、警示 `#D2483C`、浅填充 `#F3F0E8`。
            - 线不要穿过文字;文字与线段至少留 8 单位间距。

            ## 4. 五类示例

            ### 4.1 几何

            ```milkdiagram title="直角三角形" style="print"
            <svg viewBox="0 0 640 400" xmlns="http://www.w3.org/2000/svg">
              <polygon points="80,320 560,320 560,120" fill="none" stroke="#1F2328" stroke-width="2.5"/>
              <path d="M 560 280 L 520 280 L 520 320" fill="none" stroke="#1F2328" stroke-width="2"/>
              <text x="300" y="355" font-size="22" text-anchor="middle">a</text>
              <text x="585" y="230" font-size="22">b</text>
              <text x="300" y="205" font-size="22" text-anchor="middle">c</text>
            </svg>
            ```

            ### 4.2 受力分析

            ```milkdiagram title="斜面上的物块" style="print"
            <svg viewBox="0 0 640 420" xmlns="http://www.w3.org/2000/svg">
              <polygon points="90,340 590,340 430,150 230,150" fill="#F3F0E8" stroke="#1F2328" stroke-width="2.5"/>
              <line x1="330" y1="255" x2="330" y2="90" stroke="#2563EB" stroke-width="3" marker-end="url(#arrow)"/>
              <line x1="330" y1="255" x2="330" y2="390" stroke="#D2483C" stroke-width="3" marker-end="url(#arrow)"/>
              <line x1="330" y1="255" x2="470" y2="185" stroke="#5A5F68" stroke-width="3" marker-end="url(#arrow)"/>
              <text x="345" y="100" font-size="22">N</text>
              <text x="345" y="385" font-size="22">G</text>
              <text x="475" y="185" font-size="22">f</text>
              <text x="360" y="300" font-size="20" fill="#5A5F68">θ</text>
            </svg>
            ```

            ### 4.3 电路

            ```milkdiagram title="串联电路" style="print"
            <svg viewBox="0 0 640 400" xmlns="http://www.w3.org/2000/svg">
              <line x1="140" y1="110" x2="500" y2="110" stroke="#1F2328" stroke-width="2.5"/>
              <line x1="140" y1="290" x2="500" y2="290" stroke="#1F2328" stroke-width="2.5"/>
              <line x1="140" y1="110" x2="140" y2="180" stroke="#1F2328" stroke-width="2.5"/>
              <line x1="140" y1="220" x2="140" y2="290" stroke="#1F2328" stroke-width="2.5"/>
              <line x1="120" y1="180" x2="160" y2="180" stroke="#1F2328" stroke-width="3"/>
              <line x1="130" y1="220" x2="150" y2="220" stroke="#1F2328" stroke-width="3"/>
              <rect x="270" y="85" width="100" height="50" fill="none" stroke="#1F2328" stroke-width="2.5"/>
              <text x="320" y="72" font-size="20" text-anchor="middle">R</text>
              <text x="125" y="165" font-size="20" text-anchor="middle">+</text>
              <text x="125" y="245" font-size="20" text-anchor="middle">−</text>
              <circle cx="500" cy="200" r="8" fill="#2563EB"/>
              <text x="520" y="205" font-size="20">I</text>
            </svg>
            ```

            ### 4.4 流程图

            ```milkdiagram title="判断流程" style="print"
            <svg viewBox="0 0 640 420" xmlns="http://www.w3.org/2000/svg">
              <rect x="80" y="50" width="180" height="70" rx="10" fill="#F3F0E8" stroke="#1F2328" stroke-width="2"/>
              <text x="170" y="93" font-size="20" text-anchor="middle">开始</text>
              <line x1="170" y1="120" x2="170" y2="175" stroke="#1F2328" stroke-width="2" marker-end="url(#arrow)"/>
              <rect x="80" y="180" width="180" height="70" rx="10" fill="#FFFFFF" stroke="#1F2328" stroke-width="2"/>
              <text x="170" y="223" font-size="20" text-anchor="middle">条件成立?</text>
              <line x1="260" y1="215" x2="370" y2="215" stroke="#1F2328" stroke-width="2" marker-end="url(#arrow)"/>
              <text x="315" y="203" font-size="18" text-anchor="middle">是</text>
              <line x1="170" y1="250" x2="170" y2="310" stroke="#1F2328" stroke-width="2" marker-end="url(#arrow)"/>
              <text x="185" y="285" font-size="18">否</text>
              <rect x="80" y="315" width="180" height="60" rx="10" fill="#F3F0E8" stroke="#1F2328" stroke-width="2"/>
              <text x="170" y="352" font-size="20" text-anchor="middle">结束</text>
              <rect x="370" y="180" width="180" height="70" rx="10" fill="#F3F0E8" stroke="#1F2328" stroke-width="2"/>
              <text x="460" y="223" font-size="20" text-anchor="middle">执行</text>
            </svg>
            ```

            ### 4.5 统计图

            ```milkdiagram title="月度销量" style="print"
            <svg viewBox="0 0 640 400" xmlns="http://www.w3.org/2000/svg">
              <line x1="100" y1="330" x2="590" y2="330" stroke="#5A5F68" stroke-width="2"/>
              <line x1="100" y1="330" x2="100" y2="60" stroke="#5A5F68" stroke-width="2"/>
              <rect x="150" y="230" width="60" height="100" fill="#2563EB" fill-opacity="0.8"/>
              <rect x="260" y="170" width="60" height="160" fill="#2563EB" fill-opacity="0.8"/>
              <rect x="370" y="120" width="60" height="210" fill="#2563EB" fill-opacity="0.8"/>
              <rect x="480" y="200" width="60" height="130" fill="#2563EB" fill-opacity="0.8"/>
              <text x="180" y="360" font-size="18" text-anchor="middle">一月</text>
              <text x="290" y="360" font-size="18" text-anchor="middle">二月</text>
              <text x="400" y="360" font-size="18" text-anchor="middle">三月</text>
              <text x="510" y="360" font-size="18" text-anchor="middle">四月</text>
              <text x="80" y="60" font-size="18" text-anchor="end">件</text>
            </svg>
            ```

            ### 4.6 函数图像

            **所有函数图像(任意次多项式、分式、根式、三角、指数、对数、分段函数等)一律用 ```milkplot,
            不要用 milkdiagram 的折线或少量贝塞尔控制点近似。** milkplot 由 App 按视口真实采样,曲线不会变成直线段。

            ```milkplot type="function" title="多项式函数示例（二次/三次/四次）" xMin="-3" xMax="3" yMin="-10" yMax="10"
            expr: x^2 - 2*x - 3 | color: accent | label: y=x²-2x-3
            expr: x^3 | color: green | label: y=x³
            expr: 0.25*x^4 - 2*x^2 | color: red | label: y=0.25x⁴-2x²
            hline: y=0 | label: x 轴
            ```

            - 先声明能同时容纳所有关键点的视口;多项式函数把顶点、零点、极值放进视口,高次函数注意两端快速增长。
            - 示例只演示二次/三次/四次;五次及以上、分式、三角、分段函数同样用 milkplot。
            - 需要标关键点时用 `point: x=... | y=... | label=...`;需要渐近线/参考线时用 `hline`/`vline`。
            - 只有用户明确要“手绘示意图”时,才用 milkdiagram 画坐标轴与标注,并注明“示意图”;不要把折线冒充精确函数曲线。
            - 画不出可信坐标时,改用表格或文字说明,不要输出一张错位示意图。

            ## 5. 落纸规则

            - 默认只输出围栏块供预览;用户明确说“画到这一页/插到纸上”时才建议插入。
            - 插入由用户点卡片上的「插入当前页」完成;不要声称已经改纸。
            - 一张图只表达一个主题;元素过多时先简化,不要超过 1500 个元素或 12 层嵌套。

            ## 6. 自检清单

            - [ ] 有 viewBox,内容不越界,四周留白足够。
            - [ ] 只用了白名单元素/属性;没有 script/foreignObject/style/defs/外部图片。
            - [ ] 箭头方向与线段方向一致;只用了内置箭头 id。
            - [ ] 文字不重叠、不穿过线、中文没有旋转。
            - [ ] 力的方向、坐标轴方向、电路正负号与题目一致。
            - [ ] 函数图像的坐标轴原点、单位比例、顶点/零点/截距是否来自同一映射;曲线对称轴与顶点 x 是否一致。
            - [ ] 颜色只用 token 或 #RGB/#RRGGBB;线宽在 2–3 之间。
        """.trimIndent(),
        enabled = true,
        builtin = true,
    )

    val quizAuthoring = AgentSkill(
        id = "quiz_authoring",
        name = "测验命题规范",
        summary = "milkquiz 的题型、分值、答案、解析、知识点与自检清单",
        content = """
            # 测验命题规范

            需要用户自测/练习时,输出 ```milkquiz 围栏块;App 会渲染成可作答、可判分的测验卡,
            不要在正文里重复题目,也不要输出 HTML/JS/网页。

            ## 1. 基本结构

            ```milkquiz title="1.2 综合自测" total="20"
            ### 1. [单选][4分] 题干
            A. 选项一
            B. 选项二
            C. 选项三
            D. 选项四
            ::: answer
            D
            :::
            ::: analysis
            解析文字。
            :::
            ::: knowledge 知识点甲, 知识点乙
            :::

            ### 2. [多选][4分] 题干
            A. 选项一
            B. 选项二
            C. 选项三
            D. 选项四
            ::: answer
            A,B,D
            :::

            ### 3. [判断][2分] 题干
            ::: answer
            正确
            :::

            ### 4. [填空][4分] 题干 ____。
            ::: answer
            可接受答案一|可接受答案二
            :::
            ```

            ## 2. 规则

            - 题型只能是 [单选] [多选] [判断] [填空];分值写 [N分]。
            - answer 必填;analysis 与 knowledge 可选。判断题答案写「正确」或「错误」,不需要 A/B 选项。
            - 多选答案用逗号分隔,判题要求完全一致,不许多选或少选。
            - 填空答案会做空白归一与大小写忽略;多个可接受答案用 | 分隔。
            - total 可选;有 total 时,各题分值之和必须等于 total,否则卡片会提示 warning。
            - 题干、选项、解析中的公式必须用 $...$ 包裹,不要写裸公式(如 y=x^2);题号必须连续。
            - 不要在外层再套 Markdown 标题层级;只根据用户提供的内容命题,不编造未给章节。
            - 难度按用户要求递进。

            ## 3. 自检清单

            - [ ] 每题都有题型与分值,题号连续。
            - [ ] 选择题至少 2 个选项,答案字母与选项一一对应。
            - [ ] 多选答案完整,没有多写/漏写。
            - [ ] 判断/填空答案格式正确;填空已列出所有可接受写法。
            - [ ] 分值与 total 自洽;每题有解析或明确说明不需要。
            - [ ] 没有 HTML/JS/脚本,没有把答案写进页面。
        """.trimIndent(),
        enabled = true,
        builtin = true,
    )

    val interactiveVisuals = AgentSkill(
        id = "interactive_visuals",
        name = "分步演示、图表与函数图",
        summary = "分步演示、图表、函数图与复习闪卡",
        content = """
            # 分步演示与数据图表

            这两种内容都由 App 本地校验并渲染为卡片;先给预览,用户明确要求才插入当前页。
            不要输出 HTML/JS/脚本,也不要自己写任意 SVG 图表。

            ## 1. milksteps 分步演示

            每个 ::: step 标题 内必须恰好一个受控 SVG;一帧只表达一个步骤。

            ```milksteps title="自然数与正偶数的一一对应"
            ::: step 第 1 组
            <svg viewBox="0 0 640 220" xmlns="http://www.w3.org/2000/svg">
              <text x="40" y="40" font-size="20">自然数 1 2 3 4</text>
              <text x="40" y="120" font-size="20">正偶数 2 4 6 8</text>
            </svg>
            :::

            ::: step 第 2 组
            <svg viewBox="0 0 640 220" xmlns="http://www.w3.org/2000/svg">
              <text x="40" y="40" font-size="20">n → 2n</text>
            </svg>
            :::
            ```

            SVG 规范见 diagram_authoring:必须带 viewBox;只用白名单元素/属性;
            箭头只用 url(#arrow);文字用简体中文与 Unicode 数学符号。
            帧失败只影响该帧,但不要故意输出坏帧;每帧都要能独立看懂。

            ## 2. milkchart 数据图表

            ```milkchart type="bar" title="历次成绩" yMin="0" yMax="100"
            集合基础 | 80
            专项强化 | 80
            运算卷一 | 80
            运算卷二 | 100
            ```

            - type 支持 bar / line / pie / area / stacked。
            - 每行「标签 | 数值」;标签可含中文与空格,最后一段必须是数值。
            - yMin/yMax 可选;省略时由数据自动留白。yMin 必须小于 yMax。
            - 不要自己计算坐标或输出 SVG;App 会生成坐标轴、刻度、网格与图例。
            - 数据必须来自用户提供的内容或明确计算;不要编造样本。

            ## 3. milkplot 函数图

            **所有函数图像(任意次多项式、分式、根式、三角、指数、对数、分段函数等)一律用 milkplot,
            不要用 milksteps/milkchart 或 milkdiagram 的折线近似。** milkplot 由 App 按视口真实采样。

            ```milkplot type="function" title="三次函数的关键点" xMin="-3" xMax="3" yMin="-4" yMax="4"
            expr: x^3 - 3*x | color: accent | label: y=x³-3x
            point: x=-1 | y=2 | label: 极大(-1,2)
            point: x=0 | y=0 | label: 零点(0,0)
            point: x=1 | y=-2 | label: 极小(1,-2)
            hline: y=0 | label: x 轴
            ```

            - 先声明视口;需要标零点/极值/切线时用 point 和 hline/vline。
            - 不要用 3–5 个控制点的 polyline 冒充函数曲线。

            ## 4. 复习闪卡

            ```milkcards mode="flashcards" title="函数基础"
            ::: card title="函数在某点可导，能推出什么？"
            在该点连续。反过来，连续不一定可导。
            :::
            ::: card title="什么叫零点？"
            使 f(x) = 0 的自变量取值。
            :::
            ```

            每张只问一个可回忆的知识点。答案写在正文中，支持行内公式。不要在外面重复写答案。
            对比展示用普通 milkcards，不加 mode。统计量用 analyze_data 根据实际数据计算。

            ## 5. 自检清单

            - [ ] milksteps 每帧只有一个 <svg>,viewBox 合法,文字不越界。
            - [ ] 帧标题能说明本步在做什么;帧数不超过实际需要。
            - [ ] milkchart 类型正确,每行都有标签与数值,没有空数据。
            - [ ] 函数图像用 milkplot,曲线由本地采样而不是折线近似。
            - [ ] 轴范围合理,标签没有长到无法阅读。
            - [ ] 没有 HTML/JS/脚本;没有把 SVG 原文贴到页面。
        """.trimIndent(),
        enabled = true,
        builtin = true,
    )


    val courseAuthoring = AgentSkill(
        id = "course_authoring",
        name = "课程页编排规范",
        summary = "milklesson 的讲次、进度、门控、下一讲与自检",
        content = """
            # 课程页编排规范

            用户要“按课件/笔记安排课程、下一讲、学习进度”时,输出 ```milklesson 围栏块。
            App 会把讲次完成状态与 LearningStore 合并;模型不能伪造“已通过”。

            ## 1. 基本结构

            ```milklesson title="第一章 集合论" course="discrete-1" progress="30"
            - [x] 1.1 集合的基本知识 | 已通过阶段考核
            - [ ] 1.2.1 无限集的度量问题 | 约8分钟
            - [ ] 1.2.2 自然数的集合定义 | 约5分钟
            - [ ] 1.3 集合的基本计数技术 | 下一阶段
            ::: gate quiz="set-exam-2" pass="80"
            开始第04讲:无限集的度量问题
            :::
            ```

            - 讲次行以 `- [x]` / `- [ ]` 开头,紧跟稳定讲次 id(如 1.2.1);
            - `|` 后是状态或预计时长;不要把答案、分数正文写进课程页;
            - `::: gate` 的 quiz 必须是同一课程已出现的 milkquiz id;pass 是百分比;
            - 进度由完成数/总数推导,显式 progress 只作为初始值。

            ## 2. 门控规则

            - 只有最近一次 attempt 达到 pass 线,App 才允许点击“开始下一讲”;
            - 没有作答记录时按钮禁用,并显示原因;
            - 不要把“已通过”“已解锁”写成普通文字来绕过门控。

            ## 3. 自检清单

            - [ ] 讲次 id 稳定、不重复,顺序与课件一致。
            - [ ] 状态是“已完成/待学习/下一阶段”等事实,不是编造的分数。
            - [ ] gate 的 quiz 已在本课程出现,pass 在 0..100。
            - [ ] 没有 HTML/JS/脚本,没有把课程状态写进页面。
        """.trimIndent(),
        enabled = true,
        builtin = true,
    )

    val assessmentAuthoring = AgentSkill(
        id = "assessment_authoring",
        name = "整卷与学情报告规范",
        summary = "milkquiz v2 整卷、通过线、模块标签与 milkstats 引用",
        content = """
            # 整卷与学情报告规范

            用户要“整卷/期末模拟/学情报告”时,用 milkquiz + milkstats;App 负责判分与统计。

            ## 1. milkquiz v2

            ```milkquiz id="set-exam-2" title="第二套集合运算期末模拟卷" total="100" mode="exam" pass="80" course="discrete-1" module="集合论"
            ### 1. [单选][4分] 题干
            A. 选项一
            B. 选项二
            C. 选项三
            D. 选项四
            ::: answer
            D
            :::
            ::: analysis
            解析文字。
            :::
            ::: knowledge 集合运算, 幂集
            :::
            ```

            - id 稳定且与 milkstats/gate 一致;mode="exam" 时 App 显示整卷提交、总分、通过线与重测;
            - 每题题型/分值/题号连续;module 缺省用 knowledge 第一项;
            - 通过线只影响课程门控,不影响作答;不得伪造通过状态。

            ## 2. milkstats

            ```milkstats title="第二套集合运算期末模拟卷" course="discrete-1" quiz="set-exam-2"
            ```

            - 正文不写分数;App 从 LearningStore 读取最近一次/多次 attempt;
            - 可选 show="score,grid,types,modules,trend,weakness";
            - 没有记录时显示“暂无作答记录”,不要生成假数据。

            ## 3. 自检清单

            - [ ] quiz id 与 stats/gate 完全一致。
            - [ ] 每题有答案;总分与题目分值自洽。
            - [ ] 模块标签能聚合(同一知识点写法一致)。
            - [ ] 没有把分数、通过状态写进正文或页面。
        """.trimIndent(),
        enabled = true,
        builtin = true,
    )

    val interactiveAuthoring = AgentSkill(
        id = "interactive_authoring",
        name = "参数化实验规范",
        summary = "milkinteractive 模板表、参数范围与 milkplot 边界",
        content = """
            # 参数化实验规范

            用户要“模拟器/交互实验/拖一拖看变化”时,用 ```milkinteractive;
            只允许 App 内置模板,模型只选模板与参数,不能写 JS/HTML/任意表达式。

            ## 1. 模板与参数

            | type | 参数 | 交互 |
            |---|---|---|
            | mapping | source=natural target=square/even/odd limit=1..12 | 标签切换、上一组/下一组 |
            | real_line | expr=... xMin=-6 xMax=6 yMin=0 yMax=1 | 滑块 x |
            | natural_numbers | max=0..8 | 重置、+1 |
            | powerset | items=a,b,c | 点击元素 |
            | stars_bars | stars=0..20 bars=1..5 labels=苹果,橙子,梨 | 隔板滑块 |
            | pigeonhole | pigeons=1..20 holes=1..8 | 放一只/重置 |
            | triple_intersection | a b c ab ac bc abc | 并集/单集合/两两/三交 |
            | enumeration | limit=1..30 step=0..limit | 逐步枚举分数 |
            | cantor | bits=0101 step=0..位数，最多 10 位 | 对角线取反 |
            | permutation | n=0..12 r=0..n ordered=true repeat=false | 排列组合与重复选取 |
            | bijection | domain=a,b codomain=x,y mapping=a->x,b->y | 判断单射、满射、双射 |

            示例:

            ```milkinteractive type="pigeonhole" title="鸽笼原理模拟器" pigeons="4" holes="3"
            ```

            - 参数必须显式、可解析;不要写未列入模板的 type;
            - 交叉参数要满足集合计数关系(如 ab/ ac/ bc 不小于 abc);
            - 如果静态分步图更清楚,用 milksteps 替代。

            ## 2. milkplot

            ```milkplot type="function" title="实数轴映射到 (0,1)" xMin="-6" xMax="6" yMin="0" yMax="1"
            expr: arctan(x)/pi + 0.5 | color: accent | label: f(x)
            shade: x=-6..6 | under: arctan(x)/pi + 0.5 | color: accentSoft
            hline: y=0.5 | label: 渐近线
            point: x=1 | y=0.75 | label: A
            slider: a=1 | min=0 | max=5 | step=0.1 | label: 参数 a
            ```

            - 表达式只走 FunctionGraph 白名单;不要写脚本;
            - 参数滑块只重算曲线,不重建整张卡;
            - 所有函数图像(含四次及以上多项式)必须用 milkplot,不要用 milkinteractive/milkdiagram 的折线近似;
            - 先给预览,用户明确要求才插入当前页。

            高次多项式 + 关键点示例(四次及以上同样适用):

            ```milkplot type="function" title="y=0.25x⁴-2x² 的关键点" xMin="-4" xMax="4" yMin="-6" yMax="8"
            expr: 0.25*x^4 - 2*x^2 | color: accent | label: y=0.25x⁴-2x²
            point: x=-2 | y=-4 | label: 极小(-2,-4)
            point: x=0 | y=0 | label: 驻点(0,0)
            point: x=2 | y=-4 | label: 极小(2,-4)
            hline: y=0 | label: x 轴
            ```

            ## 3. 自检清单

            - [ ] type 是内置模板,参数在范围内。
            - [ ] 数值关系自洽,不出现负数集合计数。
            - [ ] 控件有可读标签,窄屏不溢出。
            - [ ] 没有 HTML/JS/WebView,没有编造计算结果。
        """.trimIndent(),
        enabled = true,
        builtin = true,
    )

    val all: List<AgentSkill> = listOf(
        mathSolutionSteps,
        cornellNotes,
        formulaSheet,
        diagramAuthoring,
        quizAuthoring,
        interactiveVisuals,
        courseAuthoring,
        assessmentAuthoring,
        interactiveAuthoring,
    )
}
