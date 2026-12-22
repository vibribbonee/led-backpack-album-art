# Bluetooth protocol

The full reference. New to this? Start with [Make your own things for the backpack](MAKE-YOUR-OWN.md).

Worked out by reading LOY SPACE 1.2.19 and LOY PLAY 1.7.15. Unless marked **seen**, a fact has not been confirmed on hardware.

## Connection

- Names start with `YS` or `TL`.
- Service `FFF0`, write to `FFF2`, notifications on `FFF1`. Ask for a large MTU; the firmware takes pieces of at most 509 bytes.
- Notifications starting with the text `AT` are not replies.
- **Seen:** right after a reconnect the list of services can be empty. Wait and ask again.
- **Seen:** clearing the preview that is on show makes the backpack fall back to its saved program. The app therefore alternates between 127 and 126; both are accepted.
- **Seen:** previews (number 127) show on the panel, and the saved programs stay listed.
- **Seen:** a preview can be at most 20 data packets (19,200 bytes) on a 64x64 backpack. With 21 the first data packet is refused with status 10. A saved program of 68,610 bytes was fine.
- There is no command to read a picture back. The vendor app sends the 20-byte keys of saved programs to its own server, which answers with the pictures. LOY SPACE also keeps a list on the phone that links each key to its picture, in a file named after the device and ending in `_program_2_64_64.json`, in its folder under `Android/data`. Other apps may not read it, but `adb` can.
- **Seen:** after a countdown or stopwatch, a full preview can be refused with status 10 while another is on show. Showing a one-colour picture first makes room, and later previews are fine again.
- **Seen:** `18 06 02 num 00 01 FF 7F` starts a saved program at once.

## Packet

All numbers are little endian.

| Offset | Size | Value |
| --- | --- | --- |
| 0 | 2 | `AA 55` |
| 2 | 2 | `FF FF` |
| 4 | 2 | Length of everything after this field |
| 6 | 2 | Sequence number, repeated in the reply |
| 8 | 1 | `C1`. Bit 7 means there is a checksum, bit 6 asks for a reply |
| 9 | 1 | `02` set, `03` get |
| 10 | n | Fields: tag, length, value |
| end | 2 | Sum of all bytes before it |

Lengths of 128 to 255 are written `81 nn`, longer ones `82 nn nn`.

Reply types: `82` and `84` carry a status byte (0 is fine), `83` carries fields, `06` is sent by the backpack on its own.
Status 13: wrong password. 14: password needed. 10: bad data. 111: not supported. 3: the vendor app ignores it.

## Commands

Program numbers are one lower on the wire than in the app.

