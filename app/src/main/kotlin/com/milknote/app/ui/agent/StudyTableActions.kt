package com.milknote.app.ui.agent

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.common.MilkIconButton
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineStatus
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val TABLE_PAGE_SIZE = 12

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudyTableActions(
    data: TableRows,
    indices: List<Int>,
    order: TableOrder?,
    page: Int,
    onPage: (Int) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val clipboard = LocalClipboardManager.current
    var copied by remember(data, order) { mutableStateOf(false) }
    var export by remember { mutableStateOf<String?>(null) }
    var exportStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val csv = export
        export = null
        if (uri != null && csv != null) {
            ServiceLocator.appScope.launch(Dispatchers.IO) {
                val ok = runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use {
                        it.write("\uFEFF")
                        it.write(csv)
                    }
                }.isSuccess
                withContext(Dispatchers.Main) {
                    exportStatus = ok to if (ok) "已导出表格" else "表格导出失败"
                }
            }
        }
    }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    LaunchedEffect(exportStatus) {
        if (exportStatus != null) {
            delay(2200)
            exportStatus = null
        }
    }
    val stats = remember(data, order?.column) { order?.let { data.stats(it.column) } }
    if (stats != null) {
        Text(
            "均值 ${studyNumber(stats.mean)}   中位数 ${studyNumber(stats.median)}   合计 ${studyNumber(stats.sum)}",
            modifier = Modifier.padding(top = MilkSpace.xs), style = MilkText.monoMeta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    FlowRow(
        Modifier.fillMaxWidth().padding(top = MilkSpace.xxs),
        horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
        verticalArrangement = Arrangement.spacedBy(MilkSpace.xxs),
    ) {
        MilkInlineAction(
            label = if (copied) "已复制" else "复制表格",
            onClick = {
                clipboard.setText(AnnotatedString(data.delimited(indices, '\t')))
                copied = true
            },
            icon = if (copied) MilkIcons.Check else MilkIcons.Copy,
            tone = if (copied) MilkInlineTone.SUCCESS else MilkInlineTone.NEUTRAL,
            minWidth = 88.dp,
        )
        MilkInlineAction(
            label = "导出 CSV",
            onClick = {
                export = data.delimited(indices, ',')
                runCatching { launcher.launch("MilkNote.csv") }.onFailure {
                    export = null
                    exportStatus = false to "无法打开文件选择器"
                }
            },
            icon = MilkIcons.Export,
        )
        exportStatus?.let { (ok, message) ->
            MilkInlineStatus(
                label = message,
                icon = if (ok) MilkIcons.Check else MilkIcons.ErrorCircle,
                tone = if (ok) MilkInlineTone.SUCCESS else MilkInlineTone.DANGER,
            )
        }
        if (indices.size > TABLE_PAGE_SIZE) {
            val last = indices.lastIndex / TABLE_PAGE_SIZE
            Row(verticalAlignment = Alignment.CenterVertically) {
                MilkIconButton(MilkIcons.ChevronLeft, "上一组数据", { onPage(page - 1) },
                    enabled = page > 0, touchSize = 40.dp, visualSize = 32.dp)
                Text("${page + 1}/${last + 1}", style = MilkText.monoMeta, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MilkIconButton(MilkIcons.ChevronRight, "下一组数据", { onPage(page + 1) },
                    enabled = page < last, touchSize = 40.dp, visualSize = 32.dp)
            }
        }
    }
}
