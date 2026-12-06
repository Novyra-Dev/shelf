package dev.shelf.app

import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

private const val MAX_TEXT_BYTES = 40L * 1024 * 1024
private const val FB2_SPLIT_CHARS = 30_000

/**
 * A book kept in memory as HTML chapters, with optional images. Used for TXT, FB2 and FB2.ZIP.
 * Chapter paths look like "c/0.html" and image paths like "img/<id>".
 */
class MemoryBookSource(
    private val chapters: List<String>,
    private val images: Map<String, ByteArray> = emptyMap(),
    private val imageTypes: Map<String, String> = emptyMap(),
    override val title: String? = null,
    private val coverKey: String? = null,
) : ChapterSource {
    override val spine: List<String> = List(chapters.size) { "c/$it.html" }
    override val mime: Map<String, String> = buildMap {
        spine.forEach { put(it, "text/html") }
        images.keys.forEach { put("img/$it", imageTypes[it] ?: "image/jpeg") }
    }

    override val count: Int get() = chapters.size

    override fun render(index: Int, targetWidth: Int): Bitmap? = null

    override fun cover(width: Int): Bitmap? = coverKey?.let { images[it] }?.let { decodeBytes(it, width) }

    override fun open(path: String): InputStream? {
        if (path.startsWith("c/")) {
            val i = path.removePrefix("c/").removeSuffix(".html").toIntOrNull() ?: return null
            return chapters.getOrNull(i)?.let { ByteArrayInputStream(it.toByteArray(Charsets.UTF_8)) }
        }
        if (path.startsWith("img/")) {
            return images[path.removePrefix("img/")]?.let { ByteArrayInputStream(it) }
        }
        return null
    }

    override fun close() {}
}

/** Opens a plain text file as a book. Throws when the file is too large or empty. */
fun openTxt(file: File): PageSource {
    if (file.length() > MAX_TEXT_BYTES) throw IllegalArgumentException("Text file too large")
    val chapters = txtChapters(decodeText(file.readBytes()))
    if (chapters.isEmpty()) throw IllegalArgumentException("Empty text file")
    return MemoryBookSource(chapters)
}

/** Opens an FB2 file as a book. Throws when it cannot be read. */
fun openFb2(file: File): PageSource {
    val r = (try {
        if (file.length() > MAX_TEXT_BYTES) null else file.inputStream().use { parseFb2(it) }
    } catch (e: Exception) {
        null
    }) ?: throw IllegalArgumentException("Not a readable FB2 file")
    return MemoryBookSource(r.chapters, r.images, r.types, r.title?.takeIf { it.isNotEmpty() }, r.cover)
}

/** Opens a zipped FB2 book (.fb2.zip or .fbz): the first .fb2 file inside the zip is the book. */
fun openFbz(file: File): PageSource {
    val result = (try {
        openZip(file).use { zip ->
            val entry = zip.entries().toList().firstOrNull { !it.isDirectory && isFb2Entry(it.name) }
                ?: return@use null
            if (entry.size > MAX_TEXT_BYTES) return@use null
            // The size in a zip header can be wrong, so the stream is capped as well.
            zip.getInputStream(entry).use { parseFb2(LimitedInputStream(it, MAX_TEXT_BYTES)) }
        }
    } catch (e: Exception) {
        null
    }) ?: throw IllegalArgumentException("Not a readable FB2 zip")
    return MemoryBookSource(result.chapters, result.images, result.types, result.title?.takeIf { it.isNotEmpty() }, result.cover)
}

/** Fails with an IOException once more than limit bytes have been read. */
private class LimitedInputStream(input: InputStream, private val limit: Long) : FilterInputStream(input) {
    private var total = 0L

    override fun read(): Int {
        val b = super.read()
        if (b >= 0 && ++total > limit) throw IOException("Too large")
        return b
    }

    override fun read(buf: ByteArray, off: Int, len: Int): Int {
        val n = super.read(buf, off, len)
        if (n > 0) {
            total += n
            if (total > limit) throw IOException("Too large")
        }
        return n
    }
}

private class Fb2Result(
    val title: String?,
    val chapters: List<String>,
    val images: Map<String, ByteArray>,
    val types: Map<String, String>,
    val cover: String?,
)

// FB2 elements that map straight to an HTML open and close tag.
private val FB2_TAGS: Map<String, Pair<String, String>> = mapOf(
    "emphasis" to ("<em>" to "</em>"),
    "strong" to ("<strong>" to "</strong>"),
    "strikethrough" to ("<s>" to "</s>"),
    "sub" to ("<sub>" to "</sub>"),
    "sup" to ("<sup>" to "</sup>"),
    "code" to ("<code>" to "</code>"),
    "a" to ("<span>" to "</span>"),
    "epigraph" to ("<blockquote>" to "</blockquote>"),
    "cite" to ("<blockquote>" to "</blockquote>"),
    "poem" to ("<div>" to "</div>"),
    "stanza" to ("<div>" to "</div>"),
    "text-author" to ("<p dir=\"auto\"><i>" to "</i></p>"),
    "v" to ("<p dir=\"auto\">" to "</p>"),
    "subtitle" to ("<h3 dir=\"auto\">" to "</h3>"),
    "table" to ("<table>" to "</table>"),
    "tr" to ("<tr>" to "</tr>"),
    "th" to ("<th>" to "</th>"),
    "td" to ("<td>" to "</td>"),
)

