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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.diagram.DiagramPreview
import com.milknote.app.diagram.DiagramPreviewResult
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkWarning
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 示意图卡(AGENT-VISUAL §3.2 / §7.2):
 * 生成中骨架、可预览缩略图、校验/渲染错误、复制与查看源。
 * 渲染在后台完成并按 SVG + 风格缓存;插入动作由消息层回调,卡片不直接改纸。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiagramCard(
    block: MarkdownLite.Block.Diagram,
    onPreview: ((MarkdownLite.Block.Diagram) -> Unit)? = null,
    onInsert: ((MarkdownLite.Block.Diagram) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val shape = RoundedCornerShape(MilkRadius.lg)
    val clipboard = LocalClipboardManager.current
    var copied by remember(block.svg) { mutableStateOf(false) }
    var showSource by remember(block.svg) { mutableStateOf(false) }

    val state by produceState<DiagramCardState>(
        initialValue = DiagramCardState.Loading,
        key1 = block.svg,
        key2 = block.style,
    ) {
        value = withContext(Dispatchers.Default) {
            val result = DiagramPreview.load(block.svg, block.style)
            if (!result.ok) {
                DiagramCardState.Failed(result)
            } else {
                val bitmap = result.rendered?.let { rendered ->
                    runCatching {
                        BitmapFactory.decodeByteArray(rendered.png, 0, rendered.png.size)?.asImageBitmap()
                    }.getOrNull()
                }
                DiagramCardState.Ready(result, bitmap)
            }
        }
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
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
                text = block.title?.takeIf { it.isNotBlank() } ?: "示意图",
                style = MilkText.rowTitle,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(MilkSpace.xs))
            MilkStatusBadge(
                text = if (block.style.equals("ink", ignoreCase = true)) "墨线" else "线稿",
                tone = MilkStatusTone.ACCENT,
                mono = true,
            )
        }

        when (val current = state) {
            DiagramCardState.Loading -> {
                Spacer(Modifier.height(MilkSpace.sm))
                Text(
                    "正在绘图…",
                    style = MilkText.caption,
                    color = cs.onSurfaceVariant,
                )
            }

            is DiagramCardState.Failed -> {
                Spacer(Modifier.height(MilkSpace.sm))
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = MilkIcons.ErrorCircle,
                        contentDescription = null,
                        tint = cs.error,
                        modifier = Modifier.size(16.dp).padding(top = 1.dp),
                    )
                    Spacer(Modifier.width(MilkSpace.xs))
                    Column {
                        Text("示意图格式有误,未生成预览", style = MilkText.caption, color = cs.error)
                        current.result.validation.errors.take(3).forEach { error ->
                            Text(
                                text = error.toString(),
                                style = MilkText.monoMicro,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        current.result.error
                            ?.takeIf { current.result.validation.errors.isEmpty() }
                            ?.let { message ->
                                Text(message, style = MilkText.monoMicro, color = cs.error)
                            }
                    }
                }
            }

            is DiagramCardState.Ready -> {
                val rendered = current.result.rendered
                Spacer(Modifier.height(MilkSpace.sm))
                if (current.bitmap != null) {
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
                            bitmap = current.bitmap,
                            contentDescription = block.title ?: "示意图预览",
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 240.dp),
                            contentScale = ContentScale.Fit,
                        )
                    }
                } else {
                    Text("预览图解码失败", style = MilkText.caption, color = cs.error)
                }
                if (rendered != null) {
                    Spacer(Modifier.height(MilkSpace.xxs))
                    Text(
                        "${rendered.widthPx}×${rendered.heightPx} · 透明底",
                        style = MilkText.monoMeta,
                        color = cs.onSurfaceVariant,
                    )
                    rendered.warnings.take(3).forEach { warning ->
                        Text(
                            warning,
                            style = MilkText.monoMicro,
                            color = LocalMilkWarning.current,
                        )
                    }
                }
                block.caption?.takeIf { it.isNotBlank() }?.let { caption ->
                    Spacer(Modifier.height(MilkSpace.xxs))
                    Text(caption, style = MilkText.caption, color = cs.onSurfaceVariant)
                }
            }
        }

        Spacer(Modifier.height(MilkSpace.sm))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
            verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
        ) {
            onPreview?.let { preview ->
                MilkInlineAction(
                    label = "预览",
                    onClick = { preview(block) },
                    icon = MilkIcons.ExpandOpen,
                    tone = MilkInlineTone.NEUTRAL,
                    enabled = state is DiagramCardState.Ready,
                )
            }
            onInsert?.let { insert ->
                MilkInlineAction(
                    label = "插入当前页",
                    onClick = { insert(block) },
                    icon = MilkIcons.NoteInsert,
                    tone = MilkInlineTone.ACCENT,
                    enabled = state is DiagramCardState.Ready,
                )
            }
            MilkInlineAction(
                label = if (copied) "已复制" else "复制",
                onClick = {
                    clipboard.setText(AnnotatedString(block.svg))
                    copied = true
                },
                icon = if (copied) MilkIcons.Check else MilkIcons.Copy,
                tone = if (copied) MilkInlineTone.SUCCESS else MilkInlineTone.NEUTRAL,
                minWidth = 74.dp,
            )
            MilkInlineAction(
                label = if (showSource) "收起源" else "查看源",
                onClick = { showSource = !showSource },
                icon = MilkIcons.Article,
            )
        }

        if (showSource) {
            Spacer(Modifier.height(MilkSpace.sm))
            HorizontalDivider(color = cs.outline.copy(alpha = 0.5f))
            Spacer(Modifier.height(MilkSpace.xs))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp)
                    .clip(RoundedCornerShape(MilkRadius.sm))
                    .background(cs.surfaceVariant.copy(alpha = if (dark) 0.3f else 0.45f))
                    .verticalScroll(rememberScrollState())
                    .padding(MilkSpace.sm),
            ) {
                Text(
                    text = block.svg,
                    style = MilkText.monoBody,
                    color = cs.onSurface,
                )
            }
        }
    }
}

private sealed interface DiagramCardState {
    data object Loading : DiagramCardState
    data class Failed(val result: DiagramPreviewResult) : DiagramCardState
    data class Ready(val result: DiagramPreviewResult, val bitmap: ImageBitmap?) : DiagramCardState
}

/** 示意图始终按纸色衬托透明底;深色主题也保持浅纸,避免深底看不清墨线。 */
private val DiagramPaper = Color(0xFFFAF9F5)
