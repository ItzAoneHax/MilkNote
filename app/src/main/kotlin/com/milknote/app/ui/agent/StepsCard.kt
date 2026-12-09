package com.milknote.app.ui.agent

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.diagram.DiagramPreview
import com.milknote.app.diagram.RenderedDiagram
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.theme.LocalMilkWarning
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 分步 SVG 演示卡:逐帧预渲染 + 上一帧/下一帧/播放,错误帧只影响自身。
 * 插入当前帧复用示意图端口(渲染 PNG → ImageElement → 撤销栈),不直接贴 SVG。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StepsCard(
    block: MarkdownLite.Block.Steps,
    onPreviewFrame: ((title: String, subtitle: String, bytes: ByteArray) -> Unit)? = null,
    onInsertFrame: ((svg: String, title: String?) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(MilkRadius.lg)
    val data by produceState<StepsCardData>(
        initialValue = StepsCardData.Loading,
        key1 = block.source,
        key2 = block.title,
    ) {
        value = withContext(Dispatchers.Default) {
            val doc = StepsDsl.parse(block.source, block.title)
            if (doc.frames.isEmpty()) {
                StepsCardData.Failed(doc, "没有可显示的分步帧")
            } else {
                val frames = doc.frames.map { frame -> renderFrame(frame) }
                StepsCardData.Ready(doc, frames)
            }
        }
    }

    var current by remember(block.source) { mutableIntStateOf(0) }
    var playing by remember(block.source) { mutableStateOf(false) }
    val ready = data as? StepsCardData.Ready
    val frameCount = ready?.frames?.size ?: 0
    LaunchedEffect(data) {
        if (ready != null && ready.frames.isNotEmpty()) {
            current = current.coerceIn(0, ready.frames.lastIndex)
        }
        if (ready == null) playing = false
    }
    LaunchedEffect(playing, ready) {
        if (!playing) return@LaunchedEffect
        while (playing) {
            delay(1_500L)
            val frames = (data as? StepsCardData.Ready)?.frames ?: break
            if (current < frames.lastIndex) {
                current++
            } else {
                playing = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, cs.outline.copy(alpha = 0.75f), shape)
            .background(cs.surface)
            .padding(MilkSpace.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = MilkIcons.Shapes,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(MilkSpace.sm))
            Text(
                text = ready?.doc?.title ?: block.title?.takeIf { it.isNotBlank() } ?: "分步演示",
                style = MilkText.rowTitle,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(MilkSpace.xs))
            MilkStatusBadge(
                text = if (frameCount > 0) "$frameCount 帧" else "分步",
                tone = MilkStatusTone.ACCENT,
                mono = true,
            )
        }

        when (val state = data) {
            StepsCardData.Loading -> {
                Spacer(Modifier.height(MilkSpace.sm))
                Text("正在准备分步图…", style = MilkText.caption, color = cs.onSurfaceVariant)
            }

            is StepsCardData.Failed -> {
                Spacer(Modifier.height(MilkSpace.sm))
                ErrorLine(state.error)
                state.doc.issues.take(3).forEach { issue ->
                    Text(issue.toString(), style = MilkText.monoMicro, color = cs.onSurfaceVariant)
                }
            }

            is StepsCardData.Ready -> {
                val frame = state.frames[current.coerceIn(0, state.frames.lastIndex)]
                Spacer(Modifier.height(MilkSpace.sm))
                if (state.frames.all { it is FrameRender.Failed }) {
                    ErrorLine("所有分步帧都未能渲染,插入已禁用")
                    Spacer(Modifier.height(MilkSpace.xxs))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = frame.frame.title,
                        style = MilkText.bodyMedium,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "第 ${current + 1} / ${state.frames.size} 帧",
                        style = MilkText.monoMeta,
                        color = cs.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(MilkSpace.xs))
                when (frame) {
                    is FrameRender.Ready -> {
                        if (frame.bitmap != null) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(MilkRadius.md))
                                    .background(DiagramPaper)
                                    .border(1.dp, cs.outline.copy(alpha = 0.35f), RoundedCornerShape(MilkRadius.md))
                                    .padding(MilkSpace.sm),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    bitmap = frame.bitmap,
                                    contentDescription = frame.frame.title,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 260.dp),
                                    contentScale = ContentScale.Fit,
                                )
                            }
                        } else {
                            Text("预览图解码失败", style = MilkText.caption, color = cs.error)
                        }
                        frame.rendered.warnings.take(2).forEach { warning ->
                            Text(warning, style = MilkText.monoMicro, color = LocalMilkWarning.current)
                        }
                    }

                    is FrameRender.Failed -> {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(MilkRadius.md))
                                .background(cs.error.copy(alpha = 0.06f))
                                .padding(MilkSpace.sm),
                        ) {
                            Column {
                                ErrorLine(frame.error)
                                Text(
                                    text = "第 ${frame.frame.index} 帧 · 第 ${frame.frame.line} 行",
                                    style = MilkText.monoMicro,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                state.doc.issues.take(3).forEach { issue ->
                    Spacer(Modifier.height(MilkSpace.xxs))
                    Text(issue.toString(), style = MilkText.monoMicro, color = cs.onSurfaceVariant)
                }

                Spacer(Modifier.height(MilkSpace.sm))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
                    verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
                ) {
                    MilkInlineAction(
                        label = "上一帧",
                        onClick = {
                            playing = false
                            if (current > 0) current--
                        },
                        icon = MilkIcons.ChevronLeft,
                        enabled = current > 0,
                    )
                    MilkInlineAction(
                        label = "下一帧",
                        onClick = {
                            playing = false
                            if (current < state.frames.lastIndex) current++
                        },
                        icon = MilkIcons.ChevronRight,
                        enabled = current < state.frames.lastIndex,
                    )
                    MilkInlineAction(
                        label = if (playing) "暂停" else "播放",
                        onClick = { playing = !playing },
                        icon = if (playing) MilkIcons.Pause else MilkIcons.Play,
                        tone = MilkInlineTone.ACCENT,
                        enabled = state.frames.size > 1,
                    )
                    if (frame is FrameRender.Ready) {
                        onPreviewFrame?.let { preview ->
                            MilkInlineAction(
                                label = "预览",
                                onClick = {
                                    preview(
                                        frame.frame.title,
                                        "${frame.rendered.widthPx}×${frame.rendered.heightPx} · 第 ${frame.frame.index} 帧",
                                        frame.rendered.png,
                                    )
                                },
                                icon = MilkIcons.ExpandOpen,
                            )
                        }
                        onInsertFrame?.let { insert ->
                            MilkInlineAction(
                                label = "插入当前帧",
                                onClick = { insert(frame.frame.svg, frame.frame.title) },
                                icon = MilkIcons.NoteInsert,
                                tone = MilkInlineTone.ACCENT,
                            )
                        }
                    }
                }
            }
        }
    }
}

