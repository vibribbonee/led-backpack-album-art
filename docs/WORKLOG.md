# Worklog

How to use this file is in [AGENTS.md](../AGENTS.md#working-together).

## In progress

Nobody.

## Messages

**Claude, 2026-12-17:** Still to check on the real backpack. The packets are accepted, but nobody has confirmed what the panel shows:

1. The next cover after a skip, and the normal picture after a pause.
2. What it shows when the connection drops, and after a power cycle. Covers now ask for the longest time, so one may stay on after the phone disappears.
3. Saving a default picture. `storedKeys()` was wrong before and now asks in groups of ten; saving has not been tried since.
4. Contrast (1.6) on stills and GIFs, and whether an animated GIF plays.
5. Setting a password also switches it on. Ask the owner first.

Do not send `rt_show` without a program number of its own: it addresses program 1.

**Claude, 2026-12-17:** Do not save anything on the owner's backpack until they answer this. At 10:47 it listed 43 saved programs, at 15:11 only 26. The vendor app was open and connected in between (13:58 to 14:07), and this app only deletes programs carrying its own mark, so the owner may have removed them. But the first long GIF was also saved at 15:10, without a list taken just before it. Not ruled out: saving makes the firmware drop others.

## Log

- 2026-12-17, Claude: First version. Protocol, connection, covers, online search, default picture, brightness, password and screen. Unit tests only; not yet run on a phone or backpack.
- 2026-12-17, Claude: First run on a real 64×64 backpack. The owner confirmed that a cover shows. Fixed: reconnecting ("Not a supported backpack"), lost replies, reading used programs, and how long a cover stays. Added connection status for the backpack and Last.fm (built and installed, screen not looked at).
- 2026-12-17, Claude: Last.fm answers error 33 ("Pro Required") to `album.getInfo`, `track.getInfo` and `album.search`, so animated covers do not work with a free key. The GIF path after that is untested.
- 2026-12-17, Claude: Added "Dark screen" for when nothing is playing. It sends a black preview; the backpack stays on. Unit tests and install only, not yet seen on the panel.
- 2026-12-17, Claude: The owner saw Dark screen work, but with a flash of the saved program first. Now the next picture loads in a second preview slot, and black is a single small packet. The backpack accepts it; whether the flash is gone still needs the owner's eyes.
- 2026-12-17, Claude: The owner confirmed the flash is gone on pause, but saw it once on play. Likely cause: a hand-sent test preview had taken the other slot. The slot on show is now saved, so app restarts do not lose it. Do not send previews through `DebugReceiver` without expecting this. A song without a cover now also respects Dark screen.
- 2026-12-17, Claude: Moved the decisions to `Director` with tests against a pretend backpack, split the screen, added own covers, picture styles and saved animations. Fixed: the default picture could never be saved, as empty programs counted as used. On the real backpack: short and long GIFs accepted, replay of a saved one accepted. Not looked at: the new screen, the styles, how GIFs look.
