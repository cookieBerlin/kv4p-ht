# Shared by audio-check.sh and generate.sh (ADR-0063): Robot36 at its pinned commit, PySSTV in a virtual
# environment, and the Java classes of Robot36's decoder, the Android IMA ADPCM and the tools in src/.
# Sourced; needs python3 and JDK 17 as JAVA_HOME. Sets: here, root, build, robot36_source, python, classes.

ROBOT36=https://github.com/xdsopl/robot36.git
ROBOT36_COMMIT=2af2390954aa248725042ba6b1332bbcca68c357  # v2.17 and 13 commits, 2026-10-03
PYTHON_PACKAGES=(PySSTV==0.5.10 Pillow==13.0.0)

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
root="$(cd "$here/../.." && pwd)"
build="$here/build"
upstream="$build/robot36"
robot36_source="robot36 $ROBOT36_COMMIT, ${PYTHON_PACKAGES[*]}"

if [[ ! -d "$upstream/.git" ]]; then
  git clone --quiet "$ROBOT36" "$upstream"
fi
git -C "$upstream" fetch --quiet origin "$ROBOT36_COMMIT" 2>/dev/null || true
git -C "$upstream" checkout --quiet --detach "$ROBOT36_COMMIT"

if [[ ! -x "$build/venv/bin/python" ]]; then
  python3 -m venv "$build/venv"
fi
"$build/venv/bin/pip" install --quiet --disable-pip-version-check "${PYTHON_PACKAGES[@]}"
python=("$build/venv/bin/python" -I)

# Robot36's decoder, without the classes of its Android app: those that import more of Android than
# the graphics classes, which src/android/graphics stands in for.
decoder=()
for file in "$upstream"/app/src/main/java/xdsopl/robot36/*.java; do
  if ! grep -E '^import android\.' "$file" | grep -qv '^import android\.graphics\.'; then decoder+=("$file"); fi
done
classes="$build/classes"
rm -rf "$classes"
"${JAVA_HOME:?set JAVA_HOME to JDK 17}/bin/javac" -nowarn -encoding UTF-8 -d "$classes" \
  "${decoder[@]}" \
  "$root/android-src/KV4PHT/app/src/main/java/com/vagell/kv4pht/radio/ImaAdpcm.java" \
  $(find "$here/src" -name '*.java')
