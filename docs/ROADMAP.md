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

Everything is drawn on the phone and sent as a picture, so these mostly need a screen each:

- A visualiser that follows the music. The backpack accepts levels and draws them itself (`ani_num` type 4). Levels can come from the phone's own sound, or the microphone for songs playing nearby; a BPM alone does not say when the beat falls

Firmware updates are out of scope: a mistake could brick the backpack.
