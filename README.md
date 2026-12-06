# Shelf

An offline reader for manga, comics, PDFs and books. It has no network permission.

## Supported formats
- **Comics**: CBZ, ZIP, CBR, CB7, 7Z, CBT and TAR. Reading direction (left-to-right or right-to-left) is remembered per book.
- **PDF**
- **Books**: EPUB, FB2 and TXT, with chapter navigation, text size and Light, Sepia and Dark themes.

## Features
- Add files with the + button, or open a file from another app with Shelf. Files are copied into the app, so they always open.
- Reading by swipe, or by tapping the left or right edge. Tap the centre for controls. Pinch or double-tap to zoom.
- The last page (or chapter and scroll position for books) is saved automatically.
- The screen stays on while reading. You can turn this off in the reader controls, and the choice is remembered.

## Limitations
- CBR supports RAR 4 only. RAR 5 and password-protected archives cannot be added.
- CBT must be a plain tar file, not gzip-compressed.
- FB2 must be a plain .fb2 file, not .fb2.zip.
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
