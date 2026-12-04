"""Makes omanote.ico (Windows) and omanote.icns (macOS) from omanote.png.

Run from android/desktop/packaging:  python3 make-icons.py
Needs the `vips` command for resizing. Both formats are written by hand: each just wraps PNGs.
"""
import os
import struct
import subprocess
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
SOURCE = os.path.join(HERE, "omanote.png")


def png_at(size: int, tmp: str) -> bytes:
    out = os.path.join(tmp, f"{size}.png")
    subprocess.run(["vips", "resize", SOURCE, out, str(size / 512)], check=True, capture_output=True)
    with open(out, "rb") as f:
        return f.read()


def write_ico(pngs: dict[int, bytes]) -> None:
    sizes = [16, 24, 32, 48, 64, 128, 256]
    header = struct.pack("<HHH", 0, 1, len(sizes))
    entries, data, offset = b"", b"", 6 + 16 * len(sizes)
    for size in sizes:
        png = pngs[size]
        entries += struct.pack("<BBBBHHII", size % 256, size % 256, 0, 0, 1, 32, len(png), offset)
        data += png
        offset += len(png)
    with open(os.path.join(HERE, "omanote.ico"), "wb") as f:
        f.write(header + entries + data)


def write_icns(pngs: dict[int, bytes]) -> None:
    # PNG-backed icon types: 16, 32, 64 (retina 32), 128, 256, 512, 1024 (retina 512 from 512).
    types = [(b"icp4", 16), (b"icp5", 32), (b"icp6", 64), (b"ic07", 128), (b"ic08", 256), (b"ic09", 512)]
    body = b"".join(kind + struct.pack(">I", 8 + len(pngs[size])) + pngs[size] for kind, size in types)
    with open(os.path.join(HERE, "omanote.icns"), "wb") as f:
        f.write(b"icns" + struct.pack(">I", 8 + len(body)) + body)


with tempfile.TemporaryDirectory() as tmp:
    pngs = {size: png_at(size, tmp) for size in [16, 24, 32, 48, 64, 128, 256, 512]}
    write_ico(pngs)
    write_icns(pngs)
print("wrote omanote.ico and omanote.icns")
