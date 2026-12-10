package com.milknote.agent

import kotlinx.serialization.Serializable

// =====================================================================
// 核心类型(AGENT-BACKEND.md §2.3 / §3 / §4.3 / §7)
// 本模块不依赖 ink-engine / note-domain:页面渲染走 SnipSource 端口,
// 批注写入走 AnnotationSink 端口(装配在 app 层)。
// =====================================================================

/** 视觉能力来源(§3.4 声明式约束) */
enum class VisionSource { PRESET, METADATA, DECLARED }

/** 候选模型(预设=已验证视觉;自定义=用户声明;OpenRouter=元数据) */
@Serializable
data class ModelInfo(
    val id: String,
    val displayName: String = id,
    val vision: Boolean = true,
    val visionSource: String = VisionSource.PRESET.name,
    val maxImages: Int = 8,
    /** 该模型可选思考档位(ReasoningEffort.name,递进序,OFF 在列=可显式关闭;空=仅 AUTO) */
    val thinkingLevels: List<String> = emptyList(),
    /** 上下文窗口(千 tokens;0=未知,UI 显示 —;harness ModelRow 同款容量位) */
    val contextWindowK: Int = 0,
    /** 最大输出(千 tokens;0=未知) */
    val maxTokensK: Int = 0,
    val priceInPerM: Double? = null,   // ¥/1M tokens(可空)
    val priceOutPerM: Double? = null,
    /**
     * 该模型的协议覆盖(null=跟随 profile 默认):同一家网关的不同模型可能分属
     * ChatCompletions / Messages / Responses(OpenCode Go 即如此),按模型分发才不串线。
     */
    val protocol: Protocol? = null,
)

/** 图片 base64 组装风格(§3.5:GLM 端点裸 base64,其余 data URI) */
@Serializable
enum class ImageStyle { DATA_URI, RAW_BASE64 }

/** 对话协议(A2:Anthropic 原生 /v1/messages 与 OpenAI 兼容并存;B 增补 Responses API) */
@Serializable
enum class Protocol { OPENAI_COMPATIBLE, ANTHROPIC, OPENAI_RESPONSES }

/**
 * 思考强度档位(A2.3,pi-ai 同款递进序):每家可选档位不同 —— 由 ModelInfo.thinkingLevels
 * 按模型声明(UI 只显示真支持的档),分发层按厂商格式翻译(§3.8):
 * OpenAI reasoning_effort、DeepSeek thinking.type+effort(low/high/max,无 medium)、
 * GLM(zai) thinking.type+reasoning_effort、Qwen enable_thinking、
 * OpenRouter reasoning.effort、Anthropic thinking.budget_tokens。
 * AUTO = 不发任何思考参数,跟随模型默认。
 */
enum class ReasoningEffort { AUTO, OFF, MINIMAL, LOW, MEDIUM, HIGH, XHIGH, MAX }

/** 用户自填的配置单元(§3.2):一家端点 + 一个 Key 引用 + N 模型 */
@Serializable
data class ProviderProfile(
    val id: String,
    val presetId: String? = null,      // 预设来源(自定义=null)
    val title: String,
    val baseUrl: String,
    val apiKeyAlias: String,           // KeyVault 引用,明文 Key 不落此表
    val models: List<ModelInfo> = emptyList(),
    val activeModelId: String = "",
    val imageStyle: ImageStyle = ImageStyle.DATA_URI,
    val protocol: Protocol = Protocol.OPENAI_COMPATIBLE,
    /** 流式是否携带 stream_options.include_usage(400 自适应关闭后回写 false) */
    val streamOptionsEnabled: Boolean = true,
    /** 思考强度档位(ReasoningEffort.name;AUTO=不发参数) */
    val reasoningEffort: String = ReasoningEffort.AUTO.name,
) {
    fun activeModel(): ModelInfo? = models.firstOrNull { it.id == activeModelId }
        ?: models.firstOrNull { it.vision }

    /** 实际分发协议:模型级覆盖优先,否则 profile 默认(OpenCode Go 一家多协议) */
    fun effectiveProtocol(modelId: String): Protocol =
        models.firstOrNull { it.id == modelId }?.protocol ?: protocol
}

/** 页引用(PageBound;Global 为 M3 Projection 预留) */
@Serializable
data class PageRef(val notebookId: String, val pageId: String)

