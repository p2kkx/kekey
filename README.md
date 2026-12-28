# Kekey

A private, offline Android keyboard for German and English. Kekey is a fork of
[HeliBoard](https://github.com/HeliBorg/HeliBoard) (based on AOSP / OpenBoard).

- No internet permission; the build fails if one gets into the manifest.
- German QWERTZ without umlaut keys (long press a, o, u, s), English as a second language. Swiping "uber" gives "über".
  A switch in the settings brings back the own keys for ü, ö and ä.
- Open source glide typing that uses the shape, turns and speed of the swipe and the previous words.
  It learns from swiped words you delete or replace. Google's closed source library can be used instead:
  "Gesture typing" in the settings has a download link and the import.
- Offline dictation in German and English.

## Voice input

Open the settings and choose "Voice input" (or tap the microphone key). Download the model
(Parakeet TDT 0.6b v3, 488 MB) with your browser, then import the file there.
The sensitivity for quiet speech can be set on the same screen.

## Building

Requirements: JDK 21 (Robolectric tests need it), Android SDK platform 37.0, build tools 36.0.0,
NDK 28.0.13004108.

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

The release build is signed if `~/Dokumente/android-dev-keys/kekey-release.properties` exists, with the entries
`storeFile`, `storePassword`, `keyAlias` and `keyPassword`.

Only `arm64-v8a` is built. Four upstream tests fail without network access or by design
(two in `XLinkTest`, and the two tests named `...Fails`).

## Dictionaries

The German and English (US) dictionaries contain word pairs counted in sentences from [Tatoeba](https://tatoeba.org)
(CC BY 2.0 FR), added with `tools/add-word-pairs.py`.

## License

GPL-3.0, like HeliBoard. See [LICENSE](LICENSE). Parts are Apache-2.0 (AOSP), see
[LICENSE-Apache-2.0](LICENSE-Apache-2.0); the upstream icon is CC BY-SA 4.0 (Kekey uses its own).
