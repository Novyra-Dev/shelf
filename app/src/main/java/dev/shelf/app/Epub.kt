package dev.shelf.app

import android.graphics.Bitmap
import android.net.Uri
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/** Parsed EPUB: spine is the list of chapter files (zip paths) in reading order. */
class EpubBook(
    val title: String?,
    val spine: List<String>,
    val mime: Map<String, String>,
    val cover: String?,
)

private class ManifestItem(val href: String, val media: String, val props: String)

private fun localName(name: String?): String = name?.substringAfter(':') ?: ""

private fun newParser(stream: InputStream): XmlPullParser =
    Xml.newPullParser().apply { setInput(stream, null) }

/** Reads all text up to the end of the current element, even when it contains child elements. */
private fun readText(p: XmlPullParser): String {
    val sb = StringBuilder()
    var depth = 1
    while (depth > 0) {
        when (p.next()) {
            XmlPullParser.TEXT -> sb.append(p.text)
            XmlPullParser.START_TAG -> depth++
            XmlPullParser.END_TAG -> depth--
            XmlPullParser.END_DOCUMENT -> return sb.toString()
        }
    }
    return sb.toString()
}

fun parseEpub(zip: ZipFile): EpubBook? = try {
    parseEpubUnsafe(zip)
} catch (e: Exception) {
    null
}

private fun parseEpubUnsafe(zip: ZipFile): EpubBook? {
    val container = zip.getEntry("META-INF/container.xml") ?: return null
    var opfPath: String? = null
    zip.getInputStream(container).use { s ->
        val p = newParser(s)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && localName(p.name) == "rootfile" && opfPath == null) {
                opfPath = p.getAttributeValue(null, "full-path")
            }
            ev = p.next()
        }
    }
    val opf = opfPath ?: return null
    val opfEntry = zip.getEntry(opf) ?: return null
    val dir = opf.substringBeforeLast('/', "")

    val manifest = LinkedHashMap<String, ManifestItem>()
    val spineIds = ArrayList<String>()
    var title: String? = null
    var coverId: String? = null
    var inMetadata = false
    zip.getInputStream(opfEntry).use { s ->
        val p = newParser(s)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (localName(p.name)) {
                    "metadata" -> inMetadata = true
                    "title" -> if (inMetadata && title == null) title = readText(p).trim()
                    "item" -> {
                        val id = p.getAttributeValue(null, "id")
                        val href = p.getAttributeValue(null, "href")
                        if (id != null && href != null) {
                            manifest[id] = ManifestItem(
                                href,
                                p.getAttributeValue(null, "media-type") ?: "",
                                p.getAttributeValue(null, "properties") ?: "",
                            )
                        }
                    }
                    "itemref" -> p.getAttributeValue(null, "idref")?.let { spineIds.add(it) }
                    "meta" -> if (p.getAttributeValue(null, "name") == "cover") coverId = p.getAttributeValue(null, "content")
                }
            } else if (ev == XmlPullParser.END_TAG && localName(p.name) == "metadata") {
                inMetadata = false
            }
            ev = p.next()
        }
    }

    // Resolve first, then decode, so an encoded "#" or "?" in a file name is not mistaken for a fragment.
    fun full(href: String): String = Uri.decode(resolvePath(dir, href))

    val spine = spineIds.mapNotNull { manifest[it] }
        .filter { it.media.isEmpty() || it.media.contains("html") }
        .map { full(it.href) }
        .filter { zip.getEntry(it) != null }
    if (spine.isEmpty()) return null

    val mime = manifest.values
        .filter { it.media.isNotEmpty() }
        .associate { full(it.href) to it.media }
    val coverItem = manifest.values.firstOrNull { it.props.split(' ').contains("cover-image") }
        ?: coverId?.let { manifest[it] }
    val cover = coverItem?.takeIf { it.media.startsWith("image") }?.let { full(it.href) }
    return EpubBook(title, spine, mime, cover)
}

class EpubSource(file: File) : ChapterSource {
    private val zip = openZip(file)
    val book: EpubBook = parseEpub(zip) ?: run {
        zip.close()
        throw IllegalArgumentException("Not a readable EPUB")
    }

    override val count: Int get() = book.spine.size
    override val title: String? get() = book.title
    override val spine: List<String> get() = book.spine
    override val mime: Map<String, String> get() = book.mime

    // Chapters are shown by a WebView, not rendered to bitmaps.
    override fun render(index: Int, targetWidth: Int): Bitmap? = null

    override fun cover(width: Int): Bitmap? {
        val path = book.cover ?: return null
        val entry = zip.getEntry(path) ?: return null
        return decodeEntry(zip, entry, width)
    }

    override fun open(path: String): InputStream? = try {
        zip.getEntry(path)?.let { zip.getInputStream(it) }
    } catch (e: Exception) {
        null
    }

    override fun close() {
        try { zip.close() } catch (e: Exception) {}
    }
}
