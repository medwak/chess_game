#!/bin/sh
# Builds RoyalChess.apk with the Ubuntu packages: aapt apksigner zipalign dalvik-exchange android-sdk-platform-23
set -e
cd "$(dirname "$0")"
JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf build && mkdir -p build/classes
javac --release 8 -classpath $JAR -d build/classes src/com/isaac/royalchess/*.java
dalvik-exchange --dex --min-sdk-version=21 --output=build/classes.dex build/classes
aapt package -f -M AndroidManifest.xml -S res -I $JAR -F build/unsigned.apk
(cd build && aapt add unsigned.apk classes.dex >/dev/null)
zipalign -f 4 build/unsigned.apk build/aligned.apk
[ -f royalchess.keystore ] || keytool -genkeypair -keystore royalchess.keystore -storepass royalchess -keypass royalchess \
    -alias royalchess -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Royal Chess"
apksigner sign --ks royalchess.keystore --ks-pass pass:royalchess --out RoyalChess.apk build/aligned.apk
apksigner verify --verbose RoyalChess.apk
