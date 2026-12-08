#!/bin/bash
# QCS Mobile Bounty Workstation — manual APK build (no Gradle).
# Gradle's daemon IPC is broken in this sandbox, so the APK is built
# directly with aapt2 / javac / d8 / zipalign / apksigner.
# Rebuild: run this script from the android/ directory.
set -e
export JAVA_HOME=/opt/jdk-17.0.21.1+2
export PATH="$JAVA_HOME/bin:$PATH"
export TMPDIR=$HOME/.gradle-tmp

SDK=$HOME/Android/Sdk
BT=$SDK/build-tools/34.0.0
AJAR=$SDK/platforms/android-34/android.jar
APP=$(pwd)/app/src/main
B=$(pwd)/build-manual
rm -rf "$B"; mkdir -p "$B/gen" "$B/classes" "$B/dex"

echo "== aapt2 compile =="
"$BT/aapt2" compile --dir "$APP/res" -o "$B/compiled.zip"
echo "== aapt2 link =="
"$BT/aapt2" link -o "$B/app.unaligned.apk" -I "$AJAR" \
  --manifest "$APP/AndroidManifest.xml" -A "$APP/assets" \
  --java "$B/gen" --auto-add-overlay \
  --min-sdk-version 24 --target-sdk-version 34 "$B/compiled.zip"
echo "== javac =="
find "$B/gen" -name "*.java" > "$B/sources.txt"
echo "$APP/java/com/qcs/bountyworkstation/MainActivity.java" >> "$B/sources.txt"
javac -encoding UTF-8 -cp "$AJAR" -d "$B/classes" @"$B/sources.txt"
echo "== jar + d8 =="
(cd "$B/classes" && jar --create --file "$B/classes.jar" .)
"$BT/d8" --lib "$AJAR" --min-api 24 --output "$B/dex" "$B/classes.jar"
echo "== add dex, align, sign =="
python3 -c "
import zipfile
z = zipfile.ZipFile('$B/app.unaligned.apk', 'a', zipfile.ZIP_DEFLATED)
z.write('$B/dex/classes.dex', 'classes.dex')
z.close()
"
"$BT/zipalign" -f 4 "$B/app.unaligned.apk" "$B/app.aligned.apk"
KS=$(pwd)/qcs-release.keystore
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias qcs \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android \
    -dname "CN=QCS,O=Quinones Creative Labs,C=US" -noprompt
fi
"$BT/apksigner" sign --ks "$KS" \
  --ks-pass pass:android --key-pass pass:android \
  --out "$B/app-debug.apk" "$B/app.aligned.apk"
"$BT/apksigner" verify "$B/app-debug.apk" && echo VERIFY_OK
cp "$B/app-debug.apk" ../app-debug.apk
ls -lh ../app-debug.apk
