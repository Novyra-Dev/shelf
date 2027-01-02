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
- Library backup (Settings): save the library and reading progress to a JSON file, and restore them later. Book files are not included, so restore matches books by title and kind.
- Books: a fourth theme, Auto, uses the dark theme from 20:00 to 06:00 and the light theme at other times.
- Comics and PDF: choose Slide (animated page turns) or Instant in Settings.
- Shelves: make your own shelves (for example "Reading now" or "Later") from the long-press menu, and filter the library by a shelf with the chips.
- Reading stats (Settings): pages or chapters turned in the last 7 days, and the number of finished books. Stored only on the device.
- Settings: default reading direction for new comics (right to left suits manga), swapped tap zones, screen on, and the book theme.
- Bookmarks, volume-key page turning, a night filter (dimming and warm light) and rotation lock in the reader.
- Comics and PDF show two pages side by side in landscape (can be turned off).
- Add files with the + button, or open a file from another app with Shelf. Files are copied into the app, so they always open.
- Reading by swipe, or by tapping the left or right edge. Tap the centre for controls. Pinch or double-tap to zoom.
- The last page (or chapter and scroll position for books) is saved automatically.
- The screen stays on while reading. You can turn this off in the reader controls, and the choice is remembered.

## Limitations
- CBR supports RAR 4 only. RAR 5 and password-protected archives cannot be added.
- A gzip-compressed tar (CBT.GZ, TAR.GZ, TGZ) is unpacked when it is added, so it takes up roughly its full uncompressed size on the device. Other tar compression (bzip2, xz) is not supported.
- An FB2.ZIP must hold an .fb2 file. Only the first one is read.
- TXT is decoded as UTF-8, UTF-16, windows-1256 or windows-1252.
- The app is English only for now.

## Privacy
No network permission, no analytics. See [PRIVACY.md](PRIVACY.md).

## Download

[![Latest release](https://img.shields.io/github/v/release/Novyra-Dev/shelf?label=latest%20APK&logo=android&color=3DDC84)](https://github.com/Novyra-Dev/shelf/releases/latest)

- **If a release exists** (the badge above shows a version): download [`shelf.apk`](https://github.com/Novyra-Dev/shelf/releases/latest/download/shelf.apk) from the [latest release](https://github.com/Novyra-Dev/shelf/releases/latest) and open it.
- **If there is no release yet**: open the [Actions](https://github.com/Novyra-Dev/shelf/actions/workflows/build.yml) tab, open the latest successful run, and download the `shelf-apk` artifact (a zip that contains `shelf.apk`). Unzip it and open the APK.

Android may ask you to allow installing from your browser or file manager.

**Updating:** every build is signed with the same key, so a new APK installs over the old one as an update. Your data stays. Do not uninstall first. (An APK built before the key was fixed was signed with a different key. Remove that one once, then future updates install normally.)

## Build

Push to GitHub. The workflow in `.github/workflows/build.yml` installs JDK 17 and Gradle 8.9, runs the checks and unit tests, builds a signed APK, uploads it as the `shelf-apk` artifact and publishes it to the GitHub Release `v<versionName>`.

To build locally you need JDK 17, the Android SDK (platform 35) and Gradle 8.9 (there is no Gradle wrapper in the repo): `gradle :app:assembleRelease`. The APK is created in `app/build/outputs/apk/release/`.

**Signing:** the private key is not in the repository. Add these repository secrets (Settings > Secrets and variables > Actions): `KEYSTORE_B64` (the keystore as base64), `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. Use the same key in every build and never change it once people have installed the app. Without the secrets the build still works, but it is signed with a temporary debug key and no release is published.

Developer notes are in [DEVELOPERS.md](DEVELOPERS.md).

## License
MIT. See [LICENSE](LICENSE).

From Novyra.
