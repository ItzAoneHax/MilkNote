package com.milknote.app.ui.writer

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.milknote.app.ui.common.MilkButton
import com.milknote.app.ui.common.MilkButtonSize
import com.milknote.app.ui.common.MilkButtonVariant
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.common.MilkSegmented
import com.milknote.app.ui.common.MilkTextField
import com.milknote.app.ui.common.softClickable
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkSuccess
import com.milknote.app.ui.theme.LocalMilkSurfaceElevated
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.PillShape
import kotlinx.coroutines.delay

/** 可注入的 Bilibili 数据端口，生产走 [BilibiliApiClient]，测试可提供离线假数据。 */
internal interface BilibiliDataPort {
    suspend fun searchVideos(
        keyword: String,
        page: Int,
        order: BilibiliSearchOrder,
    ): Result<BilibiliSearchResult>

    suspend fun fetchVideoDetail(ref: BilibiliVideoRef): Result<BilibiliVideoDetail>
    suspend fun fetchAccount(): BilibiliAccount?
    suspend fun fetchFavFolders(mid: Long): Result<List<BilibiliFavFolder>>
    suspend fun fetchFavVideos(mediaId: Long, page: Int): Result<BilibiliFavPageResult>
    suspend fun generateQrLogin(): Result<BilibiliQrSession>
    suspend fun pollQrLogin(qrcodeKey: String): BilibiliQrPollStatus
    suspend fun resolveShortLink(shortUrl: String): String?
    fun logout()
}

internal object DefaultBilibiliDataPort : BilibiliDataPort {
    override suspend fun searchVideos(
        keyword: String,
        page: Int,
        order: BilibiliSearchOrder,
    ): Result<BilibiliSearchResult> = BilibiliApiClient.searchVideos(keyword, page, order)

    override suspend fun fetchVideoDetail(ref: BilibiliVideoRef): Result<BilibiliVideoDetail> =
        BilibiliApiClient.fetchVideoDetail(ref)

    override suspend fun fetchAccount(): BilibiliAccount? = BilibiliApiClient.fetchAccount()

    override suspend fun fetchFavFolders(mid: Long): Result<List<BilibiliFavFolder>> =
        BilibiliApiClient.fetchFavFolders(mid)

    override suspend fun fetchFavVideos(mediaId: Long, page: Int): Result<BilibiliFavPageResult> =
        BilibiliApiClient.fetchFavVideos(mediaId, page)

    override suspend fun generateQrLogin(): Result<BilibiliQrSession> = BilibiliApiClient.generateQrLogin()

    override suspend fun pollQrLogin(qrcodeKey: String): BilibiliQrPollStatus =
        BilibiliApiClient.pollQrLogin(qrcodeKey)

    override suspend fun resolveShortLink(shortUrl: String): String? =
        BilibiliCapture.resolveShortLink(shortUrl)

    override fun logout() = BilibiliCookieStore.clearLoginSession()
}

// ==================== 1. 原生搜索页 ====================

