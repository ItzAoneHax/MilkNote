package com.milknote.app.ui.writer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.PixelCopy
import android.view.Window
import android.webkit.WebView
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import kotlin.coroutines.resume

/**
 * Bilibili 悬浮播放器截图与辅助工具：
 * 1) 优先从正在播放的 HTML5 <video> 直接抽原始帧（高清晰度且无播放器控制栏/水印）；
 * 2) 无活跃视频或跨域受限时，使用 PixelCopy 从窗口合成面截取当前可见画面；
 * 3) 最后回退至 WebView 软件绘制，确保网页/测试环境始终可得清晰位图。
 */
internal object BilibiliCapture {

    private const val PIXEL_COPY_TIMEOUT_MS = 1_500L
    private const val JS_CAPTURE_TIMEOUT_MS = 1_500L
    private const val MAX_JS_CAPTURE_WIDTH = 1920

    val PAUSE_FOR_SNIP_JS = """
        (function() {
          try {
            var list = [];
            function collect(doc) {
              if (!doc) return;
              var vids = doc.querySelectorAll('video');
              for (var i = 0; i < vids.length; i++) {
                var v = vids[i];
                if (!v.paused && !v.ended) {
                  v.pause();
                  list.push(v);
                }
              }
              var frames = doc.querySelectorAll('iframe');
              for (var j = 0; j < frames.length; j++) {
                try { collect(frames[j].contentDocument); } catch (e) {}
              }
            }
            collect(document);
            window.__milkSnipPaused = list;
            return list.length;
          } catch (e) { return 0; }
        })();
    """.trimIndent()

    val RESUME_AFTER_SNIP_JS = """
        (function() {
          try {
            var list = window.__milkSnipPaused || [];
            window.__milkSnipPaused = [];
            for (var i = 0; i < list.length; i++) {
              try { list[i].play(); } catch (e) {}
            }
          } catch (e) {}
        })();
    """.trimIndent()

    val PAUSE_ALL_MEDIA_JS = """
        (function() {
          try {
            function pauseDoc(doc) {
              if (!doc) return;
              var media = doc.querySelectorAll('video, audio');
              for (var i = 0; i < media.length; i++) {
                try { media[i].pause(); } catch (e) {}
              }
              var frames = doc.querySelectorAll('iframe');
              for (var j = 0; j < frames.length; j++) {
                try { pauseDoc(frames[j].contentDocument); } catch (e) {}
              }
            }
            pauseDoc(document);
          } catch (e) {}
        })();
    """.trimIndent()

    private val CAPTURE_VIDEO_JS = """
        (function() {
          try {
            var best = null;
            var bestArea = 0;
            function scan(doc) {
              if (!doc) return;
              var vids = doc.querySelectorAll('video');
              for (var i = 0; i < vids.length; i++) {
                var v = vids[i];
                if (v.videoWidth > 0 && v.videoHeight > 0 && v.readyState >= 2) {
                  var r = v.getBoundingClientRect();
                  var area = Math.max(r.width * r.height, 1);
                  if (area >= bestArea) {
                    best = v;
                    bestArea = area;
                  }
                }
              }
              var frames = doc.querySelectorAll('iframe');
              for (var j = 0; j < frames.length; j++) {
                try { scan(frames[j].contentDocument); } catch (e) {}
              }
            }
            scan(document);
            if (!best) return '';
            var w = best.videoWidth;
            var h = best.videoHeight;
            if (w > $MAX_JS_CAPTURE_WIDTH) {
              h = Math.round(h * $MAX_JS_CAPTURE_WIDTH / w);
              w = $MAX_JS_CAPTURE_WIDTH;
            }
            var c = document.createElement('canvas');
            c.width = w;
            c.height = h;
            var ctx = c.getContext('2d');
            ctx.drawImage(best, 0, 0, w, h);
            return c.toDataURL('image/png');
          } catch (e) {
            return '';
          }
        })();
    """.trimIndent()

    fun findActivityWindow(context: Context): Window? {
        var cur: Context? = context
        while (cur is ContextWrapper) {
            if (cur is Activity) return cur.window
            cur = cur.baseContext
        }
        return (cur as? Activity)?.window
    }

    suspend fun captureWebViewFrame(
        webView: WebView,
        window: Window?,
    ): Bitmap? {
        val width = withContext(Dispatchers.Main) { webView.width }
        val height = withContext(Dispatchers.Main) { webView.height }
        if (width <= 0 || height <= 0) return null

        // 优先从正在播放的 HTML5 <video> 直接抽帧：原生清晰度且不含播放器控件/浮层水印
        val jsVideo = captureVideoViaJs(webView)
        if (jsVideo != null) {
            val allBlack = withContext(Dispatchers.Default) {
                isUniformBlackOrTransparent(jsVideo)
            }
            if (!allBlack) return jsVideo
            jsVideo.recycle()
        }

        // 无可用 <video> 或跨域受限时，使用 PixelCopy 从窗口合成面截取当前可见画面
        val pixelCopyBitmap = if (window != null) {
            requestPixelCopy(webView, window)
        } else {
            null
        }
        if (pixelCopyBitmap != null) return pixelCopyBitmap

        return withContext(Dispatchers.Main) {
            drawViewSoftware(webView)
        }
    }

