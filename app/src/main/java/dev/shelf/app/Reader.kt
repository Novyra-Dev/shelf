package dev.shelf.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@Composable
fun ReaderScreen(
    book: Book,
    store: BookStore,
    onProgress: (Int, Float) -> Unit,
    onRtl: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var source by remember(book.id) { mutableStateOf<PageSource?>(null) }
    var failed by remember(book.id) { mutableStateOf(false) }
    LaunchedEffect(book.id) {
        val s = withContext(Dispatchers.IO) { openSource(store.fileOf(book), book.kind) }
        if (s == null) failed = true else source = s
    }
    DisposableEffect(book.id) { onDispose { source?.close() } }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        val s = source
        when {
            s is ChapterSource -> EpubContent(book, s, store, onProgress, onBack)
            s != null -> ReaderContent(book, s, store, onProgress, onRtl, onBack)
            failed -> Text(stringResource(R.string.open_failed), color = Color.White)
            else -> CircularProgressIndicator()
        }
    }
}

@Composable
private fun ReaderContent(
    book: Book,
    source: PageSource,
    store: BookStore,
    onProgress: (Int, Float) -> Unit,
    onRtl: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val metrics = LocalContext.current.resources.displayMetrics
    val loader = remember(source) {
        PageLoader(source, minOf(maxOf(metrics.widthPixels, metrics.heightPixels), 1600))
    }
    val count = source.count
    val pager = rememberPagerState(initialPage = book.last.coerceIn(0, maxOf(count - 1, 0))) { count }
    var ui by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val progressCb by rememberUpdatedState(onProgress)

    var awake by remember { mutableStateOf(store.keepAwake) }
    ImmersiveMode(ui, awake)
    // Read once when the book opens: the setting can only be changed outside the reader.
    val swapTaps = remember { store.swapTaps }

    // Save progress and warm the neighbouring pages.
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collectLatest { p ->
            progressCb(p, 0f)
            zoomed = false
            // Wait a moment, so fast swipes and slider drags do not decode pages nobody looks at.
            delay(200)
            coroutineScope {
                launch { loader.get(p + 1) }
                launch { loader.get(p - 1) }
                launch { loader.get(p + 2) }
            }
        }
    }

    fun step(visualDir: Int) {
        val delta = if (book.rtl) -visualDir else visualDir
        val target = (pager.currentPage + delta).coerceIn(0, maxOf(count - 1, 0))
        scope.launch {
            if (store.pageTurn == 1) pager.scrollToPage(target) else pager.animateScrollToPage(target)
        }
    }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                reverseLayout = book.rtl,
                userScrollEnabled = !zoomed,
                key = { it },
            ) { page ->
                ReaderPage(
                    index = page,
                    loader = loader,
                    onZoom = { zoomed = it },
                    onTap = { f ->
                        when {
                            zoomed -> ui = !ui
                            f < 0.3f -> step(if (swapTaps) 1 else -1)
                            f > 0.7f -> step(if (swapTaps) -1 else 1)
                            else -> ui = !ui
                        }
                    },
                )
            }
        }

        AnimatedVisibility(visible = ui, enter = fadeIn(), exit = fadeOut()) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(
                        Modifier.fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.75f))
                            .statusBarsPadding()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                        }
                        Text(book.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { onRtl(!book.rtl) }) {
                            Text(stringResource(if (book.rtl) R.string.dir_rtl else R.string.dir_ltr), color = Color.White)
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.75f))
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val cur = pager.currentPage
                        if (count > 1) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Slider(
                                    value = (if (book.rtl) count - 1 - cur else cur).toFloat(),
                                    onValueChange = { v ->
                                        val t = v.roundToInt().coerceIn(0, count - 1)
                                        scope.launch { pager.scrollToPage(if (book.rtl) count - 1 - t else t) }
                                    },
                                    valueRange = 0f..(count - 1).toFloat(),
                                )
                            }
                        }
                        Text(stringResource(R.string.page_of, cur + 1, count))
                        AwakeButton(awake) { awake = it; store.keepAwake = it }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderPage(
    index: Int,
    loader: PageLoader,
    onZoom: (Boolean) -> Unit,
    onTap: (Float) -> Unit,
) {
    val bmp by produceState<Bitmap?>(null, index, loader) { value = loader.get(index) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val isZoomed by remember { derivedStateOf { scale > 1.01f } }
    val tapCb by rememberUpdatedState(onTap)
    val zoomCb by rememberUpdatedState(onZoom)
    LaunchedEffect(isZoomed) { zoomCb(isZoomed) }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { tapCb(it.x / size.width) },
                    onDoubleTap = {
                        if (scale > 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                // Pinch and pan. Single-finger drags are left alone at 1x so the pager can swipe.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.isConsumed }) break
                        if (event.changes.size > 1 || scale > 1.01f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val ns = (scale * zoom).coerceIn(1f, 5f)
                            val mx = size.width * (ns - 1f) / 2f
                            val my = size.height * (ns - 1f) / 2f
                            scale = ns
                            offset = Offset(
                                (offset.x + pan.x).coerceIn(-mx, mx),
                                (offset.y + pan.y).coerceIn(-my, my),
                            )
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp
        if (b == null) {
            CircularProgressIndicator()
        } else {
            val image = remember(b) { b.asImageBitmap() }
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
            )
        }
    }
}

/** Toggle between keeping the screen on and letting it sleep normally. */
@Composable
fun AwakeButton(awake: Boolean, onChange: (Boolean) -> Unit) {
    TextButton(onClick = { onChange(!awake) }) {
        Text(stringResource(if (awake) R.string.screen_on else R.string.screen_sleep), color = Color.White)
    }
}

/** Hides the system bars while reading (unless the controls are shown) and keeps the screen on when asked. */
@Composable
fun ImmersiveMode(controlsVisible: Boolean, keepAwake: Boolean = true) {
    val view = LocalView.current
    val activity = LocalContext.current.findActivity()
    DisposableEffect(controlsVisible) {
        val w = activity?.window
        if (w != null) {
            val c = WindowCompat.getInsetsController(w, view)
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (controlsVisible) c.show(WindowInsetsCompat.Type.systemBars()) else c.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { }
    }
    DisposableEffect(keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }
    DisposableEffect(Unit) {
        onDispose {
            activity?.window?.let { WindowCompat.getInsetsController(it, view).show(WindowInsetsCompat.Type.systemBars()) }
        }
    }
}
