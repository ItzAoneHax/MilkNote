package com.milknote.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkEmptyState
import com.milknote.app.ui.common.MilkIconButton
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import java.text.Normalizer
import java.util.Locale

internal data class SettingsSearchEntry(
    val id: String,
    val page: String,
    val title: String,
    val description: String? = null,
    val options: List<String> = emptyList(),
    val section: String? = null,
    val editor: (@Composable () -> Unit)? = null,
)

private val searchWhitespace = Regex("\\s+")
private val searchWord = Regex("[\\p{L}\\p{N}]+")

private fun normalizeSearch(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT).trim()

internal fun searchSettings(entries: List<SettingsSearchEntry>, query: String): List<SettingsSearchEntry> {
    val normalized = normalizeSearch(query)
    if (normalized.isBlank()) return emptyList()
    val terms = normalized.split(searchWhitespace)
    val phrase = terms.joinToString("")
    return entries.mapNotNull { entry ->
        val title = normalizeSearch(entry.title)
        val description = normalizeSearch(entry.description.orEmpty())
        val options = entry.options.map(::normalizeSearch)
        val section = normalizeSearch(entry.section.orEmpty())
        val page = normalizeSearch(settingsPageLabel(entry.page))
        val fields = listOf(title, description, section, page) + options
        val compact = fields.map { it.replace(searchWhitespace, "") }
        val scores = terms.map { term ->
            when {
                term == compact[0] -> 90
                compact[0].startsWith(term) -> 80
                term in compact[0] -> 70
                compact.drop(4).any { it == term } -> 65
                compact.drop(4).any { term in it } -> 55
                term in compact[1] -> 45
                term in compact[2] || term in compact[3] -> 40
                nearSearchMatch(term, title) || options.any { nearSearchMatch(term, it) } -> 25
                nearSearchMatch(term, description, description = true) -> 15
                else -> return@mapNotNull null
            }
        }
        val phraseBonus = when {
            phrase == compact[0] -> 35
            compact.any { phrase in it } -> 10
            else -> 0
        }
        // Score the weakest term first so a typo never outranks an exact multi-word match.
        entry to (scores.min() * 100 + scores.average() + phraseBonus)
    }.sortedByDescending { it.second }.map { it.first }
}

private fun nearSearchMatch(term: String, field: String, description: Boolean = false): Boolean {
    if (term.length !in 3..40 || term.any { !it.isLetter() }) return false
    val han = term.all { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
    return searchWord.findAll(field).any { match ->
        val word = match.value
        if (han) {
            val allowEdit = term.length >= if (description) 5 else 4
            (term.length - 1..term.length + 1).any { length ->
                (0..word.length - length).any { start ->
                    val candidate = word.substring(start, start + length)
                    candidate.all { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN } &&
                        oneSearchEdit(term, candidate, allowEdit)
                }
            }
        } else {
            word.all { it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.HAN } &&
                oneSearchEdit(term, word, allowEdit = term.length >= 4)
        }
    }
}

private fun oneSearchEdit(term: String, candidate: String, allowEdit: Boolean): Boolean {
    val difference = term.length - candidate.length
    if (difference !in -1..1) return false
    val shorter = if (difference > 0) candidate else term
    val longer = if (difference > 0) term else candidate
    val mismatch = shorter.indices.firstOrNull { shorter[it] != longer[it] } ?: shorter.length
    if (difference != 0) {
        return allowEdit && shorter.regionMatches(mismatch, longer, mismatch + 1, shorter.length - mismatch)
    }
    if (mismatch == shorter.length) return false
    val transposed = mismatch + 1 < shorter.length &&
        shorter[mismatch] == longer[mismatch + 1] &&
        shorter[mismatch + 1] == longer[mismatch] &&
        shorter.regionMatches(mismatch + 2, longer, mismatch + 2, shorter.length - mismatch - 2)
    return transposed || (allowEdit &&
        shorter.regionMatches(mismatch + 1, longer, mismatch + 1, shorter.length - mismatch - 1))
}

@Composable
internal fun SettingsSearchResults(
    query: String,
    entries: List<SettingsSearchEntry>,
    onOpenPage: (String) -> Unit,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val results = remember(query, entries) { searchSettings(entries, query) }
    val listState = rememberLazyListState()
    LaunchedEffect(query) { listState.scrollToItem(0) }
    val verticalPadding = if (horizontalPadding >= 28.dp) 28.dp else MilkSpace.xl
    LazyColumn(
        modifier = modifier.testTag("settings-search-results"),
        state = listState,
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = verticalPadding),
        verticalArrangement = Arrangement.spacedBy(MilkSpace.sm),
    ) {
        item {
            SettingsPageHeader(
                title = "搜索结果",
                subtitle = if (results.isEmpty()) null else "找到 ${results.size} 项",
            )
            if (results.isEmpty()) {
                MilkEmptyState(
                    title = "未找到匹配的设置",
                    description = "换一个关键词，或从导航切换分类查找",
                    icon = MilkIcons.SearchOff,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        items(results, key = { it.id }) { entry ->
            val pageTitle = settingsPageLabel(entry.page)
            val crumb = if (entry.section.isNullOrBlank()) pageTitle else "$pageTitle · ${entry.section}"
            SettingsCard {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onOpenPage(entry.page) }
                        .padding(start = MilkSpace.lg, end = MilkSpace.xs, top = MilkSpace.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(vertical = MilkSpace.sm)) {
                        Text(entry.title, style = MilkText.rowTitle, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            crumb,
                            style = MilkText.caption,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    MilkIconButton(
                        imageVector = MilkIcons.ChevronRight,
                        contentDescription = "前往$pageTitle：${entry.title}",
                        onClick = { onOpenPage(entry.page) },
                    )
                }
                entry.description?.let {
                    Text(
                        it,
                        style = MilkText.caption,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = MilkSpace.lg, end = MilkSpace.lg, bottom = MilkSpace.sm),
                    )
                }
                entry.editor?.let { editor ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = MilkSpace.lg).padding(bottom = MilkSpace.md)) {
                        editor()
                    }
                }
            }
        }
    }
}
