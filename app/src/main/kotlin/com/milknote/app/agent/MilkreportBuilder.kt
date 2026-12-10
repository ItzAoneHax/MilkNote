package com.milknote.app.agent

import com.milknote.app.ui.agent.StatsDocument
import com.milknote.app.ui.agent.StatsDsl
import com.milknote.app.ui.agent.StatsReport

/**
 * 学情报告装配:StatsDsl 负责纯解析/计算,这里给 app 层一个稳定的入口,
 * 避免卡片直接依赖 DSL 细节。报告只读取 LearningStore 的 attempt,不接触答案正文。
 */
object MilkReportBuilder {

    fun build(document: StatsDocument, state: LearningState?): StatsReport =
        StatsDsl.build(document, state)

    fun build(
        courseId: String,
        quizId: String,
        state: LearningState?,
        fallbackTitle: String = "学情报告",
    ): StatsReport = StatsDsl.build(
        StatsDsl.parse(
            source = "",
            fallbackTitle = fallbackTitle,
            courseHint = courseId,
            quizHint = quizId,
        ),
        state,
    )
}
