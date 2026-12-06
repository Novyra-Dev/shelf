# Shelf

An offline reader for manga, comics, PDFs and books. It has no network permission.

## Supported formats
- **Comics**: CBZ, ZIP, CBR, CB7, 7Z, CBT, TAR and gzip-compressed tar (CBT.GZ, TAR.GZ, TGZ). Reading direction (left-to-right or right-to-left) is remembered per book.
- **PDF**
- **Books**: EPUB, FB2, zipped FB2 (FB2.ZIP, FBZ) and TXT, with chapter navigation, text size and Light, Sepia and Dark themes.

## Features
- Series: put the volumes of one comic or book in a single series. The library shows one tile per series, and tapping it opens its volumes in order. Long-press a book and choose Add to series, or use the menu at the top right and choose Group volumes by name to group titles like "One Piece 01" and "One Piece 02" at once. Long-press a series to rename or ungroup it.
- Filter the library by type (Comics, PDF, Books) with the chips under the search box.
- Long-press a book to mark it as read or unread, see its details (type, pages or chapters, size, dates, progress), rename or delete it. Covers show the reading percentage, and a Done badge when a book is finished.
- Settings: default reading direction for new comics (right to left suits manga), swapped tap zones, screen on, and the book theme.
- Add files with the + button, or open a file from another app with Shelf. Files are copied into the app, so they always open.
- Reading by swipe, or by tapping the left or right edge. Tap the centre for controls. Pinch or double-tap to zoom.
- The last page (or chapter and scroll position for books) is saved automatically.
- The screen stays on while reading. You can turn this off in the reader controls, and the choice is remembered.

## Limitations
- CBR supports RAR 4 only. RAR 5 and password-protected archives cannot be added.
- A gzip-compressed tar opens more slowly, because a page can only be found by unpacking the archive from the start. Other tar compression (bzip2, xz) is not supported.
- An FB2.ZIP must hold an .fb2 file. Only the first one is read.
- TXT is decoded as UTF-8, UTF-16, windows-1256 or windows-1252.
- The app is English only for now.

## Privacy
No network permission, no analytics. See [PRIVACY.md](PRIVACY.md).

## Install
Download the APK from [Releases](https://github.com/Novyra-Dev/shelf/releases) and open it. If Android asks, allow installing from this source.

## Build
Push to GitHub. The workflow runs the unit tests and builds the debug APK. Developer notes are in [DEVELOPERS.md](DEVELOPERS.md).

## License
MIT. See [LICENSE](LICENSE).

From Novyra.
