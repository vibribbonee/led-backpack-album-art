# Roadmap

Finished items are removed; the worklog and git history keep them.

## Next

- The remaining hardware checks in the worklog.
- Animated covers without Last.fm Pro. Apple's free album search (`itunes.apple.com/search`, no key) gives an album page on music.apple.com, and some of those pages contain the link to a square video (`videoArtwork` → `motionDetailSquare`, an HLS playlist). Seen on 1 of 4 albums tried. Not an official interface, so it may break; keep it opt-in and ask once per album.

## Worth doing

- Safety net for a lost connection: the play command takes a fixed time (`play_fixed_time`), so the backpack might return to its normal picture by itself if the phone disappears.
- Run the tests on GitHub.
- Split the screen into pages: the panel and quick controls first, then Pictures, Music apps and Backpack.
- Show what plays on a Music Assistant server (opt-in, with its address and a token).
- Songs playing nearby, from Now Playing on Pixel phones (opt-in). It has no public interface, so this means reading that app's notification. A 2026 update broke that for other apps and a later one is said to have restored it: check on a real phone first. The cover then has to come from the online search.
- What is being cast on the same Wi-Fi (opt-in). Try first whether Android's own cast controls show up as a media session; otherwise ask the Cast devices directly (port 8009), which report the title and image links.

## The rest of LOY SPACE

Everything is drawn on the phone and sent as a picture, so these mostly need a screen each:

- Show an image, GIF or video now, without saving it
- Text, still and scrolling
- Free draw (`rt_draw` sends single strokes live)
- List, play, reorder and delete saved programs
- Power on and off, rotation, mirroring
- Clock, countdown, stopwatch and scoreboard (`ani_num`, built into the firmware)

Firmware updates are out of scope: a mistake could brick the backpack.
