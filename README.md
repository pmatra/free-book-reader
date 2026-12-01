# Free Book Reader

An Android reader that uses installed offline text-to-speech voices for local books and visible text from supported Kindle web pages.

## Kindle online

1. Select Kindle library, sign in on Amazon, and open a book from your library. Browsing requires a network connection.
2. The app discovers books as Amazon loads library tiles. Use Browse Amazon and scroll to load more titles. Tap Library to pick a discovered book by title and author. This picker uses the titles Amazon currently displays and shows the last visible Kindle page or location for each book. When reopening, the app tries to return to a matching rendered footer. If Kindle opens elsewhere, it displays the saved place for reference. Pressing Read page adopts your current position. Narration can resume from the last speech segment when the page text still matches.
3. Tap Read page after the page renders. When Kindle exposes no usable page text, the app scans the visible book page with bundled on-device text recognition for Latin-script languages. Speech uses an installed offline Android voice.
4. Enable Read next page automatically to continue when a visible next-page control is available. You can also turn pages in Kindle and tap Read page yourself. The app reports when it sees the same text twice. Use Stop to interrupt narration.
5. Tap the center of an open Kindle page to pick a different offline voice. Tap **Read page** to continue with that voice. Tap **Home** to return to the app's start screen.
6. To check compatibility, try several adjacent pages in at least two books and compare what is spoken with what is shown. If the page contains no detectable text, try selecting a passage and tapping Read page again.

Amazon handles sign-in inside the web view. The app does not save narrated Kindle text to its local book library.

## Local files

Use Import file for EPUB and UTF-8 TXT on Android 8 and later. Text-based PDF files require Android 15 or later. Choose an installed offline voice, then press Play.

## Add offline voices

1. In Android **Settings**, search for **Text-to-speech output**.
2. Tap the gear next to **Preferred engine**, then tap **Install voice data**. Download the language or accent you want.
3. Close and reopen Free Book Reader. Pick a voice under **Offline voice** on the home screen, or tap the center of an open Kindle page to choose a voice for Kindle.

For more choices, install an Android text-to-speech engine from Google Play and select it as your **Preferred engine**. The app lists its installed offline voices. [Android text-to-speech help](https://support.google.com/accessibility/android/answer/6006983?hl=en)

## Build

Open this folder in Android Studio using JDK 17 and Android SDK Platform 35. Use Gradle 8.9 and run gradle :app:assembleDebug, or download FreeBookReader-APK from a successful GitHub Actions run.

## Licensing

Original Free Book Reader code is available under the [MIT license](LICENSE). Third-party code and the bundled text recognition model have separate terms. See [third-party notices](THIRD_PARTY_NOTICES.md) or tap **Licenses** on the home screen for the build-specific list. Building the notices requires Python 3 on PATH as python3.

## Saved positions and APK updates

The app stores per-book settings in its private Android preferences file, shared_prefs/book_positions.xml. Reimport a local book to continue at its last spoken word when the voice supports word timing, or at its last speech segment. Kindle bookmarks use the book identifier, visible location, and narration segment. Clearing app storage or uninstalling removes these settings.

Version 1.4.0 starts the persistent release signing identity. Future releases use the same signing certificate. The old debug builds require a one-time reinstall to transition. The GitHub Actions signing secret ANDROID_RELEASE_SIGNER contains a base64 PKCS12 followed by a newline and its password. The signing step checks the expected certificate digest.
