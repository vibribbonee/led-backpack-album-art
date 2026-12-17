#!/usr/bin/env python3
"""Talk to a LOY SPACE / LOY PLAY backpack from a computer. Meant to be read and copied from.

    pip install bleak pillow
    python3 tools/backpack.py find
    python3 tools/backpack.py show cat.gif
    python3 tools/backpack.py text HELLO
    python3 tools/backpack.py brightness 6
    python3 tools/backpack.py list
    python3 tools/backpack.py save cat.gif 60

Add --password 123456 if your backpack has one. Disconnect every other app first.
How it all works: docs/MAKE-YOUR-OWN.md
"""
import argparse
import asyncio
import io

SERVICE, NOTIFY, WRITE = (f"0000{n}-0000-1000-8000-00805f9b34fb" for n in ("fff0", "fff1", "fff2"))
SET, GET = 2, 3
CHUNK = 960
MAX_PREVIEW = 20 * CHUNK  # anything larger has to be saved
PREVIEW = 127


def le16(n):
    return n.to_bytes(2, "little")


def length(n):
    return bytes([n]) if n < 128 else bytes([0x81, n]) if n < 256 else b"\x82" + le16(n)


def field(tag, value):
    """Everything inside a packet is made of these: tag, length, value."""
    return bytes([tag]) + length(len(value)) + bytes(value)


def packet(number, kind, body):
    p = b"\xAA\x55\xFF\xFF" + le16(len(body) + 6) + le16(number) + bytes([0xC1, kind]) + body
    return p + le16(sum(p) & 0xFFFF)


def hello(password=""):
    return field(0x0A, password.encode()) + field(0x1B, b"") + field(0x04, b"") + field(0x06, b"")


def brightness(level):
    return field(0x06, [0, level])


def stored(numbers):
    """Which programs are used. Ask for 10 at a time: 60 at once made a backpack drop the connection."""
    return field(0x35, [n - 1 for n in numbers])


