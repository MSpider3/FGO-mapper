#!/usr/bin/env bash
# Save a numbered Waydroid screenshot: tools/shot.sh <En|Jp> <screen-id>
# → docs/reference-images/<server>/<screen-id>/NN.png, prints the path.
set -euo pipefail
server=${1:?usage: shot.sh <En|Jp> <screen-id>}
screen=${2:?usage: shot.sh <En|Jp> <screen-id>}
case $server in En|Jp) ;; *) echo "server must be En or Jp" >&2; exit 1;; esac
root=$(cd "$(dirname "$0")/.." && pwd)
dir="$root/docs/reference-images/$server/$screen"
mkdir -p "$dir"
n=$(find "$dir" -maxdepth 1 -name '*.png' | wc -l)
out=$(printf '%s/%02d.png' "$dir" $((n + 1)))
timeout 20 adb exec-out screencap -p > "$out.tmp"
# An empty or tiny file means adb hung or Waydroid froze; don't keep it.
[ "$(stat -c %s "$out.tmp")" -gt 10000 ] || { rm -f "$out.tmp"; echo "screencap failed" >&2; exit 1; }
mv "$out.tmp" "$out"
echo "$out"
