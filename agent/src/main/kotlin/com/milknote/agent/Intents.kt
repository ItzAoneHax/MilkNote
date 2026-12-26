package com.milknote.agent

/**
 * 意图注册表(AGENT-BACKEND §6.1,六意图可扩展)+ PromptEngine(§6.2)。
 * 输出契约与 UI 渲染器对齐:完整 Markdown(标题/列表/任务列表/表格/代码块/引用/链接)、
 * 完整 LaTeX(行内 $…$ 与独立 $$…$$)、可生成 milkdoc 文档块。
 */
object Intents {

    enum class Id { EXPLAIN, SUMMARIZE, TRANSLATE, QUIZ, CONTINUE, LATEX, PROFICIENCY }
    // PROFICIENCY 仅用于读取旧会话数据;不再出现在 [all] / UI / slash,发送时安全降级为 EXPLAIN

    data class Spec(
        val id: Id,
        val label: String,
        val systemContract: String,          // 追加在基础前缀后的意图契约
        val userTemplate: String,            // "{{TEXT}}" 为用户补充文字
        val latex: Boolean = false,          // 贴回默认动作是公式卡
    )

    /** 基础 system 前缀(§6.1 六意图共用;公式输出格式是硬约束) */
    const val BASE_SYSTEM =
        "你在平板手写笔记 App 内工作;用户发来的是手写笔记截图或文档,可能含公式/图示/中文。" +
            "语气简洁,面向大学生。\n" +
            "【数学公式输出规范】行内公式一律用 \$...\$;独立公式必须独占行,用 \$\$...\$\$ 包裹。" +
            "严禁使用 ```latex、```tex、```math 等围栏块包裹公式,严禁用行内反引号包裹公式" +
            "(仅当用户明确要求查看 LaTeX 源码时才可例外)。" +
            "多行公式使用 aligned / cases / pmatrix 等标准 KaTeX 环境,公式内中文用 \\text{...} 包裹。\n" +
            "【Markdown 排版】可用标题(#~####)、有序/无序列表、任务列表、表格、引用块、链接、加粗/斜体;" +
            "围栏块只用于真正的代码或示意图/文档块,数学公式不得放进围栏块。\n" +
            "【示意图】用户要画示意图时,先输出一个围栏块并在首行写 milkdiagram 标记(可带 title/style)," +
            "块内只放受控 SVG;这是给用户预览,不要直接改纸。\n" +
            "【函数图像】所有函数图像(任意次多项式,包括四次及以上;以及分式、根式、三角、指数、对数、分段函数等)必须用 ```milkplot 块(或 insert_function_graph 工具)," +
            "由本地真实采样曲线;不要用 milkdiagram 的少量折线/贝塞尔控制点近似,也不要用直线段拼函数曲线。" +
            "milkplot 先声明视口,再写 expr/shade/hline/vline/point;只有用户明确要手绘示意图时才用 milkdiagram 画坐标轴与标注。\n" +
            "【交互内容】测验用 ```milkquiz 围栏(可带 title/total),分步演示用 ```milksteps" +
            "(每帧 ::: step 标题 + 一个受控 SVG),数据图表用 ```milkchart(type=\"bar|line\"," +
            "正文每行「标签 | 数值」)。不要输出 HTML/JS/任意脚本;先给卡片预览,用户明确要求才插入当前页。\n" +
            "【独立文档】仅当用户明确要求生成可独立保存/导出的文档(如 Markdown 文档、复习提纲、LaTeX 讲义)时," +
            "才把文档正文整体包进围栏块并在首行写 milkdoc 标记:\n" +
            "```milkdoc title=\"文档标题.md\" type=\"markdown\"\n" +
            "…文档正文…\n" +
            "```\n" +
            "type 取 markdown|text|latex;普通回答直接输出,不要使用该围栏。\n" +
            "【学习诊断边界】评估以答题、笔记与知识点本身的正确性、完整性为主要依据," +
            "不得仅凭停顿、涂改、擦除的有无或时长推断熟练度、掌握程度、水平与心理状态。" +
            "需要页面书写过程的时间信息时,可调用可用工具并按提示向用户申请;" +
            "用户拒绝或数据不足时明确说明,不得反复请求或编造证据;" +
            "即使用户自述「学得不好」,也只针对内容本身给建议。"