/** 附件(§4.3):内容寻址落盘 <nb>.milk/agent/att/<sha1>.png|jpg|md|txt */
@Serializable
data class Attachment(
    val id: String,
    val file: String,                 // 相对 notebook .milk 目录:agent/att/<sha1>.png
    val sha1: String,
    val widthPx: Int,
    val heightPx: Int,
    val source: Source,
    val logicalName: String,          // snip_1246×742.png(附件卡显示名)
    val redacted: Int = 0,            // 脱敏涂抹处数(M2 恒 0,ML Kit 在 M3 边界外)
    val mimeType: String = "image/png",
    val mentionName: String = "",     // @ 提及名(选区/第1页/讲义.pdf;空=不可 @)
    val pageRangeLabel: String = "",  // 多页附件的页码范围标签(如「第1-3页」)
    val textContent: String = "",     // 文档正文预览;全文另存 agent/att/<sha1>.md|txt
    val pageFiles: List<String> = emptyList(),   // 多页文档逐页图(agent/att/<sha1>.png)
) {
    enum class Source {
        SNIP, FULL_PAGE, EXTRA_PAGE, PROJECTION,
        /** 系统相册/粘贴带入的图片(非页面渲染) */
        SYSTEM_IMAGE,
        /** Markdown 文档 */
        MARKDOWN_DOC,
        /** PDF(逐页渲染;pageFiles) */
        PDF_DOC,
        /** PPT/PPTX(逐页渲染;pageFiles) */
        PPT_DOC,
        /** 纯文本文档 */
        TEXT_DOC,
    }

    /** 是否图片型附件(计入视觉预算) */
    val isImage: Boolean get() = mimeType.startsWith("image/")
}

/**
 * 模型档位:摘要跟随聊天模型(INHERIT_CHAT)或指定 profile+model(CUSTOM)。
 * CUSTOM 允许非视觉模型(摘要只需文本能力),失效时静默回退到 INHERIT_CHAT。
 */
@Serializable
enum class SummaryModelMode { INHERIT_CHAT, CUSTOM }

/** 会话摘要配置(随 ProfileBook 落盘,跨设备配置一致) */
@Serializable
data class SummaryConfig(
    val enabled: Boolean = true,
    val mode: SummaryModelMode = SummaryModelMode.INHERIT_CHAT,
    val profileId: String? = null,
    val modelId: String? = null,
)

// ---- 会话模型(§7.1) ----

@Serializable
data class AgentMessage(
    val id: String,
    val role: Role,
    val sentAt: Long,
    val text: String,                            // 用户补充文字 / 助手累积文本
    val reasoning: String = "",                  // 助手侧:思考过程(默认折叠展示)
    val attachments: List<Attachment> = emptyList(),
    val intent: String? = null,                  // 首条用户消息记录
    val modelId: String? = null,                 // 助手侧:实际使用的模型
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val phase: String = Phase.DONE.name,         // SENDING/STREAMING/DONE/FAILED/INTERRUPTED
    val insertedAnnotationId: String? = null,    // 插入批注幂等标记(§9)
    /** 首个内容/思考 token → 完成 的耗时(ms);0=未测量(旧数据) */
    val generationMs: Long = 0L,
    /** 本轮工具调用轨迹(随消息落盘,重开会话可回看) */
    val toolTraces: List<ToolTrace> = emptyList(),
    /** 文本/工具调用的有序时间线;旧会话为空时回退到 text + toolTraces */
    val segments: List<AssistantSegment> = emptyList(),
) {
    enum class Role { USER, ASSISTANT }

    enum class Phase { SENDING, STREAMING, DONE, FAILED, INTERRUPTED }
}

@Serializable
data class AgentSession(
    val id: String,
    val notebookId: String,
    val pageId: String,
    val createdAt: Long,
    val updatedAt: Long,
    val providerId: String,
    val modelId: String,
    val messages: List<AgentMessage> = emptyList(),
    val title: String = "",                      // 会话标题(默认取首条用户消息)
    val summary: String = "",                    // AI 摘要(会话列表展示)
    val summaryUpdatedAt: Long = 0L,
    val summaryMessageCount: Int = 0,            // 生成摘要时的已完成消息数(增量刷新基准)
    val summaryModelId: String = "",             // 实际生成摘要的模型
)

// ---- 对话协议(§3.1 / §3.5 OpenAI 兼容) ----

/**
 * 请求 wire 消息(历史仅文字;图片永远只进最后一条 user,§6.2 图不重发)。
 * 工具调用轮次中:
 * - assistant 消息携带 [toolCalls];
 * - tool 消息以 [toolCallId] 关联调用,内容为工具结果。
 */
