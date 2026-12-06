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

- `Util.kt`: pure helpers (natural sort, file name and kind detection, sample size). Covered by unit tests.
- `Books.kt`: `Book` model, `BookStore` (SharedPreferences JSON, imports files into app storage), `CbzSource`, `RarSource` (CBR, junrar, RAR 4 only), `SevenZSource` (CB7, commons-compress and xz), `TarSource` (CBT, walks the tar headers for every page) and `PdfSource` page readers, `PageLoader` (memory cache).
- `Library.kt`: library grid, search, sort and the rename or delete dialogs.
- `Reader.kt`: pager, zoom and pan, tap zones, controls overlay for CBZ and PDF, plus the shared immersive mode.
- `Epub.kt`: EPUB parsing (container.xml, OPF manifest and spine) and `EpubSource`.
- `EpubReader.kt`: reader for every `ChapterSource` (EPUB, FB2, TXT). One `WebView` shows one chapter at a time.
- `TextBooks.kt`: `MemoryBookSource` (HTML chapters and images kept in memory), the FB2 parser (`openFb2`) and `openTxt`. TXT decoding and paragraph splitting are pure helpers in `Util.kt`.
- `Settings.kt` and `Splash.kt`: the Settings screen and the opening animation.

## EPUB design

- A book is a list of chapters (the spine). `Book.last` is the chapter index and `Book.pos` is the scroll position (0 to 1) inside it.
- Chapters are loaded from the fake origin `https://epub.local/...` and served from the zip in `shouldInterceptRequest`. Any other host gets a 403, so a book can never load anything from the network.
- JavaScript is off and file access is off. Book content is treated as untrusted.
- Theme and layout CSS is injected before `</head>` (`injectEpubStyle`). Text size uses `WebSettings.textZoom`.
- Links to other chapters switch chapter. External links are ignored. Anchors in another chapter are not followed yet.
- FB2 and TXT books are turned into HTML chapters (`c/N.html`) and images (`img/<id>`) held in memory, and use the same WebView path. Files over 40 MB are refused.
- Not supported yet: MOBI, `.fb2.zip`, gzip tar, DRM-protected books, fixed-layout EPUBs, page turning (it scrolls), search inside the book.
- `MainActivity.kt`: theme and the top level navigation between library and reader.

## Build

CI installs Gradle 8.9 (there is no Gradle wrapper in the repo). It runs the unit tests, builds the debug APK and checks that the APK has no `INTERNET` permission.

## Speed notes

- Progress is saved a moment after the last page turn (`BookStore.saveLater`) and always when the app goes to the background (`flush`). Everything else is saved at once.
- Pages are decoded from the archive once (`decodeBytes`), at most two at a time, and never larger than 16 million pixels so they can always be drawn.
- Neighbouring pages are prefetched 200 ms after a page change, so fast swipes do not decode pages nobody looks at.
- CI also builds a release APK (R8). It is much faster than the debug APK. If that step fails the debug APK is still delivered.