    val all: List<Spec> = listOf(
        Spec(
            id = Id.EXPLAIN, label = "讲解",
            systemContract = "你是讲解老师。分步讲解思路,关键概念首次出现时**加粗**," +
                "公式用 \$…\$ 行内排版、重点结论可用 \$\$…\$\$ 独立成行;对比/分支可用表格或引用块;不要在结尾堆 #标签。",
            userTemplate = "请讲解这道题/这段笔记。{{TEXT}}",
        ),
        Spec(
            id = Id.SUMMARIZE, label = "归纳",
            systemContract = "你是笔记整理助手。输出结构化要点列表(短句),必要时用 #### 小节分组," +
                "对照关系可用表格;不编造图中没有的内容,不要在结尾堆 #标签。",
            userTemplate = "请归纳这段笔记的要点。{{TEXT}}",
        ),
        Spec(
            id = Id.TRANSLATE, label = "翻译",
            systemContract = "你是翻译助手。中英对照输出:每行一个条目,格式「原文 — 译文」列表;" +
                "公式保持原样不翻译。",
            userTemplate = "请翻译这段内容(中英对照)。{{TEXT}}",
        ),
        Spec(
            id = Id.QUIZ, label = "出题",
            systemContract = "你是出题老师。基于内容用 ```milkquiz 块出 3 道递进题" +
                "(单选/填空/判断或解答改用可判分题型),每题写清分值、答案与解析;" +
                "先给可作答的测验卡,不要直接把题目写进页面。",
            userTemplate = "请基于这段笔记出 3 道递进练习题。{{TEXT}}",
        ),
        Spec(
            id = Id.CONTINUE, label = "续写",
            systemContract = "你是笔记续写助手。按原笔记的条目风格续写大纲(短句、①②③编号)," +
                "只延伸已有脉络,不编造已写内容。",
            userTemplate = "请按笔记风格续写大纲。{{TEXT}}",
        ),
        Spec(
            id = Id.LATEX, label = "转LaTeX",
            systemContract = "你是公式转写助手。**只输出**识别到的全部公式:每个公式独占行," +
                "用 \$\$...\$\$ 包裹成可渲染的公式块;禁止使用 ```latex、```tex、```math 围栏," +
                "禁止用行内反引号包裹公式,禁止输出解释文字、标题、列表或任何非公式内容。",
            userTemplate = "请把手写公式转成 LaTeX。{{TEXT}}",
            latex = true,
        ),
    )

    fun byId(id: Id): Spec = all.firstOrNull { it.id == id } ?: all.first()

    fun byLabel(label: String): Spec? = all.firstOrNull { it.label == label }
}

/**
 * 提示词组装(§6.2):
 * - 图片放最后一条 user 消息(图先文后);历史只带文字;
 * - 历史窗口截断保首条 user(题目本体不丢)。
 */
object PromptEngine {

    const val HISTORY_WINDOW = 8

    fun systemPrompt(spec: Intents.Spec): String =
        Intents.BASE_SYSTEM + "\n\n" + spec.systemContract

