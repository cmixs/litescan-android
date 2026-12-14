#!/bin/bash
set -eu
cd "$(dirname "$0")"
sdk=${SDK:-/tmp/sdk}
platform=${PLATFORM:-$sdk/android.jar}
bt=${BT:-$sdk/android-15}
out=$(mktemp -d)
mkdir "$out/classes"
java -jar "$sdk/ecj.jar" -1.8 -proc:none -cp "$platform:$sdk/zxing.jar" -d "$out/classes" src/*.java
(cd "$out/classes" && zip -qr ../app.jar .)
java -cp "$bt/lib/d8.jar" com.android.tools.r8.R8 --release --min-api 26 --lib "$platform" --pg-conf rules.pro --pg-map-output "$out/mapping.txt" --output "$out" "$out/app.jar" "$sdk/zxing.jar"
"$bt/aapt2" compile --dir res -o "$out/res.zip"
"$bt/aapt2" link -I "$platform" --manifest AndroidManifest.xml -A assets -o "$out/raw.apk" "$out/res.zip"
(cd "$out" && zip -q raw.apk classes.dex)
"$bt/zipalign" -f -z 4 "$out/raw.apk" "$out/aligned.apk"
: "${PASS:?Set PASS to keystore password}"
"$bt/apksigner" sign --ks "${KEY:-/tmp/sdk/release.p12}" --ks-pass env:PASS --v1-signing-enabled false --v4-signing-enabled false --out LiteScan.apk "$out/aligned.apk"
"$bt/apksigner" verify --verbose LiteScan.apk
"$bt/zipalign" -c 4 LiteScan.apk
ls -lh LiteScan.apk
bash test/check-release.sh LiteScan.apk

if [ "${BUNDLE:-0}" = 1 ]; then
    "$bt/aapt2" link --proto-format -I "$platform" --manifest AndroidManifest.xml -A assets -o "$out/base.apk" "$out/res.zip"
    mkdir -p "$out/module/manifest" "$out/module/dex"
    unzip -q "$out/base.apk" -d "$out/module"
    mv "$out/module/AndroidManifest.xml" "$out/module/manifest/"
    cp "$out/classes.dex" "$out/module/dex/"
    (cd "$out/module" && zip -q -r "$out/module.zip" .)
    java -jar "$sdk/bundletool.jar" build-bundle --modules="$out/module.zip" --output="$out/app.aab"
    java -m jdk.jartool/sun.security.tools.jarsigner.Main -keystore "$KEY" -storepass:env PASS -signedjar LiteScan.aab "$out/app.aab" scan
    java -m jdk.jartool/sun.security.tools.jarsigner.Main -verify LiteScan.aab
    java -jar "$sdk/bundletool.jar" validate --bundle=LiteScan.aab
fi
