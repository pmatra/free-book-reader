# Free Book Reader

An Android reader that uses installed offline text-to-speech voices for local books and visible text from supported Kindle web pages.

## Kindle online

1. Select Kindle online, sign in on Amazon, and open a book from your library. Browsing requires a network connection.
2. The app discovers books as Amazon loads library tiles. Scroll in Amazon to load more titles. Tap Library to pick a discovered book by title and author. This device-local shelf shows the last visible Kindle page or location for each book. When reopening, the app tries to return to a matching rendered footer. If Kindle opens elsewhere, it displays the saved place for reference. Pressing Read page adopts your current position. Narration can resume from the last speech segment when the page text still matches.
3. Tap Read page after the page renders. When Kindle exposes no usable page text, the app scans the visible book page with bundled on-device text recognition for Latin-script languages. Speech uses an installed offline Android voice.
4. Enable Read next page automatically to continue when a visible next-page control is available. You can also turn pages in Kindle and tap Read page yourself. The app reports when it sees the same text twice. Use Stop to interrupt narration.
5. To check compatibility, try several adjacent pages in at least two books and compare what is spoken with what is shown. If the page contains no detectable text, try selecting a passage and tapping Read page again.

Amazon handles sign-in inside the web view. The app does not save narrated Kindle text to its local book library.

## Local files

Use Import file for EPUB and UTF-8 TXT on Android 8 and later. Text-based PDF files require Android 15 or later. Choose an installed offline voice, then press Play.

## Build

Open this folder in Android Studio using JDK 17 and Android SDK Platform 35. Use Gradle 8.9 and run gradle :app:assembleDebug, or download FreeBookReader-APK from a successful GitHub Actions run.

## Licensing

Original Free Book Reader code is available under the [MIT license](LICENSE). Third-party code and the bundled text recognition model have separate terms. See [third-party notices](THIRD_PARTY_NOTICES.md) or tap **Licenses** on the home screen for the build-specific list. Building the notices requires Python 3 on PATH as python3.
