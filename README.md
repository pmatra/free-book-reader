# Offline Reader

A native Android prototype that reads imported books with installed offline Android voices. It keeps the current book and its listening position on the device. Importing another book replaces the current book in Offline Reader.

## Build and install

Open this folder in Android Studio using JDK 17 and Android SDK Platform 35. Let Gradle sync, then connect your Android phone and select Run. You can also build the debug APK with Gradle 8.9 using gradle :app:assembleDebug.

Android 8 or newer is required. EPUB and UTF-8 TXT work on supported Android versions. PDF import needs Android 15 or newer and a PDF with selectable text.

## Bring books from Kindle

- For personal books, choose Import file and select the original EPUB, PDF, or TXT from Downloads or another folder you can browse in Files.
- For eligible Amazon purchases, tap Kindle account and Open Amazon. Sign in on Amazon, download the EPUB or PDF from Manage Your Content and Devices, then import it. The button opens Amazon US in your browser. Use your local Amazon storefront if your library lives there.
- For compatible titles available only in Kindle, open the book there and choose Aa > More > Assistive Reader.

Choose an installed offline voice and press Play. If the list is empty, install voice data under your phone's text-to-speech settings, then reopen Offline Reader. On-device playback can be checked in airplane mode.

## Build the APK on GitHub

Push this project's contents to the root of a GitHub repository with Actions enabled. The Build Android APK workflow runs on push and can also be started from the Actions tab. Open the successful run and download OfflineReader-APK under Artifacts, then extract app-debug.apk.
