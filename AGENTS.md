# URL Sharer — project notes

## Building
JDK 17 + Android SDK required. `./gradlew assembleDebug`.
APK: `app/build/outputs/apk/debug/app-debug.apk`.

## Seeing the UI
`./gradlew screenshots` renders the UI to PNGs in `screenshots/` (gitignored) — no device or
emulator. Read those PNGs to check UI changes. Mock browsers, URL and screen states live in
`app/src/test/java/app/urlsharer/UiScreenshotTest.java`.

## Design constraints
- Keep it tiny/fast: pure Java + platform widgets. No AndroidX, Compose, or WebView.
  The screenshot renderer's Robolectric is the only exception; it is test-only and never ships.
- No Google Play. Sideload-only.
- `compileSdk`/`targetSdk` 35, `minSdk` 26.
