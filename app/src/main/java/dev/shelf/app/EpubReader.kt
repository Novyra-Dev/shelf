package dev.shelf.app

import android.annotation.SuppressLint
import android.net.Uri
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import kotlin.math.roundToInt

private const val EPUB_HOST = "epub.local"

private fun epubUrl(path: String): String = "https://$EPUB_HOST/" + Uri.encode(path, "/")

private fun reply(code: Int, message: String) =
    WebResourceResponse("text/plain", "UTF-8", code, message, emptyMap(), ByteArrayInputStream(ByteArray(0)))

private fun guessMime(path: String): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(path.substringAfterLast('.', "").lowercase())
        ?: "application/octet-stream"

/** Serves chapter files, styles, images and fonts out of the EPUB. Everything else is blocked. */
private fun serve(src: ChapterSource, uri: Uri, theme: Int): WebResourceResponse {
    if (uri.host != EPUB_HOST) return reply(403, "Blocked")
    val path = uri.path?.removePrefix("/") ?: return reply(404, "Not Found")
    val stream = src.open(path) ?: return reply(404, "Not Found")
    val mime = src.mime[path] ?: guessMime(path)
    if (mime == "application/xhtml+xml" || mime == "text/html") {
        val html = stream.use { it.readBytes() }.toString(Charsets.UTF_8)
        val out = injectEpubStyle(html, epubCss(theme)).toByteArray(Charsets.UTF_8)
        return WebResourceResponse(mime, "UTF-8", ByteArrayInputStream(out))
    }
    return WebResourceResponse(mime, null, stream)
}

private fun scrollRatio(w: WebView): Float {
    val range = w.contentHeight * w.resources.displayMetrics.density - w.height
    return if (range > 1f) (w.scrollY / range).coerceIn(0f, 1f) else 0f
}

