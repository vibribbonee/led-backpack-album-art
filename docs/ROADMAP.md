# Roadmap

Finished items are removed; the worklog and git history keep them.

## Next

- The remaining hardware checks in the worklog.
- Try casting with a real Cast device.

## Worth doing

- Several backpacks at once. Each needs its own connection, slots, saved programs and brightness; `BackpackService` and `Settings` assume one.
- Safety net for a lost connection: the play command takes a fixed time (`play_fixed_time`), so the backpack might return to its normal picture by itself if the phone disappears.
- Run the tests on GitHub.
- Two phones on the same Wi-Fi or hotspot (found with Android's network discovery, no server), so each player has their own phone: target shooting with a crosshair per player aimed by each phone's gyroscope, quick draw from across a room, and battleship with each fleet hidden on its owner's phone.
- Show what plays on a Music Assistant server (opt-in, with its address and a token).

## The rest of LOY SPACE

The owner wants this app to replace LOY SPACE and LOY PLAY completely, so this list matters.

Everything is drawn on the phone and sent as a picture, so these mostly need a screen each. From reading every page of LOY SPACE 1.2.19 and LOY PLAY 1.7.15 (December 2026); the bytes are in PROTOCOL.md.

- A visualiser that follows the music. The backpack accepts levels and draws them itself (`ani_num` type 4). Levels can come from the phone's own sound, or the microphone for songs playing nearby; a BPM alone does not say when the beat falls
- Power-on state and remote-with-screen-off (LOY PLAY "Power settings"), and screen on/off times
- Remote: pair (long-press a key), choose what each key does (a picture, a number of plays or seconds, brightness, next, screen, day/night)
- Signal wires: pair the wired box ("connect the line and press the brake"); our signs already go to programs 67–71
- Ride mode (LOY PLAY "Cycling"): speed, distance and ride time from the phone's location, with the turn signs one tap away
- Draw: mirror drawing left/right and top/bottom, flip, rectangles, a colour picker from the picture, zoom
- Make an animation frame by frame, with its speed
- Shortcuts: a few pictures one tap away (LOY PLAY "Quick")
- Combination: up to 8 zones with templates (we have picture with text below)
- Text templates with moving letters (LOY PLAY "Text animation")
- Play groups and energy saving (LOY PLAY play mode); sync play across backpacks
- Hide the backpack from Bluetooth scans

Not to copy: their account, comments, follows, chat, uploads and reports; password recovery through their server; firmware updates; formatting; voice programs (this backpack has none).

Firmware updates are out of scope: a mistake could brick the backpack.
