# Free Book Reader

An Android reader that uses installed offline text-to-speech voices for local books and visible text from supported Kindle web pages.

## Kindle online

1. Select Kindle online, sign in on Amazon, and open a book from your library. Browsing requires a network connection.
2. Tap Read page after the page renders. When Kindle exposes no usable page text, the app scans the visible book page with bundled on-device text recognition for Latin-script languages. Speech uses an installed offline Android voice.
3. Enable Read next page automatically to continue when a visible next-page control is available. You can also turn pages in Kindle and tap Read page yourself. The app reports when it sees the same text twice. Use Stop to interrupt narration.
4. To check compatibility, try several adjacent pages in at least two books and compare what is spoken with what is shown. If the page contains no detectable text, try selecting a passage and tapping Read page again.

Amazon handles sign-in inside the web view. The app does not save narrated Kindle text to its local book library.

## Local files

Use Import file for EPUB and UTF-8 TXT on Android 8 and later. Text-based PDF files require Android 15 or later. Choose an installed offline voice, then press Play.

## Build

Open this folder in Android Studio using JDK 17 and Android SDK Platform 35. Use Gradle 8.9 and run gradle :app:assembleDebug, or download FreeBookReader-APK from a successful GitHub Actions run.
