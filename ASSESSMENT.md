# Application assessment for v1.4.0

## Updates and saved positions

The main-branch workflow builds the release variant, signs it with a persistent PKCS12 key from a GitHub Actions secret, and checks its certificate against a pinned SHA-256 digest before publishing an APK. Builds from v1.3.2 and earlier used temporary debug certificates. Moving from one of those builds requires a final uninstall, which deletes its app-private data. Subsequent releases signed by this key can update the app in place.

The Android settings file shared_prefs/book_positions.xml stores local character offsets by content fingerprint and Kindle position labels and speech segments by book ID. The file is private to the installation. Reimporting the same text restores its offset. A changed edition gets a separate position. Compatible installs migrate their previously saved current-book position and adopt older Kindle bookmarks when the current library confirms the book.

## Kindle shelf and privacy

The picker builds its title and author list from Amazon's currently loaded library. It rechecks open pickers and dismisses them on navigation or when displayed titles disappear. The settings file stores book positions on this device. Accounts on the same phone that can open the same book share its local bookmark. The app stores imported text in its private files directory and processes page images using ML Kit on the device. The Licenses screen includes the SDK's metrics disclosure.

## Verification scope

CI exercises image-based reading in Chrome and persisted positions on an Android emulator before signing. Real-account Kindle navigation, Amazon position labels, and speech quality still depend on Amazon's reader and the phone's installed engine. A signed-in physical Android phone is required for the remaining end-to-end check.

The original code is MIT-licensed. The APK carries the dependency inventory and third-party notices.
