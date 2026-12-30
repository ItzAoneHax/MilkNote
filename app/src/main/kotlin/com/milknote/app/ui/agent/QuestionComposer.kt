package com.milknote.app.ui.agent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.milknote.agent.UserQuestion
import com.milknote.app.ui.common.MilkButton
import com.milknote.app.ui.common.MilkButtonVariant
import com.milknote.app.ui.common.MilkHairlineDivider
import com.milknote.app.ui.common.MilkIconButton
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkRadioRow
import com.milknote.app.ui.common.MilkSurfaceGroup
import com.milknote.app.ui.common.MilkTextField
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText

/** 追问替换输入栏，保留原草稿。短窗口内仅问题区滚动，操作行始终可达。 */
@Composable
internal fun QuestionComposer(
    question: UserQuestion,
    onAnswer: (String?) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focus = LocalFocusManager.current
    var choice by remember(question) { mutableStateOf<String?>(null) }
    var text by remember(question) { mutableStateOf("") }
    val answer = choice ?: text.trim().takeIf { it.isNotEmpty() }
    val submit = {
        if (answer != null) {
            focus.clearFocus()
            onAnswer(answer)
        }
    }
    MilkSurfaceGroup(modifier.heightIn(max = 360.dp)) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = MilkSpace.md, vertical = MilkSpace.sm),
            verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
        ) {
            Text(
                question.question,
                style = MilkText.groupTitle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(vertical = MilkSpace.xs),
            )
            question.options.forEach { label ->
                MilkRadioRow(
                    selected = choice == label,
                    label = label,
                    onClick = {
                        focus.clearFocus()
                        choice = label
                        text = ""
                    },
                    modifier = Modifier.heightIn(min = 44.dp),
                )
            }
            MilkTextField(
                value = text,
                onValueChange = {
                    choice = null
                    text = it.take(UserQuestion.MAX_ANSWER_LENGTH)
                },
                placeholder = if (question.options.isEmpty()) "输入回答" else "其他回答",
                imeAction = ImeAction.Done,
                onDone = submit,
                onClear = { text = "" },
            )
        }
        MilkHairlineDivider()
        Row(
            Modifier.fillMaxWidth().padding(start = MilkSpace.xs, end = MilkSpace.md, top = MilkSpace.xs, bottom = MilkSpace.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
        ) {
            MilkIconButton(
                imageVector = MilkIcons.StopSquare,
                contentDescription = "停止生成",
                onClick = { focus.clearFocus(); onStop() },
                tint = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.weight(1f))
            MilkButton("跳过", { focus.clearFocus(); onAnswer(null) }, variant = MilkButtonVariant.TEXT)
            MilkButton("继续", submit, enabled = answer != null)
        }
    }
}