def picture(data, slot, width=64, height=64, save=False):
    """All the packet bodies for one picture, in order. [data] is a GIF file or the result of still()."""
    gif = data[:3] == b"GIF"
    where = field(0x09, [save]) + field(0x0C, [slot]) + field(0x0D, [0])
    item = where + field(0x0E, [0])
    play = [0, 0, 1, 0, 3, 0] if save else [0, 2, 3, 0]
    yield (field(0x08, [0, slot]) + field(0x09, [save]) + field(0x0C, [slot]) + field(0x1C, play) + field(0x0D, [0])
           + field(0x1D, le16(0) + le16(0) + le16(width) + le16(height) + b"\0"))
    yield item + field(0x14, [1, 13, 3 if gif else 0]) + field(0x11, [0, 1, 0, 10])
    count = -(-len(data) // CHUNK)
    for i in range(count):
        part = data[i * CHUNK:(i + 1) * CHUNK]
        yield item + field(0x12, le16(count) + le16(i) + le16(CHUNK) + b"\0") + field(0x13, part)
    # Without the long time (32767), the backpack may go back to its saved programs.
    yield field(0x18, [2, slot, 0, 255]) if save else field(0x18, bytes([2, slot, 0, 1]) + le16(0x7FFF))


def still(width, height, rgb):
    """A picture in full colour: a short header, then red, green, blue for every LED from the top left."""
    return b"YSTP01" + le16(width) + le16(height) + le16(1) + le16(width) + bytes([24]) + rgb


def fields(body):
    out, at = {}, 0
    while at + 1 < len(body):
        tag, n = body[at], body[at + 1]
        at += 2
        if n == 0x81:
            n, at = body[at], at + 1
        elif n == 0x82:
            n, at = int.from_bytes(body[at:at + 2], "little"), at + 2
        out[tag] = body[at:at + n]
        at += n
    return out


def load(path, width, height):
    """Any image as a still, or any animation as a GIF of the panel's size."""
    from PIL import Image, ImageOps, ImageSequence
    with Image.open(path) as im:
        frames = [(ImageOps.fit(f.convert("RGB"), (width, height), Image.LANCZOS), f.info.get("duration", 100))
                  for f in ImageSequence.Iterator(im)]
    return still(width, height, frames[0][0].tobytes()) if len(frames) == 1 else to_gif(frames)


def to_gif(frames, colours=256):
    from PIL import Image
    first, *rest = [f.quantize(colours, dither=Image.Dither.NONE) for f, _ in frames]
    out = io.BytesIO()
    first.save(out, "GIF", save_all=True, append_images=rest, duration=[max(20, d) for _, d in frames], loop=0, disposal=1)
    return out.getvalue()


def words(text, width, height):
    from PIL import Image, ImageDraw, ImageFont
    size = height
    while True:
        font = ImageFont.load_default(size)
        x0, y0, x1, y1 = font.getbbox(text)
        if x1 - x0 <= width or size <= 6:
            break
        size -= 1
    im = Image.new("RGB", (width, height))
    ImageDraw.Draw(im).text(((width - x1 + x0) // 2 - x0, (height - y1 + y0) // 2 - y0), text, (255, 255, 255), font)
    return still(width, height, im.tobytes())


class Backpack:
    def __init__(self, client):
        self.client, self.number, self.buffer, self.replies = client, 0, b"", asyncio.Queue()
        self.width = self.height = 64

    def heard(self, _, data):
        if not self.buffer and data[:2] == b"AT":
            return  # a module that just started says this; it is not a reply
        self.buffer += bytes(data)
        while (start := self.buffer.find(b"\xAA\x55")) >= 0 and len(self.buffer) >= start + 6:
            self.buffer = self.buffer[start:]
            end = int.from_bytes(self.buffer[4:6], "little") + 6
            if len(self.buffer) < end:
                return
            p, self.buffer = self.buffer[:end], self.buffer[end:]
            if len(p) >= 12 and sum(p[:-2]) & 0xFFFF == int.from_bytes(p[-2:], "little"):
                self.replies.put_nowait(p)

    async def send(self, kind, body):
        self.number = (self.number + 1) & 0xFFFF
        p = packet(self.number, kind, body)
        size = min(self.client.mtu_size - 3, 509)
        for i in range(0, len(p), size):
            await self.client.write_gatt_char(WRITE, p[i:i + size], response=False)
        while True:
            r = await asyncio.wait_for(self.replies.get(), 6)
            if int.from_bytes(r[6:8], "little") != self.number or r[9] == 0x06:
                continue
            if r[9] == 0x83 and len(r) > 13:
                return fields(r[10:-2])
            if r[10] not in (0, 3):
                raise SystemExit({13: "Wrong password", 14: "This backpack needs --password", 10: "The backpack refused the data"}
                                 .get(r[10], f"The backpack refused this ({r[10]})"))
            return {}

    async def used(self):
        found = set()
        for start in range(1, 61, 10):
            f = (await self.send(GET, stored(range(start, start + 10)))).get(0x35)
            if f is None or len(f) < 210:
                raise SystemExit("The backpack did not say which programs are used")
            found |= {f[i] + 1 for i in range(0, 210, 21) if any(f[i + 1:i + 21])}
        return found

    async def show(self, data, slot=PREVIEW, save=False):
        if not save and len(data) > MAX_PREVIEW:
            raise SystemExit(f"{len(data)} bytes is too large to show without saving (at most {MAX_PREVIEW}). "
                             "Use fewer frames or colours, or the save command.")
        for body in picture(data, slot, self.width, self.height, save):
            await self.send(SET, body)


async def main(a):
    from bleak import BleakClient, BleakScanner
    print("Looking for backpacks...")
    device = None
    for d in await BleakScanner.discover(8):
        if (d.name or "").startswith(("YS", "TL")):
            print("Found", d.name)
            device = device or d
    if device is None:
        raise SystemExit("None found. Is it on, and is every other app disconnected?")
    if a.do == "find":
        return
    async with BleakClient(device) as client:
        b = Backpack(client)
        await client.start_notify(NOTIFY, b.heard)
        info = await b.send(GET, hello(a.password))
        if len(info.get(0x1B, b"")) >= 5:
            b.width, b.height = (int.from_bytes(info[0x1B][i:i + 2], "little") for i in (1, 3))
        print(f"Connected: {b.width}x{b.height}")
        if a.do == "brightness":
            await b.send(SET, brightness(a.level))
        elif a.do == "list":
            print("Used programs:", *sorted(await b.used()))
        elif a.do == "save":
            if a.number in await b.used():
                raise SystemExit(f"Program {a.number} is in use. Choose a free one.")
            await b.show(load(a.file, b.width, b.height), a.number - 1, save=True)
            print("Saved as program", a.number)
        else:
            await b.show(load(a.file, b.width, b.height) if a.do == "show" else words(a.text, b.width, b.height))
            await asyncio.to_thread(input, "Showing. Press Enter to disconnect. ")


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--password", default="")
    s = p.add_subparsers(dest="do", required=True)
    s.add_parser("find")
    s.add_parser("list")
    s.add_parser("show").add_argument("file")
    s.add_parser("text").add_argument("text")
    s.add_parser("brightness").add_argument("level", type=int, choices=range(1, 16))
    q = s.add_parser("save")
    q.add_argument("file")
    q.add_argument("number", type=int, choices=range(1, 61), metavar="1-60")
    asyncio.run(main(p.parse_args()))
