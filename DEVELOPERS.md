# Notes for developers

## Language policy: English only

The entire app is English. This is a deliberate decision, not a missing feature.

- **UI text** is English only. Every user-visible string lives in `app/src/main/res/values/strings.xml`. Do not hardcode text in Kotlin.
- **Code** is English only: identifiers, comments, KDoc, log messages, test names, commit messages and docs.
- **No translations.** Do not add `values-xx/` folders (for example `values-ar`). The CI build fails if one exists.
- **No non-English characters in source files** under `app/src`. The CI build checks this too.
- The manifest keeps `android:supportsRtl="false"`, so the layout is always left to right. The only right-to-left behaviour is the per-book reading direction for manga, which is a reader setting and not a UI language.
- Book titles come from file names and may be in any language. That is user content and is displayed as is.

If this policy ever changes, update this file, the CI check in `.github/workflows/build.yml`, and the manifest together.

## Project layout

- `Util.kt`: pure helpers (natural sort, file name and kind detection, sample size, `kindGroup`, `isFinished`, `readPercent`, `formatFileSize`, `seriesGuess` and `autoSeries`). Covered by unit tests.
- `Books.kt`: `Book` model (with `series`, the series name, empty for a book on its own), `BookStore` (SharedPreferences JSON, imports files into app storage), `CbzSource`, `RarSource` (CBR, junrar, RAR 4 only), `SevenZSource` (CB7, commons-compress and xz), `TarSource` (CBT, plain or gzip tar, walks the tar headers for every page) and `PdfSource` page readers, `PageLoader` (memory cache).
- `Library.kt`: library grid, search, type filter chips, series tiles and the series screen, sort, the long-press menu (mark read or unread, details, rename, delete) and the progress badges.
- `Reader.kt`: pager, zoom and pan, tap zones, controls overlay for CBZ and PDF, plus the shared immersive mode.
- `Epub.kt`: EPUB parsing (container.xml, OPF manifest and spine) and `EpubSource`.
- `EpubReader.kt`: reader for every `ChapterSource` (EPUB, FB2, TXT). One `WebView` shows one chapter at a time.
- `TextBooks.kt`: `MemoryBookSource` (HTML chapters and images kept in memory), the FB2 parser (`openFb2`, and `openFbz` for FB2.ZIP) and `openTxt`. TXT decoding and paragraph splitting are pure helpers in `Util.kt`.
- `Settings.kt` and `Splash.kt`: the Settings screen and the opening animation.

## Library and reader settings

- `BookStore.defaultRtl` is the reading direction given to a new comic when it is imported. Existing books keep their own direction. PDF and book kinds ignore it.
- `BookStore.swapTaps` swaps the left and right tap zones of the comic and PDF reader. It is read once when a book opens.
- "Read" is not stored separately: `isFinished(last, pages)` is true on the last page or chapter, and "Mark as unread" sets `last` and `pos` back to 0. The filter chips only show groups that have books, and a group whose books are all deleted falls back to All.

## Series

- A series is only a name stored on each book (`Book.series`). There is no separate series record, so renaming a series changes the name on all its books, and a series with no books left disappears by itself.
- The library builds one `Tile` per standalone book and one per series name. A series tile uses the first volume in natural title order as its cover, and sorts by the newest `opened` or `added` of its volumes. Volumes inside a series are sorted by natural title order, so "Vol 2" comes before "Vol 10".
- The open series is kept in `ShelfApp` (not in the library screen), so it is still open when the reader is closed.
- `seriesGuess` drops a trailing volume number (and tags such as "(Digital)") from a title. `autoSeries` uses it: a book joins an existing series with the same name (ignoring case), or a new series when two or more books give the same name. It is a guess from file names only, so a title like "Catch-22" would be read as "Catch". Grouping is never done without a tap.

## EPUB design

