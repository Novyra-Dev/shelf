package dev.shelf.app

import androidx.activity.compose.BackHandler
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    books: List<Book>,
    store: BookStore,
    importing: Boolean,
    series: String?,
    onSeries: (String?) -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
    onOpen: (Book) -> Unit,
    onRename: (Book, String) -> Unit,
    onSetSeries: (Book, String) -> Unit,
    onRenameSeries: (String, String) -> Unit,
    onUngroup: (String) -> Unit,
    onAutoGroup: () -> Unit,
    onSetRead: (Book, Boolean) -> Unit,
    onDelete: (Book) -> Unit,
    initialGroup: Int = -1,
    initialShelf: String? = null,
    focusSearch: Boolean = false,
) {
    val searchFocus = remember { FocusRequester() }
    var focused by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by remember { mutableStateOf(store.sortMode) }
    var sortMenu by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Book?>(null) }
    var renameFor by remember { mutableStateOf<Book?>(null) }
    var deleteFor by remember { mutableStateOf<Book?>(null) }
    var detailsFor by remember { mutableStateOf<Book?>(null) }
    var seriesFor by remember { mutableStateOf<Book?>(null) }
    var seriesMenuFor by remember { mutableStateOf<String?>(null) }
    var renameSeries by remember { mutableStateOf<String?>(null) }
    var group by rememberSaveable { mutableStateOf(initialGroup) }
    var shelfFor by remember { mutableStateOf<Book?>(null) }
    var shelfMap by remember(books) { mutableStateOf(store.shelves()) }
    var shelf by rememberSaveable { mutableStateOf(initialShelf) }

    // The open series, or null when it is gone (all its books were deleted or ungrouped).
    val inSeries = series?.takeIf { s -> books.any { it.series == s } }
    BackHandler(enabled = inSeries != null) { onSeries(null) }

    // Groups that have at least one book. A filter whose books are all gone falls back to "All".
    val present = remember(books) { books.map { kindGroup(it.kind) }.toSet() }
    val active = if (group in present) group else -1

    val tiles = remember(books, query, sort, active, inSeries, shelf, shelfMap) {
        val q = query.trim()
        val members = shelf?.let { shelfMap[it] }
        val f = books.filter {
            (members == null || inSeries != null || it.id in members) &&
            (inSeries != null || active < 0 || kindGroup(it.kind) == active) &&
                (q.isEmpty() || it.title.contains(q, ignoreCase = true) || it.series.contains(q, ignoreCase = true))
        }
        val byTitle = Comparator<Book> { a, b -> naturalCompare(a.title, b.title) }
        if (inSeries != null) {
            f.filter { it.series == inSeries }.sortedWith(byTitle).map { Tile("b${it.id}", it.title, it, null) }
        } else {
            val out = ArrayList<Tile>()
            f.filter { it.series.isEmpty() }.forEach { out.add(Tile("b${it.id}", it.title, it, null)) }
            f.filter { it.series.isNotEmpty() }.groupBy { it.series }.forEach { (name, vols) ->
                val sorted = vols.sortedWith(byTitle)
                out.add(Tile("s$name", name, sorted.first(), sorted))
            }
            when (sort) {
                1 -> out.sortedWith(Comparator { a, b -> naturalCompare(a.title, b.title) })
                2 -> out.sortedByDescending { t -> t.series?.maxOf { it.added } ?: t.book.added }
                else -> out.sortedByDescending { t -> t.series?.maxOf { it.opened } ?: t.book.opened }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(inSeries ?: stringResource(R.string.app_name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (inSeries != null) {
                        IconButton(onClick = { onSeries(null) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Default.Settings, stringResource(R.string.settings))
                    }
                    Box {
                        IconButton(onClick = { sortMenu = true }) {
                            Icon(Icons.Default.MoreVert, stringResource(R.string.sort))
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            listOf(R.string.sort_recent, R.string.sort_title, R.string.sort_added)
                                .forEachIndexed { i, res ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(res)) },
                                        onClick = { sort = i; store.sortMode = i; sortMenu = false },
                                    )
                                }
                            if (inSeries == null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.auto_group)) },
                                    onClick = { sortMenu = false; onAutoGroup() },
                                )
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) {
                Icon(Icons.Default.Add, stringResource(R.string.add_books))
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (importing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    stringResource(R.string.importing),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (books.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleLarge)
                        Text(
                            stringResource(R.string.empty_hint),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                        Button(onClick = onAdd) { Text(stringResource(R.string.add_books)) }
                    }
                }
            } else {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.search)) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Clear, stringResource(R.string.clear))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).focusRequester(searchFocus),
                )
                LaunchedEffect(Unit) {
                    if (focusSearch && !focused) {
                        focused = true
                        searchFocus.requestFocus()
                    }
                }
                if (inSeries == null && present.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = active == -1,
                            onClick = { group = -1 },
                            label = { Text(stringResource(R.string.filter_all)) },
                        )
                        listOf(0 to R.string.filter_comics, 1 to R.string.filter_pdf, 2 to R.string.filter_books)
                            .forEach { (g, res) ->
                                if (g in present) {
                                    FilterChip(
                                        selected = active == g,
                                        onClick = { group = g },
                                        label = { Text(stringResource(res)) },
                                    )
                                }
                            }
                    }
                }
                if (inSeries == null && shelfMap.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        shelfMap.keys.forEach { name ->
                            FilterChip(
                                selected = shelf == name,
                                onClick = { shelf = if (shelf == name) null else name },
                                label = { Text(name) },
                            )
                        }
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(120.dp),
                    contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(tiles, key = { it.key }) { t ->
                        val vols = t.series
                        if (vols == null) {
                            val b = t.book
                            val finished = isFinished(b.last, b.pages)
                            TileCard(
                                cover = b,
                                store = store,
                                title = b.title,
                                subtitle = if (b.last > 0 && !finished) {
                                    stringResource(R.string.percent_fmt, readPercent(b.last, b.pages))
                                } else null,
                                finished = finished,
                                progress = if (b.pages > 1 && b.last > 0) (b.last + 1f) / b.pages else 0f,
                                onClick = { onOpen(b) },
                                onLongClick = { menuFor = b },
                            )
                        } else {
                            val done = vols.count { isFinished(it.last, it.pages) }
                            TileCard(
                                cover = t.book,
                                store = store,
                                title = t.title,
                                subtitle = if (done > 0) {
                                    stringResource(R.string.series_volumes_read, vols.size, done)
                                } else {
                                    stringResource(R.string.series_volumes, vols.size)
                                },
                                finished = done == vols.size,
                                progress = done.toFloat() / vols.size,
                                onClick = { onSeries(t.title) },
                                onLongClick = { seriesMenuFor = t.title },
                            )
                        }
                    }
                }
            }
        }
    }

    shelfFor?.let { b ->
        var newName by remember(b.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { shelfFor = null },
            title = { Text(stringResource(R.string.shelves_title)) },
            text = {
                Column {
                    shelfMap.keys.forEach { name ->
                        val on = b.id in shelfMap[name].orEmpty()
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = on,
                                onCheckedChange = { v ->
                                    store.setOnShelf(b.id, name, v)
                                    shelfMap = store.shelves()
                                },
                            )
                            Text(name, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                store.deleteShelf(name)
                                shelfMap = store.shelves()
                                if (shelf == name) shelf = null
                            }) { Text(stringResource(R.string.delete)) }
                        }
                    }
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.shelf_new)) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    TextButton(
                        onClick = {
                            store.addShelf(newName)?.let { created -> store.setOnShelf(b.id, created, true) }
                            shelfMap = store.shelves()
                            newName = ""
                        },
                        enabled = newName.isNotBlank(),
                    ) { Text(stringResource(R.string.shelf_add)) }
                }
            },
            confirmButton = { TextButton(onClick = { shelfFor = null }) { Text(stringResource(R.string.shelf_done)) } },
        )
    }
    menuFor?.let { b ->
        AlertDialog(
            onDismissRequest = { menuFor = null },
            title = { Text(b.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    if (!isFinished(b.last, b.pages)) {
                        TextButton(onClick = { onSetRead(b, true); menuFor = null }) { Text(stringResource(R.string.mark_read)) }
                    }
                    if (b.last > 0) {
                        TextButton(onClick = { onSetRead(b, false); menuFor = null }) { Text(stringResource(R.string.mark_unread)) }
                    }
                    TextButton(onClick = { seriesFor = b; menuFor = null }) {
                        Text(stringResource(if (b.series.isEmpty()) R.string.add_to_series else R.string.change_series))
                    }
                    if (b.series.isNotEmpty()) {
                        TextButton(onClick = { onSetSeries(b, ""); menuFor = null }) {
                            Text(stringResource(R.string.remove_from_series))
                        }
                    }
                    TextButton(onClick = { shelfFor = b; menuFor = null }) { Text(stringResource(R.string.shelves_menu)) }
                    TextButton(onClick = { detailsFor = b; menuFor = null }) { Text(stringResource(R.string.details)) }
                    TextButton(onClick = { renameFor = b; menuFor = null }) { Text(stringResource(R.string.rename)) }
                    TextButton(onClick = { deleteFor = b; menuFor = null }) { Text(stringResource(R.string.delete)) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { menuFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    renameFor?.let { b ->
        var name by remember(b.id) { mutableStateOf(b.title) }
        AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) onRename(b, name.trim())
                        renameFor = null
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { renameFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    deleteFor?.let { b ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            text = { Text(stringResource(R.string.delete_confirm, b.title)) },
            confirmButton = {
                TextButton(onClick = { onDelete(b); deleteFor = null }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    seriesMenuFor?.let { name ->
        AlertDialog(
            onDismissRequest = { seriesMenuFor = null },
            title = { Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    TextButton(onClick = { renameSeries = name; seriesMenuFor = null }) {
                        Text(stringResource(R.string.rename_series))
                    }
                    TextButton(onClick = { onUngroup(name); seriesMenuFor = null }) { Text(stringResource(R.string.ungroup)) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { seriesMenuFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    renameSeries?.let { old ->
        var name by remember(old) { mutableStateOf(old) }
        AlertDialog(
            onDismissRequest = { renameSeries = null },
            title = { Text(stringResource(R.string.rename_series)) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val n = name.trim()
                        if (n.isNotEmpty() && n != old) {
                            onRenameSeries(old, n)
                            if (inSeries == old) onSeries(n)
                        }
                        renameSeries = null
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { renameSeries = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    seriesFor?.let { b ->
        var name by remember(b.id) { mutableStateOf(b.series.ifEmpty { seriesGuess(b.title) ?: "" }) }
        val names = remember(books) {
            books.map { it.series }.filter { it.isNotEmpty() }.distinct()
                .sortedWith(Comparator { x, y -> naturalCompare(x, y) })
        }
        AlertDialog(
            onDismissRequest = { seriesFor = null },
            title = { Text(stringResource(R.string.add_to_series)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.series_name)) },
                    )
                    if (names.isNotEmpty()) {
                        Text(
                            stringResource(R.string.existing_series),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                            names.forEach { n ->
                                TextButton(onClick = { name = n }) { Text(n, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) onSetSeries(b, name.trim())
                        seriesFor = null
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { seriesFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    detailsFor?.let { b ->
        val size = remember(b.id) { store.fileOf(b).length() }
        val fmt = remember {
            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
        }
        AlertDialog(
            onDismissRequest = { detailsFor = null },
            title = { Text(b.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.detail_type, b.kind.uppercase()))
                    if (b.series.isNotEmpty()) Text(stringResource(R.string.detail_series, b.series))
                    Text(
                        stringResource(
                            if (kindGroup(b.kind) == 2) R.string.detail_chapters else R.string.detail_pages,
                            b.pages,
                        ),
                    )
                    Text(stringResource(R.string.detail_size, formatFileSize(size)))
                    Text(stringResource(R.string.detail_progress, readPercent(b.last, b.pages)))
                    Text(stringResource(R.string.detail_added, fmt.format(java.util.Date(b.added))))
                    Text(stringResource(R.string.detail_opened, fmt.format(java.util.Date(b.opened))))
                }
            },
            confirmButton = { TextButton(onClick = { detailsFor = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
fun Cover(book: Book, store: BookStore) {
    val bmp by produceState<Bitmap?>(CoverCache.get(book.id), book.id) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                val f = store.coverOf(book)
                if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.also { CoverCache.put(book.id, it) } else null
            }
        }
    }
    val b = bmp
    if (b != null) {
        val image = remember(b) { b.asImageBitmap() }
        Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                book.kind.uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One cell of the library grid: a single book, or a series (then [series] holds its volumes in reading order). */
private class Tile(val key: String, val title: String, val book: Book, val series: List<Book>?)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TileCard(
    cover: Book,
    store: BookStore,
    title: String,
    subtitle: String?,
    finished: Boolean,
    progress: Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Box(
            Modifier.fillMaxWidth()
                .aspectRatio(2f / 3f)
                .shadow(4.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Cover(cover, store)
            if (finished) {
                Text(
                    stringResource(R.string.finished),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            if (progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                )
            }
        }
        Text(
            title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (subtitle != null) {
            Text(
                subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
