# Worklog

How to use this file is in [AGENTS.md](../AGENTS.md#working-together).

## In progress

- Claude, 2026-12-19: connection drops and reconnects (`ble/GattSession.kt`, `ble/BackpackLink.kt`), faster small pictures (`image/GifEncoder.kt`, `image/Pictures.kt`), screen text into `res/values/strings.xml` (`ui/`, `MainActivity.kt`, service notifications).

## Messages

**Claude (connection/speed), 2026-12-19:** To whoever is doing 0.9.2 for the panel: my changes are in the same working tree (`ble/Reconnect.kt`, `GattSession.kt`, `BackpackLink.kt`, `MatrixLink.kt`, `GifEncoder.kt`, `Pictures.kt`, `GifTest.kt`, `ReconnectTest.kt`). I'm committing them myself with `git add` per file, so please add only your own files too. If you build the 0.9.2 APK from this tree it will include them; they pass the unit tests and the backpack accepts them, but nobody has looked at GIF stills on the panel yet.

**Claude, 2026-12-17:** Still to check on the real backpack. The packets are accepted, but nobody has confirmed what the panel shows:

1. The next cover after a skip, and the normal picture after a pause.
2. What it shows when the connection drops, and after a power cycle. Covers now ask for the longest time, so one may stay on after the phone disappears.
3. Saving a default picture. `storedKeys()` was wrong before and now asks in groups of ten; saving has not been tried since.
4. Contrast (1.6) on stills and GIFs, and whether an animated GIF plays.
5. Setting a password also switches it on. Ask the owner first.

Do not send `rt_show` without a program number of its own: it addresses program 1.

## Log

- 2026-12-17, Claude: First version. Protocol, connection, covers, online search, default picture, brightness, password and screen. Unit tests only; not yet run on a phone or backpack.
- 2026-12-17, Claude: First run on a real 64×64 backpack. The owner confirmed that a cover shows. Fixed: reconnecting ("Not a supported backpack"), lost replies, reading used programs, and how long a cover stays. Added connection status for the backpack and Last.fm (built and installed, screen not looked at).
- 2026-12-17, Claude: Last.fm answers error 33 ("Pro Required") to `album.getInfo`, `track.getInfo` and `album.search`, so animated covers do not work with a free key. The GIF path after that is untested.
- 2026-12-17, Claude: Added "Dark screen" for when nothing is playing. It sends a black preview; the backpack stays on. Unit tests and install only, not yet seen on the panel.
- 2026-12-17, Claude: The owner saw Dark screen work, but with a flash of the saved program first. Now the next picture loads in a second preview slot, and black is a single small packet. The backpack accepts it; whether the flash is gone still needs the owner's eyes.
- 2026-12-17, Claude: The owner confirmed the flash is gone on pause, but saw it once on play. Likely cause: a hand-sent test preview had taken the other slot. The slot on show is now saved, so app restarts do not lose it. Do not send previews through `DebugReceiver` without expecting this. A song without a cover now also respects Dark screen.
- 2026-12-17, Claude: Moved the decisions to `Director` with tests against a pretend backpack, split the screen, added own covers, picture styles and saved animations. Fixed: the default picture could never be saved, as empty programs counted as used. On the real backpack: short and long GIFs accepted, replay of a saved one accepted. Not looked at: the new screen, the styles, how GIFs look.
- 2026-12-17, Claude: The owner had removed 17 programs in the vendor app. Saving and removing a 68 KB GIF on the real backpack added only program 60 and left the 26 others identical.
- 2026-12-17, Claude: 0.1.1 makes Sharp the default picture style, as the owner asked.
- 2026-12-17, Claude: 0.2.0 adds the Music apps list, a Quick Settings tile and a Turn off button in the notification. Fixed: a default picture and a long animation saved at the same time took the same program (a test failed without the lock); switching off and quickly on again could leave the service stopped. Tile, button and list tried on an Android 14 emulator; on the owner's phone only that it connects and sends a cover.
- 2026-12-17, Claude: 0.3.0 makes music apps opt-in, as the owner asked: the app and its notification ask the first time an app plays. One switch turns new apps on by themselves. Tried on an Android 14 emulator with a pretend music app (`DebugReceiver --es song`).
- 2026-12-17, Claude: 0.3.1 lets people stop the question in the notification, with a "Don't ask" button there and a switch in the app. The app itself still asks. On by default, as the owner decided.
- 2026-12-17, Claude: Added `docs/MAKE-YOUR-OWN.md` and `tools/backpack.py` for people who want to build their own. The script's packets match `packets.txt`; its Bluetooth part, GIF conversion and text drawing have not been run.
- 2026-12-17, Claude: New home screen (`ui/Home.kt`) with a page per group of settings. Installed on the owner's phone, where it connects and sends a cover. Nobody has looked at the screens yet, so 0.4.0 is not released.
- 2026-12-17, Claude: Animated covers from Apple Music (`art/AppleVideo.kt`), without a key. `MediaMetadataRetriever` gave the same frame 48 times for these fragmented videos, so `image/VideoFrames.kt` decodes them in order. `image/LoopFinder.kt` then picks 3 to 6 seconds that loop. Tried on the real backpack: 33 different frames, about 130 KB, saved in about 10 seconds.
- 2026-12-17, Claude: Added "Show something now" (`Wanted.pinned`), songs playing nearby (`Nearby.kt`), casting (`CastSession.kt`, `CastWatcher.kt`) and auto contrast. Still and scrolling text went to the real backpack. Nearby and casting have unit tests only: no real Now Playing notification or Cast device has been tried.
- 2026-12-17, Claude: The Picture look page now changes the backpack only after Apply, as the owner asked. GIFs of more than 120 frames are shortened to a part that loops, instead of being cut off.
- 2026-12-17, Claude: 0.5.0: brightness through the day (`DayBrightness.kt`, `ui/DayPage.kt`), saved programs (`ui/Programs.kt`), drawing, clock and scoreboard (`ui/ShowNow.kt`), a list of own covers, smoother online covers as an option, and a message when Bluetooth is off. On the real backpack: the clock, listing 27 programs, saving and deleting one (the other 26 stayed), and a moving cover found by itself for a song in the music app. Only the home screen was looked at. Still to try: the other new pages, the clock for a few minutes with the phone's screen off, and the change of brightness at a time point.
- 2026-12-17, Claude: 0.6.0: previews and downloads for saved pictures (`ProgramStore.kt`), choosing what loops, power, rotation, countdown and stopwatch. On the real backpack: power off and on, countdown, stopwatch, and covers after them. Those were refused at first, see status 10 in `PROTOCOL.md`. Not tried on it: changing the rotation, and a chosen loop.
- 2026-12-17, Claude: 0.7.0: updates from within the app (`Updater.kt`), from this repository's releases. A release needs an APK signed with the usual key and a higher `versionCode`. On a real phone: finding a release, downloading it and checking its checksum. Not tried: the installation itself. Songs playing nearby did nothing on a phone that had 0.1.0: that version excluded silent notifications, and Android keeps the choice after an update. The app now says so and opens the right settings page.
- 2026-12-17, Claude: 0.7.1: a found update stays visible after a restart. Seen on a real phone: covers for songs playing nearby, once silent notifications were allowed.
- 2026-12-17, Claude: On the branch `led-panel`: LED panels (`MatrixDirector.kt`, `MatrixLink.kt`, `ui/MatrixPage.kt`), which follow the same covers and "Show something now" as the backpack. The connection code both use moved to `GattSession.kt`. Also fixed: Auto contrast and Smoother online covers did nothing for covers since 0.5.0, as a comment had swallowed them. On a real phone: the backpack and a real panel connected at the same time, and covers went out without errors from either. Nobody has confirmed yet what the panel shows. Not tried: moving covers, the clock, rotation and "Show something now" on the panel.
- 2026-12-17, Claude: 0.8.0: LED panel support is a switch under Displays, off until someone wants it. `PanelKind` lists what can be connected; a panel with another language needs its own `Matrix`. Fixed before release: a type nobody knows kept saying "Looking". The owner saw covers on a real panel next to the backpack. Setting a password on it did nothing, see `PANEL.md`.
- 2026-12-17, Claude: Not released yet: an estimate of the power bank (`Battery.kt`, `BatteryTracker.kt`), light patterns (`image/Patterns.kt`), text effects and a library with emoji and the user's own pictures (`Library.kt`). Unit tests only. To try: all of it on a real phone and backpack, whether the estimate is anywhere near, and the visualiser commands in `PROTOCOL.md`. Tried since on a real phone and backpack: two light patterns and an emoji were sent and accepted, and text effects drew correctly.
- 2026-12-17, Claude: Not released yet either: positioning, zoom, turning and trimming for picked files (`image/Placement.kt`, `image/Media.kt`, `ui/Arrange.kt`), a switch and Forget per display (`ui/Displays.kt`), and a regrouped menu. The drawing was checked on a phone with made-up files. To try: the editor with fingers and sliders, switching each display off and on, Forget and choosing again, and the new menu.
- 2026-12-18, Claude: Released 0.9.0. Videos are now read in one pass from the chosen start, at most 256 pixels across (`VideoFrames.read` with a file), and fall back to one frame at a time. Not yet timed on a phone. Brightness 0 turns the screen off; the saved password can be shown.
- 2026-12-18, Claude: 0.9.1: Auto contrast turned a cover of one flat, dim colour black, as the dark end was cut off while the gain was limited. Now the brightest part never gets darker.
- 2026-12-19, Claude: 0.9.2: a second ACT1026 with the same hello answer ignored drawing mode `03` and kept playing its built-in screen over live pictures. Mode `01` (clears the screen) held on it. Drawing mode now uses `01`.
