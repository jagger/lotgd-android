# lotgd-android

Android client for [Legend of the Green Dragon](https://en.wikipedia.org/wiki/Legend_of_the_Green_Dragon),
a native Kotlin/Compose port of [lotgdcli](https://github.com/jagger/lotgdcli). It logs in to a LoTGD
2.0.x server (you enter its URL on the login screen), parses each page of the jade skin into colored text,
nav buttons, forms and the character panel, and lets you play by tapping.

- `Parser.kt` — port of `lotgd/parser.py` (Jsoup): body text, navs, forms, stats, shop notes, mail count
- `Client.kt` — port of `lotgd/client.py` (OkHttp): cookie session, https-only redirects
- `Store.kt` — saved characters, encrypted with the Android Keystore
- `MainActivity.kt` — login screen and game screen (Compose)

## Build

Needs JDK 17+ and the Android SDK (platform 35, build-tools 35).

```sh
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # parser tests against saved server pages
```

## Status

First version: core play loop (login, pages, navs, forms, stats, mail). `Farm.kt` ports `lotgd_farm` (forest loop, shown as a card on the forest menu; graveyard torments too). The farm dialog sets every option (search mode, gem fairy and gems to keep, heal %, special-ability %, gold kept for heals, bank threshold) and remembers them; gold kept and bank threshold default to auto, from the heal price ln(level) × (missing HP + 10). Not yet ported: in-game logout on "Log out".
