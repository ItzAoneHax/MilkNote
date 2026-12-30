package com.milknote.app.ui.cards

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.common.LibraryBottomNav
import com.milknote.app.ui.common.MilkButton
import com.milknote.app.ui.common.MilkButtonVariant
import com.milknote.app.ui.common.MilkCenterPanel
import com.milknote.app.ui.common.MilkChip
import com.milknote.app.ui.common.MilkColorDot
import com.milknote.app.ui.common.MilkConfirmDialog
import com.milknote.app.ui.common.MilkEmptyState
import com.milknote.app.ui.common.MilkIconBadge
import com.milknote.app.ui.common.MilkIconButton
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkRadioRow
import com.milknote.app.ui.common.MilkSectionLabel
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkTextField
import com.milknote.app.ui.common.MonoText
import com.milknote.app.ui.common.coverColorName
import com.milknote.app.ui.common.milkEdgeHairline
import com.milknote.app.ui.theme.CoverPalette
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.PillShape
import com.milknote.app.ui.theme.coverForeground
import com.milknote.app.ui.theme.milkAnimateItem
import com.milknote.notes.model.COVER_COLORS
import com.milknote.notes.model.NoteCard
import com.milknote.notes.storage.CardTagFilter

internal val CardGridMinCellWidth = 272.dp