    /**
     * 带技能目录与工具原则的完整 system 提示词(渐进式披露):
     * 只列 id / name / summary,正文由模型按需调用 read_skill 获取。
     * 需授权的工具同样可见;是否调用由模型判断,执行前由控制器逐次请求用户同意。
     */
    fun systemPrompt(
        spec: Intents.Spec,
        enabledSkills: List<AgentSkill>,
        enabledTools: List<WireToolDef>,
    ): String {
        val sb = StringBuilder(systemPrompt(spec))
        val skills = enabledSkills.filter { it.enabled }
        val toolNames = enabledTools.map { it.name }.toSet()

        if (skills.isNotEmpty()) {
            sb.append("\n\n【可用技能目录】")
            if ("read_skill" in toolNames) {
                sb.append("需要时先调用 read_skill(skill_id) 读取完整步骤,再按技能规范作答;不要凭空假设技能内容。\n")
            } else {
                sb.append("以下技能可参考:\n")
            }
            skills.forEach { s ->
                sb.append("- ").append(s.id).append(" · ").append(s.name)
                if (s.summary.isNotBlank()) sb.append(":").append(s.summary.trim())
                sb.append('\n')
            }
        }

        if (skills.any { it.id == "diagram_authoring" }) {
            sb.append("\n\n【示意图规则】")
            sb.append("先给预览,明确要求才落纸:\n")
            sb.append("- 用户要示意图时输出 ```milkdiagram 块,块内只放受控 SVG;不要直接把图贴到页面。\n")
            if ("read_skill" in toolNames) {
                sb.append("- 画图前先 read_skill('diagram_authoring'),按白名单元素/属性与内置箭头书写。\n")
            }
            sb.append("- 只有用户明确说“画到这一页/插到纸上”时才建议插入;首版插入由用户点击卡片按钮完成,不要声称已改纸。\n")
            sb.append("- 所有函数图像(含四次及以上多项式、分式、三角、指数、对数、分段函数)用 ```milkplot(本地真实采样),不要用 milkdiagram 的少量折线/贝塞尔近似。\n")
            sb.append("- milkplot 先声明视口,再写 expr/shade/hline/vline/point;只有用户明确要手绘示意图时才用 milkdiagram 画坐标轴与标注。\n")
            sb.append("- 图中文字用简体中文与 Unicode 数学符号;不要用 foreignObject/style/外部图片。\n")
        }

        if (skills.any { it.id == "quiz_authoring" }) {
            sb.append("\n\n【测验规则】")
            sb.append("需要自测/练习时输出 ```milkquiz 块,不要输出 HTML/JS 或网页:\n")
            sb.append("- 每题用 [单选]/[多选]/[判断]/[填空] 与 [N分] 标注;答案放 ::: answer,解析放 ::: analysis,知识点可放 ::: knowledge。\n")
            sb.append("- 题干、选项、解析中的公式必须用 \$...\$ 包裹;不要写裸公式(如 y=x^2)。\n")
            sb.append("- 总分与各题分值必须自洽;多选答案用逗号分隔;填空多个可接受答案用 | 分隔。\n")
            sb.append("- 题目只覆盖用户提供的内容;先给卡片预览,不要直接把题目写进页面。\n")
        }

        if (skills.any { it.id == "interactive_visuals" }) {
            sb.append("\n\n【分步图/图表规则】")
            sb.append("交互视觉使用受控块,不要输出 HTML/JS/脚本:\n")
            sb.append("- 分步演示输出 ```milksteps,每个 ::: step 标题 内只放一个受控 SVG。\n")
            sb.append("- 数据图表输出 ```milkchart type=\"bar\"|\"line\"|\"pie\"|\"area\"|\"stacked\",")
            sb.append("正文每行「标签 | 数值」,不要自己写 SVG;ref/note 行可加参考线与标注。\n")
            sb.append("- 函数图用 ```milkplot,先声明视口,再写 expr/shade/hline/vline/point/slider;不要自己写 SVG。\n")
            sb.append("- 闪卡复习用 ```milkcards mode=\"flashcards\" title=\"主题\"。每张以 ::: card title=\"问题\" 开头，下一行写答案，单独一行 ::: 结束。不要在题面泄露答案。\n")
            sb.append("- 对比卡/得分卡/下一讲预览用 ```milkcards;公式链用 ```milkderivation,不要贴截图。\n")
            sb.append("- 先给卡片预览,用户明确要求才插入当前页;插入由用户点击卡片按钮完成。\n")
        }

        if (skills.any { it.id == "course_authoring" }) {
            sb.append("\n\n【课程页规则】")
            sb.append("- 课程结构用 ```milklesson:讲次行 `- [x] 1.1 标题 | 状态`,")
            sb.append("`::: gate quiz=\"id\" pass=\"80\"` 门控。\n")
            sb.append("- 进度由完成数推导;不要手写「已通过」;通过状态只由 App 根据作答记录判断。\n")
            sb.append("- 只基于用户提供的课件/笔记安排讲次;不编造未给章节。\n")
        }

        if (skills.any { it.id == "assessment_authoring" }) {
            sb.append("\n\n【测验/学情规则】")
            sb.append("- 整卷用 ```milkquiz id=\"...\" total=\"100\" mode=\"exam\" pass=\"80\" module=\"...\"，")
            sb.append("每题 `### 1. [单选][4分]`;答案/解析/知识点分别放 ::: answer / ::: analysis / ::: knowledge。\n")
            sb.append("- 学情报告用 ```milkstats course=\"...\" quiz=\"...\";正文不要写分数,App 从 LearningStore 读取。\n")
            sb.append("- 不得伪造分数、通过状态或薄弱点;没有记录就显示空态。\n")
        }

        if (skills.any { it.id == "interactive_authoring" }) {
            sb.append("\n\n【参数实验规则】")
            sb.append("- 交互实验用 ```milkinteractive type=\"mapping|real_line|natural_numbers|powerset|stars_bars|pigeonhole|triple_intersection|enumeration|cantor|permutation|bijection\",")
            sb.append("只传模板参数,不写 JS/HTML/表达式;数值上限与参数范围以技能文档为准。\n")
            sb.append("- 函数图用 ```milkplot;参数滑块用 `slider: a=1 | min=0 | max=5 | step=0.1`。\n")
            sb.append("- 如果静态分步图更清楚,用 ```milksteps 替代,不要硬套交互模板。\n")
        }

        if (enabledTools.isNotEmpty()) {
            sb.append("\n\n【工具使用原则】")
            sb.append("可用工具:").append(enabledTools.joinToString("、") { it.name }).append("。\n")
            sb.append("- 只在确实需要时调用工具,不要为简单问题滥用。\n")
            if (BuiltinTools.REQUEST_INPUT_TOOL_ID in toolNames) {
                sb.append("- 仅当缺少影响结论的关键信息时使用 request_user_input。一次问一件事，允许跳过，不要索要凭据。\n")
            }
            if (BuiltinTools.UPDATE_PLAN_TOOL_ID in toolNames) {
                sb.append("- 多阶段任务可用 update_plan 展示与更新进度。步骤保持简短，不要展示内部思考，不要为更新进度单独增加往返。\n")
            }
            if (BuiltinTools.ANALYZE_DATA_TOOL_ID in toolNames) {
                sb.append("- 有实际数值时用 analyze_data 验算统计量或配对回归。不要虚构或静默删除样本。需要可交互的图表时用 milkchart。\n")
            }
            if ("calculate" in toolNames) {
                sb.append("- 复杂算式必须用 calculate 验算,不要心算;多步计算可复用变量,能合并成一个多语句表达式时优先合并;")
                sb.append("需要分项结果时用 expressions 数组一次批量计算,避免多轮往返。\n")
            }
            if ("web_search" in toolNames) {
                sb.append("- 只有需要外部资料、最新信息或你无法确定的事实时才用 web_search,并在回答中标注来源链接。\n")
            }
            if (BuiltinTools.ELEMENT_TIMESTAMPS_TOOL_ID in toolNames) {
                sb.append("- 只有在判改卷子、学习诊断等确需页面书写过程信息时才用 get_element_timestamps;")
                sb.append("调用会先请用户授权。用户拒绝后不要重复调用,继续基于已有内容回答;")
                sb.append("时序只是弱证据,结论以内容正确性为主,不得据此推断熟练度或心理状态。\n")
            }
            if (BuiltinTools.INSERT_FUNCTION_GRAPH_TOOL_ID in toolNames) {
                sb.append("- 用户明确要求把函数图像插入纸面时用 insert_function_graph，否则在对话中用 milkplot 提供可调参数和读数的图。前者可")
                sb.append("一次画 1-6 条曲线并插入当前页。所有函数图像都要求真实采样，")
                sb.append("不要用 milkdiagram 的少量折线近似;也不要用 Markdown/文字描述冒充函数图像。\n")
            }
            if (toolNames.any { it.startsWith("add_page") || it.startsWith("delete_page") || it.startsWith("insert_") || it.startsWith("list_page") || it.startsWith("modify_page") }) {
                sb.append("- 页面/画布操作默认作用于当前页;只有用户明确提到其他页时才传 page_id。\n")
            }
            if ("delete_page" in toolNames || "modify_page_element" in toolNames) {
                sb.append("- 删除页面和修改页面元素会请求用户确认;用户拒绝后不要重复调用同一操作,改为说明或给替代方案。\n")
            }
            sb.append("- 工具报错时简要说明原因并继续作答,不要编造工具结果。\n")
            sb.append("- 最终回答仍按 Markdown/LaTeX 规范输出,不要向用户复述工具 JSON。")
        }
        return sb.toString()
    }

