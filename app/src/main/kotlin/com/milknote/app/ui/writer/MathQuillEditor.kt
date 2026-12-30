package com.milknote.app.ui.writer

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.milknote.app.ui.agent.LatexNativeFormula
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.rememberMilkInputFocus
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.LocalMilkSurfaceElevated
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import java.util.Locale
import kotlinx.coroutines.delay

private const val MATHQUILL_URL = "file:///android_asset/mathquill/index.html"
private const val EDITOR_READY_TIMEOUT_MS = 3_000L

/**
 * MathQuill 编辑器控制器:符号按钮通过 WebView API 在**当前光标位置**插入,
 * 未 ready 时排队,销毁后不再写 JS。Compose 只通过它下发指令,不接触 DOM。
 */
class MathQuillEditorController {
    private var webView: WebView? = null
    private var ready = false
    private var destroyed = false
    private val pending = ArrayDeque<Pair<String, Boolean>>()

    internal fun bind(view: WebView) {
        webView = view
        ready = false
        destroyed = false
        pending.clear()
    }

    internal fun markReady() {
        if (destroyed) return
        ready = true
        while (pending.isNotEmpty()) {
            val (js, focus) = pending.removeFirst()
            evaluate(js, focus)
        }
    }

    fun setLatex(latex: String) =
        enqueue("window.MilkMathQuill && MilkMathQuill.setLatex(${jsString(latex)})", focus = false)

    fun setTheme(dark: Boolean, primaryHex: String) =
        enqueue(
            "window.MilkMathQuill && MilkMathQuill.setTheme(${if (dark) "true" else "false"},${jsString(primaryHex)})",
            focus = false,
        )

    fun symbol(name: String) =
        enqueue("window.MilkMathQuill && MilkMathQuill.symbol(${jsString(name)})", focus = true)

    fun focus() = enqueue("window.MilkMathQuill && MilkMathQuill.focus()", focus = true)

