package com.milknote.app.ui.writer

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BilibiliTouchGesturesTest {
    @get:Rule
    val rule = createComposeRule()

    @SuppressLint("SetJavaScriptEnabled")
    @Test
    fun touchGesturesControlTheVideoAndLeaveOfficialControlsInteractive() {
        val pageLoaded = CountDownLatch(1)
        lateinit var webView: WebView
        rule.setContent {
            AndroidView(factory = { context ->
                WebView(context).apply {
                    webView = this
                    settings.javaScriptEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            pageLoaded.countDown()
                        }
                    }
                    loadDataWithBaseURL(
                        "https://localhost/",
                        """
                            <!doctype html>
                            <div id="bilibili-player">
                              <div class="bpx-player-video-area" style="width:320px;height:180px">
                                <video></video>
                                <div class="bpx-player-control-wrap">
                                  <button class="bpx-player-ctrl-play">Play</button>
                                </div>
                              </div>
                            </div>
                        """.trimIndent(),
                        "text/html",
                        "UTF-8",
                        null,
                    )
                }
            }, onRelease = { it.destroy() })
        }
        assertTrue("WebView fixture did not load", pageLoaded.await(8, TimeUnit.SECONDS))
        val asset = webView.context.assets.open(BILIBILI_TOUCH_GESTURES_ASSET)
            .bufferedReader().use { it.readText() }
        rule.runOnIdle { webView.evaluateJavascript("$asset\n$GESTURE_ASSERTIONS", null) }
        var result = "null"
        rule.waitUntil(timeoutMillis = 10_000) {
            val evaluated = CountDownLatch(1)
            rule.runOnIdle {
                webView.evaluateJavascript("window.gestureResult ?? null") {
                    result = it
                    evaluated.countDown()
                }
            }
            assertTrue("WebView did not return the test state", evaluated.await(3, TimeUnit.SECONDS))
            result != "null"
        }
        assertEquals("\"ok\"", result)
    }

    companion object {
        private val GESTURE_ASSERTIONS = """
            (async () => {
                const video = document.querySelector('video');
                const area = video.parentElement;
                const play = area.querySelector('button');
                let paused = false, time = 20, rate = 1.5, controlsShown = 0, videoClicks = 0;
                Object.defineProperties(video, {
                    readyState: {get: () => 4}, paused: {get: () => paused}, duration: {get: () => 120},
                    currentTime: {get: () => time, set: value => { time = value; }},
                    playbackRate: {get: () => rate, set: value => { rate = value; }},
                });
                play.addEventListener('click', () => { paused = !paused; });
                video.addEventListener('click', () => { videoClicks++; });
                area.addEventListener('mousemove', () => { controlsShown++; });
                const pointer = (type, x = 140, target = video) => target.dispatchEvent(new PointerEvent(type, {
                    bubbles: true, cancelable: true, pointerType: 'touch', pointerId: 1, isPrimary: true,
                    clientX: x, clientY: 60,
                }));
                const tap = () => { pointer('pointerdown'); pointer('pointerup'); pointer('click'); };
                const wait = ms => new Promise(resolve => setTimeout(resolve, ms));
                const check = (value, label) => { if (!value) throw new Error(label); };

                tap();
                check(!paused && controlsShown === 1 && videoClicks === 0, 'Single tap');
                tap();
                check(paused && videoClicks === 0, 'Double tap pauses');
                tap(); tap();
                check(!paused, 'Double tap resumes');
                pointer('pointerdown');
                await wait(550);
                check(rate === 2, 'Held playback speed');
                pointer('pointercancel');
                check(rate === 1.5, 'Cancelled hold restores previous speed');
                pointer('pointerdown');
                pointer('pointermove', 220);
                check(time === 20 && area.querySelector('.milknote-touch-indicator'), 'Seek preview');
                pointer('pointerup', 220);
                check(time === 35 && !area.querySelector('.milknote-touch-indicator'), 'Seek forward');
                pointer('pointerdown');
                pointer('pointermove', 60);
                pointer('pointerup', 60);
                check(time === 20, 'Seek backward');
                pointer('pointerdown', 140, play);
                pointer('pointerup', 140, play);
                pointer('click', 140, play);
                check(paused, 'The official play button still works with touch');
                window.gestureResult = 'ok';
            })().catch(error => { window.gestureResult = error.message; });
        """.trimIndent()
    }
}
