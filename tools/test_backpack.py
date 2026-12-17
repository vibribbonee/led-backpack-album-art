"""Checks backpack.py against the same packets as the app's tests: python3 tools/test_backpack.py"""
import pathlib
import unittest

import backpack as b

FILE = pathlib.Path(__file__).parent.parent / "app/src/test/resources/packets.txt"
KNOWN = {n: p.split(",") for n, p in (line.split(" ", 1) for line in FILE.read_text().splitlines() if line.strip())}
STILL = b.still(64, 64, bytes(v for i in range(4096) for x, y in [(i % 64, i // 64)] for v in (x * 4, y * 4, (x * 7 + y * 13) & 255)))
GIF = b"GIF89a" + bytes((i * 31 + 7) & 255 for i in range(6, 2000))


class Packets(unittest.TestCase):
    def same(self, name, number, kind, bodies):
        self.assertEqual(KNOWN[name], [b.packet(number + i, kind, x).hex() for i, x in enumerate(bodies)], name)

    def test_commands(self):
        self.same("info", 1, b.GET, [b.hello()])
        self.same("info_key", 1, b.GET, [b.hello("123456")])
        self.same("light", 2, b.SET, [b.brightness(6)])

    def test_pictures(self):
        self.same("save_static", 7, b.SET, b.picture(STILL, 11, save=True))
        self.same("save_gif", 7, b.SET, b.picture(GIF, 11, save=True))
        for name, data in ("preview_static", STILL), ("preview_gif", GIF):
            *ours, last = b.picture(data, b.PREVIEW)
            self.assertEqual(KNOWN[name][:-1], [b.packet(7 + i, b.SET, x).hex() for i, x in enumerate(ours)])
            self.assertEqual("1806027f0001ff7f", last.hex())  # longer than the vendor's, on purpose

    def test_replies_in_pieces(self):
        import asyncio

        async def run():
            bp = b.Backpack(None)
            reply = b.packet(5, 0x83, b.field(0x1B, bytes([1, 64, 0, 64, 0])) + b.field(0x35, bytes(210)))
            for i in range(0, len(reply), 20):
                bp.heard(None, reply[i:i + 20])
            return b.fields(bp.replies.get_nowait()[10:-2])
        got = asyncio.run(run())
        self.assertEqual((5, 210), (len(got[0x1B]), len(got[0x35])))


if __name__ == "__main__":
    unittest.main()
