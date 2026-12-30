package com.milknote.app.ui.writer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.milkGlassRim
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.PillShape
import com.milknote.ink.render.InkSurfaceView
import kotlin.math.abs

/** Keep high-frequency viewport state out of the writer view model and toolbar. */
@Stable
internal class WriterViewport {
    var surface by mutableStateOf<InkSurfaceView?>(null)
        private set
    var percent by mutableIntStateOf(100)
        private set
    var pull by mutableFloatStateOf(0f)
        private set
    var selectionRevision by mutableIntStateOf(0)
        private set

    fun attach(view: InkSurfaceView) {
        surface = view
        percent = view.zoomPercent
        pull = 0f
        view.onZoomChanged = { percent = it }
        view.onPagePull = { pull = it }
        view.onViewportChanged = {
            if (view.controller?.hasSelection == true) selectionRevision++
        }
    }
}

@Composable
internal fun WriterViewportOverlay(
    viewport: WriterViewport,
    modifier: Modifier = Modifier,
    split: Boolean = false,
    compactBottom: Boolean = false,
    focus: Boolean = false,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val reduced = LocalMilkMotion.current
        val percent = viewport.percent
        val fitted = percent == 100
        if ((!focus || !fitted) && maxWidth >= 80.dp) {
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed && !reduced) 0.96f else 1f,
                animationSpec = if (reduced) snap() else tween(MilkMotion.press, easing = MilkMotion.EaseOut),
                label = "writerZoomPress",
            )
            val color by animateColorAsState(
                if (fitted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                if (reduced) snap() else MilkMotion.colorSpec(), label = "writerMagnification",
            )
            val lift = compactBottom && maxWidth < 420.dp
            Box(
                Modifier.align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = if (lift) 68.dp else 12.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .milkGlassRim(PillShape, elevation = 6.dp)
                    .clickable(
                        interactionSource = interaction,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onClickLabel = if (fitted) "放大到 200%" else "适合整页",
                    ) {
                        val surface = viewport.surface ?: return@clickable
                        surface.centerZoom(
                            if (fitted) 200 else 100,
                            if (reduced) 0 else MilkMotion.enter,
                            MilkMotion.EaseOut::transform,
                        )
                    }
                    .defaultMinSize(minWidth = 68.dp, minHeight = 48.dp)
                    .padding(horizontal = 10.dp)
                    .semantics { contentDescription = "缩放 $percent%" }
                    .testTag(if (split) "writer-split-zoom" else "writer-zoom"),
                contentAlignment = Alignment.Center,
            ) {
                Text("$percent%", style = MilkText.monoBody, color = color, maxLines = 1)
            }
        }
        val pull = viewport.pull
        if (pull != 0f) {
            val previous = pull > 0f
            val append = !previous && viewport.surface?.canTurnNext == false
            val ready = abs(pull) >= 1f
            val cs = MaterialTheme.colorScheme
            val background by animateColorAsState(
                if (ready) cs.primary else cs.surfaceVariant, MilkMotion.colorSpec(), label = "pagePull",
            )
            Box(
                Modifier.align(if (previous) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(16.dp)
                    .graphicsLayer {
                        val progress = abs(viewport.pull)
                        alpha = (progress * 2f).coerceAtMost(1f)
                        if (!reduced) translationX = (1f - progress) * (if (previous) -16.dp else 16.dp).toPx()
                    }
                    .size(44.dp)
                    .background(background, PillShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    when {
                        append -> MilkIcons.PageAdd
                        previous -> MilkIcons.ChevronLeft
                        else -> MilkIcons.ChevronRight
                    },
                    when {
                        append -> "新建页面"
                        previous -> "上一页"
                        else -> "下一页"
                    },
                    Modifier.size(22.dp),
                    tint = if (ready) cs.onPrimary else cs.onSurfaceVariant,
                )
            }
        }
    }
}
