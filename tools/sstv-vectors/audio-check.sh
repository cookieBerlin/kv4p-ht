#!/usr/bin/env bash
# The SSTV audio check (ADR-0063, roadmap 6.0): PySSTV renders a test card in each mode at 16 kHz,
# the signal passes through the radio's IMA ADPCM as the unmodified Android code encodes and decodes
# it, and the unmodified Robot36 decodes it with and without ADPCM. Writes the decoded images and
# report.md to build/check. Python, PySSTV and Robot36 stay here in tools/; nothing enters the app.
# Usage: audio-check.sh   (run via `make sstv-check`; needs python3 and JDK 17 as JAVA_HOME)
set -euo pipefail

ROBOT36=https://github.com/xdsopl/robot36.git
ROBOT36_COMMIT=2af2390954aa248725042ba6b1332bbcca68c357  # v2.17 and 13 commits, 2026-10-03
PYTHON_PACKAGES=(PySSTV==0.5.10 Pillow==13.0.0)
MODES=(robot36 martin1 scottie1 pd120 pd180)

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
build="$here/build"
upstream="$build/robot36"
signals="$build/signals"

if [[ ! -d "$upstream/.git" ]]; then
  git clone --quiet "$ROBOT36" "$upstream"
fi
git -C "$upstream" fetch --quiet origin "$ROBOT36_COMMIT" 2>/dev/null || true
git -C "$upstream" checkout --quiet --detach "$ROBOT36_COMMIT"

if [[ ! -x "$build/venv/bin/python" ]]; then
  python3 -m venv "$build/venv"
fi
"$build/venv/bin/pip" install --quiet --disable-pip-version-check "${PYTHON_PACKAGES[@]}"
"$build/venv/bin/python" -I "$here/signals.py" "$signals"

# Robot36's decoder, without the classes of its Android app: those that import more of Android than
# the graphics classes, which src/android/graphics stands in for.
decoder=()
for file in "$upstream"/app/src/main/java/xdsopl/robot36/*.java; do
  if ! grep -E '^import android\.' "$file" | grep -qv '^import android\.graphics\.'; then decoder+=("$file"); fi
done
classes="$build/classes"
rm -rf "$classes"
"${JAVA_HOME:?set JAVA_HOME to JDK 17}/bin/javac" -nowarn -d "$classes" \
  "${decoder[@]}" \
  "$root/android-src/KV4PHT/app/src/main/java/com/vagell/kv4pht/radio/ImaAdpcm.java" \
  $(find "$here/src" -name '*.java')
"$JAVA_HOME/bin/java" -cp "$classes" -Djava.awt.headless=true xdsopl.robot36.AudioCheck \
  "$signals" "$build/check" "${MODES[@]}"
echo "sstv-check: $build/check/report.md"
cat "$build/check/report.md"
