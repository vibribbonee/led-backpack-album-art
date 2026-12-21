# Backpack Art

Shows the cover of the song you're playing on your LED backpack. Games, text, drawings and light effects too.

![A backpack showing a cover, and the app's Play and Make tabs](docs/app.jpg)

Works with backpacks that normally use LOY SPACE or LOY PLAY, and with LED panels that use iPixel Color. No account needed.

## Install

You need Android 12 or newer. Install the APK from the [latest release](https://github.com/vibribbonee/led-backpack-album-art/releases/latest), then:

1. Disconnect the backpack in LOY SPACE. Only one app can be connected at a time.
2. Tap **Choose a backpack** and allow Nearby devices.
3. Tap **Open settings** and allow notification access. Android needs this to share the current song.

Switch greyed out? Open the app's info page, then **⋮ → Allow restricted settings**.

New versions show up in the app: tap **Update**.

## What you can do

- **Now:** covers from the music apps you choose. When the music stops, the backpack's own picture comes back.
- **Play:** over 40 games, alone, on one phone, or with friends on their own phones.
- **Make:** pictures, GIFs, text, drawings, clocks, QR codes, bike signs and live light effects.
- **Settings:** brightness through the day, a password, notification flashes and more.

[Everything it can do](docs/FEATURES.md)

## Good to know

- **Privacy:** covers are read on your phone. Online covers and picture search are off until you turn them on.
- **Updates:** the app asks GitHub for a new version at most twice a day. Turn this off under **About and updates**.
- **Password:** if you set one, write it down. The app only sends it to the backpack and can't reset it.
- **Storage:** covers don't use up your saved pictures. Long animations share up to 8 free places.

## Build

```bash
./gradlew testDebugUnitTest assembleRelease
```

Needs JDK 17+ and the Android SDK.

[Send your own pictures from a script](docs/MAKE-YOUR-OWN.md) · [Bluetooth protocol](docs/PROTOCOL.md) · [LED panels](docs/PANEL.md) · [Roadmap](docs/ROADMAP.md) · [What's been tested](docs/WORKLOG.md)

Not affiliated with the makers of LOY SPACE or the backpack. [MIT license](LICENSE). Claude helped with development.
