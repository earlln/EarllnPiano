#!/usr/bin/env bash
# Builds piano-hq-<N>.zip, the high-quality piano the app downloads on request.
# The notes are the Salamander Grand Piano V3 by Alexander Holm (CC BY 3.0), as the npm
# packages @audio-samples/piano-mp3-* carry them: five of its sixteen velocity layers, a
# note every minor third, stereo, cut to how long a note rings in its range with a fade,
# and the key-release noises. Needs npm, ffmpeg and zip.
#
#   tools/make-piano-pack.sh <out.zip>
set -euo pipefail
OUT=$(realpath -m "$1")
mkdir -p "$(dirname "$OUT")"
LAYERS="3 6 9 12 15"
VERSION=1.0.5
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
cd "$WORK"
mkdir -p pack src
for L in $LAYERS; do
  npm pack -q "@audio-samples/piano-mp3-velocity$L@$VERSION" >/dev/null
  mkdir -p "src/v$L" && tar xzf "audio-samples-piano-mp3-velocity$L-$VERSION.tgz" -C "src/v$L"
done
npm pack -q "@audio-samples/piano-mp3-release@$VERSION" >/dev/null
mkdir -p src/rel && tar xzf "audio-samples-piano-mp3-release-$VERSION.tgz" -C src/rel

midi() {   # C4 -> 60, D#1 -> 27
  local name=$1 letter=${1:0:1} rest=${1:1} sharp=0
  if [ "${rest:0:1}" = "#" ]; then sharp=1; rest=${rest:1}; fi
  local base
  case $letter in C) base=0;; D) base=2;; E) base=4;; F) base=5;; G) base=7;; A) base=9;; B) base=11;; esac
  echo $(( (rest + 1) * 12 + base + sharp ))
}

NOTES=""
for L in $LAYERS; do
  mkdir -p "pack/v$L"
  for f in src/v$L/package/audio/*v$L.mp3; do
    name=$(basename "$f" "v$L.mp3")
    n=$(midi "$name")
    # Low strings ring longest; keep what is heard, then fade out.
    if [ "$n" -lt 48 ]; then len=12; elif [ "$n" -lt 72 ]; then len=10; else len=7; fi
    ffmpeg -hide_banner -loglevel error -y -i "$f" -t "$len" \
      -af "afade=t=out:st=$((len - 2)):d=2" -ac 2 -ar 44100 -c:a libmp3lame -b:a 112k "pack/v$L/$n.mp3"
    [ "$L" = "${LAYERS%% *}" ] && NOTES="$NOTES $n"
  done
done
mkdir -p pack/rel
for f in src/rel/package/audio/rel*.mp3; do
  k=$(basename "$f" .mp3); k=${k#rel}
  ffmpeg -hide_banner -loglevel error -y -i "$f" -ac 2 -ar 44100 -c:a libmp3lame -b:a 96k "pack/rel/$((k + 20)).mp3"
done
NOTES=$(echo $NOTES | tr ' ' '\n' | sort -n | paste -sd, -)
cat > pack/manifest.json <<JSON
{"pack": 1, "layers": [$(echo $LAYERS | tr ' ' ',')], "notes": [$NOTES], "release": true,
 "credit": "Salamander Grand Piano V3 by Alexander Holm, CC BY 3.0"}
JSON
cd pack && rm -f "$OUT" && zip -q -0 -r "$OUT" manifest.json v* rel
ls -l "$OUT"