| What | Type | Fields |
| --- | --- | --- |
| Hello and login | get | `0A len password`, `1B 00`, `04 00`, `06 00` |
| Brightness, 1 to 15 | set | `06 02 00 level` |
| Power | set | `04 02 00 on`. **Seen:** the connection stays up |
| Power-on state | set | `04 03 80 state remote`: state 0 off, 1 on, 2 as last time (LOY's order: close, open, last); remote 1 if the remote still works with the screen off. Read with `04 01 80`. LOY shows it when hello lists `power` |
| Screen times | set | `04 len count 7F periods…`, 4 bytes a period: the screen switches on and off by itself. Layout of a period not read yet |
| Bluetooth hidden | set | `34 02 00 minutes` (read `34 01 00`): hides from scans that many minutes after switching on, 0 never (LOY PLAY "delay_hide"; not tried) |
| Power model | set | `34 02 01 value` (read `34 01 01`); meaning not known |
| Remote and wire pairing | set | `34 04 04 model(2) state`: model is the remote's (43708, 43707, 43711, 43967, 44223, 44479), state 0 unpairs (LOY's unpair button); 1 and 2 are probably pair and ask, a guess. The wired signal box pairs the same way. Read with `34 03 2+type model(2)` |
| Remote keys | set | `34 len 02 model(2) count` then 4 bytes a key: index (+C0 for a long press), action, then for action 2 (play a program) the program number −1 and a byte with how it plays (+20 restart, +40 or +80 for a number of plays or of seconds, which is which not known, low 5 bits the number; 1F for always); other actions take a 2-byte parameter. LOY's actions include screen on/off, next/previous program, brightness up/down, loop on/off, voice on/off, volume, day and night mode |
| Sync | set | `25 01 on`: several backpacks play in step (LOY's "sync play"; hello lists `SYNC`) |
| Global animation | set | `38 04 flags value speed stay`: flags 1 value (0 none), 2 speed, 4 time each program stays; `38 01 00` turns it off. Not tried |
| Channel colour | set | `39 len type colours…`. Not tried |
| Sensor | set | `3E 02 type value`. Not tried |
| Rotation | get, set | `2F 00`, `2F 01 quarters`. **Seen** |
| Countdown | set | `33 05 01 00 h m s`. **Seen** |
| Stopwatch | set | `33 02 02 00`. **Seen** |
| Scoreboard | set | `33 06 03 00 red(2) blue(2)`. **Seen:** accepted |
| Music visualiser | set | `33 len 04 style levels…`, 20 to 100 levels, or `33 02 04 style+80` for the device's own microphone. The vendor's app has no screen for it. **Seen:** accepted; nobody has looked at the panel yet |
| Light | set | `33 len 05 00 style speed rgb…` with up to 8 colours, or `33 06 05 01 style rgb` for one. **Seen:** accepted, the same |
| Mirror, time | set | `3A 01 on`, `05 09 year(2) month day h m s ms(2)`. **Seen:** status 3 on a 64x64 backpack, so not supported |
| What is playing | get | `36 00`. Reply: mode, index, program numbers |
| Play | set | `36 len mode index numbers…`. Mode 0 loops the list, 1 stays on one |
| Saved programs | get | `35 n numbers…`. Reply: 21 bytes each, number and 20-byte key, blank if unused. **Seen:** ask for 10 at a time; all 60 at once got no answer and the connection dropped |
| Delete one | set | `08 02 00 number` |
| Game | set | `30 01 id`: `80` Tetris, `81` Snake, `90` live drawing. Then `30 01 key` with JavaScript key codes: `73` start, `70` pause, `26` up, `28` down, `25` left, `27` right, `64` turn (LOY's round button, "done"), `65` exit. The backpack runs the game itself. Read from LOY PLAY's encoder. Seen on hardware: Tetris starts and turns with `64`; game numbers 2 to 9 (`82`…`89`) are answered OK but show nothing, so only Tetris and Snake exist |
| Live drawing | set | After game `90`. `32 len 00 colour(4) x0(2) y0(2) x1(2) y1(2) mask`: one colour, a box and a 1-bit mask of it, row by row, highest bit first (a full 64x64 layer is 512 bytes, one packet). `32 0D 01 colour(4) x0 y0 x1 y1` fills a box. Colour is `r + g<<8 + b<<16`, little endian. Read from LOY PLAY's encoder. Seen on hardware: entering with `90` and filling boxes works, each answered in 60–115 ms |
| Set password, 6 digits | set | `37 07 01 digits` |
| Remove password | set | `37 01 02` |

Hello returns `0A` (text: id, version, …, options), `1B` (byte, width, height), `04` and `06`. Options seen in the code: `pwd`, `HS:n` (fast transfer), `MTU:n`, `SYNC`. LOY SPACE 1.2.19 also reads `remote` (shows a remote-keys page), `car_linkage` (turn/brake signal page), `CLOCK:…` (built-in clock page), `power`, `non_remote`, `non_car_linkage`, and a font version entry; `VOICE<n>` inside the version turns on voice programs. **Seen** 2026-12-20 from a Mac (CoreBluetooth, hello without a password) on the owner's 64×64 backpack: version `V2.9.1#V20`, then `server`, `tc`, a 16-digit number, `pwd`, `remote`, `car_linkage`, `HS:2`, `MTU:512`, `power` (no `CLOCK:` and no `VOICE`). `pwd` stays listed with no password set, so it means "can have one". The app shows these under the screen settings as "Firmware: …". Read from its scripts, not tried: car signals are saved programs at fixed numbers (67 turn left, 68 turn right, 69 brake, 70 hazard, 71 reverse) that the vehicle's wires switch to after pairing ("connect the line and press the brake"); remote keys play programs from 76 on (17 or 20 keys) or 87 on (9 keys), by model. A program's play time is the `1C` field (read from LOY SPACE's encoder): `1C 06 bg mode n n time time`, little-endian. Mode 0 plays it `n` times, mode 1 plays it for `n` seconds (LOY's least is 3), mode 2 (`1C 04 bg 02 time time`) plays until told. `time` is the seconds one round lasts, used to keep pictures in step; for mode 1 it equals `n`. Backpack Art sends mode 1 when the Saved page's "Each saved picture plays" is set (unit tests only). Screen times, read from LOY's encoder and decoder (not tried): `04 len count 7F` then four bytes per window, hour, minute, hour, minute, len = 2 + 4 × count; `7F` is every day of the week. LOY reads it back as power type 2 ("timed"), next to type 0 (off) and 1 (on), which are `04 02 00 00` and `04 02 00 01`. So a window is when the screen is on, and `04 02 00 01` ends the schedule. Backpack Art keeps one window on the backpack and reads it back on connecting (Backpack → Screen on at set times); the Screen switch ends it.

## Sending a picture

One packet each, in this order. `save` is 1 to keep it, 0 for a preview. Previews use number 127.

1. Clear and describe: `08 02 00 num`, `09 01 save`, `0C 01 num`, `1C …` (how long to play, see above), `0D 01 00`, `1D 09 x y w h 00`
2. Item: `09 01 save`, `0C 01 num`, `0D 01 00`, `0E 01 00`, `14 03 effect speed stay`, `11 04 00 01 00 0A`
3. Data, 960 bytes at a time: the same four target fields, then `12 07 count index 960 00`, `13 len data`
4. Show it: `18 04 02 num 00 FF`, or `18 06 02 num 00 01 time(2)` to set how long. Previews use the longest time, `FF 7F`
5. Saved programs only, optional: `35 19 num key(20) time(4)`

Data is either a GIF file as it is, or this format:

| Offset | Value |
| --- | --- |
| 0 | `YSTP01` |
| 6 | Width, height, frame count, scroll length (2 bytes each) |
| 14 | Bits per pixel: 24, or 1 to 8 with a palette following |
| 15 | Pixels, R G B, from the top left |

How LOY SPACE makes the GIF (read from its scripts): videos of at most 15 seconds, sound dropped, scaled to fit the screen keeping their shape (no crop), then one palette made from the whole clip and used with no dithering, at the clip's own frame rate. Above 300 KB it warns how long sending will take. Text pictures get gamma 1.8, other pictures 1.6. Backpack Art does the same: fit or crop, one palette per clip, no dithering, gamma 1.6, clips up to 15 s, with fewer frames a second for long ones so the file stays small.

Without `HS`, wait for each reply before the next packet. With `HS`, wait for the first reply, then keep several packets in flight and resend those that get none.

## LOY's picture library (optional, their server)

Read from LOY SPACE 1.2.19, not yet tried. Requests are form posts to `https://wxbtapp-cdn.popled.cn/<name>`. Skipping sign-in, LOY SPACE logs in as a tourist: `login` with `user` (it uses the phone's device ID; this app uses a made-up one) and `pwd` = MD5 of the same; status 202 means unknown, then `register` with the same fields. The reply's `data` has `userid` and `key`. Every later request adds `userid`, `ts` (milliseconds) and `token`: MD5 of the fields sorted by name as `name=value&`, empty ones left out, then `key=<key>`. Status 101 to 103: log in again.

- `query_material_count_groupby_tags`: `w`, `h`, `lang` (1 Chinese, 2 other), `shape` (1 round panels). Categories.
- `query_material_list`: `page_count`, `page_index`, `w`, `h`, `type`, `tags`, `sort`, `lang`. Items have `id`, `url` (the file), `name_en`, `m_name`. LOY SPACE swaps `https://lmq6store.popled.cn` for `https://store-cdn.popled.cn` in every answer.
- `query_pgm_log`: `key` = the backpack's program keys, each the 20 key bytes as lowercase hex, joined by commas (no `userid` in LOY SPACE's own call; it skips keys containing `0000000000`). Items have `key`, `url` (the picture LOY SPACE uploaded with `material_upload` when it saved the program) and `data`, the program as JSON (`program_type`: `material` for pictures and GIFs, `textpic`, …; empty means unknown). LOY SPACE adds each saved program with `pgm_log_add` (`userid`, `url`, `key`, `data`), so the keys work for anyone who has them. Read from LOY SPACE 1.2.19; Backpack Art uses it on the Saved page ("Get pictures from LOY"), not yet tried.

