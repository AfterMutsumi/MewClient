#!/usr/bin/env python3
"""Patch Dango GlassText COMPOSITE shader inside an extracted client directory.

Usage: python tools/patch_dango_glass_text.py <path-to-old-folder>
The script replaces the UTF8 constant containing the original glass text shader in
me/sorihiko/dango/lyrics/GlassText.class with tools/dango_glass_text_adaptive.frag.
The class file is rewritten in place; keep a backup in release engineering.
"""
import pathlib, struct, sys

def main():
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_dango_glass_text.py <old-client-dir>")
    root = pathlib.Path(sys.argv[1])
    cls = root / "me/sorihiko/dango/lyrics/GlassText.class"
    frag = pathlib.Path(__file__).with_name("dango_glass_text_adaptive.frag").read_bytes()
    if len(frag) > 65535:
        raise SystemExit("adaptive shader exceeds JVM UTF8 constant limit")
    data = bytearray(cls.read_bytes())
    magic, minor, major, cp_count = struct.unpack_from(">IHHH", data, 0)
    if magic != 0xCAFEBABE:
        raise SystemExit("not a class file: " + str(cls))
    off = 10
    target = None
    i = 1
    while i < cp_count:
        tag = data[off]
        if tag == 1:
            ln_pos = off + 1
            ln = struct.unpack_from(">H", data, ln_pos)[0]
            raw = bytes(data[off + 3: off + 3 + ln])
            if b"uniform sampler2D mask;" in raw and b"uniform float tintText;" in raw and b"gl_FragColor = vec4(body * a + g * (1.0 - a), a);" in raw:
                target = (ln_pos, ln, off + 3)
            off += 3 + ln
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            off += 5
        elif tag in (5, 6):
            off += 9
            i += 1
        elif tag in (7, 8, 16, 19, 20):
            off += 3
        elif tag == 15:
            off += 4
        else:
            raise SystemExit("unsupported constant tag %d at %d" % (tag, off))
        i += 1
    if target is None:
        if b"Per-pixel typography" in bytes(data) or b"adaptiveSolid" in bytes(data):
            print("already patched:", cls)
            return
        raise SystemExit("original Dango GlassText shader not found in " + str(cls))
    ln_pos, old_len, data_pos = target
    data[ln_pos:ln_pos + 2] = struct.pack(">H", len(frag))
    data[data_pos:data_pos + old_len] = frag
    cls.write_bytes(data)
    print("patched:", cls, "old_len=", old_len, "new_len=", len(frag))

if __name__ == "__main__":
    main()
