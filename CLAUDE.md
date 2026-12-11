# CLAUDE.md

**lotgd-android** (`cc.jagger.lotgd`) — native Kotlin/Compose Android client for Legend of the Green Dragon.

## Build & Test

- Needs JDK 17+ and Android SDK (platform 35, build-tools 35).
- `./gradlew testDebugUnitTest` — run parser unit tests.
- `./gradlew assembleDebug` — build debug APK (`app/build/outputs/apk/debug/app-debug.apk`).

## Releases & Local APK Store

- After creating a GitHub release, always publish the release APK to the local store on `bort`:
  `/opt/stacks/caddy/apps/publish-apk <path/to/release.apk>` (or `scripts/publish_releases.py --app lotgd-android` from `apps-hub` on `bort`) -> `https://apps.internal.jagger.cc/`.
- Keep signing keystores and `keystore.properties` outside the repository (never commit signing material).
