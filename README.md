# Shelf

Offline reader for manga and comics (CBZ / ZIP / CBR / RAR / CB7 / 7Z / CBT / TAR), PDF files and books (EPUB, FB2, TXT). No network permission.

- Add files with the + button, or open a file from another app with Shelf. They are copied into the app so they always open.
- Reading: swipe, tap the left or right edge to turn the page, tap the centre for controls, pinch or double tap to zoom.
- Reading direction (left to right / right to left) is remembered per book (CBZ, CBR, CB7 and PDF).
- CBR uses RAR 4 only. RAR 5 and password-protected archives cannot be added.
- EPUB, FB2 and TXT: scrolling text with chapter navigation, text size and Light / Sepia / Dark themes.
- CBT is a plain tar (no gzip). FB2 must be a plain .fb2 file (not .fb2.zip). TXT is decoded as UTF-8, UTF-16, windows-1256 or windows-1252.
- The reader keeps the screen on by default. A button in the controls lets the screen sleep normally instead (remembered).
- Opening animation and a Settings screen (keep screen on, EPUB theme, About) that ends with "From Novyra".
- The last page (or chapter and scroll position for EPUB) is saved automatically.
- The whole app is English only. See [DEVELOPERS.md](DEVELOPERS.md).

Build: push to GitHub. The workflow runs the unit tests and builds the debug APK.
Optional fixed signing key: secrets KEYSTORE_B64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD.