    fun cropBitmap(source: Bitmap, crop: NormalizedCropRect): Bitmap {
        val rect = crop.toPixelRect(source.width, source.height)
        return Bitmap.createBitmap(source, rect.left, rect.top, rect.width, rect.height)
    }

    fun encodePng(bitmap: Bitmap): ByteArray =
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }

    fun saveCapturePng(imagesDir: File, png: ByteArray): String {
        imagesDir.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(png)
            .joinToString("") { "%02x".format(it) }
            .take(24)
        val name = "bili_$digest.png"
        val file = File(imagesDir, name)
        if (!file.exists()) file.writeBytes(png)
        return "images/$name"
    }

    /** 在后台解析 b23.tv / bili2233.cn 短链重定向，提取真实 Bilibili 目标地址。 */
    suspend fun resolveShortLink(shortUrl: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            var current = shortUrl
            repeat(5) {
                val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 5_000
                    readTimeout = 5_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", BilibiliUrlParser.MOBILE_USER_AGENT)
                }
                try {
                    val code = conn.responseCode
                    val location = conn.getHeaderField("Location")
                    if (code in 300..399 && !location.isNullOrBlank()) {
                        current = URL(URL(current), location).toString()
                        if (BilibiliUrlParser.extractVideoRef(current) != null) {
                            return@runCatching current
                        }
                    } else {
                        return@runCatching current
                    }
                } finally {
                    conn.disconnect()
                }
            }
            current
        }.getOrNull()
    }

    private suspend fun requestPixelCopy(webView: WebView, window: Window): Bitmap? {
        val rect = withContext(Dispatchers.Main) {
            if (!webView.isAttachedToWindow) return@withContext null
            val decor = window.decorView
            if (decor.width <= 0 || decor.height <= 0) return@withContext null
            val loc = IntArray(2)
            webView.getLocationInWindow(loc)
            val l = loc[0].coerceIn(0, decor.width)
            val t = loc[1].coerceIn(0, decor.height)
            val r = (loc[0] + webView.width).coerceIn(l, decor.width)
            val b = (loc[1] + webView.height).coerceIn(t, decor.height)
            if (r - l <= 0 || b - t <= 0) null else Rect(l, t, r, b)
        } ?: return null

        val dest = runCatching {
            Bitmap.createBitmap(rect.width(), rect.height(), Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return null

        val result = withTimeoutOrNull(PIXEL_COPY_TIMEOUT_MS) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    try {
                        PixelCopy.request(
                            window,
                            rect,
                            dest,
                            { copyResult ->
                                if (cont.isActive) cont.resume(copyResult)
                            },
                            Handler(Looper.getMainLooper()),
                        )
                    } catch (_: Throwable) {
                        if (cont.isActive) cont.resume(PixelCopy.ERROR_UNKNOWN)
                    }
                }
            }
        }
        return if (result == PixelCopy.SUCCESS) {
            dest
        } else {
            dest.recycle()
            null
        }
    }

    private suspend fun captureVideoViaJs(webView: WebView): Bitmap? {
        val raw = withTimeoutOrNull(JS_CAPTURE_TIMEOUT_MS) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine<String?> { cont ->
                    try {
                        webView.evaluateJavascript(CAPTURE_VIDEO_JS) { value ->
                            if (cont.isActive) cont.resume(value)
                        }
                    } catch (_: Throwable) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        } ?: return null

        return withContext(Dispatchers.Default) {
            val decodedString = runCatching {
                JSONTokener(raw).nextValue() as? String
            }.getOrNull()?.trim().orEmpty()
            val prefix = "data:image/png;base64,"
            if (!decodedString.startsWith(prefix)) return@withContext null
            val bytes = runCatching {
                Base64.decode(decodedString.substring(prefix.length), Base64.DEFAULT)
            }.getOrNull() ?: return@withContext null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    private fun drawViewSoftware(webView: WebView): Bitmap? = runCatching {
        val w = webView.width
        val h = webView.height
        if (w <= 0 || h <= 0) return null
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        webView.draw(canvas)
        bmp
    }.getOrNull()

    /** 快速抽样检查是否整帧完全黑屏或透明（用于识别 GPU/FLAG_SECURE 合成缺失）。 */
    internal fun isUniformBlackOrTransparent(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return true
        val stepX = (w / 12).coerceAtLeast(1)
        val stepY = (h / 12).coerceAtLeast(1)
        var y = stepY / 2
        while (y < h) {
            var x = stepX / 2
            while (x < w) {
                val p = bitmap.getPixel(x, y)
                val a = Color.alpha(p)
                if (a > 16 && (Color.red(p) > 8 || Color.green(p) > 8 || Color.blue(p) > 8)) {
                    return false
                }
                x += stepX
            }
            y += stepY
        }
        return true
    }
}
