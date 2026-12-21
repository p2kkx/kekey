# Kekey

A private, offline Android keyboard for German and English. Kekey is a fork of
[HeliBoard](https://github.com/HeliBorg/HeliBoard) (based on AOSP / OpenBoard).

- No internet permission; the build fails if one gets into the manifest.
- German QWERTZ with English as a second language by default.
- Open source glide typing, no closed source library needed (HeliBoard's option to load one is kept).

## Building

Requirements: JDK 21 (Robolectric tests need it), Android SDK platform 37.0, build tools 36.0.0,
NDK 28.0.13004108.

```sh
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebugNoMinify
```

Only `arm64-v8a` is built. Five upstream tests fail without network access or by design
(`XLinkTest`, and the two tests named `...Fails`).

## License

GPL-3.0, like HeliBoard. See [LICENSE](LICENSE). Parts are Apache-2.0 (AOSP), see
[LICENSE-Apache-2.0](LICENSE-Apache-2.0); the upstream icon is CC BY-SA 4.0 (Kekey uses its own).
