"""Desktop and shared logo rasters from the new logo.svg: PNGs, ICO and ICNS laid out like upstream's."""

import struct
import subprocess
from pathlib import Path

from vectors import logo_svg

RES = "desktopApp/src/desktopMain/resources"
# ICNS chunk types holding PNGs, and the two small sizes stored as packed ARGB.
PNG_SIZES = {
    b"ic11": 32, b"ic12": 64, b"ic07": 128, b"ic13": 256, b"ic08": 256, b"ic14": 512, b"ic09": 512, b"ic10": 1024
}
ARGB_SIZES = {b"ic04": 16, b"ic05": 32}


def png(svg, size):
    return subprocess.run(
        ["rsvg-convert", "-w", str(size), "-h", str(size), str(svg)], check=True, capture_output=True
    ).stdout


def ico(svg, work):
    """Bitmap frames up to 48 px and a PNG frame at 256 px, like upstream's."""
    frames = []
    for size in (16, 32, 48, 256):
        frame = work / f"ico_{size}.png"
        frame.write_bytes(png(svg, size))
        frames.append(str(frame))
    bitmaps = subprocess.run(["magick", *frames[:3], "ico:-"], check=True, capture_output=True).stdout
    entries = []
    for i in range(3):
        header = bitmaps[6 + 16 * i : 22 + 16 * i]
        w, h, colours, reserved, planes, bpp, size, offset = struct.unpack("<BBBBHHII", header)
        entries.append(((w, h, colours, reserved, planes, bpp), bitmaps[offset : offset + size]))
    entries.append(((0, 0, 0, 0, 1, 32), Path(frames[3]).read_bytes()))
    offset = 6 + 16 * len(entries)
    directory, images = b"", b""
    for fields, data in entries:
        directory += struct.pack("<BBBBHHII", *fields, len(data), offset + len(images))
        images += data
    return struct.pack("<HHH", 0, 1, len(entries)) + directory + images


def rle(channel: bytes) -> bytes:
    """Apple's icns channel packing: runs of 3-130 equal bytes as 0x80+n-3, literals of 1-128 bytes as n-1."""
    out = bytearray()
    literal = bytearray()

    def flush():
        while literal:
            chunk = literal[:128]
            out.append(len(chunk) - 1)
            out.extend(chunk)
            del literal[:128]

    i = 0
    while i < len(channel):
        run = 1
        while i + run < len(channel) and run < 130 and channel[i + run] == channel[i]:
            run += 1
        if run >= 3:
            flush()
            out.append(0x80 + run - 3)
            out.append(channel[i])
        else:
            literal.extend(channel[i : i + run])
        i += run
    flush()
    return bytes(out)


def unrle(data: bytes, length: int):
    out = bytearray()
    i = 0
    while len(out) < length:
        n = data[i]
        if n >= 0x80:
            out.extend(bytes([data[i + 1]]) * (n - 0x80 + 3))
            i += 2
        else:
            out.extend(data[i + 1 : i + 2 + n])
            i += n + 2
    return bytes(out), i


def argb(svg, size):
    raw = subprocess.run(
        ["magick", "png:-", "-depth", "8", "rgba:-"], input=png(svg, size), check=True, capture_output=True
    ).stdout
    return b"ARGB" + b"".join(rle(raw[c::4]) for c in (3, 0, 1, 2))


def chunks(data):
    off = 8
    while off < len(data):
        kind, n = struct.unpack(">4sI", data[off : off + 8])
        yield kind, data[off + 8 : off + n]
        off += n


def check_packer(original):
    """The decoder must consume upstream's 16 px chunk exactly, and packing then unpacking its planes must return them
    unchanged."""
    for kind, body in chunks(original):
        if kind == b"ic04":
            pos, planes = 4, []
            for _ in range(4):
                plane, used = unrle(body[pos:], 256)
                planes.append(plane)
                pos += used
            assert pos == len(body), "icns decoder misread upstream's chunk"
            assert all(unrle(rle(p), 256)[0] == p for p in planes), "icns packer does not round-trip"


def icns(svg, original):
    check_packer(original)
    body = b""
    for kind, old in chunks(original):
        if kind in PNG_SIZES:
            new = png(svg, PNG_SIZES[kind])
        elif kind in ARGB_SIZES:
            new = argb(svg, ARGB_SIZES[kind])
        else:
            new = old  # the info plist names no glyph
        body += kind + struct.pack(">I", len(new) + 8) + new
    return b"icns" + struct.pack(">I", len(body) + 8) + body


def run(src, dest, work):
    light, dark = work / "logo.svg", work / "logo_dark.svg"
    light.write_text(logo_svg("#FEFEFE"))
    dark.write_text(logo_svg("#1C1C1E"))
    res = dest / RES
    (res / "logo.png").write_bytes(png(light, 512))
    (dest / "shared/src/commonMain/composeResources/drawable/logo.png").write_bytes(png(light, 512))
    (res / "logo_dark.png").write_bytes(png(dark, 512))
    (res / "logo.ico").write_bytes(ico(light, work))
    (res / "logo.icns").write_bytes(icns(light, (src / RES / "logo.icns").read_bytes()))
    print("desktop: logo.png, logo_dark.png, logo.ico, logo.icns and the shared logo.png")
