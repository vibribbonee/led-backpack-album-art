# Make your own things for the backpack

How these LED backpacks work, how we found out, and how to send your own pictures to one. For the kind that uses LOY SPACE or LOY PLAY.

You do not need this app. Anything that can use Bluetooth Low Energy will do: a phone, a computer or an ESP32.

## Start here

[`tools/backpack.py`](../tools/backpack.py) is a single Python file that you can run, read and copy from.

```bash
pip install bleak pillow
python3 tools/backpack.py find
python3 tools/backpack.py show cat.gif
python3 tools/backpack.py text HELLO
```

Disconnect LOY SPACE and Backpack Art first, because the backpack accepts one connection at a time.

> The packets it makes are identical to the vendor app's for the same pictures, which [a test](../tools/test_backpack.py) checks. Its Bluetooth part has not been run on a real backpack yet. The Android app sends the same packets and has.

## The idea

The backpack knows nothing about songs, text or drawings. The phone draws everything and sends a finished picture. So there are only four steps:

1. Connect over Bluetooth.
2. Say hello, with the password if there is one.
3. Send a picture in small pieces.
4. Tell it to show that picture.

If you can make a 64×64 image or GIF, you can put it on the backpack.

## Connecting

| What | Value |
| --- | --- |
| Name starts with | `YS` or `TL` |
| Service | `0000fff0-0000-1000-8000-00805f9b34fb` |
| Write to | `0000fff2-…` |
| Listen on | `0000fff1-…` |

Turn on notifications before you send anything. Split each packet into pieces of at most 509 bytes, or the connection's MTU minus 3 if that is less.

## One packet, byte by byte

This sets the brightness to 6:

```
aa 55 ff ff 0a 00 02 00 c1 02 06 02 00 06 da 03
```

| Bytes | Meaning |
| --- | --- |
| `aa 55` | Every packet starts like this |
| `ff ff` | Always the same |
| `0a 00` | 10 more bytes follow. Numbers are little endian: the low byte comes first |
| `02 00` | Packet number 2. The reply repeats it, so you know what it answers |
| `c1` | Has a checksum and wants a reply |
| `02` | `02` changes something, `03` asks something |
| `06 02 00 06` | The command: tag `06` (brightness), 2 bytes long, value `00 06` |
| `da 03` | Checksum: all bytes before it added up |

Only the command part changes. It is always **tag, length, value**, and one packet can hold several. In Python, that is all there is to it:

```python
def field(tag, value):
    return bytes([tag, len(value)]) + bytes(value)   # longer values: see PROTOCOL.md

def packet(number, kind, body):
    p = b"\xAA\x55\xFF\xFF" + (len(body) + 6).to_bytes(2, "little") + number.to_bytes(2, "little") + bytes([0xC1, kind]) + body
    return p + (sum(p) & 0xFFFF).to_bytes(2, "little")

packet(2, 2, field(0x06, [0, 6]))   # the packet above
```

## Saying hello

Send this first: `0a 00 1b 00 04 00 06 00`, as a question (`03`). With a password, the first field holds its six digits: `0a 06 31 32 33 34 35 36` for 123456.

The answer holds the panel size in field `1b`. Use that instead of assuming 64×64. An answer of 14 means a password is needed, and 13 means it was wrong.

## Sending a picture

| Step | What it does |
| --- | --- |
| 1. Clear | Empties a slot and says how big the picture is |
| 2. Describe | Sets how it appears |
| 3. Data | The picture, 960 bytes per packet, each numbered |
| 4. Show | Puts the slot on the panel |

Wait for the reply to each packet before you send the next. `picture()` in the script is the whole recipe, and [PROTOCOL.md](PROTOCOL.md#sending-a-picture) lists every byte.

The data is one of two things:

- **An animation:** an ordinary GIF file of the panel's size, sent as it is.
- **A still:** a 15-byte header followed by red, green and blue for every LED, from the top left. This keeps full colour, where a GIF has at most 256.

## Two kinds of slots

| | Preview | Saved |
| --- | --- | --- |
| Slot number in the packet | 127 or 126 | 0 to 59 (programs 1 to 60) |
| Largest size | 19,200 bytes | At least 68,610 bytes |
| Kept on the backpack | No | Yes |
| Good for | Anything that changes often | Long animations, your normal picture |

These sizes were measured on one 64×64 backpack.

## Things that cost us time

- **The saved picture flashes between two previews.** Clearing the slot that is on show lets the saved program through. Use 127 and 126 in turn.
- **A preview goes away by itself.** Give it the longest time when you show it: `18 06 02 slot 00 01 ff 7f`.
- **"Bad data" (10) on the first piece** of a preview means that the picture is too large. Use fewer frames or fewer colours.
- **Asking about all 60 programs at once** drops the connection. Ask for 10 at a time.
- **No services after reconnecting.** Wait a second and look again.
- **Program numbers are one lower in packets** than in the app: program 1 is `00`.
- **Colours look washed out.** LEDs show mid-tones too bright. Darken them first: `255 * (value / 255) ** 1.6`.

## Be careful

- Look at which programs are used before you save (`backpack.py list`). Saving over one replaces it, and there is no undo.
- Write down any password you set. We know of no way to reset a forgotten one without the vendor's app.
- Stay away from firmware updates. A mistake there could break the backpack for good.
- Only connect to your own backpack.

## How we worked it out

You can repeat this for other gadgets that come with an app.

1. **Open the app.** An Android app is a zip file. LOY SPACE and LOY PLAY turned out to be web apps in an Android shell, so nearly all their logic is JavaScript in one file, `app-service.js`.
2. **Find the Bluetooth part.** Search for `fff0` and for the fixed start of a packet. From there, follow the code that builds packets and note each tag.
3. **Let the vendor's code be the teacher.** We ran only its packet encoder on a computer, gave it made-up pictures and kept the results in [`packets.txt`](../app/src/test/resources/packets.txt). Our own code has to produce the same bytes. That catches mistakes without risking a backpack.
4. **Read before you write.** On a real backpack, start with questions, such as its size and which programs are used. Then try previews, which are not kept. Save only once those work.
5. **Measure limits.** The 19,200-byte limit is in no code we read. We sent ever larger pictures and halved the gap until one packet decided between yes and no.
6. **Write down what was seen and what was only read.** [PROTOCOL.md](PROTOCOL.md) marks the difference. Several things in the code worked differently on the real thing.

To redo step 3 with your own copy of the app, follow the commands in [AGENTS.md](../AGENTS.md). Vendor code is not included here, so please do not add it.

## Ideas

Clock, weather, scoreboard, pixel art of the day, a status light for work, game stats or a bike indicator. All of them come down to drawing a 64×64 picture and sending it.

Still unknown, and good to explore: the built-in clock and scoreboard (`ani_num`), drawing live (`rt_draw`), and other panel sizes. If you find something out, add it to PROTOCOL.md and say whether you saw it or read it.
