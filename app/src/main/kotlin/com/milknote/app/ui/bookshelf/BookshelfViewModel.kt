package com.milknote.app.ui.bookshelf

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.settings.AppSettingsStore
import com.milknote.notes.model.NotebookMeta
import com.milknote.notes.storage.MilkArchiveImporter
import com.milknote.notes.storage.NotebookRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface BookshelfEvent {
    data class Imported(val notebookId: String) : BookshelfEvent
    data class Message(val text: String) : BookshelfEvent
}

/** 第二代书架左侧目录树导航项 */
sealed interface BookshelfNav {
    data object All : BookshelfNav
    data object Pinned : BookshelfNav
    data object Cards : BookshelfNav
    data object Trash : BookshelfNav
    data class Folder(val name: String) : BookshelfNav
}

class BookshelfViewModel(
    private val repo: NotebookRepository = ServiceLocator.repository,
    private val settingsStore: AppSettingsStore = ServiceLocator.appSettings,
) : ViewModel() {

    private val _notebooks = MutableStateFlow<List<NotebookMeta>>(emptyList())
    val notebooks: StateFlow<List<NotebookMeta>> = _notebooks

    private val _allLiveNotebooks = MutableStateFlow<List<NotebookMeta>>(emptyList())
    val allLiveNotebooks: StateFlow<List<NotebookMeta>> = _allLiveNotebooks

    private val _trashedNotebooks = MutableStateFlow<List<NotebookMeta>>(emptyList())
    val trashedNotebooks: StateFlow<List<NotebookMeta>> = _trashedNotebooks

    private val _nav = MutableStateFlow<BookshelfNav>(BookshelfNav.All)
    val nav: StateFlow<BookshelfNav> = _nav

    private val _listView = MutableStateFlow(false)
    val listView: StateFlow<Boolean> = _listView

    private val _railCollapsed = MutableStateFlow(false)
    val railCollapsed: StateFlow<Boolean> = _railCollapsed

    private val _customFolders = MutableStateFlow<List<String>>(emptyList())
    val customFolders: StateFlow<List<String>> = _customFolders

    /** 当前排序方式;保存在 ViewModel 中,刷新/重进书架后保持。 */
    private val _sortMode = MutableStateFlow(BookshelfSortMode.Updated)
    val sortMode: StateFlow<BookshelfSortMode> = _sortMode
    val events = MutableSharedFlow<BookshelfEvent>(extraBufferCapacity = 4)
    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing

    /** 仓库返回的原始列表(默认按修改时间倒序),按当前导航与排序方式投影到 [notebooks]。 */
    private var loaded: List<NotebookMeta> = emptyList()
    private var trashedLoaded: List<NotebookMeta> = emptyList()

    /** 页数缓存(打开书架时刷新;删除笔记本后失效) */
    private val pageCounts = mutableMapOf<String, Int>()

    /** 封面缩略图:每本首页的真实渲染(含笔迹/图片/批注);空白页不入表,卡片回退到点阵封面 */
    private val _covers = MutableStateFlow<Map<String, androidx.compose.ui.graphics.ImageBitmap>>(emptyMap())
    val covers: StateFlow<Map<String, androidx.compose.ui.graphics.ImageBitmap>> = _covers
    private var coverJob: kotlinx.coroutines.Job? = null
    private var trashDays: Int? = null

    init {
        viewModelScope.launch {
            settingsStore.flow.collect { settings ->
                val firstLoad = trashDays == null
                trashDays = settings.trashDays
                _listView.value = settings.bookshelfListView
                if (firstLoad) refresh()
            }
        }
    }

    fun refresh() {
        trashDays?.let { repo.purgeExpiredTrash(it) }
        loaded = repo.listNotebooks(includeTrashed = false)
        trashedLoaded = repo.listTrashedNotebooks()
        _allLiveNotebooks.value = loaded
        _trashedNotebooks.value = trashedLoaded
        pageCounts.clear()
        projectNotebooks()
        renderCovers(loaded + trashedLoaded)
    }

    private fun projectNotebooks() {
        val source = when (val currentNav = _nav.value) {
            BookshelfNav.All, BookshelfNav.Cards -> loaded
            BookshelfNav.Pinned -> loaded.filter { it.pinned }
            BookshelfNav.Trash -> trashedLoaded
            is BookshelfNav.Folder -> loaded.filter { it.folder == currentNav.name }
        }
        _notebooks.value = sortNotebooks(source, _sortMode.value)
    }

    fun setNav(target: BookshelfNav) {
        _nav.value = target
        projectNotebooks()
    }

    fun toggleListView() = setListView(!_listView.value)

    /** 网格 / 列表视图切换会持久化为书架默认视图 */
    fun setListView(list: Boolean) {
        ServiceLocator.appScope.launch(Dispatchers.Main.immediate) {
            try {
                settingsStore.setBookshelfListView(list)
            } catch (_: java.io.IOException) {
                events.tryEmit(BookshelfEvent.Message("书架视图保存失败，请重试"))
            }
        }
    }

    fun toggleRail() {
        _railCollapsed.value = !_railCollapsed.value
    }

    /**
     * 新建文件夹并[可选]立即切到该文件夹。
     * 侧栏「+」按钮沿用默认 navigate = true;从笔记本下拉或「创建与导入」来的调用用
     * navigate = false——只是登记一个新位置,不该把当前页面拽走。
     * @return 最终采用的文件夹名(去空白后)。
     */
    fun addFolder(name: String? = null, navigate: Boolean = true): String {
        val existing = folders()
        val target = name?.trim()?.takeIf { it.isNotBlank() } ?: run {
            var idx = existing.size + 1
            while ("文件夹 $idx" in existing) idx++
            "文件夹 $idx"
        }
        if (target !in _customFolders.value) {
            _customFolders.value = _customFolders.value + target
        }
        if (navigate) setNav(BookshelfNav.Folder(target))
        return target
    }

    /** 重命名文件夹:搬运其中的笔记本、同步侧栏与当前导航;只改归属,不动笔记本内容 */
    fun renameFolder(oldName: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank() || trimmed == oldName) return
        loaded.filter { it.folder == oldName }.forEach { nb ->
            // updatedAt 保持原值:重命名文件夹不是一次编辑,不该把笔记本顶到「最近编辑」最前
            repo.updateMeta(nb.copy(folder = trimmed, updatedAt = nb.updatedAt))
        }
        _customFolders.value = _customFolders.value
            .map { if (it == oldName) trimmed else it }
            .distinct()
        if (_nav.value == BookshelfNav.Folder(oldName)) _nav.value = BookshelfNav.Folder(trimmed)
        refresh()
        events.tryEmit(BookshelfEvent.Message("已重命名为「$trimmed」"))
    }

    /** 删除文件夹:其中笔记本一律退回未分组(绝不删除笔记本),随后回到「全部」 */
    fun deleteFolder(name: String) {
        loaded.filter { it.folder == name }.forEach { nb ->
            repo.updateMeta(nb.copy(folder = ""))
        }
        _customFolders.value = _customFolders.value.filterNot { it == name }
        if (_nav.value == BookshelfNav.Folder(name)) _nav.value = BookshelfNav.All
        refresh()
        events.tryEmit(BookshelfEvent.Message("已删除文件夹，笔记本已移至未分组"))
    }

    /** 首页缩略图在 Default 线程逐本渲染、逐本发布,书架先出卡片再补封面 */
    private fun renderCovers(list: List<NotebookMeta>) {
        coverJob?.cancel()
        coverJob = viewModelScope.launch(Dispatchers.Default) {
            val next = _covers.value.toMutableMap()
            next.keys.retainAll(list.map { it.id }.toSet())
            _covers.value = next
            for (nb in list) {
                val page = runCatching { repo.listPages(nb.id).firstOrNull() }.getOrNull() ?: continue
                val strokes = repo.loadPage(nb.id, page.pageId)
                val cards = repo.loadAnnotations(nb.id, page.pageId)
                val images = repo.loadImages(nb.id, page.pageId)
                val media = repo.loadMedia(nb.id, page.pageId)
                // 从书写页返回 = 内容可能已变,每次刷新都重渲染;旧图在替换前保持可见,不闪点阵
                if (strokes.isEmpty() && cards.isEmpty() && images.isEmpty() && media.isEmpty()) {
                    _covers.value = _covers.value - nb.id
                    continue
                }
                val spec = nb.pageSpec(page.pageId)
                val bmp = runCatching {
                    com.milknote.app.ui.writer.renderPageThumb(
                        strokes, cards, spec.paper, nb.pageSize, nb.orientation,
                        images = images, media = media,
                        imageDir = repo.notebookDir(nb.id).absolutePath,
                        paperColor = spec.paperColor, pageWidthMm = spec.widthMm, pageHeightMm = spec.heightMm,
                        widthPx = 320,
                    )
                }.getOrNull() ?: continue
                _covers.value = _covers.value + (nb.id to bmp)
            }
        }
    }

    /** 切换排序立即生效;同一 ViewModel 生命周期内的后续 refresh 继续沿用。 */
    fun setSortMode(mode: BookshelfSortMode) {
        if (_sortMode.value == mode) return
        _sortMode.value = mode
        projectNotebooks()
    }

    fun pageCountOf(id: String): Int =
        pageCounts.getOrPut(id) { repo.pageCount(id) }

    fun create(
        name: String,
        coverColorHex: String,
        paper: String,
        purpose: String,
        pageSize: String = "B5",
        orientation: String = "landscape",
        paperColor: String = "#FFFFFF",
    ): String {
        val meta = repo.create(name, coverColorHex, paper, purpose, pageSize, orientation, paperColor)
        val activeFolder = (_nav.value as? BookshelfNav.Folder)?.name.orEmpty()
        if (activeFolder.isNotBlank()) {
            repo.updateMeta(meta.copy(folder = activeFolder))
        }
        refresh()
        return meta.id
    }

    fun updateNotebook(meta: NotebookMeta) {
        val folderName = meta.folder.trim()
        if (folderName.isNotBlank() && folderName !in _customFolders.value) {
            _customFolders.value = _customFolders.value + folderName
        }
        repo.updateMeta(meta.copy(name = meta.name.trim().ifBlank { "未命名笔记" }, folder = folderName, updatedAt = System.currentTimeMillis()))
        refresh()
    }

    fun togglePin(id: String) {
        val target = (loaded + trashedLoaded).firstOrNull { it.id == id } ?: return
        repo.setPinned(id, !target.pinned)
        refresh()
    }

    fun moveToTrash(id: String) {
        repo.moveToTrash(id)
        refresh()
        events.tryEmit(BookshelfEvent.Message("已移入回收站"))
    }

    fun restoreFromTrash(id: String) {
        repo.restoreFromTrash(id)
        refresh()
        events.tryEmit(BookshelfEvent.Message("已从回收站恢复"))
    }

    fun emptyTrash() {
        viewModelScope.launch(Dispatchers.IO) {
            val count = repo.emptyTrash()
            withContext(Dispatchers.Main) {
                refresh()
                if (count > 0) events.tryEmit(BookshelfEvent.Message("回收站已清空"))
            }
        }
    }

    fun folders(): List<String> =
        (loaded.map { it.folder } + _customFolders.value)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()

    fun delete(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.delete(id)
            withContext(Dispatchers.Main) { refresh() }
        }
    }

    /** SAF 选择在 UI 完成；解析、渲染与 ZIP 校验全部在 IO 线程执行。 */
    fun importDocument(uri: Uri) {
        if (_importing.value) return
        _importing.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val context = ServiceLocator.appContext
                val name = documentDisplayName(context, uri)
                val mime = context.contentResolver.getType(uri).orEmpty()
                when {
                    name.endsWith(".milk.zip", ignoreCase = true) -> {
                        val dir = File(context.cacheDir, "imports").apply { mkdirs() }
                        val temp = File(dir, "${UUID.randomUUID()}.milk.zip")
                        try {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                temp.outputStream().buffered().use { input.copyTo(it) }
                            } ?: error("无法读取所选备份")
                            MilkArchiveImporter.import(temp, repo.notebooksRoot()).meta
                        } finally {
                            temp.delete()
                        }
                    }
                    mime == "application/pdf" || name.endsWith(".pdf", ignoreCase = true) ->
                        DocumentImporter.importPdf(context, uri, name)
                    name.endsWith(".zip", ignoreCase = true) || mime == "application/zip" ->
                        error("仅支持 MilkNote 自有 .milk.zip；千本笔记 ZIP 格式不兼容")
                    else -> error("请选择 PDF 或 MilkNote .milk.zip 备份")
                }
            }
            result.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
            withContext(Dispatchers.Main) {
                _importing.value = false
                result.onSuccess { meta ->
                    refresh()
                    events.tryEmit(BookshelfEvent.Imported(meta.id))
                }.onFailure { error ->
                    events.tryEmit(BookshelfEvent.Message("导入失败：${error.message ?: "文件不可读"}"))
                }
            }
        }
    }
}

internal fun documentDisplayName(context: android.content.Context, uri: Uri): String {
    val fromCursor = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()
    return fromCursor?.substringAfterLast('/')?.substringAfterLast('\\')
        ?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "导入文件"
}
