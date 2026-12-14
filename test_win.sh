#!/bin/bash
# JVM tests on Windows (Git Bash), with the graphics and org.json stand-ins of tests/shim and tests/jshim.
#   bash test_win.sh                 -> compile, run every test that needs no files
#   bash test_win.sh run T [args]    -> run one test (compiled by an earlier call)
# Tests with files: B <JSON полный 25.10>, Real <JSON полный> [folder], I <JSON полный> <folder> [JSON с событиями].
# Extra test sources (diagnostics) can be given in EXTRA="a.java b.java".
set -e
T="$(cygpath -u "$USERPROFILE")/tools"
JDK=$(ls -d "$T"/jdk-17* | head -1)
AJ="$(cygpath -m "$T/android/android-6.0/android.jar")"
R="$(cd "$(dirname "$0")" && pwd)"
O="$R/build/tests"
CP="$(cygpath -m "$O/c");$(cygpath -m "$O/s");$(cygpath -m "$O/j");$AJ"
J() { "$JDK/bin/java" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP" "$@"; }
if [ "$1" = "run" ]; then shift; J "ru.ltclub.test.$1" "${@:2}"; exit; fi
rm -rf "$O"; mkdir -p "$O/j" "$O/s" "$O/c"
"$JDK/bin/javac" -nowarn -encoding UTF-8 -d "$O/j" "$R"/tests/jshim/org/json/*.java
"$JDK/bin/javac" -nowarn -encoding UTF-8 -d "$O/s" "$R"/tests/shim/android/graphics/*.java "$R"/tests/shim/android/graphics/pdf/*.java
"$JDK/bin/javac" -nowarn -Xlint:-options -encoding UTF-8 -source 8 -target 8 -cp "$CP" -d "$O/c" \
  "$R"/common/src/ru/ltclub/common/{Proto,Files,Ui,BuiltinPresets,Link,ExportProvider}.java \
  "$R"/stats/src/ru/ltclub/manager/{Analysis,Store,Export,Standard,PdfArt}.java \
  "$R"/admin/src/ru/ltclub/admin/{Kits,PcImport}.java "$R"/tests/ru/ltclub/test/*.java $EXTRA
for t in S F G K2 D H W O T P Q N M L X Z; do
  [ -f "$R/tests/ru/ltclub/test/$t.java" ] || continue
  echo "== $t: $(J ru.ltclub.test.$t 2>&1 | tail -1)"
done
echo "== K: $(J ru.ltclub.test.K "$R/admin/assets/pc_characters" 2>&1 | tail -1)"
