#!/usr/bin/env python3
"""Count differing pixels between two raw screencaps (adb exec-out screencap).

The CI runner has no ImageMagick, so the pixel checks read the raw framebuffer
instead: width, height, format as little-endian uint32, then 4 bytes per pixel.
"""
import struct
import sys


def load(path):
    with open(path, 'rb') as fh:
        d = fh.read()
    if len(d) < 16:
        raise SystemExit('too small: %s' % path)
    w, h, _fmt = struct.unpack('<III', d[:12])
    n = w * h * 4
    if len(d) < n:
        raise SystemExit('%s: %d bytes for %dx%d' % (path, len(d), w, h))
    return w, h, d[len(d) - n:]


def main():
    if len(sys.argv) != 3:
        raise SystemExit('usage: rawdiff.py A.raw B.raw')
    wa, ha, pa = load(sys.argv[1])
    wb, hb, pb = load(sys.argv[2])
    if (wa, ha) != (wb, hb):
        print('%dx%d vs %dx%d' % (wa, ha, wb, hb))
        return 3
    diff = 0
    for i in range(0, len(pa), 4):
        if pa[i:i + 4] != pb[i:i + 4]:
            diff += 1
    print(diff)
    return 0


if __name__ == '__main__':
    sys.exit(main())
