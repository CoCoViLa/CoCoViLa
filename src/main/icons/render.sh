#!/usr/bin/env bash
# Renders the application icon from cocovila.svg into the PNGs the
# application loads (src/main/resources/images/icon) and the icons of the
# installers (src/main/packaging). Needs python3 and rsvg-convert
# (librsvg). Run it after changing the SVG and commit the results.
#
#   cocovila-<size>.png  window and taskbar icons: the body alone, edge to edge
#   cocovila-macos.png   the Dock icon on macOS: the full macOS icon grid
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
out="$here/../resources/images/icon"
mkdir -p "$out"

body=$(mktemp)
trap 'rm -f "$body"' EXIT
sed -e 's/viewBox="0 0 1024 1024"/viewBox="100 100 824 824"/' \
    -e 's/ filter="url(#shadow)"//' "$here/cocovila.svg" > "$body"

for size in 16 24 32 48 64 128 256; do
  rsvg-convert -w "$size" -h "$size" "$body" -o "$out/cocovila-$size.png"
done
rsvg-convert -w 512 -h 512 "$here/cocovila.svg" -o "$out/cocovila-macos.png"

# The installers' icons (src/main/packaging): the same drawings, packed into
# one file with every size. Both formats hold plain PNGs.
packaging="$here/../packaging"
tmp=$(mktemp -d)
trap 'rm -rf "$body" "$tmp"' EXIT
for size in 32 64 128 256 512 1024; do
  rsvg-convert -w "$size" -h "$size" "$here/cocovila.svg" -o "$tmp/mac-$size.png"
done
python3 - "$out" "$tmp" "$packaging" <<'PY'
import struct, sys
from pathlib import Path
out, tmp, packaging = map(Path, sys.argv[1:])

images = [(s, (out / f"cocovila-{s}.png").read_bytes()) for s in (16, 24, 32, 48, 64, 128, 256)]
offset = 6 + 16 * len(images)
entries = b""
for size, png in images:
    entries += struct.pack("<BBBBHHII", size % 256, size % 256, 0, 0, 1, 32, len(png), offset)
    offset += len(png)
(packaging / "cocovila.ico").write_bytes(
    struct.pack("<HHH", 0, 1, len(images)) + entries + b"".join(png for _, png in images))

# type codes: 16@2x, 32@2x, 128, 128@2x, 256, 256@2x, 512, 512@2x
types = (("ic11", 32), ("ic12", 64), ("ic07", 128), ("ic13", 256), ("ic08", 256), ("ic14", 512), ("ic09", 512), ("ic10", 1024))
chunks = b""
for code, size in types:
    png = (tmp / f"mac-{size}.png").read_bytes()
    chunks += code.encode() + struct.pack(">I", 8 + len(png)) + png
(packaging / "cocovila.icns").write_bytes(b"icns" + struct.pack(">I", 8 + len(chunks)) + chunks)
PY
