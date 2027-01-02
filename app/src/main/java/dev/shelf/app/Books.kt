package dev.shelf.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.LruCache
import com.github.junrar.Archive
import com.github.junrar.rarfile.FileHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile

data class Book(
    val id: Long,
    val title: String,
    val file: String,
    val kind: String, // "cbz", "cbr", "cb7", "cbt", "pdf", "epub", "fb2", "fbz" or "txt"
    val pages: Int,
    val last: Int = 0,
    val rtl: Boolean = false,
    val added: Long = 0L,
    val opened: Long = 0L,
    val pos: Float = 0f, // scroll position inside the current chapter (EPUB only), 0..1
    val series: String = "", // name of the series this book belongs to, empty when it stands alone
)

interface PageSource {
    /** Pages for CBZ, CBR, CB7, CBT and PDF, chapters for EPUB, FB2 and TXT. */
    val count: Int
    val title: String? get() = null
    fun render(index: Int, targetWidth: Int): Bitmap?
    fun cover(width: Int): Bitmap? = render(0, width)
    fun close()
}

/** A book shown as chapters in a WebView (EPUB, FB2, TXT). Paths are names inside the book, like "c/0.html". */
interface ChapterSource : PageSource {
    /** Chapter paths in reading order. */
    val spine: List<String>

    /** Media type of every file the WebView may ask for, by path. */
    val mime: Map<String, String>

    fun open(path: String): InputStream?
}

