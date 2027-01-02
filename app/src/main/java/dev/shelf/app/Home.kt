package dev.shelf.app

import android.app.Activity
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import java.util.Calendar

private val CardShape = RoundedCornerShape(22.dp)
private val edge: BorderStroke
    @Composable get() = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

private fun lastRead(books: List<Book>) =
    books.filter { it.last > 0 && !isFinished(it.last, it.pages) }.sortedByDescending { it.opened }

private fun percent(b: Book) = if (b.pages > 0) (b.last + 1) * 100 / b.pages else 0

@Composable
private fun Heading(res: Int) =
    Text(stringResource(res), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

@Composable
private fun Tile(label: String, count: Int, onClick: () -> Unit, art: @Composable () -> Unit) {
    Column(Modifier.width(112.dp)) {
        Surface(
            onClick = onClick,
            modifier = Modifier.width(112.dp).height(144.dp),
            shape = CardShape,
            color = MaterialTheme.colorScheme.surface,
            border = edge,
        ) { Box(contentAlignment = Alignment.Center) { art() } }
        Text(label, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun HomeScreen(
    books: List<Book>,
    store: BookStore,
    importing: Boolean,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
    onOpen: (Book) -> Unit,
    onBrowse: (group: Int, shelf: String?, series: String?) -> Unit,
) {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = when (hour) {
        in 5..11 -> R.string.good_morning
        in 12..17 -> R.string.good_afternoon
        else -> R.string.good_evening
    }
    val reading = lastRead(books)
    val shelves = remember(books) { store.shelves() }
    val series = books.filter { it.series.isNotEmpty() }.groupBy { it.series }.toList()

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(greeting), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.app_name), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalIconButton(onClick = onSettings) { Icon(Icons.Default.Settings, stringResource(R.string.settings)) }
            }
        }
        if (importing) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onAdd, modifier = Modifier.weight(1f).height(56.dp)) {
                    Text(stringResource(R.string.add_books))
                }
                FilledTonalButton(
                    onClick = { reading.firstOrNull()?.let(onOpen) },
                    enabled = reading.isNotEmpty(),
                    modifier = Modifier.weight(1f).height(56.dp),
                ) { Text(stringResource(R.string.continue_reading)) }
            }
        }
        item {
            val kinds = listOf(
                Triple(-1, R.string.filter_all, R.drawable.ic_all), Triple(0, R.string.filter_comics, R.drawable.ic_comics),
                Triple(1, R.string.filter_pdf, R.drawable.ic_pdf), Triple(2, R.string.filter_books, R.drawable.ic_books),
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                kinds.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (group, res, icon) ->
                            val count = books.count { group < 0 || kindGroup(it.kind) == group }
                            FilledTonalButton(
                                onClick = { onBrowse(group, null, null) },
                                modifier = Modifier.weight(1f).height(64.dp),
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp),
                            ) {
                                Icon(painterResource(icon), null, Modifier.size(24.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(res), Modifier.weight(1f), maxLines = 1)
                                Text("$count", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        item { Heading(R.string.continue_reading) }
        item {
            Surface(shape = CardShape, color = MaterialTheme.colorScheme.surface, border = edge, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    if (reading.isEmpty()) Text(stringResource(R.string.nothing_reading), Modifier.padding(16.dp))
                    reading.take(4).forEach { b ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpen(b) }.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(48.dp, 64.dp).clip(RoundedCornerShape(10.dp))) { Cover(b, store) }
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(b.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${percent(b)}%", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        if (shelves.isNotEmpty()) {
            item { Heading(R.string.your_shelves) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(shelves.keys.toList()) { name ->
                        val members = books.filter { it.id in shelves.getValue(name) }
                        Tile(name, members.size, { onBrowse(-1, name, null) }) {
                            members.firstOrNull()?.let { Cover(it, store) }
                        }
                    }
                }
            }
        }
        if (series.isNotEmpty()) {
            item { Heading(R.string.series_heading) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(series) { (name, volumes) ->
                        Tile(name, volumes.size, { onBrowse(-1, null, name) }) {
                            Cover(volumes.minWith { a, b -> naturalCompare(a.title, b.title) }, store)
                        }
                    }
                }
            }
        }
    }
}

/** Floating bar: home, the book you are reading, and search. */
@Composable
fun FloatingBar(books: List<Book>, store: BookStore, onHome: () -> Unit, onOpen: (Book) -> Unit, onSearch: () -> Unit) {
    val last = lastRead(books).firstOrNull()
    val solid = MaterialTheme.colorScheme.surfaceContainerHigh
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(onClick = onHome, shape = CircleShape, color = solid, border = edge, modifier = Modifier.size(56.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Home, stringResource(R.string.home)) }
        }
        Box(Modifier.weight(1f)) {
            if (last != null) {
                Surface(
                    onClick = { onOpen(last) }, shape = CircleShape, color = solid, border = edge,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(CircleShape)) { key(last.id) { Cover(last, store) } }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(last.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${percent(last)}%", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        Surface(onClick = onSearch, shape = CircleShape, color = solid, border = edge, modifier = Modifier.size(56.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Search, stringResource(R.string.search)) }
        }
    }
}