- A book is a list of chapters (the spine). `Book.last` is the chapter index and `Book.pos` is the scroll position (0 to 1) inside it.
- Chapters are loaded from the fake origin `https://epub.local/...` and served from the zip in `shouldInterceptRequest`. Any other host gets a 403, so a book can never load anything from the network.
- JavaScript is off and file access is off. Book content is treated as untrusted.
- Theme and layout CSS is injected before `</head>` (`injectEpubStyle`). Text size uses `WebSettings.textZoom`.
- Links to other chapters switch chapter. External links are ignored. Anchors in another chapter are not followed yet.
- FB2, FB2.ZIP and TXT books are turned into HTML chapters (`c/N.html`) and images (`img/<id>`) held in memory, and use the same WebView path. Files over 40 MB are refused (for FB2.ZIP the limit applies to the unpacked .fb2).
- Gzip tar is detected by its signature (`isGzipSignature`), not by the extension. `kindFromName` maps `.tar.gz`, `.cbt.gz` and `.tgz` to kind `cbt`, and `.fb2.zip` and `.fbz` to kind `fbz`. It checks the double extensions before the last one, so `book.fb2.zip` is not taken for a comic zip.
- Not supported yet: MOBI, bzip2 or xz tar, DRM-protected books, fixed-layout EPUBs, page turning (it scrolls), search inside the book.
- `MainActivity.kt`: theme and the top level navigation between library and reader.

## Build

CI installs Gradle 8.9 (there is no Gradle wrapper in the repo). It runs the English-only check and the unit tests, builds the debug and release APKs, checks that the APK has no `INTERNET` permission, then publishes the release APK (or the debug APK if release fails) to the GitHub Release `v<versionName>`.

Builds are signed with the key from the secrets `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`, so new APKs install over old ones. Without them the debug key is used and nothing is published. Never change the key after people installed the app.

## Speed notes

- Progress is saved a moment after the last page turn (`BookStore.saveLater`) and always when the app goes to the background (`flush`). Everything else is saved at once.
- Pages are decoded from the archive once (`decodeBytes`), at most two at a time, and never larger than 16 million pixels so they can always be drawn.
- Neighbouring pages are prefetched 200 ms after a page change, so fast swipes do not decode pages nobody looks at.
- CI also builds a release APK (R8). It is much faster than the debug APK. If that step fails the debug APK is published instead.

## Library backup

- `BookStore.backupJson` writes `{"format":"shelf-backup","version":1,"books":[...]}`: title, kind, pages, last, pos, rtl, added, opened and series. The book files are not included.
- `BookStore.restoreJson` updates only books already in the library, matched by title and kind. It never adds or deletes books. Keep the `format` and `version` fields if the shape changes.
- The Settings screen uses the system file picker (`CreateDocument` and `OpenDocument`), so the app still needs no storage or network permission.
- A gzip tar (CBT.GZ, TAR.GZ, TGZ) is unpacked to a plain tar once, in `importBook` (`unpackGzipTar`), so `TarSource` reads it quickly. Existing gzip books imported before this change still open the old, slower way. `openTar` still handles gzip so they keep working.

## Reading options

- `epubPalette(theme, hour)` resolves theme 3 (Auto) to dark between 20:00 and 06:00 local time. The hour is a parameter so it can be tested.
- `BookStore.pageTurn`: 0 = animated slide, 1 = instant. Used by the comic and PDF tap handler in `ReaderContent`.

## Stats and shelves

- `BookStore.recordProgress(before, after)` adds forward progress to today's count (local day, kept 90 days). It is called from the reader's progress callback in `MainActivity`. Mark as read or unread does not count.
- `BookStore.unitsLastWeek()` sums the last seven days. Finished books are counted live with `isFinished`, not stored.
- Shelves are kept in preferences as `{name: [bookIds]}`, not on `Book`, so the `Book` data and backup format are unchanged. Removing a book leaves its id in a shelf; it is ignored when the shelf is shown.

