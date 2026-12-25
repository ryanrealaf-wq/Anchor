#!/usr/bin/env bash
# Manual APK pipeline (used to produce AnchorStudio-1.0.apk without Gradle).
# Normal development: ./gradlew assembleDebug in Android Studio.
# Requires: JDK 17, Kotlin compiler 2.1.0, Android SDK platform 35 +
# build-tools 35, dependency jars/AARs in $DEPS (see README).
set -euo pipefail
cd "$(dirname "$0")/.."

: "${JAVA_HOME:?set JAVA_HOME to a JDK 17}"
: "${ANDROID_HOME:?set ANDROID_HOME to the Android SDK}"
: "${KOTLINC:?set KOTLINC to the Kotlin 2.1.0 compiler directory}"
: "${DEPS:?set DEPS to the dependency jars directory}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="$ANDROID_HOME/build-tools/35.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"

rm -rf build/manual/classes build/manual/dex
mkdir -p build/manual/classes build/manual/dex build/manual/res-compiled

CP=$(ls "$DEPS"/*.jar | grep -vE 'junit|hamcrest|icons-extended' | tr '\n' ':')"$ANDROID_JAR"
JAVA_OPTS="-Dkotlin.daemon.enabled=false -Xmx2g" "$KOTLINC/bin/kotlinc" \
  -jvm-target 17 -classpath "$CP" \
  -Xplugin="$KOTLINC/lib/compose-compiler-plugin.jar" \
  -d build/manual/classes $(find app/src/main/java -name '*.kt')

(cd build/manual/classes && jar cf ../app-classes.jar .)
"$BT/d8" --min-api 26 --lib "$ANDROID_JAR" --output build/manual/dex \
  build/manual/app-classes.jar \
  $(ls "$DEPS"/*.jar | grep -vE 'junit|hamcrest|icons-extended')

"$BT/aapt2" compile --dir app/src/main/res -o build/manual/res-compiled/app.zip
sed 's|<manifest xmlns:android="http://schemas.android.com/apk/res/android">|<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.jose.anchorstudio">|' \
  app/src/main/AndroidManifest.xml > build/manual/AndroidManifest.xml
"$BT/aapt2" link -o build/manual/unsigned.apk -I "$ANDROID_JAR" \
  --manifest build/manual/AndroidManifest.xml -A app/src/main/assets \
  --min-sdk-version 26 --target-sdk-version 35 \
  --version-code 1 --version-name 1.0 build/manual/res-compiled/*.zip

python3 - <<'PY'
import zipfile, glob, os
zin = zipfile.ZipFile('build/manual/unsigned.apk')
zout = zipfile.ZipFile('build/manual/with-dex.apk', 'w', zipfile.ZIP_DEFLATED)
for item in zin.infolist():
    zout.writestr(item, zin.read(item.filename))
for dex in sorted(glob.glob('build/manual/dex/*.dex')):
    zout.write(dex, os.path.basename(dex))
for jar in glob.glob(os.path.join(os.environ['DEPS'], '*.jar')):
    if any(x in jar for x in ('junit', 'hamcrest', 'icons-extended')):
        continue
    z = zipfile.ZipFile(jar)
    for name in z.namelist():
        if name.startswith('META-INF/services/') and not name.endswith('/'):
            zout.writestr(name, z.read(name))
zout.close(); zin.close()
PY

"$BT/zipalign" -f -p 4 build/manual/with-dex.apk build/manual/aligned.apk
if [ ! -f build/manual/debug.keystore ]; then
  keytool -genkeypair -keystore build/manual/debug.keystore -storepass android \
    -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 \
    -validity 10000 -dname "CN=Android Debug,O=Anchor Studio,C=US"
fi
"$BT/apksigner" sign --ks build/manual/debug.keystore --ks-pass pass:android \
  --key-pass pass:android --out ../AnchorStudio-1.0.apk build/manual/aligned.apk
"$BT/apksigner" verify ../AnchorStudio-1.0.apk
echo "APK: ../AnchorStudio-1.0.apk"
