# Backpack Art

Android app that shows the cover of the song you are playing on an LED backpack, the kind that normally uses LOY SPACE or LOY PLAY.

> **Status: early.** The packets match the vendor app's in tests, but see [docs/WORKLOG.md](docs/WORKLOG.md) for what has been tried on a real backpack.

## What it does

- Shows the current cover from any music app, read on the phone. No account or internet needed.
- Returns to the backpack's normal picture when the music stops, or goes dark if you prefer.
- Saves your own image, GIF or short video on the backpack as that normal picture.
- Optionally looks for missing covers online (Deezer, TheAudioDB, MusicBrainz) and animated ones (Last.fm, needs an API key from a paid Last.fm Pro account since December 2026). Both are off by default.
- Sets the brightness, and sets, uses or removes the backpack's own 6-digit password.

Covers are sent as a temporary preview, so they are not meant to use up your saved programs.

## Install

You need Android 12 or newer. Build the APK (below) and install it, then:

1. Disconnect the backpack in LOY SPACE. Only one app can be connected at a time.
2. Tap **Choose backpack** and allow Nearby devices.
3. Tap **Open settings** and allow notification access. Android requires it for reading the current song; the app does not read your notifications. If the switch is greyed out, open the app's info page, then ⋮ → **Allow restricted settings**.

Turn **Show album art** off when you want to use LOY SPACE again.

## Password

LOY SPACE sends the password you choose, with your phone number, to the vendor's server so it can be recovered. This app sends it only to the backpack and stores it on your phone, so write it down. There is no known way to reset a forgotten one from this app.

## Build

```bash
./gradlew testDebugUnitTest assembleRelease
```

Needs JDK 17+ and the Android SDK. Without a signing key the release build uses your debug key.

## More

[Bluetooth protocol](docs/PROTOCOL.md) · [Roadmap](docs/ROADMAP.md) · [Working on this with an AI](AGENTS.md)

Not affiliated with the makers of LOY SPACE or the backpack. [MIT license](LICENSE). Claude assisted with development, testing and documentation.