@Composable
fun CardsScreen(
    vm: CardsViewModel,
    onNotes: () -> Unit,
    onInsert: (NoteCard, String, String) -> Unit,
) {
    val state by vm.state.collectAsState()
    val reduced = LocalMilkMotion.current
    var editing by remember { mutableStateOf<NoteCard?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<NoteCard?>(null) }
    var inserting by remember { mutableStateOf<NoteCard?>(null) }
    val filtered = state.query.isNotBlank() || state.tag != CardTagFilter.All || state.color != null
    val gridState = rememberLazyGridState()
    val scrolled = gridState.canScrollBackward
    val cs = MaterialTheme.colorScheme
    val edgeDivider by animateColorAsState(
        targetValue = if (scrolled) cs.outline.copy(alpha = 0.7f) else Color.Transparent,
        animationSpec = if (reduced) snap() else MilkMotion.colorSpec(),
        label = "cardsScrollEdge",
    )

    Column(Modifier.fillMaxSize().background(cs.background)) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            val compact = maxWidth < 680.dp
            val insetH = if (maxWidth < 580.dp) MilkSpace.lg else 28.dp
            Column(Modifier.fillMaxSize()) {
                // ---- 顶栏 + 筛选(窄窗自动把搜索下沉一行,避免挤压) ----
                Column(
                    Modifier
                        .fillMaxWidth()
                        .milkEdgeHairline(edgeDivider, bottom = true),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .padding(horizontal = insetH, vertical = MilkSpace.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(if (compact) 1f else 0.001f, fill = compact)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("卡片", style = MilkText.pageTitle, color = cs.onBackground)
                                Spacer(Modifier.width(10.dp))
                                MilkStatusBadge("${state.cards.size} 张", mono = true)
                            }
                            if (!compact) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "摘取即保存 · 可反复插入任意笔记",
                                    style = MilkText.caption,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (!compact) {
                            Spacer(Modifier.width(MilkSpace.xxl))
                            MilkTextField(
                                value = state.query,
                                onValueChange = vm::search,
                                placeholder = "搜索卡片标题和内容",
                                modifier = Modifier.weight(1f).widthIn(max = 560.dp),
                                mono = false,
                                onClear = { vm.search("") },
                                leading = {
                                    Icon(
                                        MilkIcons.Search, null,
                                        tint = cs.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                            Spacer(Modifier.width(MilkSpace.lg))
                        } else {
                            Spacer(Modifier.width(MilkSpace.md))
                        }
                        MilkButton(
                            label = if (compact) "新建" else "新建卡片",
                            onClick = { creating = true },
                            leading = {
                                Icon(
                                    MilkIcons.Add, null,
                                    tint = cs.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                    if (compact) {
                        MilkTextField(
                            value = state.query,
                            onValueChange = vm::search,
                            placeholder = "搜索卡片标题和内容",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = insetH)
                                .padding(bottom = MilkSpace.xs),
                            mono = false,
                            onClear = { vm.search("") },
                            leading = {
                                Icon(
                                    MilkIcons.Search, null,
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )
                    }
                    CardFilterRow(
                        state = state,
                        onTag = vm::filterTag,
                        onColor = { hex -> vm.filterColor(if (state.color.equals(hex, ignoreCase = true)) null else hex) },
                        modifier = Modifier
                            .testTag("cards-filters")
                            .padding(horizontal = insetH)
                            .padding(bottom = MilkSpace.xs),
                    )
                }

                if (state.cards.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        if (filtered) {
                            MilkEmptyState(
                                title = "没有匹配的卡片",
                                description = "换一个关键词，或清除标签与颜色筛选",
                                icon = MilkIcons.Search,
                                actionLabel = "清除筛选",
                                onAction = {
                                    vm.search("")
                                    vm.filterTag(CardTagFilter.All)
                                    vm.filterColor(null)
                                },
                            )
                        } else {
                            MilkEmptyState(
                                title = "暂无卡片",
                                description = "新建一张，或在书写页把摘取保存为卡片",
                                icon = MilkIcons.Cards,
                                actionLabel = "新建卡片",
                                onAction = { creating = true },
                            )
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(CardGridMinCellWidth),
                        modifier = Modifier.fillMaxWidth().weight(1f).testTag("cards-grid"),
                        contentPadding = PaddingValues(horizontal = insetH, vertical = MilkSpace.lg),
                        horizontalArrangement = Arrangement.spacedBy(MilkSpace.lg),
                        verticalArrangement = Arrangement.spacedBy(MilkSpace.lg),
                    ) {
                        items(state.cards, key = { it.id }) { card ->
                            MilkNoteCard(
                                card = card,
                                onClick = { editing = card },
                                onInsert = { inserting = card },
                                onDelete = { deleting = card },
                                modifier = milkAnimateItem(reduced = reduced),
                                sourceLabel = state.sourceLabels[card.id],
                            )
                        }
                    }
                }
            }
        }
        LibraryBottomNav(selected = "卡片", onNotes = onNotes, onCards = {})
    }

    if (creating) {
        CardEditorPanel(existing = null, onDismiss = { creating = false }, onSave = { title, body, tags, color ->
            vm.save(null, title, body, tags, color); creating = false
        })
    }
    editing?.let { card ->
        CardEditorPanel(existing = card, onDismiss = { editing = null }, onSave = { title, body, tags, color ->
            vm.save(card, title, body, tags, color); editing = null
        })
    }
    deleting?.let { card ->
        MilkConfirmDialog(
            title = "删除「${card.title.ifBlank { "无标题卡片" }}」？",
            body = "卡片会从卡片库移除，已经插入到笔记里的副本不受影响。此操作不可撤销。",
            confirmLabel = "删除",
            icon = MilkIcons.Trash,
            onDismiss = { deleting = null },
            onConfirm = { vm.delete(card.id); deleting = null },
        )
    }
    inserting?.let { card ->
        InsertCardPanel(card = card, onDismiss = { inserting = null }, onInsert = { nb, page ->
            inserting = null; onInsert(card, nb, page)
        })
    }
}

/**
 * 标签芯片 + 色点筛选行(CardsScreen 与书架卡片页共用):
 * 外层横向滚动,窄屏不换行溢出;中段竖细线分隔标签与色点。
 */
@Composable
internal fun CardFilterRow(
    state: CardsUiState,
    onTag: (CardTagFilter) -> Unit,
    onColor: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MilkChip("全部标签", state.tag == CardTagFilter.All, onClick = { onTag(CardTagFilter.All) }, small = true)
            MilkChip("无标签", state.tag == CardTagFilter.Untagged, onClick = { onTag(CardTagFilter.Untagged) }, small = true)
            state.allTags.forEach { tag ->
                MilkChip(tag, state.tag == CardTagFilter.Tag(tag), onClick = { onTag(CardTagFilter.Tag(tag)) }, small = true)
            }
        }
        Spacer(Modifier.width(MilkSpace.xxs))
        Box(Modifier.width(1.dp).height(18.dp).background(cs.outline))
        Spacer(Modifier.width(MilkSpace.xxs))
        Row(
            Modifier.selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            COVER_COLORS.forEach { hex ->
                val selected = state.color.equals(hex, ignoreCase = true)
                MilkColorDot(
                    color = cardColor(hex),
                    selected = selected,
                    dotSize = 20.dp,
                    onClick = { onColor(hex) },
                    contentDescription = "按颜色筛选 ${coverColorName(hex)}",
                )
            }
        }
    }
}

/**
 * 知识卡片(CardsScreen 与书架卡片页共用的唯一卡片视觉):
 * 12dp 圆角 + 1dp hairline + 左侧 3dp 实体色条 + 按压微缩;
 * 标题与右上角操作对称留白,标签折行展示(超 3 个显示 +N),来源单行省略不挤标签。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MilkNoteCard(
    card: NoteCard,
    onClick: () -> Unit,
    onInsert: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    sourceLabel: String? = null,
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val reduced = LocalMilkMotion.current
    val accent = cardColor(card.color)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !reduced) 0.985f else 1f,
        animationSpec = tween(MilkMotion.press, easing = MilkMotion.EaseOut),
        label = "noteCardPress",
    )
    val shape = RoundedCornerShape(MilkRadius.lg)
    Column(
        modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
            .clip(shape)
            .background(cs.surface)
            .drawBehind {
                drawRect(
                    color = accent.copy(alpha = if (dark) 0.85f else 0.9f),
                    topLeft = Offset.Zero,
                    size = Size(3.dp.toPx(), size.height),
                )
            }
            .border(1.dp, cs.outline, shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = MilkSpace.lg, end = MilkSpace.xs, top = MilkSpace.xs, bottom = MilkSpace.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
            Spacer(Modifier.width(MilkSpace.sm))
            Text(
                card.title.ifBlank { "无标题卡片" },
                style = MilkText.cardTitle,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            MilkIconButton(
                imageVector = MilkIcons.Add,
                contentDescription = "插入到笔记",
                onClick = onInsert,
                tint = cs.primary,
                iconSize = 18.dp,
                visualSize = 32.dp,
            )
            MilkIconButton(
                imageVector = MilkIcons.Trash,
                contentDescription = "删除卡片",
                onClick = onDelete,
                tint = cs.onSurfaceVariant,
                iconSize = 17.dp,
                visualSize = 32.dp,
            )
        }
        Column(Modifier.padding(start = MilkSpace.xxs, top = MilkSpace.xxs, end = MilkSpace.md)) {
            card.imageSrc?.let { CardImage(it) }
            val preview = cardPreviewText(card.title, card.body).ifBlank {
                if (card.imageSrc != null) "图片摘取" else ""
            }
            if (preview.isNotBlank()) {
                Text(
                    preview,
                    style = MilkText.body,
                    color = cs.onSurfaceVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (card.tags.isNotEmpty() || !sourceLabel.isNullOrBlank()) {
                Spacer(Modifier.height(MilkSpace.md))
                if (card.tags.isNotEmpty()) {
                    val visibleTags = card.tags.take(3)
                    val extraCount = card.tags.size - visibleTags.size
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
                        verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
                    ) {
                        visibleTags.forEach { tag ->
                            Text(
                                "#$tag",
                                style = MilkText.micro,
                                color = cs.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .widthIn(max = 160.dp)
                                    .clip(PillShape)
                                    .background(cs.primary.copy(alpha = if (dark) 0.16f else 0.10f))
                                    .padding(horizontal = MilkSpace.sm, vertical = 3.dp),
                            )
                        }
                        if (extraCount > 0) {
                            Text(
                                "+$extraCount",
                                style = MilkText.monoMicro,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(PillShape)
                                    .background(cs.surfaceVariant.copy(alpha = 0.8f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                if (!sourceLabel.isNullOrBlank()) {
                    if (card.tags.isNotEmpty()) Spacer(Modifier.height(MilkSpace.xs))
                    MonoText(
                        sourceLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardEditorPanel(
    existing: NoteCard?,
    onDismiss: () -> Unit,
    onSave: (String, String, List<String>, String) -> Unit,
) {
    var title by remember(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var body by remember(existing?.id) { mutableStateOf(existing?.body.orEmpty()) }
    var tags by remember(existing?.id) { mutableStateOf(existing?.tags?.joinToString("，").orEmpty()) }
    var color by remember(existing?.id) { mutableStateOf(existing?.color ?: COVER_COLORS.first()) }
    MilkCenterPanel(
        title = if (existing == null) "新建卡片" else "编辑卡片",
        subtitle = if (existing == null) "卡片可反复插入任意笔记" else "修改只影响卡片库中的这一张",
        onDismiss = onDismiss,
        maxWidth = 540.dp,
        footer = {
            Spacer(Modifier.weight(1f))
            MilkButton("取消", onClick = onDismiss, variant = MilkButtonVariant.SECONDARY)
            Spacer(Modifier.width(MilkSpace.sm))
            MilkButton(
                label = "保存",
                enabled = title.isNotBlank() || body.isNotBlank() || existing?.imageSrc != null,
                onClick = {
                    onSave(title, body, tags.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }, color)
                },
            )
        },
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(MilkSpace.md))
            MilkTextField(
                title,
                { title = it },
                placeholder = "标题",
                label = "标题",
                mono = false,
                onClear = { title = "" },
                imeAction = ImeAction.Next,
            )
            Spacer(Modifier.height(MilkSpace.md))
            MilkTextField(
                body,
                { body = it },
                placeholder = "正文",
                label = "正文",
                mono = false,
                singleLine = false,
                minLines = 4,
            )
            Spacer(Modifier.height(MilkSpace.md))
            MilkTextField(
                tags,
                { tags = it },
                placeholder = "用逗号分隔",
                label = "标签",
                mono = false,
                onClear = { tags = "" },
            )
            Spacer(Modifier.height(MilkSpace.lg))
            MilkSectionLabel("颜色")
            Spacer(Modifier.height(MilkSpace.xs))
            FlowRow(Modifier.fillMaxWidth().offset(x = (-10).dp).selectableGroup()) {
                COVER_COLORS.forEach { hex ->
                    MilkColorDot(
                        color = cardColor(hex),
                        selected = color.equals(hex, ignoreCase = true),
                        onClick = { color = hex },
                        contentDescription = "卡片颜色 ${coverColorName(hex)}",
                    )
                }
            }
            Spacer(Modifier.height(MilkSpace.md))
        }
    }
}

@Composable
internal fun InsertCardPanel(card: NoteCard, onDismiss: () -> Unit, onInsert: (String, String) -> Unit) {
    val dark = LocalMilkDark.current
    val cs = MaterialTheme.colorScheme
    val notebooks by androidx.compose.runtime.produceState<List<com.milknote.notes.model.NotebookMeta>?>(null) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ServiceLocator.repository.listNotebooks() }
    }
    var notebookId by remember { mutableStateOf(card.sourceNotebookId) }
    androidx.compose.runtime.LaunchedEffect(notebooks) {
        val list = notebooks ?: return@LaunchedEffect
        if (list.none { it.id == notebookId }) notebookId = list.firstOrNull()?.id
    }
    val pages by androidx.compose.runtime.produceState<List<com.milknote.notes.model.NotebookPage>?>(null, notebookId) {
        value = null
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            notebookId?.let { ServiceLocator.repository.listPages(it) }.orEmpty()
        }
    }
    var pageId by remember(notebookId) { mutableStateOf(card.sourcePageId) }
    androidx.compose.runtime.LaunchedEffect(pages, notebookId) {
        val list = pages ?: return@LaunchedEffect
        if (list.none { it.pageId == pageId }) pageId = list.firstOrNull()?.pageId
    }
    val rawAccent = cardColor(card.color)
    val badgeFg = coverForeground(rawAccent, dark)
    MilkCenterPanel(
        title = "插入到笔记",
        subtitle = card.title.ifBlank { "无标题卡片" },
        onDismiss = onDismiss,
        maxWidth = 480.dp,
        icon = {
            MilkIconBadge(
                icon = MilkIcons.Cards,
                boxSize = 34.dp,
                iconSize = 18.dp,
                tint = badgeFg,
                containerColor = rawAccent.copy(alpha = if (dark) 0.18f else 0.12f),
            )
        },
        footer = {
            Spacer(Modifier.weight(1f))
            MilkButton("取消", onClick = onDismiss, variant = MilkButtonVariant.SECONDARY)
            Spacer(Modifier.width(MilkSpace.sm))
            MilkButton("插入", enabled = notebookId != null && pageId != null, onClick = { onInsert(notebookId!!, pageId!!) })
        },
    ) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(MilkSpace.md))
            MilkSectionLabel("笔记本")
            Spacer(Modifier.height(MilkSpace.xs))
            val nbList = notebooks
            when {
                nbList == null -> Text(
                    "正在读取笔记本…",
                    style = MilkText.caption,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = MilkSpace.sm),
                )
                nbList.isEmpty() -> Text(
                    "还没有笔记本，请先在书架新建一本",
                    style = MilkText.caption,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = MilkSpace.sm),
                )
                else -> Column(Modifier.selectableGroup()) {
                    nbList.forEach { nb ->
                        MilkRadioRow(selected = nb.id == notebookId, label = nb.name, onClick = { notebookId = nb.id })
                    }
                }
            }
            if (!nbList.isNullOrEmpty()) {
                Spacer(Modifier.height(MilkSpace.lg))
                MilkSectionLabel("页面")
                Spacer(Modifier.height(MilkSpace.xs))
                val pageList = pages
                when {
                    pageList == null -> Text(
                        "正在读取页面…",
                        style = MilkText.caption,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = MilkSpace.sm),
                    )
                    pageList.isEmpty() -> Text(
                        "该笔记本还没有页面",
                        style = MilkText.caption,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = MilkSpace.sm),
                    )
                    else -> Column(Modifier.selectableGroup()) {
                        pageList.forEachIndexed { index, page ->
                            MilkRadioRow(selected = page.pageId == pageId, label = "第 ${index + 1} 页", onClick = { pageId = page.pageId })
                        }
                    }
                }
            }
            Spacer(Modifier.height(MilkSpace.md))
        }
    }
}

@Composable
internal fun CardImage(relative: String) {
    val cs = MaterialTheme.colorScheme
    val bitmap by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, relative) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val root = java.io.File(ServiceLocator.appContext.filesDir, "cards")
                val file = java.io.File(root, relative)
                if (!file.canonicalPath.startsWith(root.canonicalPath + java.io.File.separator)) null
                else android.graphics.BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
            }.getOrNull()
        }
    }
    bitmap?.let {
        val shape = RoundedCornerShape(MilkRadius.sm)
        androidx.compose.foundation.Image(
            bitmap = it,
            contentDescription = "摘取图片",
            modifier = Modifier
                .padding(bottom = 10.dp)
                .fillMaxWidth()
                .heightIn(max = 180.dp)
                .clip(shape)
                .background(cs.surfaceVariant.copy(alpha = 0.5f))
                .border(1.dp, cs.outline, shape),
        )
    }
}

internal fun cardColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(CoverPalette.first())
