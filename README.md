# Quickcut

Quickcut is an Android app for building shortcuts: small chains of actions that run with one tap, from a Home screen icon, a widget, a quick settings tile, an automation or another app. It is written in Kotlin with Jetpack Compose.

The UI is available in English and Italian.

## Features

- **Shortcuts** made of actions that pass their result to the next one: open or close apps, send messages, ask for input, copy text, show notifications, wait, repeat, conditions (if / else), HTTP requests, Android intents, travel time, lock the screen, unlock the phone and more.
- **Screen recording**: record taps, typed text and scrolls in another app and replay them (needs the accessibility service, which you turn on yourself).
- **Automations** that start a shortcut when something happens: at a given time, when you arrive at a place, plug or unplug the charger, the battery drops below a level, a Bluetooth device connects, you join or leave a Wi-Fi network, a notification arrives or an NFC tag is tapped.
- **Entry points**: Home screen icons, a widget, a quick settings tile, the share sheet, and a `quickcut://` link or broadcast so other apps can run a shortcut by name.
- **Gallery** of ready-made shortcuts to start from.
- The unlock PIN or pattern is encrypted with a key in the Android Keystore, and viewing or changing it requires your fingerprint or device credential.

## Build

Requirements: Android Studio (or JDK 17+ and the Android SDK), a device or emulator with Android 8.0 (API 26) or newer.

```bash
./gradlew :domain:test      # unit tests
./gradlew :app:installDebug # build and install the debug app
```

## Project layout

The code follows a clean architecture split into three Gradle modules:

| Module    | Kind             | Contents                                                                 |
|-----------|------------------|--------------------------------------------------------------------------|
| `domain`  | pure Kotlin      | Models, use cases and repository interfaces. No Android, no UI strings.  |
| `data`    | Android library  | Storage (DataStore), action execution, accessibility service, watchers.  |
| `app`     | Android app      | Jetpack Compose UI, view models, widget, tile, Hilt wiring.              |

Errors raised by the domain carry a message key and arguments; the `data` module turns them into text in the user's language.

## Localization

All user-facing text lives in `strings.xml` files (`values/` for English, `values-it/` for Italian), in both `app` and `data`. Do not hardcode strings in Kotlin. To add a language, add a matching `values-xx/strings.xml` to each of the two modules.

## Release build

Copy `.env.example` to `.env` (git-ignored) and fill in the keystore file, the key alias and the key password. Then:

```bash
./gradlew :app:assembleRelease
```

The signed APK is written to `app/build/outputs/apk/release/`. The same settings can come from environment variables, which take precedence over `.env`. Neither the keystore nor `.env` is part of the repository.

To create a keystore the first time:

```bash
keytool -genkeypair -keystore keystore/quickcut.jks -alias <alias> -keyalg RSA -keysize 4096 -validity 10000
```

## Download

Signed APKs are published on the [Releases](https://github.com/FunnyDevs/Quickcut/releases) page.

## Permissions

Quickcut asks only for what a given action or automation needs: location (places), notification access, accessibility, Bluetooth, NFC, and so on. Nothing is sent anywhere except the HTTP requests and intents you write yourself.
