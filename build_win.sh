#!/bin/bash
# Build one of the apps on Windows (Git Bash), the same steps as build.sh: aapt + javac + d8 + apksigner.
#   bash build_win.sh stats   -> out/stats.apk  (instructor: statistics)
#   bash build_win.sh admin   -> out/admin.apk  (technical admin: presets and sounds)
# Tools in %USERPROFILE%\tools: JDK 17 (Temurin), Android build-tools 34, platform android-23 (android.jar).
set -e
APP=${1:?stats or admin}
T="$(cygpath -u "$USERPROFILE")/tools"
JDK=$(ls -d "$T"/jdk-17* | head -1)
BT="$T/build-tools/android-14"
AJ="$T/android/android-6.0/android.jar"
export JAVA_HOME="$JDK" PATH="$JDK/bin:$PATH"
R=$(cd "$(dirname "$0")" && pwd)
P="$R/$APP"
B="$R/build/$APP"
rm -rf "$B"
mkdir -p "$B/classes" "$B/gen" "$B/dex" "$R/out"
"$BT/aapt.exe" package -f -m -J "$B/gen" -M "$P/AndroidManifest.xml" -S "$P/res" -I "$AJ"
find "$R/common/src" "$P/src" "$B/gen" -name '*.java' | while read -r f; do echo "\"$(cygpath -m "$f")\""; done > "$B/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJ" -Xlint:-options -nowarn -d "$B/classes" @"$B/sources.txt"
(cd "$B/classes" && jar cf "$B/classes.jar" .)
"$BT/d8.bat" --release --min-api 21 --lib "$AJ" --output "$B/dex" "$B/classes.jar"
ASSETS=()
if [ -d "$P/assets" ]; then ASSETS=(-A "$P/assets"); fi
"$BT/aapt.exe" package -f -M "$P/AndroidManifest.xml" -S "$P/res" "${ASSETS[@]}" -I "$AJ" -F "$B/app.unsigned.apk"
(cd "$B/dex" && "$BT/aapt.exe" add "$B/app.unsigned.apk" classes.dex > /dev/null)
"$BT/zipalign.exe" -f 4 "$B/app.unsigned.apk" "$B/app.aligned.apk"
"$BT/apksigner.bat" sign --ks "$R/release.keystore" --ks-pass pass:"${KS_PASS:?set KS_PASS}" --ks-key-alias lt --out "$R/out/$APP.apk" "$B/app.aligned.apk"
"$BT/apksigner.bat" verify "$R/out/$APP.apk" && echo "BUILD OK $APP: $(stat -c %s "$R/out/$APP.apk") bytes"
