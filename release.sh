#!/bin/sh
# Builds the signed APKs for a release, named as the auto-updater expects them, with their checksums.
set -e
cd "$(dirname "$0")"
./gradlew assembleRelease
version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' notes/build.gradle.kts)
out="dist/$version"
rm -rf "$out"
mkdir -p "$out"
for m in notes:InkPad weather:Weather clock:Clock calc:Calculator calendar:Calendar files:Files; do
    module=${m%:*} name=${m#*:}
    cp "$module/build/outputs/apk/manual/release/$module-manual-release.apk" "$out/$name-$version.apk"
    cp "$module/build/outputs/apk/auto/release/$module-auto-release.apk" "$out/$name-$version-auto.apk"
done
cd "$out"
sha256sum ./*.apk | sed 's| \./| |' > SHA256SUMS
ls