/** Decodes image bytes once, sampled down so the result is never too large to draw. */
fun decodeBytes(bytes: ByteArray, targetWidth: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val opts = BitmapFactory.Options().apply {
        inSampleSize = calcSampleSizeCapped(bounds.outWidth, bounds.outHeight, targetWidth)
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

fun decodeEntry(zip: ZipFile, entry: ZipEntry, targetWidth: Int): Bitmap? {
    if (entry.size > MAX_ENTRY_BYTES) return null
    val bytes = zip.getInputStream(entry).use { it.readBytes() }
    return decodeBytes(bytes, targetWidth)
}

private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024

/** Opens a zip. Archives made with a legacy file name encoding fall back to a single-byte charset. */
fun openZip(file: File): ZipFile = try {
    ZipFile(file)
} catch (e: ZipException) {
    ZipFile(file, Charsets.ISO_8859_1)
}

class CbzSource(file: File) : PageSource {
    private val zip = openZip(file)
    private val names: List<String> = try {
        zip.entries().toList()
            .filter { !it.isDirectory && isPageEntry(it.name) }
            .map { it.name }
            .sortedWith(Comparator { a, b -> naturalCompare(a, b) })
    } catch (e: Exception) {
        try { zip.close() } catch (ignored: Exception) {}
        throw e
    }

    override val count: Int get() = names.size

    override fun render(index: Int, targetWidth: Int): Bitmap? {
        val name = names.getOrNull(index) ?: return null
        val entry = zip.getEntry(name) ?: return null
        return decodeEntry(zip, entry, targetWidth)
    }

    override fun close() {
        try { zip.close() } catch (e: Exception) {}
    }
}

/** CBR reader (RAR 4). Pages are extracted one at a time into memory. */
class RarSource(file: File) : PageSource {
    private val archive = Archive(file)
    private fun nameOf(h: FileHeader): String = h.fileName.replace('\\', '/')
    private val headers: List<FileHeader> = try {
        archive.fileHeaders
            .filter { !it.isDirectory && isPageEntry(nameOf(it)) }
            .sortedWith(Comparator { a, b -> naturalCompare(nameOf(a), nameOf(b)) })
    } catch (e: Exception) {
        try { archive.close() } catch (ignored: Exception) {}
        throw e
    }

    override val count: Int get() = headers.size

    @Synchronized
    override fun render(index: Int, targetWidth: Int): Bitmap? {
        val h = headers.getOrNull(index) ?: return null
        val out = ByteArrayOutputStream()
        archive.extractFile(h, out)
        return decodeBytes(out.toByteArray(), targetWidth)
    }

    @Synchronized
    override fun close() {
        try { archive.close() } catch (e: Exception) {}
    }
}

private fun headBytes(file: File): ByteArray = try {
    file.inputStream().use { s ->
        val b = ByteArray(6)
        val n = s.read(b)
        if (n <= 0) ByteArray(0) else b.copyOf(n)
    }
} catch (e: Exception) {
    ByteArray(0)
}

/** CB7 reader (7-Zip). Same approach as CBR: one page is read into memory and decoded. */
class SevenZSource(file: File) : PageSource {
    private val sz = SevenZFile(file)
    private val entries: List<SevenZArchiveEntry> = try {
        sz.entries
            .filter { !it.isDirectory && isPageEntry(it.name) }
            .sortedWith(Comparator { a, b -> naturalCompare(a.name, b.name) })
    } catch (e: Exception) {
        try { sz.close() } catch (ignored: Exception) {}
        throw e
    }

    override val count: Int get() = entries.size

    @Synchronized
    override fun render(index: Int, targetWidth: Int): Bitmap? {
        val e = entries.getOrNull(index) ?: return null
        if (e.size > MAX_ENTRY_BYTES) return null
        val bytes = sz.getInputStream(e).use { it.readBytes() }
        return decodeBytes(bytes, targetWidth)
    }

    @Synchronized
    override fun close() {
        try { sz.close() } catch (e: Exception) {}
    }
}

/**
 * A gzip-compressed tar is unpacked once, when it is added, so that every page can be read without
 * decompressing the archive from the start. The result is a plain tar of the same book. If anything
 * fails, the original file is kept and the reader still works, just more slowly.
 */
private fun unpackGzipTar(file: File) {
    if (!isGzipSignature(headBytes(file))) return
    val tmp = File(file.parentFile, file.name + ".unpacked")
    val original = File(file.parentFile, file.name + ".gz")
    try {
        GZIPInputStream(BufferedInputStream(file.inputStream(), 64 * 1024), 64 * 1024).use { gz ->
            tmp.outputStream().use { out -> gz.copyTo(out, 64 * 1024) }
        }
        if (!file.renameTo(original)) { tmp.delete(); return }
        if (tmp.renameTo(file)) {
            original.delete()
        } else {
            original.renameTo(file)
            tmp.delete()
        }
    } catch (e: Exception) {
        tmp.delete()
    }
}

/** Opens a tar stream. A gzip-compressed tar (CBT.GZ, TAR.GZ, TGZ) is found by its signature and unpacked on the fly. */
private fun openTar(file: File): TarArchiveInputStream {
    val gz = isGzipSignature(headBytes(file))
    val raw = BufferedInputStream(file.inputStream())
    val stream: InputStream = if (gz) {
        try {
            BufferedInputStream(GZIPInputStream(raw, 64 * 1024))
        } catch (e: Exception) {
            raw.close()
            throw e
        }
    } else raw
    return TarArchiveInputStream(stream)
}

/**
 * CBT reader (tar, plain or gzip-compressed). A tar has no index, so a page is found by walking the headers
 * from the start. For a gzip tar this also means unpacking everything before the page, so it is slower.
 */
class TarSource(private val file: File) : PageSource {
    private val names: List<String> = scan()

    private fun scan(): List<String> {
        val out = ArrayList<String>()
        openTar(file).use { tis ->
            while (true) {
                val e = tis.nextEntry ?: break
                if (!e.isDirectory && isPageEntry(e.name)) out.add(e.name)
            }
        }
        out.sortWith(Comparator { a, b -> naturalCompare(a, b) })
        return out
    }

    override val count: Int get() = names.size

    override fun render(index: Int, targetWidth: Int): Bitmap? {
        val name = names.getOrNull(index) ?: return null
        openTar(file).use { tis ->
            while (true) {
                val e = tis.nextEntry ?: break
                if (e.name == name && !e.isDirectory) {
                    if (e.size > MAX_ENTRY_BYTES) return null
                    return decodeBytes(tis.readBytes(), targetWidth)
                }
            }
        }
        return null
    }

    override fun close() {}
}

class PdfSource(file: File) : PageSource {
    private val pfd: ParcelFileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer: PdfRenderer = try {
        PdfRenderer(pfd)
    } catch (e: Exception) {
        pfd.close()
        throw e
    }

    override val count: Int get() = renderer.pageCount

    @Synchronized
    override fun render(index: Int, targetWidth: Int): Bitmap? {
        if (index < 0 || index >= renderer.pageCount) return null
        val page = renderer.openPage(index)
        try {
            val w = targetWidth.coerceAtLeast(1)
            val h = (page.height.toFloat() * w / page.width).toInt().coerceIn(1, 4096)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bmp
        } finally {
            page.close()
        }
    }

    @Synchronized
    override fun close() {
        try { renderer.close() } catch (e: Exception) {}
        try { pfd.close() } catch (e: Exception) {}
    }
}

fun openSource(file: File, kind: String): PageSource? = try {
    when (kind) {
        "pdf" -> PdfSource(file)
        "epub" -> EpubSource(file)
        "fb2" -> openFb2(file)
        "fbz" -> openFbz(file)
        "txt" -> openTxt(file)
        "cbt" -> TarSource(file)
        else -> {
            // CBZ, CBR and CB7 are told apart by the file signature, not the extension.
            val head = headBytes(file)
            when {
                isRarSignature(head) -> RarSource(file)
                is7zSignature(head) -> SevenZSource(file)
                else -> CbzSource(file)
            }
        }
    }
} catch (e: Exception) {
    null
}

/**
 * Decodes pages and keeps a few in memory. Two pages can decode at the same time.
 * A page that is already cached is returned at once, without switching threads.
 */
class PageLoader(private val source: PageSource, private val width: Int) {
    private val gate = Semaphore(2)
    private val cache = object : LruCache<Int, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }

    suspend fun get(index: Int): Bitmap? {
        cache.get(index)?.let { return it }
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                cache.get(index) ?: try {
                    source.render(index, width)?.also { cache.put(index, it) }
                } catch (e: OutOfMemoryError) {
                    cache.evictAll()
                    null
                } catch (e: Exception) {
                    null
                }
            }
        }
    }
}