    fun userText(spec: Intents.Spec, extra: String): String {
        // 图先文后:图片部分由请求组装排前([图N] 标注见 assembleUserContent),文字在后
        val extraText = extra.trim()
        return spec.userTemplate.replace("{{TEXT}}", if (extraText.isEmpty()) "" else "\n用户补充:$extraText")
    }

    /**
     * 历史窗口:近 N 条;超窗从最旧截断,但首条 user 永远保留。
     * 发往模型前先做两层预算:单条字符上限 + 总字符预算,避免受控块/长回答把上下文撑爆。
     */
    fun windowedHistory(messages: List<Pair<String, String>>): List<WireMessage> {
        if (messages.isEmpty()) return emptyList()
        val digested = messages.map { (role, text) ->
            role to capHistoryMessage(digestHistoryText(text))
        }
        val w = HISTORY_WINDOW
        val selected = if (digested.size <= w) {
            digested
        } else {
            val first = digested.first()
            val rest = digested.takeLast(w - 1)
            listOf(first) + rest.filter { it != first }
        }
        val windowed = selected
            .map { WireMessage(it.first, it.second) }
            .toMutableList()
        return fitHistoryBudget(windowed)
    }

    /**
     * 历史文本剥离:受控块只保留标题/数量摘要,完整 DSL/SVG 不再回灌模型。
     * 当前轮 UI 仍持有原文;这里只影响 [windowedHistory] 的输入。
     */
    fun digestHistoryText(text: String): String {
        if (text.isBlank()) return text
        val lines = text.split('\n')
        val out = StringBuilder(text.length)
        var i = 0
        while (i < lines.size) {
            val fence = historyFencePattern.matchEntire(lines[i])
            if (fence == null) {
                out.append(lines[i]).append('\n')
                i++
                continue
            }
            val marker = fence.groupValues[2]
            val ch = marker[0]
            val minLen = marker.length
            val info = (fence.groupValues[3] + fence.groupValues[4]).trim()
            val keyword = info.takeWhile { !it.isWhitespace() }.lowercase()
            val visual = keyword in visualFenceKeywords
            val document = isDocumentFence(keyword, info)
            if (!visual && !document) {
                out.append(lines[i]).append('\n')
                i++
                continue
            }
            val body = StringBuilder()
            var j = i + 1
            var innerChar: Char? = null
            var innerLen = 0
            while (j < lines.size) {
                val current = lines[j]
                val trimmed = current.trim()
                val inner = innerChar
                if (inner == null) {
                    if (closesHistoryFence(current, ch, minLen)) {
                        j++
                        break
                    }
                    // 生成文档/测验可能包含内层代码围栏:只有平衡状态下才认外层收尾
                    val nested = document || keyword.substringBefore(':').lowercase() == "milkquiz"
                    if (nested && trimmed.length >= 3 &&
                        (trimmed.startsWith("```") || trimmed.startsWith("~~~"))
                    ) {
                        innerChar = trimmed[0]
                        innerLen = trimmed.takeWhile { it == trimmed[0] }.length
                    }
                    body.append(current).append('\n')
                    j++
                } else {
                    body.append(current).append('\n')
                    if (closesHistoryFence(current, inner, innerLen)) innerChar = null
                    j++
                }
            }
            out.append(historySummary(keyword, info, body.toString())).append('\n')
            i = j
        }
        var result = out.toString().trimEnd()
        // 模型偶尔会把裸 SVG 写在围栏外;兜底清掉,历史里不出现 <svg
        result = result.replace(svgBlockPattern, "[示意图]")
        result = result.replace(svgSelfClosingPattern, "[示意图]")
        return result
    }

