package dev.shelf.app

import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.activity.compose.BackHandler
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var store: BookStore

    /** Files other apps asked Shelf to open. The app imports them and opens the first one. */
    private val incoming = mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = BookStore(applicationContext)
        if (savedInstanceState == null) collectIntent(intent)
        setContent {
            ShelfTheme {
                Box(Modifier.fillMaxSize()) {
                    ShelfApp(store, incoming)
                    SplashOverlay()
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val turn = VolumeKeys.turn
        val d = when (keyCode) {
            android.view.KeyEvent.KEYCODE_VOLUME_DOWN -> 1
            android.view.KeyEvent.KEYCODE_VOLUME_UP -> -1
            else -> 0
        }
        if (turn == null || d == 0) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) turn(d)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val volume = keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP
        return (volume && VolumeKeys.turn != null) || super.onKeyUp(keyCode, event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        collectIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        store.flush()
    }

    private fun collectIntent(i: Intent?) {
        val data = i?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        incoming.value = incoming.value + data
    }
}

@Composable
fun ShelfApp(store: BookStore, incoming: MutableState<List<Uri>>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var books by remember { mutableStateOf(store.load()) }
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    var importing by remember { mutableStateOf(0) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var inLibrary by rememberSaveable { mutableStateOf(false) }
    var startGroup by rememberSaveable { mutableStateOf(-1) }
    var startShelf by rememberSaveable { mutableStateOf<String?>(null) }
    var startSearch by rememberSaveable { mutableStateOf(false) }
    var visit by rememberSaveable { mutableStateOf(0) }
    // Keeps scroll position and filters while a book or the settings are open.
    val pages = rememberSaveableStateHolder()
    // The series open in the library. It lives here so it is still open after leaving a book.
    var openSeries by rememberSaveable { mutableStateOf<String?>(null) }

    /** Updates the list. Progress updates are written later (now = false), everything else at once. */
    fun commit(list: List<Book>, now: Boolean = true) {
        books = list
        if (now) store.save(list) else store.saveLater(list)
    }

    fun importUris(uris: List<Uri>, openFirst: Boolean) {
        if (uris.isEmpty()) return
        scope.launch {
            importing++
            try {
                var first: Book? = null
                for (u in uris) {
                    val result = withContext(Dispatchers.IO) { store.importBook(u) to store.displayName(u) }
                    val book = result.first
                    if (book != null) {
                        commit(listOf(book) + books)
                        if (first == null) first = book
                    } else {
                        Toast.makeText(ctx, ctx.getString(R.string.import_failed, result.second ?: "?"), Toast.LENGTH_LONG).show()
                    }
                }
                val opened = first
                if (openFirst && opened != null) openId = opened.id
            } finally {
                importing--
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        importUris(uris, false)
    }

    LaunchedEffect(incoming.value) {
        val list = incoming.value
        if (list.isNotEmpty()) {
            incoming.value = emptyList()
            importUris(list, true)
        }
    }

    val current = books.firstOrNull { it.id == openId }
    if (current != null) {
        ReaderScreen(
            book = current,
            store = store,
            onProgress = { p, pos ->
                val before = books.firstOrNull { it.id == current.id }?.last ?: p
                store.recordProgress(before, p)
                commit(
                    books.map { if (it.id == current.id) it.copy(last = p, pos = pos, opened = System.currentTimeMillis()) else it },
                    now = false,
                )
            },
            onRtl = { rtl -> commit(books.map { if (it.id == current.id) it.copy(rtl = rtl) else it }, now = false) },
            onBack = {
                store.flush()
                openId = null
            },
        )
    } else if (showSettings) {
        SettingsScreen(store = store, onBack = { showSettings = false }, onBooksChanged = { commit(it) })
    } else {
        fun openBook(b: Book) {
            commit(books.map { if (it.id == b.id) it.copy(opened = System.currentTimeMillis()) else it }, now = false)
            openId = b.id
        }
        fun browse(group: Int, shelf: String?, series: String?, search: Boolean = false) {
            startGroup = group
            startShelf = shelf
            startSearch = search
            openSeries = series
            visit++
            inLibrary = true
        }
        fun goHome() {
            openSeries = null
            inLibrary = false
        }
        val add = { picker.launch(arrayOf("*/*")) }
        BackHandler(enabled = inLibrary) { goHome() }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.navigationBars)) {
                    pages.SaveableStateProvider(if (inLibrary) "library$visit" else "home") {
                        if (inLibrary) {
        LibraryScreen(
            books = books,
            store = store,
            importing = importing > 0,
            onAdd = { picker.launch(arrayOf("*/*")) },
            onSettings = { showSettings = true },
            onOpen = { b ->
                commit(books.map { if (it.id == b.id) it.copy(opened = System.currentTimeMillis()) else it }, now = false)
                openId = b.id
            },
            onRename = { b, name -> commit(books.map { if (it.id == b.id) it.copy(title = name) else it }) },
            series = openSeries,
            onSeries = { openSeries = it },
            onSetSeries = { b, name ->
                // A name that matches an existing series (ignoring case) joins that series.
                val canon = books.map { it.series }.firstOrNull { it.isNotEmpty() && it.equals(name, ignoreCase = true) } ?: name
                commit(books.map { if (it.id == b.id) it.copy(series = canon) else it })
            },
            onRenameSeries = { old, new -> commit(books.map { if (it.series == old) it.copy(series = new) else it }) },
            onUngroup = { name -> commit(books.map { if (it.series == name) it.copy(series = "") else it }) },
            onAutoGroup = {
                val loose = books.filter { it.series.isEmpty() }
                val existing = books.map { it.series }.filter { it.isNotEmpty() }.distinct()
                val names = autoSeries(loose.map { it.title }, existing)
                val assign = HashMap<Long, String>()
                loose.forEachIndexed { i, b -> names[i]?.let { assign[b.id] = it } }
                if (assign.isEmpty()) {
                    Toast.makeText(ctx, ctx.getString(R.string.auto_group_none), Toast.LENGTH_SHORT).show()
                } else {
                    commit(books.map { b -> assign[b.id]?.let { b.copy(series = it) } ?: b })
                    Toast.makeText(ctx, ctx.getString(R.string.auto_group_done, assign.size), Toast.LENGTH_SHORT).show()
                }
            },
            onSetRead = { b, read ->
                commit(books.map { if (it.id == b.id) it.copy(last = if (read) maxOf(it.pages - 1, 0) else 0, pos = 0f) else it })
            },
            onDelete = { b ->
                store.remove(b)
                commit(books.filter { it.id != b.id })
            },
            initialGroup = startGroup,
            initialShelf = startShelf,
            focusSearch = startSearch,
        )
                        } else {
                            HomeScreen(
                                books = books,
                                store = store,
                                importing = importing > 0,
                                onAdd = add,
                                onSettings = { showSettings = true },
                                onOpen = ::openBook,
                                onBrowse = { g, shelf, series -> browse(g, shelf, series) },
                            )
                        }
                    }
                }
                FloatingBar(
                    books = books,
                    store = store,
                    onHome = { goHome() },
                    onOpen = ::openBook,
                    onSearch = { browse(-1, null, null, search = true) },
                )
            }
        }
    }
}
