#!/usr/bin/env bash
# The golden vectors of the SSTV decoder (ADR-0063, roadmap 6.1a): the test signals of signals.py
# pass through the radio's IMA ADPCM, as the unmodified Android code encodes them, and the unmodified
# Robot36 decodes them; the vectors hold the ADPCM and what Robot36 made of it. The encoder's vectors (roadmap 6.2a)
# hold PySSTV's signal of a pattern in each mode.
# Usage: generate.sh   (run via `make vectors`; needs python3 and JDK 17 as JAVA_HOME)
set -euo pipefail
source "$(dirname "$0")/common.sh"

vectors="$root/apple-src/Packages/KV4PSSTV/Tests/KV4PSSTVTests/Vectors"
"${python[@]}" "$here/signals.py" vectors "$build/inputs"
mkdir -p "$vectors"
"${python[@]}" "$here/signals.py" encoder "$vectors/sstv-encoder.json"
"$JAVA_HOME/bin/java" -cp "$classes" xdsopl.robot36.VectorGenerator "$build/inputs" "$vectors/sstv.json" \
  "$robot36_source" robot36_complete martin1 scottie1 pd120 pd180 robot72 robot36_without_vis robot36_noise \
  robot36_strong_noise robot36_drift vis_unknown vis_broken_bit vis_broken_start robot36_interrupted \
  martin1_after_pause tone raw_short raw_long noise
