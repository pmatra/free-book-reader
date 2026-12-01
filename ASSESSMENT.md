# Application assessment for v1.3.2

Free Book Reader is suitable for device testing as a personal Android reader. Its local book mode supports EPUB, TXT and text-based PDF on supported Android versions. Kindle mode depends on the markup Amazon presents to a signed-in browser. The Chrome regression exercises two synthetic image-backed pages. Signed-in playback, page turns, position restoration and voice behavior still need testing on a physical Android device.

## Distribution findings

- The APK is debug-signed by a temporary GitHub Actions runner. Different signing certificates prevent in-place upgrades between these builds. Uninstalling the prior build clears the device-local shelf and saved positions. A stable signing identity is needed for ongoing installs that preserve data.
- Shelf metadata and reading positions are kept in one app-private preferences store on the phone. Switching Amazon accounts can leave previously discovered titles visible in the local shelf.
- Local imports keep the current book text in app-private storage. Kindle scanning uses bundled ML Kit text recognition. Google's terms describe on-device image processing and the collection of SDK performance and usage metrics. The in-app notices explain this distinction.
- The original source carries the MIT license. The distribution retains Read Aloud's MIT copyright notice, the Apache 2.0 text, published license declarations for the resolved runtime components, and notices found in the SDK archives. Amazon services, books, speech engines and Google SDK/model terms have separate rights holders.

## Verification scope

The build runs a Chrome fixture and assembles the Android debug variant. The release asset is checked for the application and upstream MIT texts, dependency inventory and embedded SDK notices. This assessment covers the reviewed source and that APK. Store submission, marketplace distribution terms and the rights to individual books require separate review for the intended distribution.