// Elements whose text is shown. Text outside them (stray whitespace between tags) is dropped.
private val FB2_TEXT_BLOCKS = setOf("p", "v", "text-author", "subtitle", "title", "th", "td")

// Elements that must not be cut in the middle when a long chapter is split.
private val FB2_WRAPPERS = setOf("epigraph", "cite", "poem", "table")

private fun fbName(p: XmlPullParser): String = (p.name ?: "").substringAfter(':').lowercase()

/** The target of an href attribute (l:href or xlink:href) without the leading "#". */
private fun fbHref(p: XmlPullParser): String? {
    for (i in 0 until p.attributeCount) {
        if (p.getAttributeName(i).substringAfter(':') == "href") return p.getAttributeValue(i).removePrefix("#")
    }
    return null
}

/** Reads all text up to the end of the current element. */
private fun fbText(p: XmlPullParser): String {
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

/**
 * Reads an FB2 document from a stream. Each top level section of the first body becomes a chapter, and long ones are cut
 * at paragraph ends. Images come from the base64 binary elements.
 */
private fun parseFb2(input: InputStream): Fb2Result? {
    val chapters = ArrayList<String>()
    val images = HashMap<String, ByteArray>()
    val types = HashMap<String, String>()
    val sb = StringBuilder()
    var title: String? = null
    var cover: String? = null
    var bodyCount = 0
    var inMain = false
    var inDescription = false
    var inTitleInfo = false
    var inCoverpage = false
    var inTitle = false
    var sectionDepth = 0
    var textBlock = 0
    var wrapper = 0

    fun flush() {
        if (sb.isNotBlank()) chapters.add(htmlDocument(sb.toString()))
        sb.setLength(0)
    }

    input.buffered().use { stream ->
        val p = Xml.newPullParser()
        p.setInput(stream, null)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val n = fbName(p)
                if (n == "binary") {
                    val id = p.getAttributeValue(null, "id")
                    val type = p.getAttributeValue(null, "content-type") ?: "image/jpeg"
                    val b64 = fbText(p)
                    if (id != null && b64.length < 14_000_000) {
                        try {
                            images[id] = Base64.decode(b64, Base64.DEFAULT)
                            types[id] = type
                        } catch (e: IllegalArgumentException) {
                            // A broken image is skipped.
                        }
                    }
                } else if (n == "description") {
                    inDescription = true
                } else if (inDescription) {
                    when (n) {
                        "title-info" -> inTitleInfo = true
                        "book-title" -> if (inTitleInfo && title == null) title = fbText(p).trim()
                        "coverpage" -> inCoverpage = true
                        "image" -> if (inCoverpage && cover == null) cover = fbHref(p)
                    }
                } else if (n == "body") {
                    inMain = bodyCount == 0
                    bodyCount++
                } else if (inMain) {
                    when (n) {
                        "section" -> {
                            sectionDepth++
                            if (sectionDepth == 1) flush()
                        }
                        "title" -> {
                            inTitle = true
                            textBlock++
                            sb.append("<h2 dir=\"auto\">")
                        }
                        "p" -> if (!inTitle) {
                            textBlock++
                            sb.append("<p dir=\"auto\">")
                        }
                        "empty-line" -> sb.append("<br/>")
                        "image" -> {
                            val href = fbHref(p)
                            if (href != null) sb.append("<img src=\"/img/").append(Uri.encode(href)).append("\" alt=\"\"/>")
                        }
                        else -> {
                            val t = FB2_TAGS[n]
                            if (t != null) {
                                sb.append(t.first)
                                if (n in FB2_TEXT_BLOCKS) textBlock++
                                if (n in FB2_WRAPPERS) wrapper++
                            }
                        }
                    }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                val n = fbName(p)
                if (n == "description") {
                    inDescription = false
                    inTitleInfo = false
                    inCoverpage = false
                } else if (inDescription) {
                    if (n == "title-info") inTitleInfo = false
                    if (n == "coverpage") inCoverpage = false
                } else if (n == "body") {
                    if (inMain) flush()
                    inMain = false
                } else if (inMain) {
                    when (n) {
                        "section" -> sectionDepth = maxOf(sectionDepth - 1, 0)
                        "title" -> {
                            sb.append("</h2>")
                            inTitle = false
                            textBlock = maxOf(textBlock - 1, 0)
                        }
                        "p" -> if (inTitle) {
                            sb.append(' ')
                        } else {
                            sb.append("</p>")
                            textBlock = maxOf(textBlock - 1, 0)
                            if (sb.length > FB2_SPLIT_CHARS && textBlock == 0 && wrapper == 0) flush()
                        }
                        else -> {
                            val t = FB2_TAGS[n]
                            if (t != null) {
                                sb.append(t.second)
                                if (n in FB2_TEXT_BLOCKS) textBlock = maxOf(textBlock - 1, 0)
                                if (n in FB2_WRAPPERS) wrapper = maxOf(wrapper - 1, 0)
                            }
                        }
                    }
                }
            } else if (ev == XmlPullParser.TEXT) {
                if (inMain && textBlock > 0) sb.append(escapeHtml(p.text))
            }
            ev = p.next()
        }
    }
    if (chapters.isEmpty()) return null
    return Fb2Result(title, chapters, images, types, cover)
}