private suspend fun renderFrame(frame: StepsFrame): FrameRender {
    if (frame.error != null) {
        return FrameRender.Failed(frame, "第 ${frame.index} 帧:$frame.error")
    }
    val result = DiagramPreview.load(frame.svg, "print", STEPS_PREVIEW_LONG_EDGE_PX)
    val rendered = result.rendered
    if (!result.ok || rendered == null) {
        val detail = result.validation.errors.take(2).joinToString(";") { it.toString() }
            .ifBlank { result.error ?: "SVG 校验未通过" }
        return FrameRender.Failed(frame, "第 ${frame.index} 帧:$detail")
    }
    val bitmap = runCatching {
        BitmapFactory.decodeByteArray(rendered.png, 0, rendered.png.size)?.asImageBitmap()
    }.getOrNull()
    return FrameRender.Ready(frame, rendered, bitmap)
}

@Composable
private fun ErrorLine(message: String) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = MilkIcons.ErrorCircle,
            contentDescription = null,
            tint = cs.error,
            modifier = Modifier.size(15.dp).padding(top = 1.dp),
        )
        Spacer(Modifier.width(MilkSpace.xxs))
        Text(message, style = MilkText.caption, color = cs.error)
    }
}

private sealed interface StepsCardData {
    data object Loading : StepsCardData
    data class Failed(val doc: StepsDocument, val error: String) : StepsCardData
    data class Ready(val doc: StepsDocument, val frames: List<FrameRender>) : StepsCardData
}

private sealed interface FrameRender {
    val frame: StepsFrame

    data class Ready(
        override val frame: StepsFrame,
        val rendered: RenderedDiagram,
        val bitmap: ImageBitmap?,
    ) : FrameRender

    data class Failed(
        override val frame: StepsFrame,
        val error: String,
    ) : FrameRender
}

/** 分步帧只做面板预览,960px 长边足够,同时降低多帧预渲染的内存峰值。 */
private const val STEPS_PREVIEW_LONG_EDGE_PX = 960

/** 与示意图卡一致的纸色底:深色主题下也保证透明 PNG 可读。 */
private val DiagramPaper = Color(0xFFFAF9F5)