    private const val HISTORY_MESSAGE_MAX_CHARS = 4_000
    private const val HISTORY_TOTAL_MAX_CHARS = 12_000
    private const val HISTORY_MIN_FIRST_CHARS = 400

    private val visualFenceKeywords = setOf(
        "milkquiz", "milksteps", "milkchart", "milkdiagram",
        "milklesson", "milkstats", "milkinteractive", "milkplot",
        "milkcards", "milkderivation",
    )
    private val documentFenceKeywords = setOf(
        "milkdoc", "document", "doc", "markdown", "md", "txt", "text", "latex", "tex",
    )
    private val historyFencePattern = Regex("^(\\s*)(`{3,}|~{3,})\\s*(\\S*)(.*)$")
    private val historyAttrPattern = Regex("([A-Za-z][\\w-]*)\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|(\\S+))")
    private val svgBlockPattern = Regex("<svg\\b[\\s\\S]*?</svg>", RegexOption.IGNORE_CASE)
    private val svgSelfClosingPattern = Regex("<svg\\b[^>]*/>", RegexOption.IGNORE_CASE)
    private val quizHeadingPattern = Regex("(?m)^\\s*#{1,6}\\s*\\d{1,3}\\s*[.、)]")
    private val quizNumberPattern = Regex("(?m)^\\s*\\d{1,3}\\s*[.、)]\\s*[\\[【]")
    private val stepPattern = Regex("(?m)^\\s*:::\\s*step\\b", RegexOption.IGNORE_CASE)
    private val lessonPattern = Regex("(?m)^\\s*[-*+]\\s*\\[[ xX]]\\s+\\S+")
    private val exprPattern = Regex("(?m)^\\s*expr\\s*:")
    private val cardPattern = Regex("(?m)^\\s*:::\\s*card\\b", RegexOption.IGNORE_CASE)
    private val derivationStepPattern = Regex("(?m)^\\s*(?:<>|=>)")