    internal fun blur() {
        val view = webView ?: return
        view.evaluateJavascript("window.MilkMathQuill && MilkMathQuill.blur()", null)
        view.clearFocus()
        val inputMethod = view.context.getSystemService(InputMethodManager::class.java)
        inputMethod?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    fun typedText(text: String) =
        enqueue("window.MilkMathQuill && MilkMathQuill.typedText(${jsString(text)})", focus = true)

    /** 测试/诊断用:读取 MathQuill DOM 几何(返回 JSON 字符串;不可用时为空) */
    fun requestGeometry(callback: (String) -> Unit) {
        if (destroyed || !ready) {
            callback("")
            return
        }
        val view = webView ?: run {
            callback("")
            return
        }
        view.evaluateJavascript(
            "(function(){try{return JSON.stringify(window.MilkMathQuill && MilkMathQuill.geometry ? MilkMathQuill.geometry() : null);}catch(e){return JSON.stringify({error:String(e)});}})()",
        ) { result -> callback(result ?: "") }
    }

    internal fun destroy(view: WebView) {
        if (webView !== view) return
        destroyed = true
        webView = null
        ready = false
        pending.clear()
    }

    private fun enqueue(js: String, focus: Boolean) {
        if (destroyed) return
        if (!ready || webView == null) {
            if (pending.size < 32) pending.add(js to focus)
            return
        }
        evaluate(js, focus)
    }

    private fun evaluate(js: String, focus: Boolean) {
        if (destroyed) return
        val view = webView ?: return
        if (focus) view.requestFocus()
        view.evaluateJavascript(js, null)
    }

    private fun jsString(value: String): String = org.json.JSONObject.quote(value)
}

/**
 * GeoGebra 风格本地 MathQuill 公式输入:
 * - WebView 只加载 `assets/mathquill/index.html`,blockNetworkLoads/禁跨域,不访问 CDN;
 * - 可见 caret/分式/根式由 MathQuill 原生排版,Compose 只画外层焦点边框;
 * - 语义上暴露当前 LaTeX 作为 text,并提供 loading/ready/focused/caret 状态。
 * WebView 失败时回落原生公式 + 明确错误与重试,绝不显示原始 LaTeX 输入框。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MathQuillEditor(
    latex: String,
    controller: MathQuillEditorController,
    modifier: Modifier = Modifier,
    onLatexChange: (String) -> Unit,
    onReady: () -> Unit = {},
    onError: (String) -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val reduced = LocalMilkMotion.current
    val wellBg = if (dark) LocalMilkSurfaceElevated.current else cs.surfaceVariant.copy(alpha = 0.45f)
    val primaryHex = remember(cs.primary) {
        String.format(Locale.US, "#%06X", cs.primary.toArgb() and 0xFFFFFF)
    }
    val initialUrl = remember(dark, primaryHex) {
        "$MATHQUILL_URL?dark=${if (dark) 1 else 0}&primary=${Uri.encode(primaryHex)}"
    }
    val currentOnLatex by rememberUpdatedState(onLatexChange)
    val currentOnReady by rememberUpdatedState(onReady)
    val currentOnError by rememberUpdatedState(onError)
    var ready by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var caret by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var editorError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var lastEditorLatex by remember(reload) { mutableStateOf<String?>(null) }

    val state = when {
        failed -> "error"
        !ready -> "loading"
        focused && caret -> "ready,focused,caret"
        focused -> "ready,focused"
        else -> "ready"
    }

    LaunchedEffect(latex, ready, reload) {
        if (!ready) return@LaunchedEffect
        controller.setTheme(dark, primaryHex)
        if (latex != lastEditorLatex) {
            controller.setLatex(latex)
            lastEditorLatex = latex
        }
    }
    LaunchedEffect(dark, primaryHex, ready) {
        if (ready) controller.setTheme(dark, primaryHex)
    }
    LaunchedEffect(reload, ready, failed) {
        if (ready || failed) return@LaunchedEffect
        delay(EDITOR_READY_TIMEOUT_MS)
        if (!ready && !failed) {
            failed = true
            editorError = "编辑器加载失败，请重试"
            currentOnError(editorError!!)
        }
    }

    val updateInputFocus = rememberMilkInputFocus { controller.blur() }
    val bridge = remember(reload, updateInputFocus) {
        MathQuillJsBridge(
            onLatex = { value ->
                lastEditorLatex = value
                currentOnLatex(value)
            },
            onFocus = {
                focused = it
                updateInputFocus(it)
            },
            onCaret = { caret = it },
            readyCallback = {
                if (!ready) {
                    ready = true
                    failed = false
                    editorError = null
                    controller.markReady()
                    currentOnReady()
                }
            },
            errorCallback = { message ->
                failed = true
                editorError = message
                currentOnError(message)
            },
        )
    }

    DisposableEffect(reload) {
        onDispose { bridge.destroy() }
    }

    val shape = RoundedCornerShape(MilkRadius.md)
    val borderColor by animateColorAsState(
        targetValue = if (focused) cs.primary else cs.outline,
        animationSpec = if (reduced) snap() else MilkMotion.colorSpec(),
        label = "mathQuillBorderColor",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (focused) 1.5.dp else 1.dp,
        animationSpec = if (reduced) snap() else MilkMotion.colorSpec(),
        label = "mathQuillBorderWidth",
    )

    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 112.dp)
            .clip(shape)
            .background(wellBg, shape)
            .border(borderWidth, borderColor, shape)
            .testTag("function-graph-input")
            .semantics {
                contentDescription = "函数表达式输入"
                stateDescription = state
                text = AnnotatedString(latex)
            },
    ) {
        if (failed) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = MilkSpace.sm, vertical = 6.dp),
            ) {
                LatexNativeFormula(
                    latex = latex.ifBlank { "\\square" },
                    displayMode = true,
                    color = cs.onSurface,
                )
                Text(
                    editorError ?: "编辑器加载失败，请重试",
                    style = MilkText.caption,
                    color = cs.error,
                    modifier = Modifier.padding(top = 4.dp),
                )
                MilkInlineAction(
                    label = "重试",
                    onClick = {
                        failed = false
                        editorError = null
                        ready = false
                        reload++
                    },
                )
            }
        } else {
            key(reload) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        try {
                            WebView(context).apply {
                                configureMathQuillWebView(this)
                                addJavascriptInterface(bridge, "MilkMathQuillBridge")
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView,
                                        request: WebResourceRequest,
                                    ): Boolean = true

                                    override fun onReceivedError(
                                        view: WebView,
                                        request: WebResourceRequest,
                                        error: WebResourceError,
                                    ) {
                                        if (request.isForMainFrame) {
                                            failed = true
                                            editorError = "编辑器加载失败，请重试"
                                            currentOnError(editorError!!)
                                        }
                                    }

                                    override fun onRenderProcessGone(
                                        view: WebView,
                                        detail: RenderProcessGoneDetail,
                                    ): Boolean {
                                        failed = true
                                        editorError = "编辑器加载失败，请重试"
                                        currentOnError(editorError!!)
                                        return true
                                    }
                                }
                                controller.bind(this)
                                loadUrl(initialUrl)
                            }
                        } catch (t: Throwable) {
                            failed = true
                            View(context)
                        }
                    },
                    onRelease = { view ->
                        bridge.destroy()
                        if (view is WebView) {
                            controller.destroy(view)
                            view.removeJavascriptInterface("MilkMathQuillBridge")
                            view.stopLoading()
                            view.settings.javaScriptEnabled = false
                            view.destroy()
                        }
                    },
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureMathQuillWebView(webView: WebView) {
    webView.setBackgroundColor(AndroidColor.TRANSPARENT)
    webView.settings.apply {
        javaScriptEnabled = true
        allowFileAccess = true
        allowContentAccess = false
        allowFileAccessFromFileURLs = false
        allowUniversalAccessFromFileURLs = false
        blockNetworkLoads = true
        javaScriptCanOpenWindowsAutomatically = false
        setSupportZoom(false)
        builtInZoomControls = false
        displayZoomControls = false
        useWideViewPort = true
        loadWithOverviewMode = false
        domStorageEnabled = false
        databaseEnabled = false
        textZoom = 100
    }
    webView.isVerticalScrollBarEnabled = false
    webView.isHorizontalScrollBarEnabled = false
    webView.overScrollMode = View.OVER_SCROLL_NEVER
}

private class MathQuillJsBridge(
    private val onLatex: (String) -> Unit,
    private val onFocus: (Boolean) -> Unit,
    private val onCaret: (Boolean) -> Unit,
    private val readyCallback: () -> Unit,
    private val errorCallback: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var destroyed = false

    fun destroy() {
        destroyed = true
    }

    private fun post(block: () -> Unit) {
        main.post {
            if (!destroyed) block()
        }
    }

    @JavascriptInterface
    fun onLatexChange(latex: String) = post { onLatex(latex) }

    @JavascriptInterface
    fun onFocusChange(focused: Boolean) = post { onFocus(focused) }

    @JavascriptInterface
    fun onCaretChange(visible: Boolean) = post { onCaret(visible) }

    @JavascriptInterface
    fun onReady(unused: String) = post { readyCallback() }

    @JavascriptInterface
    fun onError(message: String) = post { errorCallback(message) }
}