@SuppressLint("ClickableViewAccessibility")
@Composable
fun EpubContent(
    book: Book,
    src: ChapterSource,
    store: BookStore,
    onProgress: (Int, Float) -> Unit,
    onBack: () -> Unit,
) {
    val count = src.count
    val progressCb by rememberUpdatedState(onProgress)
    var chapter by remember { mutableStateOf(book.last.coerceIn(0, maxOf(count - 1, 0))) }
    var ui by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(store.epubZoom) }
    var theme by remember { mutableStateOf(store.epubTheme) }
    var sliderValue by remember { mutableStateOf<Float?>(null) }
    // Plain holders: these are read from WebView callbacks, not from composition.
    val lastRatio = remember { floatArrayOf(book.pos) }
    val pendingRestore = remember { floatArrayOf(book.pos) }
    val lastSaved = remember { longArrayOf(0L) }
    val loadedChapter = remember { intArrayOf(-1) }
    val loadedTheme = remember { intArrayOf(-1) }
    val appliedBg = remember { intArrayOf(-1) }

    var awake by remember { mutableStateOf(store.keepAwake) }
    ImmersiveMode(ui, awake)

    fun goTo(i: Int) {
        val target = i.coerceIn(0, maxOf(count - 1, 0))
        if (target == chapter) return
        lastRatio[0] = 0f
        pendingRestore[0] = 0f
        chapter = target
    }

    val web = remember { arrayOfNulls<WebView>(1) }
    VolumePaging { d ->
        val w = web[0]
        if (w != null && w.canScrollVertically(d)) {
            w.scrollBy(0, (d * w.height * 0.9f).toInt())
        } else if (chapter + d in 0 until count) {
            goTo(chapter + d)
            if (d < 0) pendingRestore[0] = 1f
        }
    }

    LaunchedEffect(chapter) { progressCb(chapter, lastRatio[0]) }
    DisposableEffect(Unit) { onDispose { progressCb(chapter, lastRatio[0]) } }

    val bgColor = Color(android.graphics.Color.parseColor(epubPalette(theme).first))
    Box(Modifier.fillMaxSize().background(bgColor)) {
        AndroidView(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout),
            factory = { ctx ->
                WebView(ctx).apply {
                    web[0] = this
                    // Book content is untrusted: no scripts, no file access, and the network is blocked below.
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.setSupportZoom(false)
                    settings.builtInZoomControls = false
                    settings.textZoom = zoom
                    overScrollMode = View.OVER_SCROLL_NEVER
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            val r = request ?: return null
                            return serve(src, r.url, theme)
                        }

                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val u = request?.url ?: return true
                            if (u.host == EPUB_HOST) {
                                val idx = src.spine.indexOf(u.path?.removePrefix("/") ?: "")
                                if (idx == chapter) return false // anchor inside this chapter
                                if (idx >= 0) goTo(idx)
                            }
                            return true // external links are never opened
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            val r = pendingRestore[0]
                            pendingRestore[0] = 0f
                            if (view != null && r > 0f) {
                                view.postDelayed({
                                    if (view.isAttachedToWindow) {
                                        val range = view.contentHeight * view.resources.displayMetrics.density - view.height
                                        if (range > 1f) view.scrollTo(0, (r * range).toInt())
                                    }
                                }, 300)
                            }
                        }
                    }
                    setOnScrollChangeListener { _, _, _, _, _ ->
                        lastRatio[0] = scrollRatio(this)
                        val now = System.currentTimeMillis()
                        if (now - lastSaved[0] > 2000) {
                            lastSaved[0] = now
                            progressCb(chapter, lastRatio[0])
                        }
                    }
                    val detector = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
                        override fun onSingleTapUp(e: MotionEvent): Boolean {
                            ui = !ui
                            return false
                        }
                    })
                    setOnTouchListener { _, ev ->
                        detector.onTouchEvent(ev)
                        false
                    }
                }
            },
            update = { w ->
                if (w.settings.textZoom != zoom) w.settings.textZoom = zoom
                if (appliedBg[0] != theme) {
                    appliedBg[0] = theme
                    w.setBackgroundColor(android.graphics.Color.parseColor(epubPalette(theme).first))
                }
                val path = src.spine.getOrNull(chapter)
                if (path != null) {
                    if (loadedChapter[0] != chapter) {
                        loadedChapter[0] = chapter
                        loadedTheme[0] = theme
                        w.loadUrl(epubUrl(path))
                    } else if (loadedTheme[0] != theme) {
                        loadedTheme[0] = theme
                        pendingRestore[0] = lastRatio[0]
                        w.reload()
                    }
                }
            },
            onRelease = { w ->
                w.stopLoading()
                w.destroy()
            },
        )

        AnimatedVisibility(visible = ui, enter = fadeIn(), exit = fadeOut()) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(
                        Modifier.fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.8f))
                            .statusBarsPadding()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                        }
                        Text(book.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { zoom = (zoom - 10).coerceIn(60, 220); store.epubZoom = zoom }) {
                            Text(stringResource(R.string.text_smaller), color = Color.White)
                        }
                        TextButton(onClick = { zoom = (zoom + 10).coerceIn(60, 220); store.epubZoom = zoom }) {
                            Text(stringResource(R.string.text_larger), color = Color.White)
                        }
                        TextButton(onClick = { theme = (theme + 1) % 4; store.epubTheme = theme }) {
                            Text(
                                stringResource(
                                    when (theme) {
                                        1 -> R.string.theme_sepia
                                        2 -> R.string.theme_dark
                                        3 -> R.string.theme_auto
                                        else -> R.string.theme_light
                                    },
                                ),
                                color = Color.White,
                            )
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.8f))
                            .navigationBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (count > 1) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { goTo(chapter - 1) }, enabled = chapter > 0) {
                                    Text(stringResource(R.string.previous))
                                }
                                Slider(
                                    value = sliderValue ?: chapter.toFloat(),
                                    onValueChange = { sliderValue = it },
                                    onValueChangeFinished = {
                                        sliderValue?.let { goTo(it.roundToInt()) }
                                        sliderValue = null
                                    },
                                    valueRange = 0f..(count - 1).toFloat(),
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { goTo(chapter + 1) }, enabled = chapter < count - 1) {
                                    Text(stringResource(R.string.next))
                                }
                            }
                        }
                        Text(stringResource(R.string.chapter_of, chapter + 1, count))
                        ReaderTools(book.id, chapter, { lastRatio[0] }, true) { p, r ->
                            if (p != chapter) {
                                goTo(p)
                                pendingRestore[0] = r
                            } else {
                                web[0]?.let { w ->
                                    val range = w.contentHeight * w.resources.displayMetrics.density - w.height
                                    w.scrollTo(0, (r * range).toInt().coerceAtLeast(0))
                                }
                            }
                        }
                        AwakeButton(awake) { awake = it; store.keepAwake = it }
                    }
                }
            }
        }
    }
}
