#!/usr/bin/env bash
# The SSTV audio check (ADR-0063, roadmap 6.0): PySSTV renders a test card in each mode at 16 kHz,
# the signal passes through the radio's IMA ADPCM as the unmodified Android code encodes and decodes
# it, and the unmodified Robot36 decodes it with and without ADPCM. Writes the decoded images and
# report.md to build/check. Python, PySSTV and Robot36 stay here in tools/; nothing enters the app.
# Usage: audio-check.sh   (run via `make sstv-check`; needs python3 and JDK 17 as JAVA_HOME)
set -euo pipefail
source "$(dirname "$0")/common.sh"

MODES=(robot36 martin1 scottie1 pd120 pd180)
"${python[@]}" "$here/signals.py" cards "$build/signals"
"$JAVA_HOME/bin/java" -cp "$classes" -Djava.awt.headless=true xdsopl.robot36.AudioCheck \
  "$build/signals" "$build/check" "${MODES[@]}"
echo "sstv-check: $build/check/report.md"
cat "$build/check/report.md"
