package com.milknote.app.ui.agent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.milknote.app.agent.FlashcardReview
import com.milknote.app.agent.FlashcardStore
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.common.MilkButton
import com.milknote.app.ui.common.MilkButtonVariant
import com.milknote.app.ui.common.MilkHairlineDivider
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.LocalMilkSuccess
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun FlashcardDeck(
    block: MarkdownLite.Block.Cards,
    notebookId: String?,
    sessionId: String?,
    messageId: String?,
    blockIndex: Int,
    store: FlashcardStore = ServiceLocator.flashcardStore,
) {
    val doc = remember(block) { CardsDsl.parseCards(block.source, block.title) }
    val cards = remember(doc) { doc.cards.filter { it.description.isNotBlank() || !it.value.isNullOrBlank() } }
    val storageKey = remember(sessionId, messageId, blockIndex, block) {
        store.key(sessionId, messageId, blockIndex, block.source)
    }
    key(notebookId, storageKey) {
        var review by remember { mutableStateOf<FlashcardReview?>(null) }
        var previous by remember { mutableStateOf<FlashcardReview?>(null) }
        var revealed by remember { mutableStateOf(false) }
        var saving by remember { mutableStateOf(false) }
        var saveFailed by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val reduced = LocalMilkMotion.current
        val cs = MaterialTheme.colorScheme
        LaunchedEffect(Unit) {
            review = withContext(Dispatchers.IO) { store.load(notebookId, storageKey, cards.size) }
        }

        fun advance(next: FlashcardReview, canUndo: Boolean = true) {
            if (saving) return
            previous = if (canUndo) review else null
            review = next
            revealed = false
            saving = true
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                // 点完立刻切走时也要写完这一次。写入结束前禁用评分，防止旧状态晚写覆盖。
                saveFailed = !withContext(Dispatchers.IO + NonCancellable) {
                    store.save(notebookId, storageKey, next)
                }
                saving = false
            }
        }

        val current = review
        val mastered = current?.let { cards.size - it.pending.size } ?: 0
        val allDone = current != null && cards.isNotEmpty() && current.pending.isEmpty()
        StudyCardShell(
            icon = MilkIcons.Cards,
            title = doc.title.takeUnless { it == "卡片" } ?: "闪卡",
            badgeText = if (current != null && cards.isNotEmpty()) "已掌握 $mastered/${cards.size}" else null,
            badgeTone = if (allDone) MilkStatusTone.SUCCESS else MilkStatusTone.NEUTRAL,
        ) {
            Column(
                Modifier.fillMaxWidth().padding(top = MilkSpace.sm),
                verticalArrangement = Arrangement.spacedBy(MilkSpace.sm),
            ) {
                if (cards.size != doc.cards.size || cards.isEmpty()) {
                    Text(if (cards.isEmpty()) "缺少闪卡答案" else "已跳过 ${doc.cards.size - cards.size} 张空白答案",
                        color = cs.error, style = MilkText.caption)
                }
                if (current == null || cards.isEmpty()) return@Column
                val index = current.pending.firstOrNull()
                if (index == null) {
                    val success = LocalMilkSuccess.current
                    val bannerShape = RoundedCornerShape(MilkRadius.md)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(bannerShape)
                            .background(success.copy(alpha = 0.08f))
                            .border(1.dp, success.copy(alpha = 0.35f), bannerShape)
                            .padding(MilkSpace.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(MilkIcons.CheckCircle, contentDescription = null, tint = success, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(MilkSpace.sm))
                        Text("本组全部掌握", style = MilkText.bodyMedium, color = success)
                    }
                    MilkButton("再来一轮", { advance(FlashcardReview.start(cards.size), false) },
                        Modifier.fillMaxWidth(), enabled = !saving)
                } else {
                    val card = cards[index]
                    key(index) {
                        Column(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalArrangement = Arrangement.Center) {
                            MilkMarkdownView(card.title)
                        }
                        AnimatedVisibility(
                            visible = revealed,
                            enter = if (reduced) fadeIn(tween(MilkMotion.reduced)) else
                                expandVertically(tween(MilkMotion.enter, easing = MilkMotion.EaseOut)) + fadeIn(tween(MilkMotion.color)),
                            exit = fadeOut(tween(0)),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(MilkSpace.sm)) {
                                MilkHairlineDivider()
                                card.value?.let { MilkMarkdownView(it) }
                                if (card.description.isNotBlank()) MilkMarkdownView(card.description)
                            }
                        }
                    }
                    if (revealed) {
                        Row(horizontalArrangement = Arrangement.spacedBy(MilkSpace.sm)) {
                            MilkButton("再练", { advance(current.grade(false)) }, Modifier.weight(1f),
                                variant = MilkButtonVariant.SECONDARY, enabled = !saving)
                            MilkButton("记住了", { advance(current.grade(true)) }, Modifier.weight(1f), enabled = !saving)
                        }
                    } else {
                        MilkButton("查看答案", { revealed = true }, Modifier.fillMaxWidth(),
                            variant = MilkButtonVariant.SECONDARY)
                    }
                }
                if (previous != null || saveFailed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        previous?.let { last ->
                            MilkInlineAction("撤销评分", { advance(last, false) }, enabled = !saving)
                        }
                        Spacer(Modifier.weight(1f))
                        if (saveFailed) Text("进度未保存", color = cs.error, style = MilkText.caption)
                    }
                }
            }
        }
    }
}