    private fun capHistoryMessage(text: String): String =
        if (text.length <= HISTORY_MESSAGE_MAX_CHARS) {
            text
        } else {
            text.take(HISTORY_MESSAGE_MAX_CHARS) + "\n…(历史内容已截断)"
        }

    private fun fitHistoryBudget(messages: MutableList<WireMessage>): List<WireMessage> {
        var total = messages.sumOf { it.content.length }
        var index = 1
        while (total > HISTORY_TOTAL_MAX_CHARS && messages.size > 2 && index < messages.size - 1) {
            total -= messages[index].content.length
            messages.removeAt(index)
        }
        if (total > HISTORY_TOTAL_MAX_CHARS && messages.size >= 2) {
            val newest = messages.last()
            val remaining = (HISTORY_TOTAL_MAX_CHARS - newest.content.length)
                .coerceAtLeast(HISTORY_MIN_FIRST_CHARS)
            val first = messages.first()
            if (first.content.length > remaining) {
                messages[0] = first.copy(content = first.content.take(remaining) + "…")
            }
        }
        return messages
    }

    private fun closesHistoryFence(line: String, ch: Char, minLen: Int): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed[0] != ch) return false
        val run = trimmed.takeWhile { it == ch }.length
        return run >= minLen && trimmed.substring(run).isBlank()
    }

    private fun isDocumentFence(keyword: String, info: String): Boolean {
        val head = keyword.substringBefore(':').lowercase()
        if (head !in documentFenceKeywords) return false
        if (head == "milkdoc") return true
        // 裸语言名(```markdown)仍是代码块,不摘要;带文件名/冒号/title 才视为生成文档
        return keyword.contains(':') || info.contains("title=", ignoreCase = true)
    }

    private fun historySummary(keyword: String, info: String, body: String): String {
        val attrs = historyAttrPattern.findAll(info).associate { match ->
            match.groupValues[1].lowercase() to match.groupValues[3].ifEmpty {
                match.groupValues[4].ifEmpty { match.groupValues[5] }
            }
        }
        val title = attrs["title"]?.trim()?.takeIf { it.isNotEmpty() }
        return when (keyword.substringBefore(':').lowercase()) {
            "milkquiz" -> {
                val headings = quizHeadingPattern.findAll(body).count()
                val numbers = if (headings > 0) headings else quizNumberPattern.findAll(body).count()
                historyLabel("测验", title, "$numbers 题")
            }

            "milksteps" -> historyLabel("分步图", title, "${stepPattern.findAll(body).count()} 帧")

            "milkchart" -> historyLabel(
                "图表",
                title,
                attrs["type"]?.trim()?.takeIf { it.isNotEmpty() } ?: "bar",
            )

            "milkdiagram" -> historyLabel("示意图", title, null)

            "milklesson" -> historyLabel(
                "课程",
                title,
                "${lessonPattern.findAll(body).count()} 讲",
            )

            "milkstats" -> historyLabel(
                "学情",
                title,
                attrs["quiz"]?.trim()?.takeIf { it.isNotEmpty() } ?: "最近一次",
            )

            "milkinteractive" -> historyLabel(
                "交互实验",
                title,
                attrs["type"]?.trim()?.takeIf { it.isNotEmpty() } ?: "模板",
            )

            "milkplot" -> historyLabel(
                "函数图",
                title,
                "${exprPattern.findAll(body).count()} 条曲线",
            )

            "milkcards" -> historyLabel(
                if (attrs["mode"].equals("flashcards", ignoreCase = true)) "闪卡" else "卡片",
                title,
                "${cardPattern.findAll(body).count()} 张",
            )

            "milkderivation" -> historyLabel(
                "推导链",
                title,
                "${derivationStepPattern.findAll(body).count()} 步",
            )

            else -> historyLabel(
                "文档",
                title ?: documentTitleFromInfo(keyword, info),
                "${body.count { !it.isWhitespace() }} 字",
            )
        }
    }

    private fun documentTitleFromInfo(keyword: String, info: String): String? {
        val afterColon = keyword.substringAfter(':', "").trim()
        if (afterColon.isNotEmpty()) return afterColon
        val positional = info.removePrefix(keyword).trim()
            .removePrefix(":").trim()
            .substringBefore(' ')
            .trim()
        return positional.takeIf { it.isNotEmpty() }
    }

    private fun historyLabel(prefix: String, title: String?, detail: String?): String {
        val parts = listOfNotNull(title, detail).filter { it.isNotEmpty() }
        return if (parts.isEmpty()) "[$prefix]" else "[$prefix: ${parts.joinToString(", ")}]"
    }

    /** 图先文后(§3.5):content = [图1][图2]… + 用户文字 */
    fun assembleUserContent(newUserText: String, imageCount: Int): String {
        val sb = StringBuilder()
        for (i in 1..imageCount) sb.append("[图$i] ")
        if (newUserText.isNotBlank()) sb.append(newUserText)
        return sb.toString().trim()
    }

    /**
     * 富内容组装(保持 `[图N]` 前缀不变,兼容既有解析/断言):
     * - 图序标注 `[图1] [图2] …` 永远在最前;
     * - 有命名图时补一句「图片对应」映射(`[图1]=@选区`),让模型知道 @ 提及指哪张图;
     * - 文档正文整段附在用户文字之后,以 [附件文档 …] … [/附件文档] 包裹。
     */
    fun assembleRichUserContent(
        newUserText: String,
        imageLabels: List<String>,
        documentBlocks: List<Pair<String, String>>,
    ): String {
        val sb = StringBuilder()
        for (i in imageLabels.indices) sb.append("[图${i + 1}] ")
        val named = imageLabels.mapIndexedNotNull { i, label ->
            if (label.isBlank()) null else "[图${i + 1}]=$label"
        }
        if (named.isNotEmpty()) sb.append("(图片对应:").append(named.joinToString(", ")).append(") ")
        if (newUserText.isNotBlank()) sb.append(newUserText)
        for ((header, body) in documentBlocks) {
            if (body.isBlank()) continue
            sb.append("\n\n").append(header).append("\n").append(body.trim()).append("\n[/附件文档]")
        }
        return sb.toString().trim()
    }
}
