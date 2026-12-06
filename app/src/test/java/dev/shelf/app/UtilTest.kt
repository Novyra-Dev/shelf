package dev.shelf.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class UtilTest {
    @Test
    fun naturalOrderSortsNumbersByValue() {
        val sorted = listOf("p10.jpg", "p2.jpg", "p1.jpg", "P3.jpg")
            .sortedWith(Comparator { a, b -> naturalCompare(a, b) })
        assertEquals(listOf("p1.jpg", "p2.jpg", "P3.jpg", "p10.jpg"), sorted)
    }

    @Test
    fun naturalOrderHandlesFoldersAndLeadingZeros() {
        val sorted = listOf("ch2/001.jpg", "ch10/001.jpg", "ch2/002.jpg", "ch1/010.jpg", "ch1/9.jpg")
            .sortedWith(Comparator { a, b -> naturalCompare(a, b) })
        assertEquals(listOf("ch1/9.jpg", "ch1/010.jpg", "ch2/001.jpg", "ch2/002.jpg", "ch10/001.jpg"), sorted)
    }

    @Test
    fun pageEntriesSkipJunk() {
        assertTrue(isPageEntry("001.jpg"))
        assertTrue(isPageEntry("Vol 1/Page_02.WEBP"))
        assertFalse(isPageEntry("__MACOSX/._001.jpg"))
        assertFalse(isPageEntry("vol/.hidden.png"))
        assertFalse(isPageEntry("ComicInfo.xml"))
        assertFalse(isPageEntry("Thumbs.db"))
    }

    @Test
    fun titleAndKind() {
        assertEquals("One Piece 01", titleFromFileName("One_Piece_01.cbz"))
        assertEquals("book", titleFromFileName("book"))
        assertEquals("cbz", kindFromName("a.CBZ"))
        assertEquals("cbz", kindFromName("a.zip"))
        assertEquals("cbr", kindFromName("a.CBR"))
        assertEquals("cbr", kindFromName("a.rar"))
        assertEquals("cb7", kindFromName("a.CB7"))
        assertEquals("cb7", kindFromName("a.7z"))
        assertEquals("pdf", kindFromName("a.pdf"))
        assertEquals("epub", kindFromName("Book.EPUB"))
        assertNull(kindFromName("a.mobi"))
        assertNull(kindFromName("noextension"))
    }

    @Test
    fun rarSignatureIsDetected() {
        assertTrue(isRarSignature(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00)))
        assertFalse(isRarSignature(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertFalse(isRarSignature(byteArrayOf(0x52, 0x61)))
    }

    @Test
    fun sevenZipSignatureIsDetected() {
        assertTrue(is7zSignature(byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C, 0x00)))
        assertFalse(is7zSignature(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07)))
        assertFalse(is7zSignature(byteArrayOf(0x37, 0x7A)))
    }

    @Test
    fun sampleSizeKeepsEnoughPixels() {
        assertEquals(1, calcSampleSize(1000, 1600))
        assertEquals(1, calcSampleSize(1600, 1600))
        assertEquals(2, calcSampleSize(3200, 1600))
        assertEquals(4, calcSampleSize(4000, 1000))
    }

    @Test
    fun cappedSampleSizeKeepsBitmapsDrawable() {
        assertEquals(1, calcSampleSizeCapped(1600, 2400, 1600))
        assertEquals(2, calcSampleSizeCapped(800, 40000, 800))
        assertEquals(2, calcSampleSizeCapped(3000, 9000, 3000))
        assertEquals(4, calcSampleSizeCapped(4000, 1000, 1000))
    }

    @Test
    fun resolvePathHandlesRelativeParts() {
        assertEquals("OEBPS/text/ch1.xhtml", resolvePath("OEBPS", "text/ch1.xhtml"))
        assertEquals("OEBPS/img/a.png", resolvePath("OEBPS/text", "../img/a.png#x"))
        assertEquals("a.xhtml", resolvePath("", "./a.xhtml?v=1"))
        assertEquals("abs/x.css", resolvePath("OEBPS", "/abs/x.css"))
        assertEquals("x.css", resolvePath("a", "../../x.css"))
    }

    @Test
    fun injectStyleGoesBeforeHeadEnd() {
        val out = injectEpubStyle("<html><head><title>t</title></head><body/></html>", "p{}")
        assertTrue(out.indexOf("<style") in 0 until out.indexOf("</head>"))
        assertTrue(out.contains("p{}"))
        val noHead = "<html><body/></html>"
        assertEquals(noHead, injectEpubStyle(noHead, "p{}"))
    }

    @Test
    fun cssUsesThemeColors() {
        assertTrue(epubCss(2).contains("#121212"))
        assertTrue(epubCss(1).contains("#F4ECD8"))
        assertTrue(epubCss(0).contains("#FFFFFF"))
        assertFalse(epubCss(0).contains("<"))
    }

    @Test
    fun newKindsAreDetected() {
        assertEquals("cbt", kindFromName("a.CBT"))
        assertEquals("cbt", kindFromName("a.tar"))
        assertEquals("fb2", kindFromName("a.fb2"))
        assertEquals("txt", kindFromName("a.TXT"))
        assertEquals("fbz", kindFromName("Book.fb2.zip"))
        assertEquals("fbz", kindFromName("Book.FB2.ZIP"))
        assertEquals("fbz", kindFromName("Book.fbz"))
        assertEquals("cbz", kindFromName("Book.zip"))
        assertEquals("cbt", kindFromName("a.tar.gz"))
        assertEquals("cbt", kindFromName("a.CBT.GZ"))
        assertEquals("cbt", kindFromName("a.tgz"))
        assertNull(kindFromName("a.gz"))
    }

    @Test
    fun htmlIsEscaped() {
        assertEquals("&lt;a href=&quot;x&quot;&gt;&amp;&lt;/a&gt;", escapeHtml("<a href=\"x\">&</a>"))
    }

    @Test
    fun textDecodingPicksTheRightCharset() {
        assertEquals("caf\u00e9", decodeText("caf\u00e9".toByteArray(Charsets.UTF_8)))
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "ok".toByteArray(Charsets.UTF_8)
        assertEquals("ok", decodeText(bom))
        // A lone 0xE9 is not valid UTF-8, so it falls back to windows-1252.
        assertEquals("caf\u00e9", decodeText(byteArrayOf(0x63, 0x61, 0x66, 0xE9.toByte())))
        val arabic = "\u0627\u0644\u0633\u0644\u0627\u0645 \u0639\u0644\u064a\u0643\u0645 \u0648\u0631\u062d\u0645\u0629 \u0627\u0644\u0644\u0647 \u0648\u0628\u0631\u0643\u0627\u062a\u0647"
        assertEquals(arabic, decodeText(arabic.toByteArray(Charset.forName("windows-1256"))))
    }

    @Test
    fun hardWrappedTextIsJoinedAndOtherTextIsNot() {
        val l = "a".repeat(60)
        assertEquals(listOf("$l $l", "$l $l"), txtParagraphs("$l\n$l\n\n$l\n$l\n"))
        assertEquals(listOf("Hello", "World", "Foo"), txtParagraphs("Hello\r\nWorld\r\n\r\nFoo"))
        assertTrue(txtParagraphs("  \n\n").isEmpty())
    }

    @Test
    fun textIsSplitIntoChapters() {
        val text = "aaa\nbbb\nccc"
        assertEquals(1, txtChapters(text).size)
        val small = txtChapters(text, 20)
        assertEquals(3, small.size)
        assertTrue(small[0].contains("aaa") && !small[0].contains("bbb"))
        assertTrue(small[0].contains("</head>"))
    }

    @Test
    fun gzipSignatureIsDetected() {
        assertTrue(isGzipSignature(byteArrayOf(0x1F, 0x8B.toByte(), 0x08)))
        assertFalse(isGzipSignature(byteArrayOf(0x1F)))
        assertFalse(isGzipSignature(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
    }

    @Test
    fun fb2EntriesInsideZip() {
        assertTrue(isFb2Entry("book.fb2"))
        assertTrue(isFb2Entry("dir/Book.FB2"))
        assertFalse(isFb2Entry("dir/"))
        assertFalse(isFb2Entry("__MACOSX/._book.fb2"))
        assertFalse(isFb2Entry(".hidden.fb2"))
        assertFalse(isFb2Entry("cover.jpg"))
    }

    @Test
    fun titleDropsDoubleExtensions() {
        assertEquals("My Book", titleFromFileName("My_Book.fb2.zip"))
        assertEquals("Vol 1", titleFromFileName("Vol_1.tar.gz"))
        assertEquals("Vol 2", titleFromFileName("Vol_2.CBT.GZ"))
        assertEquals("Vol 3", titleFromFileName("Vol_3.cbz"))
    }

    @Test
    fun kindGroups() {
        assertEquals(0, kindGroup("cbz"))
        assertEquals(0, kindGroup("cbr"))
        assertEquals(0, kindGroup("cb7"))
        assertEquals(0, kindGroup("cbt"))
        assertEquals(1, kindGroup("pdf"))
        assertEquals(2, kindGroup("epub"))
        assertEquals(2, kindGroup("fb2"))
        assertEquals(2, kindGroup("fbz"))
        assertEquals(2, kindGroup("txt"))
    }

    @Test
    fun finishedAndPercent() {
        assertFalse(isFinished(0, 1))
        assertFalse(isFinished(0, 10))
        assertFalse(isFinished(8, 10))
        assertTrue(isFinished(9, 10))
        assertTrue(isFinished(12, 10))
        assertEquals(0, readPercent(0, 10))
        assertEquals(0, readPercent(3, 0))
        assertEquals(50, readPercent(4, 10))
        assertEquals(100, readPercent(9, 10))
        assertEquals(100, readPercent(20, 10))
    }

    @Test
    fun fileSizeText() {
        assertEquals("0 B", formatFileSize(0))
        assertEquals("512 B", formatFileSize(512))
        assertEquals("2 KB", formatFileSize(2048))
        assertEquals("5.0 MB", formatFileSize(5L * 1024 * 1024))
        assertEquals("1.50 GB", formatFileSize(1536L * 1024 * 1024))
    }

    @Test
    fun seriesGuessDropsVolumeNumbers() {
        assertEquals("One Piece", seriesGuess("One Piece 01"))
        assertEquals("One Piece", seriesGuess("One_Piece - Vol. 3".replace('_', ' ')))
        assertEquals("One Piece", seriesGuess("One Piece v03"))
        assertEquals("One Piece", seriesGuess("One Piece Vol 3"))
        assertEquals("One Piece", seriesGuess("One Piece #12"))
        assertEquals("One Piece", seriesGuess("One Piece, Volume 2"))
        assertEquals("One Piece", seriesGuess("One Piece Tome 4"))
        assertEquals("Dr. Stone", seriesGuess("Dr. Stone 05"))
        assertEquals("Naruto", seriesGuess("Naruto 1.5"))
        assertEquals("Fullmetal Alchemist", seriesGuess("Fullmetal Alchemist - 27"))
        assertEquals("My Hero Academia", seriesGuess("My Hero Academia Chapter 100"))
    }

    @Test
    fun seriesGuessIgnoresTrailingTags() {
        assertEquals("Berserk", seriesGuess("Berserk 12 (Digital)"))
        assertEquals("Berserk", seriesGuess("Berserk 13 (Digital) [Group]"))
    }

    @Test
    fun seriesGuessNeedsANameAndANumber() {
        assertNull(seriesGuess("Naruto"))
        assertNull(seriesGuess("123"))
        assertNull(seriesGuess("A 1"))
        assertNull(seriesGuess(""))
    }

    @Test
    fun autoSeriesGroupsMatchingNames() {
        val titles = listOf("One Piece 01", "One Piece 02", "Naruto 1", "Bleach")
        assertEquals(listOf("One Piece", "One Piece", null, null), autoSeries(titles, emptyList()))
    }

    @Test
    fun autoSeriesJoinsAnExistingSeriesEvenForOneBook() {
        val titles = listOf("One Piece 01", "Naruto 1", "Bleach")
        assertEquals(listOf(null, "naruto", null), autoSeries(titles, listOf("naruto")))
    }

    @Test
    fun autoSeriesIgnoresCaseAndKeepsTheFirstSpelling() {
        val titles = listOf("one piece 1", "One Piece 2")
        assertEquals(listOf("one piece", "one piece"), autoSeries(titles, emptyList()))
    }
}
