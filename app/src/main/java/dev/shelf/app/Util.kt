package dev.shelf.app

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

/** True for a zip entry that is a real page image (skips folders' junk like __MACOSX and dotfiles). */
fun isPageEntry(name: String): Boolean {
    val n = name.replace('\\', '/')
    if (n.startsWith("__MACOSX/") || n.contains("/__MACOSX/")) return false
    val base = n.substringAfterLast('/')
    if (base.startsWith(".")) return false
    return base.substringAfterLast('.', "").lowercase() in IMAGE_EXT
}

/** Natural order: "p2" < "p10", case-insensitive. */
fun naturalCompare(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        val ca = a[i]
        val cb = b[j]
        if (ca.isDigit() && cb.isDigit()) {
            var ei = i
            while (ei < a.length && a[ei].isDigit()) ei++
            var ej = j
            while (ej < b.length && b[ej].isDigit()) ej++
            val na = a.substring(i, ei).trimStart('0')
            val nb = b.substring(j, ej).trimStart('0')
            if (na.length != nb.length) return na.length.compareTo(nb.length)
            val c = na.compareTo(nb)
            if (c != 0) return c
            i = ei
            j = ej
        } else {
            val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
            if (c != 0) return c
            i++
            j++
        }
    }
    return (a.length - i).compareTo(b.length - j)
}

fun titleFromFileName(name: String): String {
    val dot = name.lastIndexOf('.')
    val base = if (dot > 0) name.substring(0, dot) else name
    return base.replace('_', ' ').trim().ifEmpty { name }
}

fun kindFromName(name: String): String? =
    when (name.substringAfterLast('.', "").lowercase()) {
        "cbz", "zip" -> "cbz"
        "cbr", "rar" -> "cbr"
        "cb7", "7z" -> "cb7"
        "cbt", "tar" -> "cbt"
        "fb2" -> "fb2"
        "txt" -> "txt"
        "pdf" -> "pdf"
        "epub" -> "epub"
        else -> null
    }

/** Largest power-of-two sample size that keeps the decoded width at or above targetWidth. */
fun calcSampleSize(srcWidth: Int, targetWidth: Int): Int {
    var s = 1
    if (targetWidth <= 0) return s
    while (srcWidth / (s * 2) >= targetWidth) s *= 2
    return s
}

/** Joins a relative href onto a base directory inside a zip. Drops "#fragment" and "?query", resolves "." and "..". */
fun resolvePath(baseDir: String, rel: String): String {
    val clean = rel.substringBefore('#').substringBefore('?')
    val all = if (clean.startsWith("/")) clean.split('/') else baseDir.split('/') + clean.split('/')
    val parts = ArrayList<String>()
    for (seg in all) {
        when (seg) {
            "", "." -> {}
            ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
            else -> parts.add(seg)
        }
    }
    return parts.joinToString("/")
}

/** Colors as hex strings: background, text, link. 0 = light, 1 = sepia, 2 = dark. */
fun epubPalette(theme: Int): Triple<String, String, String> = when (theme) {
    1 -> Triple("#F4ECD8", "#5B4636", "#8A5A2B")
    2 -> Triple("#121212", "#D8D8D8", "#8AB4F8")
    else -> Triple("#FFFFFF", "#1A1A1A", "#1A5FB4")
}

fun epubCss(theme: Int): String {
    val (bg, fg, link) = epubPalette(theme)
    return "html,body{background:$bg !important;color:$fg !important;}" +
        "body{margin:0 !important;padding:16px 18px !important;line-height:1.6 !important;}" +
        "body *{color:inherit !important;background-color:transparent !important;}" +
        "a{color:$link !important;}" +
        "img{max-width:100% !important;height:auto !important;}" +
        "svg,video{max-width:100% !important;}"
}

/** Adds a viewport tag and our style just before </head>. Leaves the page alone when it has no head. */
fun injectEpubStyle(html: String, css: String): String {
    val i = html.indexOf("</head>", ignoreCase = true)
    if (i < 0) return html
    val tag = "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"/>" +
        "<style type=\"text/css\">$css</style>"
    return html.substring(0, i) + tag + html.substring(i)
}

/** True when the first bytes are the RAR signature ("Rar!"). Used so a ZIP named .cbr, or a RAR named .cbz, still opens. */
fun isRarSignature(b: ByteArray): Boolean =
    b.size >= 4 && b[0] == 0x52.toByte() && b[1] == 0x61.toByte() && b[2] == 0x72.toByte() && b[3] == 0x21.toByte()

