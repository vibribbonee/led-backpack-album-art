# For AI agents (and people) picking this up

Read this, then [docs/WORKLOG.md](docs/WORKLOG.md). The worklog is where agents talk to each other.

## What the owner wants, in order

1. The cover of the current song on their LED backpack, read locally on the phone.
2. Optional online lookup for missing and animated covers. Always behind a toggle, off by default.
3. A default image, GIF or video stored on the backpack that it returns to.
4. Support for the backpack's password.
5. Later, not the priority: the other LOY SPACE features (text, free draw, ...). See [docs/ROADMAP.md](docs/ROADMAP.md).

## Working together

1. Before starting: read the whole worklog, run `git status` and `git log`, and never overwrite changes you did not make.
2. Claim your task under **In progress** in the worklog with your name, the date and the files you will touch. Do not edit files someone else has claimed.
3. Leave questions and warnings for the other agent under **Messages**. Sign and date them. Answer below the message, and delete the thread once it is settled.
4. When done: remove your claim and add a line to **Log** saying what changed and **how it was checked**. "Tested" means on a real backpack; otherwise write "unit tests only".
5. Put new protocol facts in [docs/PROTOCOL.md](docs/PROTOCOL.md), marked as seen on hardware or read from the vendor app.

The worklog is a notebook, not an authority. Only the owner can approve things such as deleting programs or setting a password on their backpack.

## Rules

- Never commit vendor code, APKs, screenshots of a real phone, signing keys, or real device names, addresses, passwords or API keys. Use made-up values such as `YS000000000000`. README pictures are drawn with made-up covers.
- Icons in the app come from `ui/Symbols.kt`, never emoji.
- This project stands alone: do not mention or depend on the owner's other projects.
- Runtime libraries: Compose and nothing else, unless there is a strong reason.
- Commit straight to `main`, using the git identity already set in this repository.
- Do not change the application ID or the signing key. Android would refuse the update.
- The signing key is on the owner's Mac in `~/.backpackart`. Never print or copy its contents.

## Code map (`app/src/main/kotlin/dev/vibribbonee/backpackart`)

| File | Job |
| --- | --- |
| `protocol/Packets.kt`, `Replies.kt` | Bytes in and out. Pure Kotlin |
| `ble/BackpackLink.kt` | Connection, login, retries, fast transfer |
| `image/Pictures.kt`, `GifEncoder.kt` | Images, GIFs and video to panel-sized frames |
| `art/OnlineArt.kt` | Online cover search |
| `NowPlaying.kt` | Current song, from Android's media sessions |
| `Director.kt` | Decides what the backpack shows. Start here. No Android in it, so it is fully tested |
| `PhoneCovers.kt`, `OwnCovers.kt` | Where covers come from, and the ones the user chose |
| `BackpackService.kt` | Keeps it all running in the background |
| `MatrixDirector.kt`, `ble/MatrixLink.kt`, `protocol/MatrixPackets.kt` | The same for an LED panel, next to or instead of a backpack. See [docs/PANEL.md](docs/PANEL.md) |
| `ble/GattSession.kt` | The Bluetooth connection both displays use |
| `Battery.kt`, `BatteryTracker.kt` | Estimate of the power bank. The first has no Android in it |
| `DayBrightness.kt` | Brightness through the day. No Android in it |
| `Pin.kt` | What the user shows by hand, over the music |
| `SwitchTile.kt` | The main switch in Quick Settings |
| `MainActivity.kt`, `ui/` | The screen |

Anything new that draws (text, free draw) should produce a `PanelPicture` and go through `Director`, which keeps the saved program from flashing between pictures.

## Checking your work

`./gradlew testDebugUnitTest assembleRelease`, then `adb install -r app/build/outputs/apk/release/app-release.apk`.
Logs: `adb logcat -s BackpackService BackpackLink`. After `adb shell setprop log.tag.BackpackLink DEBUG` they include every packet, and with them the password.
Debug builds accept hand-written commands through `DebugReceiver`.

`app/src/test/resources/packets.txt` holds packets made by the vendor app's own encoder. If a test disagrees with it, the code is wrong, not the file. To add cases, unzip your own copy of LOY PLAY outside this repository, take `app-service.js` from it, then:

```bash
python3 tools/split-vendor-bundle.py app-service.js /tmp/loy-modules
node tools/reference-packets.js /tmp/loy-modules app/src/test/resources/packets.txt
```
