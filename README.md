<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/logo-dark.svg">
    <img src="docs/logo.svg" alt="Memorebble" width="320">
  </picture>
</p>

<p align="center">
  <a href="https://github.com/memorebble/updater/releases"><img src="https://img.shields.io/github/v/release/memorebble/updater?include_prereleases&label=app&color=00AAFF" alt="Newest app version"></a>
  <a href="https://github.com/memorebble/memorebble-os/releases"><img src="https://img.shields.io/github/v/release/memorebble/memorebble-os?include_prereleases&label=firmware&color=00AAFF" alt="Newest firmware"></a>
  <a href="https://github.com/memorebble/updater/actions/workflows/release.yml"><img src="https://github.com/memorebble/updater/actions/workflows/release.yml/badge.svg" alt="Release build"></a>
  <a href="#install"><img src="https://img.shields.io/badge/Android-8%2B-3DDC84?logo=android&logoColor=white" alt="Android 8 or later"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/memorebble/updater" alt="Licence"></a>
  <a href="https://memorebble.github.io/privacy.html"><img src="https://img.shields.io/badge/ads%20and%20tracking-none-brightgreen" alt="No ads or tracking"></a>
</p>

<p align="center">
  The Android app: try Memorebble on your phone, and get told about new firmware for the Pebble Time 2.
</p>

<p align="center">
  <a href="https://github.com/memorebble/updater/releases/latest/download/memorebble.apk"><img src="docs/download.svg" alt="Download from GitHub" height="64"></a>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screens/cards-dark.webp">
    <img src="docs/screens/cards-light.webp" alt="The home screen: your watch, the app cards on a live watch, and an update" width="250">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screens/timeline-dark.webp">
    <img src="docs/screens/timeline-light.webp" alt="The timeline on the live watch" width="250">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screens/pebbleos-dark.webp">
    <img src="docs/screens/pebbleos-light.webp" alt="PebbleOS on the live watch, to compare" width="250">
  </picture>
</p>

This is an unofficial project. It isn't connected with Pebble or Core Devices.

## Resources

### Getting Started

- ⬇️ [Download the app](https://github.com/memorebble/updater/releases/latest/download/memorebble.apk)
- 🌐 [Website](https://memorebble.github.io/memorebble-os/)
- 🔒 [Privacy policy](https://memorebble.github.io/privacy.html)

### Code and Development

- ⌚ [Memorebble firmware](https://github.com/memorebble/memorebble-os)
- 🧪 [The emulator of the live watch](emulator/README.md)

### Support

- 🐛 [Issue tracker](https://github.com/memorebble/updater/issues)
- ✉️ [memorebble@gmail.com](mailto:memorebble@gmail.com)

## What it does

- **Live watch:** try PebbleOS and Memorebble on your phone, on an emulated watch.
- **Your watch:** it shows the name of the connected watch and the version on it. The Pebble app
  shares this with other apps, so it needs no permission.
- **New versions:** it checks once a day and tells you. It never downloads or installs anything by
  itself.
- **Checked installs:** before a file opens, the app checks that it is complete and unchanged, and
  that the only connected watch can run it. The Pebble app then does the installing.
- **Way back:** once Memorebble is on your watch, **Go back to PebbleOS** gets the official firmware
  from [PebbleOS](https://github.com/coredevices/PebbleOS/releases) and checks it the same way.
- **App updates:** when there is a newer version of the app, **Update** appears at the top. After a
  tap, the app downloads and checks it, and Android asks before it installs.

It has no accounts, ads or tracking. See the [privacy policy](https://memorebble.github.io/privacy.html).

## Install

**[Download the app](https://github.com/memorebble/updater/releases/latest/download/memorebble.apk)** and open it on your
phone. It needs Android 8 or later.

It's also on the [website](https://memorebble.github.io/memorebble-os/) and under
[Releases](https://github.com/memorebble/updater/releases). It isn't in any app store.

## Build

You need JDK 21 and the Android SDK.

    ./gradlew testDebugUnitTest lintDebug assembleDebug

The live watch runs QEMU with the real firmware. The [emulator](emulator/README.md) folder has the
changes, the build scripts and how to update it.

## Release the app

Raise `versionCode` and `versionName` in [build.gradle.kts](app/build.gradle.kts) and describe the
changes in [release-notes.md](.github/release-notes.md). When that is pushed to `main`, GitHub tests,
builds, signs and publishes the app. A push that keeps the version is only tested. It needs the
repository secrets `SIGNING_KEY`, the key file in base64, and `SIGNING_PASSWORD`.

The texts and pictures for app stores are in [fastlane](fastlane/metadata/android/en-US). Add the
changes there too, in a file named after the `versionCode`.

F-Droid builds the app itself and doesn't accept ready-made programs. Without `app/src/main/jniLibs`
and `app/src/main/assets/watch`, the app shows recordings instead of the live watch.

## Publish a firmware release

The app reads the releases of [memorebble/memorebble-os](https://github.com/memorebble/memorebble-os/releases).
It shows one only if:

- the tag looks like `v4.48.5-mrl.15`, and the firmware was built with that tag,
- it has exactly one file named like `memorebble_v4.48.5-mrl.15_pvt_both_slots.pbz`.

The app offers a pre-release only to people who turned on **Show test versions**.

## Licences

The app is under the [Apache License 2.0](LICENSE), like PebbleOS. The one exception is the clock on
the Watchfaces card of the live watch: it is original artwork of Pebble firmware 3.x, which the
licence may not cover. The font is Space Grotesk, under the SIL Open Font License. The colours of
the live watch are from pebble-tool, under the MIT License. The emulator is a separate program,
QEMU, under the GNU General Public License, version 2. See [licenses](app/src/main/assets/licenses).
