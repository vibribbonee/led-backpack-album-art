# LED panels (iPixel Color)

How the app drives panels that normally use iPixel Color. **Seen** means on a real 32x32 panel (type ACT1026, firmware 11.4); **reported** comes from other open projects.

- Advertises as `LED_BLE_` and eight hex digits. Takes one connection at a time. **Seen**
- Write to `0000fa02-…` in pieces of at most 509 bytes; answers arrive on `0000fa03-…`. **Seen**
- Every message starts with its length in two bytes, little-endian. Answers to pictures are `05 00`, bytes 2 and 3 of the message, and how it went: 0 refused, 1 go on, 2 no space, 3 complete.

| Message | Bytes | |
| --- | --- | --- |
| Set the clock, ask the type | `08 00 01 80 hh mm ss 00` | Byte 4 of the answer is the type, `81` is 32x32. Seen |
| Live picture | length, `00 00`, `00` or `02` for later blocks, `00 30 00 00`, then RGB pixels | Not stored. About 8 a second. Seen |
| Stored GIF | length, `03 00`, `00` or `02`, file length (4), CRC32 (4), `02`, slot, then up to 12288 bytes | Seen for slot 0 |
| Drawing on, off | `05 00 04 01 01`, `05 00 04 01 02` | Seen |
| Drawing on, keeping the screen | `05 00 04 01 03`: ignored by some panels of the same type, which then keep playing their own program over live pictures | Seen |
| Back to the stored picture | `05 00 04 01 00` | Reported |
| Brightness in percent | `05 00 04 80 level` | Seen accepted |
| Power | `05 00 07 01 on` | Seen |

Two things to know:

- Without drawing mode, a stored GIF keeps playing and paints over live pictures, which looks like flicker.
- A panel that is off loses a live picture. The app sends it before power on, so the previous one does not light up, and again after.

## Passwords

Other projects report that some panels can be locked (`08 00 04 02 01` and three pairs of digits to set, `07 00 05 02` to unlock, byte 10 of the first answer says whether it is). The panel tried here ignored setting one: no answer, and still open after reconnecting. **Seen.** So the app has no password for panels.

## To find out

Whether a GIF in slot 0 is written to flash, which would wear with every moving cover.

Useful reference: [pypixelcolor](https://github.com/lucagoc/pypixelcolor) (MIT).
