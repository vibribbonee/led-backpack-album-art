# Roadmap

Finished items are removed; the worklog and git history keep them.

## Next

- The remaining hardware checks in the worklog.
- Try songs playing nearby with a real Now Playing notification, and casting with a real Cast device.

## Worth doing

- Several backpacks at once. Each needs its own connection, slots, saved programs and brightness; `BackpackService` and `Settings` assume one.
- Battery estimate. The backpack does not report its battery, so this has to come from brightness, how bright the pictures are, time, and what the user says about charging. The power bank may charge the phone as well, so count what the phone took in.
- Safety net for a lost connection: the play command takes a fixed time (`play_fixed_time`), so the backpack might return to its normal picture by itself if the phone disappears.
- Run the tests on GitHub.
- Show what plays on a Music Assistant server (opt-in, with its address and a token).

## The rest of LOY SPACE

The owner wants this app to replace LOY SPACE and LOY PLAY completely, so this list matters.

Everything is drawn on the phone and sent as a picture, so these mostly need a screen each:

- The built-in music visualiser and light patterns (`ani_num` types 4 and 5). Not tried
- The picture library and text effects

Firmware updates are out of scope: a mistake could brick the backpack.
