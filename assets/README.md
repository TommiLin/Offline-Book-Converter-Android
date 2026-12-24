# Offline Book Converter for Android

Tap **+** or **Add more** to open one or more EPUB, FB2, UTF-8 TXT, MOBI, AZW, AZW3, DOCX, ODT, RTF, HTML, or PDF files. Kindle inputs must be DRM-free. PDF import works best with a text layer and can use existing bookmarks. Scans need OCR before import. Added books form a queue; the first newly added book becomes current. The book card shows the available metadata, file size, input format, contents entry count, and position in the queue. **Change** opens the loaded books list: tap a book to show its card, **Edit** to make it current and open the editor, or **×** to remove it. **Delete** is not shown on the main card.

Open **Edit** to change the title, author, output format, or contents
options for the current book. Chapter detection looks for headings in EPUBs without a
contents list. For unstructured DOCX anthologies, it can recognize repeated
story headings and bookmarked sections. If the title is missing, the
app uses the input filename without its extension. **Fix contents layout** controls the flattened in-book
contents page. **Convert N books** opens the conversion settings for the queue. If any book has individual conversion settings changed through **Edit**, you can choose to use those individual settings or choose one common setting for all books. **Save for later** lets you save the queue as one batch or keep each book as a separate job in History. The editor saves individual changes for a queue book.

The dark interface has **Convert** and **History** tabs. History shows
queued jobs in **Saved for later** and completed books under **Today**
and **Earlier**. Use **Select** to choose individual books or tap **Select all** directly above the list for batch conversion or deletion. Conversion shows elapsed time and, for batches, the number of processed books. Queued jobs keep a private copy of the source and
settings. Convert or delete them from the queue. The Wi-Fi catalog
shows completed books and imported MOBI files.

The app exports EPUB, MOBI 6 (Kindle 4), AZW3, and FB2 offline on 64-bit ARM
and x86 Android 7.0 or later. FB2 import supports text and section
titles. Illustrated FB2 content and DRM-protected books are unsupported.

## Wi-Fi sharing

Connect the phone and reader to the same Wi-Fi network. Tap **Start Wi-Fi
sharing** and enter the short address shown on the phone, such as
http://192.168.31.31:8080. Keep the app open during the download and tap
**Stop Wi-Fi sharing** when finished. While enabled, the catalog is available
to devices on the same network. Choose MOBI 6 for Kindle 4.

## About and updates

Open the information icon for the version, quick help, the full README,
author details, and the official Android repository:
https://github.com/TommiLin/Offline-Book-Converter-Android

The app checks when brought to the foreground and offers a manual check in About. A yellow information icon with a soft pulsing halo indicates an available update. Opening About stops the pulse; skipping that version restores the normal icon color. System animation preferences are respected. Choose Close, Open GitHub, or Skip this version. Skipping suppresses automatic prompts for that version; the update remains accessible from About.
Publish a stable GitHub Release with tag vX.Y.Z and attach the matching
OfflineBookConverter-Android-X.Y.Z.apk. Choose Download & install to download the APK with progress inside the app. The APK size, GitHub SHA-256, package, version and signing certificate are checked before Android opens the installation confirmation. On Android 8 and later, allow installation from Book Converter when prompted. Cancel or retry downloads in the update window. GitHub remains available as a fallback. The app does not install updates silently.

## Build

Use JDK 17 or later, Gradle 9.3.1, Android SDK 36 with Build Tools 36.0.0, and Python 3.11. Set
ANDROID_HOME to the Android SDK path and CHAQUOPY_BUILD_PYTHON to the Python
3.11 executable. Run build.ps1 on Windows to build and sign with an Android debug keystore. Its path can be supplied with -Keystore. Gradle assembleDebug produces an unsigned APK. Set BOOK_WHEELS to a local wheelhouse if using predownloaded dependencies.
Gradle downloads the Android-compatible Python runtime and conversion engine
at build time. Use the same debug or release signing key when updating an
existing installation.

## Source and licenses

The original Java code is MIT-licensed. The combined Android build incorporates
GPL-3.0 components from ebook-converter-lib 1.6.1, derived from calibre.
Source and license: https://github.com/bilec/ebook-converter-lib
Matching package source: https://pypi.org/project/ebook-converter-lib/1.6.1/#files
Android Python integration: https://github.com/chaquo/chaquopy

The download catalog shows format and size, with GitHub, README and author links. Reconvert from History opens the book editor before conversion.
