#!/bin/bash
# Renders the PDFs and files of a synthetic game on the JVM (graphics/json shims), see tests/ru/ltclub/test/R.java
set -e
SP=${SP:?scratchpad}
R=/home/claude/lt
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf $SP/tr $SP/trs $SP/trj; mkdir -p $SP/tr $SP/trs $SP/trj $SP/renders
javac -nowarn -encoding UTF-8 -d $SP/trj $SP/jshim/org/json/*.java
javac -nowarn -encoding UTF-8 -d $SP/trs $SP/shim/android/graphics/*.java $SP/shim/android/graphics/pdf/*.java
javac -nowarn -encoding UTF-8 -cp $SP/trs:$AJ -d $SP/tr $R/common/src/ru/ltclub/common/{Proto,Files,Ui}.java $R/stats/src/ru/ltclub/manager/{Analysis,Store,Export,Standard,PdfArt}.java $R/tests/ru/ltclub/test/R.java
rm -f $SP/renders/*
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp $SP/tr:$SP/trs:$SP/trj:$AJ ru.ltclub.test.R $SP/renders
