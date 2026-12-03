package com.milknote.app.ui.writer

import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONException

internal fun BilibiliPlayerUiState.libraryVideo(): BilibiliSavedVideo? {
    val ref = videoRef ?: BilibiliUrlParser.desktopVideoRef(loadedUrl) ?: return null
    val detail = videoDetail
    val part = detail?.pages?.firstOrNull { it.page == currentPage }
    val partLabel = if ((detail?.pages?.size ?: 0) > 1 || currentPage > 1) {
        listOfNotNull("P$currentPage", part?.title?.takeIf(String::isNotBlank)).joinToString(" · ")
    } else {
        ""
    }
    return BilibiliSavedVideo(
        ref = ref.copy(page = currentPage, startSec = null),
        title = title,
        author = detail?.author ?: videoCard?.author.orEmpty(),
        coverUrl = detail?.coverUrl ?: videoCard?.coverUrl.orEmpty(),
        durationText = part?.let { BilibiliApiParser.formatDuration(it.durationSec) } ?: videoCard?.durationText.orEmpty(),
        partLabel = partLabel,
    )
}

private val READ_PLAYBACK = """
    (() => {
      const video = document.querySelector('#bilibili-player video');
      if (!video || !video.played.length || !Number.isFinite(video.currentTime)) return null;
      return [location.href, Math.floor(video.currentTime), video.paused, video.ended, document.title];
    })();
""".trimIndent()

private data class BilibiliPlaybackSample(
    val ref: BilibiliVideoRef,
    val positionSec: Int,
    val paused: Boolean,
    val finished: Boolean,
    val pageTitle: String,
)

private suspend fun WebView.readBilibiliPlayback(): BilibiliPlaybackSample? =
    suspendCancellableCoroutine { continuation ->
        evaluateJavascript(READ_PLAYBACK) { result ->
            if (!continuation.isActive) return@evaluateJavascript
            val values = try {
                if (result == null || result == "null") null else JSONArray(result)
            } catch (_: JSONException) {
                null
            }
            val ref = BilibiliUrlParser.desktopVideoRef(values?.optString(0))
            val sample = if (ref == null || values == null) null else BilibiliPlaybackSample(
                ref = ref,
                positionSec = values.optInt(1).coerceAtLeast(0),
                paused = values.optBoolean(2),
                finished = values.optBoolean(3),
                pageTitle = values.optString(4),
            )
            continuation.resume(sample)
        }
    }

@Composable
internal fun BilibiliWatchHistory(
    view: WebView?,
    url: String,
    visible: Boolean,
    video: BilibiliSavedVideo?,
    onPlayback: (BilibiliSavedVideo) -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestVideo by rememberUpdatedState(video)
    val save by rememberUpdatedState(onPlayback)
    // A retained page can report old playback after a tab switch.
    val checkpoint = remember(view, url) { mutableStateOf<BilibiliSavedVideo?>(null) }
    LaunchedEffect(view, url, visible, lifecycle) {
        if (view == null || !visible) return@LaunchedEffect
        val expected = BilibiliUrlParser.desktopVideoRef(url) ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var latest: BilibiliSavedVideo? = null
            try {
                while (true) {
                    val sample = view.readBilibiliPlayback()
                    val metadata = latestVideo
                    if (sample != null && sample.ref.isSameVideo(expected) && sample.ref.page == expected.page &&
                        metadata != null && metadata.ref.isSameVideo(expected) && metadata.ref.page == expected.page
                    ) {
                        val updated = metadata.copy(
                            title = if (metadata.title == metadata.ref.displayId) {
                                BilibiliUrlParser.cleanTitle(sample.pageTitle, metadata.ref)
                            } else {
                                metadata.title
                            },
                            positionSec = sample.positionSec,
                            finished = sample.finished,
                        )
                        val lastSaved = checkpoint.value
                        val unchangedWhilePaused = latest == null && sample.paused && lastSaved != null &&
                            updated.positionSec == lastSaved.positionSec && updated.finished == lastSaved.finished
                        if (!unchangedWhilePaused) {
                            latest = updated
                            val positionChanged = lastSaved != null && abs(updated.positionSec - lastSaved.positionSec) >= 5
                            if (updated != lastSaved && (lastSaved == null || sample.paused || positionChanged)) {
                                save(updated)
                                checkpoint.value = updated
                            }
                        }
                    }
                    delay(1_000)
                }
            } finally {
                latest?.takeIf { it != checkpoint.value }?.let {
                    save(it)
                    checkpoint.value = it
                }
            }
        }
    }
}
