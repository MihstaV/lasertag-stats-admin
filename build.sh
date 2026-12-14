#!/bin/bash
# Build one of the apps without Gradle: aapt + javac + dx + apksigner.
#   bash build.sh stats   -> out/stats.apk  (instructor: statistics)
#   bash build.sh admin   -> out/admin.apk  (technical admin: presets and sounds)
set -e
APP=${1:?stats or admin}
R=/home/claude/lt
P=$R/$APP
B=$R/build/$APP
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf $B
mkdir -p $B/classes $B/gen $R/out
aapt package -f -m -J $B/gen -M $P/AndroidManifest.xml -S $P/res -I $AJ
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $AJ -Xlint:-options -nowarn -d $B/classes \
    $(find $R/common/src $P/src $B/gen -name '*.java')
dalvik-exchange --dex --min-sdk-version=21 --output=$B/classes.dex $B/classes
ASSETS=""
if [ -d $P/assets ]; then ASSETS="-A $P/assets"; fi
aapt package -f -M $P/AndroidManifest.xml -S $P/res $ASSETS -I $AJ -F $B/app.unsigned.apk
(cd $B && aapt add app.unsigned.apk classes.dex > /dev/null)
zipalign -f 4 $B/app.unsigned.apk $B/app.aligned.apk
apksigner sign --ks $R/release.keystore --ks-pass pass:"${KS_PASS:?set KS_PASS}" --out $R/out/$APP.apk $B/app.aligned.apk
apksigner verify $R/out/$APP.apk && echo "BUILD OK $APP: $(stat -c %s $R/out/$APP.apk) bytes"
