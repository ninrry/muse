package luzzr.muse.ui.screens.audiobook

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import luzzr.muse.domain.model.ReadAlongAnnotation
import luzzr.muse.domain.model.ReadAlongChapterData
import luzzr.muse.domain.model.ReadAlongPagerMode
import luzzr.muse.domain.model.ReadAlongTextIndex
import luzzr.muse.ui.components.LocalReduceMotion
import luzzr.muse.ui.theme.LocalMuseDarkTheme
import java.io.File

/**
 * Renders the EPUB chapter and reflects the active highlight inside a WebView.
 *
 * The WebView is rebuilt only when the chapter HTML path actually changes; the
 * setup/highlight scripts are debounced so playback tick updates only visual
 * ranges, never the EPUB DOM tree. When [textIndex] is provided we ship a
 * single pre-computed script that the WebView uses to map unit indices to
 * character ranges without re-walking the DOM on every tick.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReadAlongChapterView(
    chapterData: ReadAlongChapterData,
    packageRoot: String,
    textIndex: ReadAlongTextIndex?,
    activeUnitIndex: Int,
    activeSentenceIndex: Int,
    isPlaying: Boolean,
    targetTextRange: IntRange?,
    settings: ReadAlongSettingsState,
    annotations: List<ReadAlongAnnotation>,
    scrollProgress: Float,
    pageProgress: Float,
    onScrollProgress: (Float) -> Unit,
    onPageProgress: (Float) -> Unit,
    onTextRangeConsumed: () -> Unit,
    onReaderTap: () -> Unit,
    onSeekToSentence: (chapterHref: String, elementId: String?, positionMs: Long) -> Unit,
    onLongPressSelection: (charStart: Int, charEnd: Int) -> Unit,
    jumpMode: Boolean,
    modifier: Modifier = Modifier,
    targetFragment: String? = null,
    onFragmentConsumed: () -> Unit = {},
    onPageBoundary: (Int) -> Unit = {},
    resumeFollowNonce: Int = 0,
    onUserScrollAway: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val readerSettings = settings
    val followActiveText = shouldFollowActiveText(settings.autoFollow, isPlaying)
    val reduceMotion = LocalReduceMotion.current
    val appDarkTheme = LocalMuseDarkTheme.current
    val currentOnScrollProgress by rememberUpdatedState(onScrollProgress)
    val currentOnPageProgress by rememberUpdatedState(onPageProgress)
    val currentOnReaderTap by rememberUpdatedState(onReaderTap)
    val currentOnSeekToSentence by rememberUpdatedState(onSeekToSentence)
    val currentOnLongPressSelection by rememberUpdatedState(onLongPressSelection)
    val currentOnPageBoundary by rememberUpdatedState(onPageBoundary)
    val currentOnUserScrollAway by rememberUpdatedState(onUserScrollAway)
    val interceptor = remember(packageRoot) { ReadAlongAssetInterceptor(File(packageRoot)) }
    val chapterAnnotations = remember(annotations, chapterData.chapter.id, chapterData.chapter.href) {
        annotations.filter {
            it.chapterId == chapterData.chapter.id || it.chapterHref == chapterData.chapter.href
        }
    }
    var pageReady by remember(chapterData.chapter.htmlPath, interceptor) { mutableStateOf(false) }
    val webView = remember(chapterData.chapter.htmlPath, interceptor) {
        WebView(context).apply {
            val webSettings: WebSettings = getSettings()
            webSettings.javaScriptEnabled = true
            webSettings.domStorageEnabled = false
            webSettings.blockNetworkLoads = false
            webSettings.javaScriptCanOpenWindowsAutomatically = false
            webSettings.setSupportMultipleWindows(false)
            webSettings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webSettings.safeBrowsingEnabled = true
            run {
                @Suppress("DEPRECATION")
                webSettings.allowFileAccess = false
                @Suppress("DEPRECATION")
                webSettings.allowContentAccess = false
                @Suppress("DEPRECATION")
                webSettings.allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                webSettings.allowUniversalAccessFromFileURLs = false
            }
            setBackgroundColor(0x00000000)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                    interceptor.intercept(request.url)

                override fun onPageFinished(view: WebView, url: String?) {
                    pageReady = true
                }
            }
            addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun seekToSentence(href: String, elementId: String, positionMs: Double) {
                        mainHandler.post {
                            currentOnSeekToSentence(
                                href,
                                elementId.takeIf { it.isNotBlank() },
                                positionMs.toLong()
                            )
                        }
                    }

                    @JavascriptInterface
                    fun onSelection(charStart: Int, charEnd: Int) {
                        mainHandler.post { currentOnLongPressSelection(charStart, charEnd) }
                    }

                    @JavascriptInterface
                    fun onScrollProgress(value: Double) {
                        mainHandler.post { currentOnScrollProgress(value.toFloat().coerceIn(0f, 1f)) }
                    }

                    @JavascriptInterface
                    fun onPageProgress(value: Double) {
                        mainHandler.post { currentOnPageProgress(value.toFloat().coerceIn(0f, 1f)) }
                    }

                    @JavascriptInterface
                    fun onReaderTap() {
                        mainHandler.post { currentOnReaderTap() }
                    }

                    @JavascriptInterface
                    fun onPageBoundary(delta: Int) {
                        mainHandler.post { currentOnPageBoundary(delta) }
                    }

                    @JavascriptInterface
                    fun onUserScrollAway(away: Boolean) {
                        mainHandler.post { currentOnUserScrollAway(away) }
                    }
                },
                "MuseReader"
            )
        }
    }

    DisposableEffect(webView) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            webView.removeJavascriptInterface("MuseReader")
            webView.stopLoading()
            webView.destroy()
        }
    }

    LaunchedEffect(chapterData.chapter.htmlPath, packageRoot) {
        pageReady = false
        val targetUrl = ReadAlongAssetInterceptor.chapterUrl(
            File(packageRoot),
            File(chapterData.chapter.htmlPath)
        )
        if (targetUrl != null) {
            webView.loadUrl(targetUrl)
        }
    }

    LaunchedEffect(pageReady, readerSettings, chapterAnnotations, jumpMode, appDarkTheme, reduceMotion) {
        if (pageReady) {
            webView.evaluateJavascript(
                buildSetupScript(readerSettings, chapterAnnotations, jumpMode, reduceMotion, appDarkTheme),
                null
            )
        }
    }

    LaunchedEffect(pageReady, textIndex, chapterData.chapter.href) {
        if (pageReady && textIndex != null) {
            webView.evaluateJavascript(buildHighlightIndexScript(textIndex), null)
        }
    }

    LaunchedEffect(pageReady, targetTextRange, chapterData.chapter.href) {
        val target = targetTextRange ?: return@LaunchedEffect
        if (pageReady) {
            webView.evaluateJavascript(
                buildScrollToTextRangeScript(target.first, target.last + 1, reduceMotion),
                null
            )
            onTextRangeConsumed()
        }
    }

    LaunchedEffect(pageReady, targetFragment, chapterData.chapter.href) {
        val fragment = targetFragment?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (pageReady) {
            webView.evaluateJavascript(
                buildScrollToFragmentScript(fragment, reduceMotion),
                null
            )
            onFragmentConsumed()
        }
    }

    LaunchedEffect(pageReady, readerSettings.pagerMode, chapterData.chapter.href) {
        if (pageReady) {
            val paged = readerSettings.pagerMode == ReadAlongPagerMode.PAGED
            val progress = if (paged) pageProgress else scrollProgress
            webView.evaluateJavascript(buildRestoreScrollScript(progress, paged), null)
        }
    }

    LaunchedEffect(pageReady, resumeFollowNonce) {
        if (pageReady && resumeFollowNonce > 0) {
            webView.evaluateJavascript("window.__museResumeFollow && window.__museResumeFollow();", null)
        }
    }

    LaunchedEffect(pageReady, activeUnitIndex, activeSentenceIndex, followActiveText, textIndex) {
        if (!pageReady) return@LaunchedEffect
        val script = textIndex?.let {
            buildPrecomputedHighlightScript(it, activeUnitIndex, activeSentenceIndex, followActiveText)
        } ?: "window.__museClearHighlights && window.__museClearHighlights();"
        webView.evaluateJavascript(script, null)
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { webView }
    )
}