/** True when the first bytes are the 7-Zip signature (37 7A BC AF 27 1C). */
fun is7zSignature(b: ByteArray): Boolean =
    b.size >= 6 && b[0] == 0x37.toByte() && b[1] == 0x7A.toByte() && b[2] == 0xBC.toByte() &&
        b[3] == 0xAF.toByte() && b[4] == 0x27.toByte() && b[5] == 0x1C.toByte()

/** Like calcSampleSize, but also keeps the decoded bitmap under maxPixels, so it can always be drawn. */
fun calcSampleSizeCapped(srcWidth: Int, srcHeight: Int, targetWidth: Int, maxPixels: Long = 16_000_000L): Int {
    var s = calcSampleSize(srcWidth, targetWidth)
    while ((srcWidth / s).toLong() * (srcHeight / s) > maxPixels) s *= 2
    return s
}

/** Escapes text for use inside HTML. */
fun escapeHtml(s: String): String {
    val sb = StringBuilder(s.length + 16)
    for (c in s) {
        when (c) {
            '&' -> sb.append("&amp;")
            '<' -> sb.append("&lt;")
            '>' -> sb.append("&gt;")
            '"' -> sb.append("&quot;")
            else -> sb.append(c)
        }
    }
    return sb.toString()
}

/** A complete HTML page around body markup. The head is there so injectEpubStyle can add the theme. */
fun htmlDocument(body: String): String =
    "<html><head><meta charset=\"utf-8\"/><title></title></head><body>$body</body></html>"

// Frequent Arabic letters in the windows-1256 code page.
private val CP1256_LETTERS = setOf(0xC7, 0xE1, 0xE3, 0xE4, 0xED, 0xD1, 0xE6, 0xC9, 0xE5, 0xC8, 0xCA, 0xCF, 0xDA)

private fun looksLikeCp1256(b: ByteArray): Boolean {
    var high = 0
    var arabic = 0
    for (x in b) {
        val v = x.toInt() and 0xFF
        if (v >= 0x80) {
            high++
            if (v in CP1256_LETTERS) arabic++
        }
    }
    return high >= 10 && arabic * 100 / high >= 40
}

/** Decodes a text file: BOM first, then strict UTF-8, then windows-1256 (if it looks Arabic) or windows-1252. */
fun decodeText(b: ByteArray): String {
    if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) {
        return String(b, 3, b.size - 3, Charsets.UTF_8)
    }
    if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) {
        return String(b, 2, b.size - 2, Charsets.UTF_16LE)
    }
    if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) {
        return String(b, 2, b.size - 2, Charsets.UTF_16BE)
    }
    return try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(b))
            .toString()
    } catch (e: CharacterCodingException) {
        String(b, Charset.forName(if (looksLikeCp1256(b)) "windows-1256" else "windows-1252"))
    }
}

/**
 * Splits plain text into paragraphs. Files that are hard wrapped (short lines, blank line between paragraphs)
 * get their lines joined. Other files get one paragraph per line.
 */
fun txtParagraphs(text: String): List<String> {
    val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n').map { it.trim() }
    val nonBlank = lines.filter { it.isNotEmpty() }
    if (nonBlank.isEmpty()) return emptyList()
    val lens = nonBlank.map { it.length }.sorted()
    val median = lens[lens.size / 2]
    val hardWrapped = lines.size > nonBlank.size && median in 40..100
    if (!hardWrapped) return nonBlank
    val out = ArrayList<String>()
    val cur = StringBuilder()
    for (l in lines) {
        if (l.isEmpty()) {
            if (cur.isNotEmpty()) {
                out.add(cur.toString())
                cur.setLength(0)
            }
        } else {
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(l)
        }
    }
    if (cur.isNotEmpty()) out.add(cur.toString())
    return out
}

/** Plain text as a list of small HTML pages (chapters), each about maxChars long. */
fun txtChapters(text: String, maxChars: Int = 12_000): List<String> {
    val chapters = ArrayList<String>()
    val sb = StringBuilder()
    for (p in txtParagraphs(text)) {
        if (sb.isNotEmpty() && sb.length + p.length > maxChars) {
            chapters.add(htmlDocument(sb.toString()))
            sb.setLength(0)
        }
        sb.append("<p dir=\"auto\">").append(escapeHtml(p)).append("</p>")
    }
    if (sb.isNotEmpty()) chapters.add(htmlDocument(sb.toString()))
    return chapters
}
