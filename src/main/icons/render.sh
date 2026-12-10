#!/usr/bin/env bash
# Renders the application icon from cocovila.svg into the PNGs the
# application loads (src/main/resources/images/icon). Needs rsvg-convert
# (librsvg). Run it after changing the SVG and commit the PNGs.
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