object CoverCache {
    private val cache = object : LruCache<Long, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }
    fun get(id: Long): Bitmap? = cache.get(id)
    fun put(id: Long, b: Bitmap) { cache.put(id, b) }
    fun remove(id: Long) { cache.remove(id) }
}

class BookStore(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("shelf", Context.MODE_PRIVATE)
    private val booksDir = File(ctx.filesDir, "books").apply { mkdirs() }
    private val coversDir = File(ctx.filesDir, "covers").apply { mkdirs() }
    private var lastId = 0L

    // Progress changes on every page turn, so they are written a moment later and in one go.
    private val handler = Handler(Looper.getMainLooper())
    private var pending: List<Book>? = null
    private val flushTask = Runnable { flush() }

    var epubZoom: Int
        get() = prefs.getInt("epub_zoom", 100)
        set(v) { prefs.edit().putInt("epub_zoom", v).apply() }

    var epubTheme: Int
        get() = prefs.getInt("epub_theme", 0)
        set(v) { prefs.edit().putInt("epub_theme", v).apply() }

    var keepAwake: Boolean
        get() = prefs.getBoolean("keep_awake", true)
        set(v) { prefs.edit().putBoolean("keep_awake", v).apply() }

    /** Reading direction given to newly added comics (true = right to left, as for manga). */
    var defaultRtl: Boolean
        get() = prefs.getBoolean("default_rtl", false)
        set(v) { prefs.edit().putBoolean("default_rtl", v).apply() }

    /** Swaps the left and right tap zones of the comic and PDF reader. */
    var swapTaps: Boolean
        get() = prefs.getBoolean("swap_taps", false)
        set(v) { prefs.edit().putBoolean("swap_taps", v).apply() }

    /** How comic and PDF pages change on a tap: 0 = slide (animated), 1 = instant. */
    var pageTurn: Int
        get() = prefs.getInt("page_turn", 0)
        set(v) { prefs.edit().putInt("page_turn", v).apply() }

    var sortMode: Int
        get() = prefs.getInt("sort_mode", 0)
        set(v) { prefs.edit().putInt("sort_mode", v).apply() }

    fun fileOf(b: Book) = File(booksDir, b.file)
    fun coverOf(b: Book) = File(coversDir, "${b.id}.jpg")

    fun load(): List<Book> = try {
        val arr = JSONArray(prefs.getString("books", "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Book(
                id = o.getLong("id"),
                title = o.getString("title"),
                file = o.getString("file"),
                kind = o.getString("kind"),
                pages = o.getInt("pages"),
                last = o.optInt("last", 0),
                rtl = o.optBoolean("rtl", false),
                added = o.optLong("added", 0L),
                opened = o.optLong("opened", 0L),
                pos = o.optDouble("pos", 0.0).toFloat(),
                series = o.optString("series", ""),
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** Writes the list now. Cancels any delayed write, so an older list can never overwrite a newer one. */
    fun save(list: List<Book>) {
        pending = null
        handler.removeCallbacks(flushTask)
        val arr = JSONArray()
        list.forEach { b ->
            arr.put(
                JSONObject()
                    .put("id", b.id).put("title", b.title).put("file", b.file).put("kind", b.kind)
                    .put("pages", b.pages).put("last", b.last).put("rtl", b.rtl)
                    .put("added", b.added).put("opened", b.opened).put("pos", b.pos.toDouble())
                    .put("series", b.series)
            )
        }
        prefs.edit().putString("books", arr.toString()).apply()
    }

    /**
     * A backup of the library and reading progress as JSON. The book files themselves are not included
     * (they can be large and are already in the app), so a book is matched by its title and kind on restore.
     */
    fun backupJson(list: List<Book>): String {
        val arr = JSONArray()
        list.forEach { b ->
            arr.put(
                JSONObject()
                    .put("title", b.title).put("kind", b.kind).put("pages", b.pages)
                    .put("last", b.last).put("pos", b.pos.toDouble()).put("rtl", b.rtl)
                    .put("added", b.added).put("opened", b.opened).put("series", b.series)
                    .put("marks", JSONArray(marks.getStringSet(b.id.toString(), emptySet())!!.toList()))
            )
        }
        return JSONObject().put("format", "shelf-backup").put("version", 1).put("books", arr).toString(2)
    }

    /**
     * Applies a backup made by [backupJson] to the current list. Only books that are already in the library
     * are updated: progress, reading direction, dates and series. Returns the new list and how many books matched.
     * Throws if the text is not a Shelf backup.
     */
    fun restoreJson(text: String, list: List<Book>): Pair<List<Book>, Int> {
        val root = JSONObject(text)
        require(root.optString("format") == "shelf-backup") { "Not a Shelf backup" }
        val arr = root.getJSONArray("books")
        val saved = (0 until arr.length()).map { arr.getJSONObject(it) }
        var matched = 0
        val updated = list.map { b ->
            val o = saved.firstOrNull { it.getString("title") == b.title && it.getString("kind") == b.kind }
                ?: return@map b
            matched++
            o.optJSONArray("marks")?.let { a ->
                val key = b.id.toString()
                val all = marks.getStringSet(key, emptySet())!!.toMutableSet()
                for (i in 0 until a.length()) all.add(a.getString(i))
                marks.edit().putStringSet(key, all).apply()
            }
            b.copy(
                last = o.optInt("last", b.last),
                pos = o.optDouble("pos", b.pos.toDouble()).toFloat(),
                rtl = o.optBoolean("rtl", b.rtl),
                opened = maxOf(b.opened, o.optLong("opened", 0L)),
                series = o.optString("series", b.series),
            )
        }
        save(updated)
        return updated to matched
    }

    /** Local day number (days since 1970 in the device's time zone). */
    private fun dayOf(ms: Long): Long =
        (ms + java.util.TimeZone.getDefault().getOffset(ms)) / 86_400_000L

    private fun statsJson(): JSONObject = try {
        JSONObject(prefs.getString("stats", "{}") ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }

    /** Adds the pages (or EPUB chapters) turned forward today. Kept for 90 days. Going back adds nothing. */
    fun recordProgress(before: Int, after: Int) {
        if (after <= before || after - before > 2) return // jumps are not reading
        val now = System.currentTimeMillis()
        val today = dayOf(now)
        val stats = statsJson()
        val key = today.toString()
        stats.put(key, stats.optInt(key, 0) + (after - before))
        stats.keys().asSequence().toList().forEach { k ->
            if ((k.toLongOrNull() ?: 0L) < today - 90) stats.remove(k)
        }
        prefs.edit().putString("stats", stats.toString()).apply()
    }

    /** Pages or chapters turned in the last seven days, today included. */
    fun unitsLastWeek(): Int {
        val stats = statsJson()
        val today = dayOf(System.currentTimeMillis())
        var total = 0
        for (d in today - 6..today) total += stats.optInt(d.toString(), 0)
        return total
    }

    /** Shelves: name to the ids of the books on it. A removed book's id is simply ignored. */
    fun shelves(): Map<String, Set<Long>> {
        val out = LinkedHashMap<String, Set<Long>>()
        try {
            val o = JSONObject(prefs.getString("shelves", "{}") ?: "{}")
            for (name in o.keys()) {
                val arr = o.getJSONArray(name)
                out[name] = (0 until arr.length()).map { arr.getLong(it) }.toSet()
            }
        } catch (e: Exception) {
            // A damaged value is treated as no shelves.
        }
        return out
    }

    private fun saveShelves(map: Map<String, Set<Long>>) {
        val o = JSONObject()
        map.forEach { (name, ids) -> o.put(name, JSONArray(ids.toList())) }
        prefs.edit().putString("shelves", o.toString()).apply()
    }

    /** Creates a shelf, or keeps the one with this name. Returns its trimmed name, or null when the name is empty. */
    fun addShelf(name: String): String? {
        val n = name.trim().take(40)
        if (n.isEmpty()) return null
        val map = shelves().toMutableMap()
        if (!map.containsKey(n)) {
            map[n] = emptySet()
            saveShelves(map)
        }
        return n
    }

    fun deleteShelf(name: String) {
        val map = shelves().toMutableMap()
        if (map.remove(name) != null) saveShelves(map)
    }

    fun setOnShelf(bookId: Long, name: String, on: Boolean) {
        val map = shelves().toMutableMap()
        val ids = map[name] ?: return
        map[name] = if (on) ids + bookId else ids - bookId
        saveShelves(map)
    }

    /** Writes the list after a short delay. Later calls replace earlier ones. */
    fun saveLater(list: List<Book>) {
        pending = list
        handler.removeCallbacks(flushTask)
        handler.postDelayed(flushTask, 800)
    }

    /** Writes any delayed list right away. Called when the app goes to the background. */
    fun flush() {
        val list = pending ?: return
        save(list)
    }

    fun displayName(uri: Uri): String? {
        val q = try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }
        return q ?: uri.lastPathSegment
    }

    @Synchronized
    private fun newId(): Long {
        val n = maxOf(System.currentTimeMillis(), lastId + 1)
        lastId = n
        return n
    }

    /** Copies the file into app storage (so it always opens), reads the page count and saves a cover. */
    fun importBook(uri: Uri): Book? {
        val name = displayName(uri) ?: return null
        val kind = kindFromName(name) ?: return null
        val id = newId()
        val fileName = "$id.$kind"
        val dest = File(booksDir, fileName)
        try {
            val input = ctx.contentResolver.openInputStream(uri) ?: return null
            input.use { src -> dest.outputStream().use { out -> src.copyTo(out, 64 * 1024) } }
            if (kind == "cbt") unpackGzipTar(dest)
            val source = openSource(dest, kind)
            if (source == null) {
                dest.delete()
                return null
            }
            try {
                if (source.count == 0) {
                    dest.delete()
                    return null
                }
                val cover = source.cover(360)
                if (cover != null) {
                    File(coversDir, "$id.jpg").outputStream().use { cover.compress(Bitmap.CompressFormat.JPEG, 82, it) }
                }
                val now = System.currentTimeMillis()
                val title = source.title?.trim()?.takeIf { it.isNotEmpty() } ?: titleFromFileName(name)
                return Book(id, title, fileName, kind, source.count, 0, kindGroup(kind) == 0 && defaultRtl, now, now)
            } finally {
                source.close()
            }
        } catch (e: Throwable) {
            // Includes running out of memory on a very large file.
            dest.delete()
            return null
        }
    }

    private val marks get() = ctx.getSharedPreferences("bookmarks", 0)

    fun remove(b: Book) {
        marks.edit().remove(b.id.toString()).apply()
        fileOf(b).delete()
        coverOf(b).delete()
        CoverCache.remove(b.id)
    }
}
