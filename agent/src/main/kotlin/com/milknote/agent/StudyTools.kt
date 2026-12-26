package com.milknote.agent

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** 每次提问都拥有独立的对象身份，旧界面回调不能提交给同名的新问题。 */
class UserQuestion(val question: String, val options: List<String>) {
    companion object {
        const val MAX_ANSWER_LENGTH = 1200
    }
}

internal object RequestUserInputTool : AgentTool {
    override val spec = ToolSpec(
        id = BuiltinTools.REQUEST_INPUT_TOOL_ID,
        defaultDisplayName = "提问",
        defaultDescription = "仅在缺少会影响结果的条件时，向用户提一个简短问题。可给出常用选项，用户也能手填或跳过。不得询问密码、密钥或验证码。",
        category = ToolCategory.INTERACTION,
        parameters = listOf(
            ToolParameter("question", "string", "问题，最多 240 字", required = true),
            ToolParameter("options", "array", "最多 5 个单选项，每项不超过 80 字，省略「其他」", itemType = "string"),
        ),
    )

    override fun describeAction(args: JsonObject, ctx: ToolContext) =
        ToolArgs.string(args, "question")?.trim()?.take(240) ?: spec.defaultDisplayName

    override suspend fun execute(args: JsonObject, ctx: ToolContext): ToolExecResult {
        val question = (args["question"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
        val options = ToolArgs.stringList(args, "options").distinct()
        if (question.isNullOrBlank() || question.length > 240 || options.size > 5 || options.any { it.length > 80 }) {
            return ToolExecResult(false, "需要一个 240 字以内的问题和至多 5 个 80 字以内的选项", "问题格式有误")
        }
        val ask = ctx.requestInput ?: return ToolExecResult(false, "当前无法提问", "无法提问")
        val answer = ask(UserQuestion(question, options))
            ?: return ToolExecResult(true, "用户跳过了问题，不要重复询问。按已有信息继续，必要时说明假设。", "已跳过")
        return ToolExecResult(true, "用户回答了「$question」\n$answer", answer.take(80))
    }
}

@Serializable
data class StudyPlan(val steps: List<String>, val completed: Int) {
    val current: String? get() = steps.getOrNull(completed)

    companion object {
        fun parse(raw: String): StudyPlan? = runCatching {
            val obj = Json.parseToJsonElement(raw) as JsonObject
            val steps = obj["steps"] as JsonArray
            require(steps.size in 2..8)
            val labels = steps.map {
                require(it is JsonPrimitive && it.isString)
                it.content.trim().also { label -> require(label.length in 1..80) }
            }
            val done = if ("completed" in obj) (obj["completed"] as? JsonPrimitive)?.intOrNull ?: return null else 0
            require(done in 0..labels.size)
            StudyPlan(labels, done)
        }.getOrNull()
    }
}

internal object UpdatePlanTool : AgentTool {
    override val spec = ToolSpec(
        id = BuiltinTools.UPDATE_PLAN_TOOL_ID,
        defaultDisplayName = "任务进度",
        defaultDescription = "为复杂的多阶段任务展示或更新简短计划。每次提供全部步骤和已完成数，按实际进度更新。简单问题无需使用。",
        category = ToolCategory.INTERACTION,
        parameters = listOf(
            ToolParameter("steps", "array", "按顺序列出 2–8 步，每步最多 80 字", required = true, itemType = "string"),
            ToolParameter("completed", "integer", "已经完成的前几步，初始为 0", required = true),
        ),
    )

    override suspend fun execute(args: JsonObject, ctx: ToolContext): ToolExecResult {
        val plan = StudyPlan.parse(args.toString())
            ?: return ToolExecResult(false, "需要 2–8 个步骤，已完成数须在 0 和步骤总数之间", "进度格式有误")
        val summary = "${plan.completed}/${plan.steps.size} · ${plan.current ?: "已完成"}"
        return ToolExecResult(true, summary, summary)
    }
}

internal object AnalyzeDataTool : AgentTool {
    override val spec = ToolSpec(
        id = BuiltinTools.ANALYZE_DATA_TOOL_ID,
        defaultDisplayName = "数据分析",
        defaultDescription = "本地计算数值列的总和、均值、四分位数（线性插值）、极值、总体与样本标准差。提供等长 y 时还拟合 y = slope × x + intercept，计算皮尔逊相关系数和决定系数。未定义的量不输出。",
        category = ToolCategory.COMPUTE,
        parameters = listOf(
            ToolParameter("x", "array", "1–${DataAnalysis.MAX_SAMPLES} 个有限数值", required = true, itemType = "number"),
            ToolParameter("y", "array", "可选，按原顺序与 x 配对的数值", itemType = "number"),
        ),
    )

    override suspend fun execute(args: JsonObject, ctx: ToolContext): ToolExecResult {
        fun series(name: String): List<Double> {
            val array = args[name] as? JsonArray ?: throw IllegalArgumentException("$name 必须是数值数组")
            require(array.size in 1..DataAnalysis.MAX_SAMPLES) { "$name 需要 1–${DataAnalysis.MAX_SAMPLES} 个数值" }
            return array.mapIndexed { index, element ->
                (element as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }
                    ?: throw IllegalArgumentException("$name 第 ${index + 1} 项不是有限数值")
            }
        }
        return try {
            val result = DataAnalysis.of(series("x"), if ("y" in args) series("y") else null)
            val unit = if (result.y == null) "个数值" else "组配对数据"
            ToolExecResult(true, Json.encodeToString(result), "${result.x.count} $unit")
        } catch (e: IllegalArgumentException) {
            ToolExecResult(false, e.message.orEmpty(), "数据格式有误")
        }
    }
}
