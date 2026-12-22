# Kekey

A private, offline Android keyboard for German and English. Kekey is a fork of
[HeliBoard](https://github.com/HeliBorg/HeliBoard) (based on AOSP / OpenBoard).

- No internet permission; the build fails if one gets into the manifest.
- German QWERTZ without umlaut keys (long press a, o, u, s), English as a second language. Swiping "uber" gives "über".
  A switch in the settings brings back the own keys for ü, ö and ä.
- Open source glide typing, no closed source library needed (HeliBoard's option to load one is kept).
  It learns from swiped words you delete or replace.
- Offline dictation in German and English.

## Voice input

Open the settings and choose "Voice input" (or tap the microphone key). Download the model
(Parakeet TDT 0.6b v3, 488 MB) with your browser, then import the file there.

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

## License

GPL-3.0, like HeliBoard. See [LICENSE](LICENSE). Parts are Apache-2.0 (AOSP), see
[LICENSE-Apache-2.0](LICENSE-Apache-2.0); the upstream icon is CC BY-SA 4.0 (Kekey uses its own).