@Composable
internal fun BilibiliSearchPage(
    compact: Boolean,
    query: String,
    order: BilibiliSearchOrder,
    items: List<BilibiliVideoCard>,
    loading: Boolean,
    loadingMore: Boolean,
    error: String?,
    hasSearched: Boolean,
    hasMore: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onPaste: () -> Unit,
    onOrderChange: (BilibiliSearchOrder) -> Unit,
    onLoadMore: () -> Unit,
    onSelectVideo: (BilibiliVideoCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val submit = {
        focus.clearFocus()
        onSubmit(query)
    }
    Column(modifier.fillMaxSize().background(cs.surface).testTag("bilibili-search-page")) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = MilkSpace.md, vertical = MilkSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
        ) {
            MilkTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = if (compact) "关键词" else "关键词、BV 号或链接",
                leading = {
                    Icon(MilkIcons.Search, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                },
                singleLine = true,
                imeAction = ImeAction.Search,
                onDone = submit,
                onClear = { onQueryChange("") },
                modifier = Modifier.weight(1f),
                inputModifier = Modifier.testTag("bilibili-search-input"),
            )
            MilkButton(
                label = "粘贴",
                variant = MilkButtonVariant.SECONDARY,
                size = MilkButtonSize.SMALL,
                onClick = {
                    focus.clearFocus()
                    onPaste()
                },
                modifier = Modifier.testTag("bilibili-paste"),
            )
            MilkButton(
                label = "搜索",
                size = MilkButtonSize.SMALL,
                enabled = query.isNotBlank(),
                onClick = submit,
                modifier = Modifier.testTag("bilibili-search-submit"),
            )
        }

        if (hasSearched || items.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup()
                    .padding(horizontal = MilkSpace.md),
                horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BilibiliSearchOrder.entries.forEach { opt ->
                    BilibiliFilter(
                        label = opt.label,
                        selected = opt == order,
                        modifier = Modifier.testTag("bilibili-search-order-${opt.apiValue}"),
                        onClick = { onOrderChange(opt) },
                    )
                }
            }
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                loading && items.isEmpty() -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center).size(24.dp),
                        color = cs.primary,
                        strokeWidth = 2.dp,
                    )
                }
                error != null && items.isEmpty() -> {
                    BilibiliPageFeedback(
                        message = error,
                        actionLabel = "重试",
                        onAction = { onSubmit(query) },
                    )
                }
                !hasSearched && items.isEmpty() -> {
                    BilibiliPageFeedback(
                        title = "搜索视频",
                        message = "粘贴 BV 号或视频链接可直接播放",
                        icon = MilkIcons.Search,
                    )
                }
                items.isEmpty() -> {
                    BilibiliPageFeedback(
                        message = "未找到相关视频",
                        icon = MilkIcons.SearchOff,
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("bilibili-search-list"),
                        contentPadding = PaddingValues(horizontal = MilkSpace.md, vertical = MilkSpace.xs),
                        verticalArrangement = Arrangement.spacedBy(MilkSpace.xxs),
                    ) {
                        itemsIndexed(items, key = { idx, item -> "${item.bvid}-${item.aid}-$idx" }) { idx, item ->
                            BilibiliVideoRow(
                                item = item,
                                onClick = { onSelectVideo(item) },
                                modifier = Modifier.testTag("bilibili-search-item-$idx"),
                            )
                        }
                        if (hasMore) {
                            item("load-more") {
                                Box(
                                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BilibiliMoreButton("bilibili-search-more", loadingMore, error, onLoadMore)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==================== 2. 原生收藏页（支持扫码登录 / 网页登录 / 公开 UID 浏览） ====================

internal enum class BilibiliLoginMode {
    NONE,
    QR_SCAN,
    WEB_LOGIN,
}

@Composable
internal fun BilibiliFavoritesPage(
    account: BilibiliAccount?,
    browseUid: Long?,
    folders: List<BilibiliFavFolder>,
    selectedFolderId: Long?,
    items: List<BilibiliVideoCard>,
    loadingFolders: Boolean,
    loadingItems: Boolean,
    loadingMore: Boolean,
    error: String?,
    hasMore: Boolean,
    dataPort: BilibiliDataPort,
    onRefresh: () -> Unit,
    onSelectFolder: (Long) -> Unit,
    onLoadMore: () -> Unit,
    onBrowseUid: (Long) -> Unit,
    onLoginSuccess: () -> Unit,
    onLogout: () -> Unit,
    onSelectVideo: (BilibiliVideoCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    var loginMode by remember { mutableStateOf(BilibiliLoginMode.NONE) }
    var uidInput by remember(browseUid) { mutableStateOf(browseUid?.toString().orEmpty()) }
    var uidInputVisible by remember { mutableStateOf(false) }

    LaunchedEffect(account) {
        if (account != null && loginMode != BilibiliLoginMode.NONE) {
            loginMode = BilibiliLoginMode.NONE
        }
    }

    Column(modifier.fillMaxSize().background(cs.surface).testTag("bilibili-favorites-page")) {
        if (loginMode == BilibiliLoginMode.QR_SCAN) {
            BackHandler { loginMode = BilibiliLoginMode.NONE }
            BilibiliQrLoginPane(
                dataPort = dataPort,
                onSuccess = {
                    loginMode = BilibiliLoginMode.NONE
                    onLoginSuccess()
                },
                onSwitchWebLogin = { loginMode = BilibiliLoginMode.WEB_LOGIN },
                onBack = { loginMode = BilibiliLoginMode.NONE },
            )
            return@Column
        }
        if (loginMode == BilibiliLoginMode.WEB_LOGIN) {
            BackHandler { loginMode = BilibiliLoginMode.NONE }
            BilibiliWebLoginPane(
                onSuccess = {
                    loginMode = BilibiliLoginMode.NONE
                    onLoginSuccess()
                },
                onBack = { loginMode = BilibiliLoginMode.NONE },
            )
            return@Column
        }

        val activeMid = account?.mid ?: browseUid
        if (activeMid == null) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MilkSpace.lg, vertical = MilkSpace.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BilibiliPageSymbol(MilkIcons.Bookmark)
                Spacer(Modifier.height(MilkSpace.sm))
                Text("我的收藏", style = MilkText.panelTitle, color = cs.onSurface)
                Text("登录 B 站查看收藏的视频", style = MilkText.caption, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(MilkSpace.md))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(MilkSpace.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MilkButton(
                        label = "扫码登录",
                        size = MilkButtonSize.SMALL,
                        onClick = { loginMode = BilibiliLoginMode.QR_SCAN },
                        modifier = Modifier.testTag("bilibili-fav-qr-login"),
                    )
                    MilkButton(
                        label = "账号登录",
                        variant = MilkButtonVariant.SECONDARY,
                        size = MilkButtonSize.SMALL,
                        onClick = { loginMode = BilibiliLoginMode.WEB_LOGIN },
                        modifier = Modifier.testTag("bilibili-fav-web-login"),
                    )
                }
                Spacer(Modifier.height(MilkSpace.lg))
                Row(
                    Modifier.widthIn(max = 328.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MilkTextField(
                        value = uidInput,
                        onValueChange = { uidInput = it.filter(Char::isDigit) },
                        placeholder = "输入 UID 查看公开收藏",
                        singleLine = true,
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Search,
                        onDone = { uidInput.toLongOrNull()?.takeIf { it > 0L }?.let(onBrowseUid) },
                        modifier = Modifier.weight(1f),
                        inputModifier = Modifier.testTag("bilibili-fav-uid-input"),
                    )
                    MilkInlineAction(
                        label = "查看",
                        tone = MilkInlineTone.ACCENT,
                        enabled = uidInput.toLongOrNull()?.let { it > 0L } == true,
                        onClick = { uidInput.toLongOrNull()?.takeIf { it > 0L }?.let(onBrowseUid) },
                        modifier = Modifier.testTag("bilibili-fav-uid-go"),
                    )
                }
            }
            return@Column
        }

        // 顶部账号/公开 UID 状态行
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = MilkSpace.md, end = MilkSpace.xxs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.xxs),
        ) {
            Icon(MilkIcons.Bookmark, null, Modifier.size(17.dp), tint = cs.onSurfaceVariant)
            Text(
                text = account?.let { "${it.uname} 的收藏" } ?: "UID $browseUid 的公开收藏",
                style = MilkText.rowTitle,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (account == null) {
                SmallTextChip("登录", tag = "bilibili-fav-qr-login") { loginMode = BilibiliLoginMode.QR_SCAN }
                SmallTextChip("换 UID", tag = "bilibili-fav-switch-uid") { uidInputVisible = !uidInputVisible }
            } else {
                SmallTextChip("退出", tag = "bilibili-fav-logout", onClick = onLogout)
            }
            BilibiliIconButton(
                MilkIcons.Refresh, "刷新收藏夹", active = false, tag = "bilibili-fav-refresh", onClick = onRefresh,
            )
        }

        if (account == null && uidInputVisible) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .edgeHairline(cs.outline.copy(alpha = 0.5f), bottom = true)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MilkTextField(
                    value = uidInput,
                    onValueChange = { uidInput = it.filter(Char::isDigit) },
                    placeholder = "输入 B站 UID",
                    singleLine = true,
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Search,
                    onDone = {
                        uidInput.toLongOrNull()?.takeIf { it > 0L }?.let {
                            uidInputVisible = false
                            onBrowseUid(it)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    inputModifier = Modifier.testTag("bilibili-fav-uid-input"),
                )
                MilkInlineAction(
                    label = "查看",
                    tone = MilkInlineTone.ACCENT,
                    enabled = uidInput.toLongOrNull()?.let { it > 0L } == true,
                    onClick = {
                        uidInput.toLongOrNull()?.takeIf { it > 0L }?.let {
                            uidInputVisible = false
                            onBrowseUid(it)
                        }
                    },
                    modifier = Modifier.testTag("bilibili-fav-uid-go"),
                )
            }
        }

        // 收藏夹横排切换条
        if (folders.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .testTag("bilibili-fav-folders"),
                contentPadding = PaddingValues(horizontal = MilkSpace.md),
                horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
            ) {
                items(folders, key = { it.id }) { folder ->
                    BilibiliFilter(
                        label = folder.title,
                        count = folder.mediaCount,
                        selected = folder.id == selectedFolderId,
                        modifier = Modifier.testTag("bilibili-fav-folder-${folder.id}"),
                        onClick = { if (folder.id != selectedFolderId) onSelectFolder(folder.id) },
                    )
                }
            }
        }

        // 收藏视频列表
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                (loadingFolders || loadingItems) && items.isEmpty() -> {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center).size(24.dp),
                        color = cs.primary,
                        strokeWidth = 2.dp,
                    )
                }
                error != null && items.isEmpty() -> {
                    BilibiliPageFeedback(
                        message = error,
                        actionLabel = "重试",
                        onAction = onRefresh,
                    )
                }
                folders.isEmpty() -> {
                    BilibiliPageFeedback(
                        message = if (account == null) "该 UID 暂无公开收藏夹" else "暂无收藏夹",
                        actionLabel = "刷新",
                        onAction = onRefresh,
                    )
                }
                items.isEmpty() -> {
                    BilibiliPageFeedback(
                        message = "当前收藏夹暂无视频",
                        icon = MilkIcons.Bookmark,
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("bilibili-fav-list"),
                        contentPadding = PaddingValues(horizontal = MilkSpace.md, vertical = MilkSpace.xs),
                        verticalArrangement = Arrangement.spacedBy(MilkSpace.xxs),
                    ) {
                        itemsIndexed(items, key = { idx, item -> "${item.bvid}-${item.aid}-$idx" }) { idx, item ->
                            BilibiliVideoRow(
                                item = item,
                                onClick = { if (!item.invalid) onSelectVideo(item) },
                                modifier = Modifier.testTag("bilibili-fav-item-$idx"),
                            )
                        }
                        if (hasMore) {
                            item("fav-more") {
                                Box(
                                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BilibiliMoreButton("bilibili-fav-more", loadingMore, error, onLoadMore)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BilibiliQrLoginPane(
    dataPort: BilibiliDataPort,
    onSuccess: () -> Unit,
    onSwitchWebLogin: () -> Unit,
    onBack: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var refreshNonce by remember { mutableIntStateOf(0) }
    var matrix by remember { mutableStateOf<BilibiliQrCode.Matrix?>(null) }
    var statusText by remember { mutableStateOf("正在生成登录二维码…") }
    var expired by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(refreshNonce) {
        matrix = null
        expired = false
        failed = false
        statusText = "正在生成登录二维码…"
        val res = dataPort.generateQrLogin()
        val s = res.getOrNull()
        if (s == null) {
            failed = true
            statusText = res.exceptionOrNull()?.message ?: "二维码生成失败"
            return@LaunchedEffect
        }
        matrix = runCatching { BilibiliQrCode.encode(s.url) }.getOrNull()
        if (matrix == null) {
            failed = true
            statusText = "二维码渲染失败，请使用账号登录"
            return@LaunchedEffect
        }
        statusText = "请使用手机 B站 App 扫码登录"

        while (true) {
            delay(2_000L)
            when (val st = dataPort.pollQrLogin(s.qrcodeKey)) {
                BilibiliQrPollStatus.WaitingScan -> statusText = "请使用手机 B站 App 扫码登录"
                BilibiliQrPollStatus.ScannedWaitingConfirm -> statusText = "已扫码，请在手机端点击确认"
                BilibiliQrPollStatus.Expired -> {
                    expired = true
                    statusText = "二维码已过期，请刷新"
                    break
                }
                is BilibiliQrPollStatus.Confirmed -> {
                    statusText = "登录成功"
                    onSuccess()
                    break
                }
                is BilibiliQrPollStatus.Error -> {
                    failed = true
                    statusText = st.message
                    break
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .testTag("bilibili-qr-login-pane"),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .edgeHairline(cs.outline.copy(alpha = 0.6f), bottom = true)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallTextChip("返回", tag = "bilibili-qr-back", onClick = onBack)
            Spacer(Modifier.weight(1f))
            SmallTextChip("账号/短信登录", tag = "bilibili-qr-to-web", onClick = onSwitchWebLogin)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(MilkSpace.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                statusText,
                style = MilkText.caption,
                color = if (failed) cs.error else cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(MilkSpace.sm))
            val qr = matrix
            if (qr != null && !expired && !failed) {
                Box(
                    Modifier
                        .size(156.dp)
                        .clip(RoundedCornerShape(MilkRadius.md))
                        .background(Color.White)
                        .border(1.dp, cs.outline, RoundedCornerShape(MilkRadius.md))
                        .semantics { contentDescription = "B 站登录二维码" }
                        .padding(10.dp),
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cell = size.minDimension / qr.size.toFloat()
                        for (y in 0 until qr.size) {
                            for (x in 0 until qr.size) {
                                if (qr.get(x, y)) {
                                    drawRect(
                                        color = Color.Black,
                                        topLeft = Offset(x * cell, y * cell),
                                        size = Size(cell + 0.4f, cell + 0.4f),
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (!expired && !failed) {
                Box(Modifier.size(156.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = cs.primary, strokeWidth = 2.dp)
                }
            }
            if (expired || failed) {
                Spacer(Modifier.height(MilkSpace.sm))
                MilkButton(
                    label = "刷新二维码",
                    size = MilkButtonSize.SMALL,
                    onClick = { refreshNonce++ },
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BilibiliWebLoginPane(
    onSuccess: () -> Unit,
    onBack: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var triggered by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (!triggered) {
            delay(1_200L)
            if (BilibiliCookieStore.hasLoginSession()) {
                triggered = true
                onSuccess()
            }
        }
    }

    Column(Modifier.fillMaxSize().testTag("bilibili-web-login-pane")) {
        Row(
            Modifier
                .fillMaxWidth()
                .edgeHairline(cs.outline.copy(alpha = 0.6f), bottom = true)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallTextChip("返回", tag = "bilibili-weblogin-back", onClick = onBack)
            Spacer(Modifier.width(8.dp))
            Text("登录完成后自动返回收藏夹", style = MilkText.caption, color = cs.onSurfaceVariant)
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        userAgentString = BilibiliUrlParser.MOBILE_USER_AGENT
                    }
                    val wv = this
                    CookieManager.getInstance().apply {
                        setAcceptCookie(true)
                        setAcceptThirdPartyCookies(wv, true)
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                            !BilibiliUrlParser.isAllowedNavigationUrl(request.url?.toString())

                        override fun onPageFinished(view: WebView, url: String?) {
                            super.onPageFinished(view, url)
                            CookieManager.getInstance().flush()
                            if (!triggered && BilibiliCookieStore.hasLoginSession()) {
                                triggered = true
                                onSuccess()
                            }
                        }
                    }
                    loadUrl("https://passport.bilibili.com/h5-app/passport/login")
                }
            },
            onRelease = { view ->
                runCatching {
                    view.stopLoading()
                    view.loadUrl("about:blank")
                    view.destroy()
                }
            },
        )
    }
}

// ==================== 3. 原生分P / 合集选集浮层 ====================

@Composable
internal fun BilibiliPartsOverlay(
    detail: BilibiliVideoDetail,
    currentBvid: String,
    currentPage: Int,
    onSelectPart: (BilibiliVideoPart) -> Unit,
    onSelectEpisode: (BilibiliSeasonEpisode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val hasParts = detail.pages.size > 1
    val hasSeason = detail.seasonEpisodes.size > 1
    val panelFraction = 0.76f
    var showSeason by remember(detail.bvid) { mutableStateOf(!hasParts && hasSeason) }
    var filter by remember(detail.bvid, showSeason) { mutableStateOf("") }

    val filteredParts = remember(detail.pages, filter) {
        val q = filter.trim()
        if (q.isEmpty()) detail.pages else detail.pages.filter {
            it.title.contains(q, ignoreCase = true) || "p${it.page}".contains(q, ignoreCase = true)
        }
    }
    val filteredEpisodes = remember(detail.seasonEpisodes, filter) {
        val q = filter.trim()
        if (q.isEmpty()) detail.seasonEpisodes else detail.seasonEpisodes.filter {
            it.title.contains(q, ignoreCase = true)
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(detail.bvid, showSeason) {
        val idx = if (showSeason) {
            detail.seasonEpisodes.indexOfFirst { it.bvid == currentBvid }
        } else {
            detail.pages.indexOfFirst { it.page == currentPage }
        }
        if (idx > 0) listState.scrollToItem((idx - 1).coerceAtLeast(0))
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Final)
                }
            }
            .testTag("bilibili-parts-overlay"),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(1f - panelFraction)
                .clickable(onClickLabel = "收起选集", onClick = onDismiss),
        )
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(panelFraction)
                .background(cs.surface)
                .edgeHairline(cs.outline, left = true),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .edgeHairline(cs.outline.copy(alpha = 0.6f), bottom = true)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (hasParts && hasSeason) {
                    SmallTextChip(
                        label = "分P (${detail.pages.size})",
                        selected = !showSeason,
                        tag = "bilibili-parts-tab-pages",
                        onClick = { showSeason = false },
                    )
                    SmallTextChip(
                        label = "合集 (${detail.seasonEpisodes.size})",
                        selected = showSeason,
                        tag = "bilibili-parts-tab-season",
                        onClick = { showSeason = true },
                    )
                    Spacer(Modifier.weight(1f))
                } else {
                    Text(
                        text = if (showSeason) {
                            "${detail.seasonTitle ?: "合集"} (${detail.seasonEpisodes.size})"
                        } else {
                            "分P选集 · 共 ${detail.pages.size} P"
                        },
                        style = MilkText.rowTitle,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                BilibiliIconButton(
                    MilkIcons.Close, "收起选集", active = false, tag = "bilibili-parts-close", onClick = onDismiss,
                )
            }

            val totalCount = if (showSeason) detail.seasonEpisodes.size else detail.pages.size
            if (totalCount > 10) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                    MilkTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        placeholder = if (showSeason) "筛选合集标题" else "筛选分集序号或标题",
                        singleLine = true,
                        onClear = { filter = "" },
                        inputModifier = Modifier.testTag("bilibili-parts-filter"),
                    )
                }
            }

            if ((showSeason && filteredEpisodes.isEmpty()) || (!showSeason && filteredParts.isEmpty())) {
                BilibiliPageFeedback(message = "没有匹配的选集", icon = MilkIcons.SearchOff)
            } else LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f).testTag("bilibili-parts-list"),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!showSeason) {
                    items(filteredParts, key = { "${it.page}-${it.cid}" }) { part ->
                        val active = part.page == currentPage
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(MilkRadius.sm))
                                .background(if (active) cs.primary.copy(alpha = 0.12f) else Color.Transparent)
                                .selectable(selected = active, role = Role.RadioButton) { onSelectPart(part) }
                                .heightIn(min = 44.dp)
                                .padding(horizontal = 9.dp, vertical = 7.dp)
                                .testTag("bilibili-part-${part.page}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "P${part.page}",
                                style = MilkText.monoMicro.copy(fontWeight = FontWeight.SemiBold),
                                color = if (active) cs.primary else cs.onSurfaceVariant,
                            )
                            Text(
                                part.title,
                                style = MilkText.label.copy(
                                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                ),
                                color = if (active) cs.primary else cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            val dur = BilibiliApiParser.formatDuration(part.durationSec)
                            if (dur.isNotEmpty()) {
                                Text(dur, style = MilkText.monoMicro, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    itemsIndexed(filteredEpisodes, key = { idx, ep -> "${ep.bvid}-${ep.cid}-$idx" }) { idx, ep ->
                        val active = ep.bvid == currentBvid
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(MilkRadius.sm))
                                .background(if (active) cs.primary.copy(alpha = 0.12f) else Color.Transparent)
                                .selectable(selected = active, role = Role.RadioButton) { onSelectEpisode(ep) }
                                .heightIn(min = 44.dp)
                                .padding(horizontal = 9.dp, vertical = 7.dp)
                                .testTag("bilibili-season-ep-$idx"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "${idx + 1}",
                                style = MilkText.monoMicro,
                                color = if (active) cs.primary else cs.onSurfaceVariant,
                            )
                            Text(
                                ep.title,
                                style = MilkText.label.copy(
                                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                ),
                                color = if (active) cs.primary else cs.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            val dur = BilibiliApiParser.formatDuration(ep.durationSec)
                            if (dur.isNotEmpty()) {
                                Text(dur, style = MilkText.monoMicro, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==================== 公共原生视频卡片与控件 ====================

@Composable
internal fun BilibiliLibraryPageContent(
    selected: BilibiliLibraryPage,
    library: BilibiliLibrary?,
    onSelectPage: (BilibiliLibraryPage) -> Unit,
    onOpen: (BilibiliSavedVideo) -> Unit,
    onRemove: (BilibiliSavedVideo) -> Unit,
    accountContent: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().testTag("bilibili-library")) {
        MilkSegmented(
            options = BilibiliLibraryPage.entries,
            selected = selected,
            label = { it.label },
            onSelect = onSelectPage,
            modifier = Modifier.padding(horizontal = MilkSpace.md),
            testTagFor = { "bilibili-library-${it.name.lowercase()}" },
        )
        Box(Modifier.fillMaxWidth().weight(1f)) {
            val history = selected == BilibiliLibraryPage.HISTORY
            val videos = if (history) library?.history else library?.favorites
            when {
                selected == BilibiliLibraryPage.ACCOUNT_FAVORITES -> accountContent()
                videos == null -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(24.dp))
                videos.isEmpty() -> BilibiliPageFeedback(
                    message = if (history) "播放过的视频会显示在这里" else "点按播放器中的星标收藏视频",
                    title = if (history) "暂无观看历史" else "暂无应用内收藏",
                    icon = if (history) MilkIcons.History else MilkIcons.Star,
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("bilibili-saved-video-list"),
                    contentPadding = PaddingValues(horizontal = MilkSpace.sm),
                ) {
                    items(videos, key = { it.ref.displayId }) { video ->
                        val progress = when {
                            !history -> null
                            video.finished -> "已看完"
                            video.positionSec > 0 -> "看到 ${BilibiliApiParser.formatDuration(video.positionSec)}"
                            else -> null
                        }
                        val status = listOfNotNull(video.partLabel.takeIf(String::isNotBlank), progress)
                            .joinToString(" · ")
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            BilibiliVideoRow(
                                item = video.asCard(),
                                status = status,
                                showChevron = false,
                                onClick = { onOpen(video) },
                                modifier = Modifier.weight(1f).testTag("bilibili-saved-${video.ref.displayId}"),
                            )
                            BilibiliIconButton(
                                icon = if (history) MilkIcons.Trash else MilkIcons.Star,
                                label = if (history) "删除 ${video.title} 的观看记录" else "取消收藏 ${video.title}",
                                active = !history,
                                tag = "bilibili-remove-${video.ref.displayId}",
                                onClick = { onRemove(video) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BilibiliVideoRow(
    item: BilibiliVideoCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    status: String = "",
    showChevron: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .alpha(if (item.invalid) 0.55f else 1f)
            .clip(RoundedCornerShape(MilkRadius.md))
            .softClickable(enabled = !item.invalid, onClick = onClick)
            .padding(horizontal = MilkSpace.xs, vertical = MilkSpace.sm),
        horizontalArrangement = Arrangement.spacedBy(MilkSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BilibiliCoverThumb(
            url = item.coverUrl,
            durationText = item.durationText,
            pageCount = item.pageCount,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MilkSpace.xxs)) {
            Text(
                text = item.title,
                style = MilkText.rowTitle,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                if (item.invalid) {
                    add("视频已失效")
                } else {
                    if (item.author.isNotBlank()) add(item.author)
                    if (item.playCountText.isNotBlank()) add("${item.playCountText} 播放")
                }
            }.joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MilkText.caption,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (status.isNotBlank()) {
                val statusColor = when {
                    status.contains("已看完") -> LocalMilkSuccess.current
                    status.contains("看到") -> cs.primary
                    else -> cs.onSurfaceVariant
                }
                Text(
                    text = status,
                    style = MilkText.caption,
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!item.invalid && showChevron) {
            Icon(MilkIcons.ChevronRight, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun BilibiliCoverThumb(
    url: String,
    durationText: String,
    pageCount: Int,
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val thumbBg = if (dark) LocalMilkSurfaceElevated.current else cs.surfaceVariant
    val thumbShape = RoundedCornerShape(MilkRadius.sm)
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(BilibiliImageCache.peek(url)) }
    LaunchedEffect(url) {
        if (bitmap == null && url.isNotBlank()) {
            bitmap = BilibiliImageCache.load(url)
        }
    }
    Box(
        Modifier
            .size(width = 96.dp, height = 54.dp)
            .clip(thumbShape)
            .background(thumbBg)
            .border(0.75.dp, cs.outline.copy(alpha = 0.65f), thumbShape),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                MilkIcons.BilibiliTv,
                contentDescription = null,
                tint = cs.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp),
            )
        }
        if (pageCount > 1) {
            Text(
                "${pageCount}P",
                style = MilkText.monoMicro,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        if (durationText.isNotEmpty()) {
            Text(
                durationText,
                style = MilkText.monoMicro,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
internal fun BilibiliPageFeedback(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    title: String? = null,
    icon: ImageVector? = null,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MilkSpace.md),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            BilibiliPageSymbol(icon)
            Spacer(Modifier.height(MilkSpace.sm))
        }
        if (title != null) {
            Text(title, style = MilkText.panelTitle, color = cs.onSurface, textAlign = TextAlign.Center)
            Spacer(Modifier.height(MilkSpace.xxs))
        }
        Text(message, style = MilkText.caption, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(MilkSpace.sm))
            MilkButton(label = actionLabel, variant = MilkButtonVariant.SECONDARY, size = MilkButtonSize.SMALL, onClick = onAction)
        }
    }
}

@Composable
internal fun BilibiliPageSymbol(icon: ImageVector) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val bg = if (dark) LocalMilkSurfaceElevated.current else cs.surfaceVariant
    Box(
        Modifier
            .size(44.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(bg)
            .border(1.dp, cs.outline.copy(alpha = 0.65f), MaterialTheme.shapes.medium),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun BilibiliFilter(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    count: Int? = null,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val idleBg = if (dark) LocalMilkSurfaceElevated.current else cs.surfaceVariant
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(PillShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .background(if (selected) cs.primary.copy(alpha = 0.12f) else idleBg, PillShape)
                .border(
                    width = 1.dp,
                    color = if (selected) cs.primary.copy(alpha = 0.45f) else cs.outline.copy(alpha = 0.55f),
                    shape = PillShape,
                )
                .padding(horizontal = MilkSpace.md, vertical = MilkSpace.xs),
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MilkText.label,
                color = if (selected) cs.primary else cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 144.dp),
            )
            if (count != null) {
                Text(count.toString(), style = MilkText.monoMicro, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun BilibiliMoreButton(tag: String, loading: Boolean, error: String?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
    ) {
        if (error != null) {
            Text(error, style = MilkText.caption, color = cs.error, textAlign = TextAlign.Center)
        }
        MilkButton(
            label = if (error != null) "重试" else "加载更多",
            variant = MilkButtonVariant.SECONDARY,
            size = MilkButtonSize.SMALL,
            enabled = !loading,
            busy = loading,
            onClick = onClick,
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
internal fun SmallTextChip(
    label: String,
    selected: Boolean = false,
    tag: String? = null,
    description: String? = null,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val idleBg = if (dark) LocalMilkSurfaceElevated.current else cs.surfaceVariant
    Box(
        Modifier
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .clip(MaterialTheme.shapes.small)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .softClickable(onClick = onClick)
            .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .background(
                    if (selected) cs.primary.copy(alpha = 0.12f) else idleBg,
                    MaterialTheme.shapes.small,
                )
                .border(
                    width = 1.dp,
                    color = if (selected) cs.primary.copy(alpha = 0.45f) else cs.outline.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                )
                .padding(horizontal = MilkSpace.sm, vertical = MilkSpace.xs),
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val color = if (selected) cs.primary else cs.onSurfaceVariant
            Text(label, style = MilkText.label, color = color, maxLines = 1)
            if (icon != null) Icon(icon, null, Modifier.size(14.dp), tint = color)
        }
    }
}