data class WireMessage(
    val role: String,
    val content: String,
    val toolCalls: List<ToolCall> = emptyList(),
    val toolCallId: String? = null,
    val toolName: String? = null,
)

data class ChatRequest(
    val model: String,
    val system: String,
    val history: List<WireMessage> = emptyList(),
    val newUserText: String,
    val images: List<String> = emptyList(),   // base64(无前缀),语义序:选区在前
    val imageMediaTypes: List<String> = emptyList(),   // 与 images 对应("image/png"/"image/jpeg";缺省 png)
    val imageStyle: ImageStyle = ImageStyle.DATA_URI,
    val temperature: Double = 0.3,
    val maxTokens: Int? = null,               // 测试连接 =1
    val stream: Boolean = true,
    val reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO,
    /** 会话标识(OpenCode Go 的 x-opencode-session 头;null=按 profile 派生稳定值) */
    val sessionId: String? = null,
    /** 本轮可用工具声明(空 = 普通对话,不发起工具调用) */
    val tools: List<WireToolDef> = emptyList(),
    /** 多轮工具调用续写:assistant(tool_calls) + tool 结果,追加在当前 user 之后 */
    val continuationMessages: List<WireMessage> = emptyList(),
)

sealed interface ChatEvent {
    data class Delta(val text: String) : ChatEvent
    /** 思考过程增量(DeepSeek reasoning_content / Anthropic thinking_delta;默认折叠展示) */
    data class Thinking(val text: String) : ChatEvent
    /**
     * finish_reason 见到但流未终止(pi-ai hasFinishReason 同款):
     * 完成判定只认它 —— [DONE] 只是流终止符;后续帧(如 include_usage 的 usage-only 帧)仍要吃。
     */
    data class Finish(val reason: String) : ChatEvent
    data class Usage(val promptTokens: Int, val completionTokens: Int) : ChatEvent
    /** 模型请求调用工具(流解析完成一次完整调用后发出;排在 Done 之前) */
    data class ToolCallReady(val call: ToolCall) : ChatEvent
    data class Done(val finishReason: String?) : ChatEvent
    data class Error(val error: AgentError) : ChatEvent
}

/** 结构化错误(§11 错误矩阵) */
sealed interface AgentError {
    val detail: String

    data object NoProvider : AgentError { override val detail = "未配置视觉模型" }
    data object NotVision : AgentError { override val detail = "该模型非视觉模型,不可选" }
    data class Auth(override val detail: String) : AgentError
    /** retryAfterMs:服务端 Retry-After / retry-after-ms 指示(控制器退避优先采用) */
    data class RateLimit(override val detail: String, val retryAfterMs: Long? = null) : AgentError
    data class Server(override val detail: String) : AgentError
    data class Network(override val detail: String) : AgentError
    data object Timeout : AgentError { override val detail = "网络超时" }
    data class ModelNotVision(override val detail: String) : AgentError
    data class NotFound(override val detail: String) : AgentError
    data object ContextTooLarge : AgentError { override val detail = "上下文过大" }
    data object StreamBroken : AgentError { override val detail = "流提前结束且缺少 finish_reason;点「重试」整轮重发" }
    data object EmptyResponse : AgentError { override val detail = "模型返回了空响应" }   // 可重试,不落空消息(harness EMPTY_RESPONSE)
    data object Cancelled : AgentError { override val detail = "已取消" }
    data class Other(override val detail: String) : AgentError
}

/** 纯 Kotlin 矩形(页坐标 px;不引 android.graphics 以保 JVM 单测) */
data class Rect4(val l: Float, val t: Float, val r: Float, val b: Float) {
    val width: Float get() = r - l
    val height: Float get() = b - t
    val isEmpty: Boolean get() = width <= 0f || height <= 0f

    fun normalized(): Rect4 = Rect4(minOf(l, r), minOf(t, b), maxOf(l, r), maxOf(t, b))

    companion object {
        /** 手指拖出的任意方向矩形 → 正向 */
        fun fromDrag(x0: Float, y0: Float, x1: Float, y1: Float): Rect4 =
            Rect4(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1))
    }
}

/** Provider 兼容性自适配补丁(§3.5):发现即回写 profile 持久化,后续不再抖动 */
data class CompatPatch(
    val imageStyle: ImageStyle? = null,
    val streamOptions: Boolean? = null,
)
