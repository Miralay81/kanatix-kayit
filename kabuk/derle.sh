#!/usr/bin/env bash
# Kabuk kaydedicisini (görüşme sesini alan program) derler ve uygulamanın içine koyar.
# Kaynak: JemRec shellserver (Apache 2.0) + scrcpy (Apache 2.0). Yamalar: YAMALAR.md
set -euo pipefail
SDK="${ANDROID_HOME:?ANDROID_HOME yok}"
PLATFORM="${KABUK_PLATFORM:-36}"
ARACLAR="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
JAR_ANDROID="$SDK/platforms/android-$PLATFORM/android.jar"
BURASI="$(cd "$(dirname "$0")" && pwd)"
CIKTI="$BURASI/build"
HEDEF="$BURASI/../app/src/main/assets/kanatix-kabuk.jar"
[ -f "$JAR_ANDROID" ] || { echo "eksik: $JAR_ANDROID" >&2; exit 1; }
rm -rf "$CIKTI"; mkdir -p "$CIKTI/classes" "$CIKTI/gen/com/genymobile/scrcpy" "$(dirname "$HEDEF")"
cat > "$CIKTI/gen/com/genymobile/scrcpy/BuildConfig.java" <<'J'
package com.genymobile.scrcpy;
public final class BuildConfig {
    public static final boolean DEBUG = false;
    private BuildConfig() { }
}
J
find "$BURASI/src" "$CIKTI/gen" -name '*.java' > "$CIKTI/kaynaklar.txt"
echo "derleniyor: $(wc -l < "$CIKTI/kaynaklar.txt") dosya, android-$PLATFORM, $ARACLAR"
javac --release 17 -nowarn -encoding UTF-8 -cp "$JAR_ANDROID" -d "$CIKTI/classes" "@$CIKTI/kaynaklar.txt"
find "$CIKTI/classes" -name '*.class' > "$CIKTI/siniflar.txt"
"$ARACLAR/d8" --lib "$JAR_ANDROID" --min-api 31 --output "$CIKTI/kabuk.jar" @"$CIKTI/siniflar.txt"
cp "$CIKTI/kabuk.jar" "$HEDEF"
echo "hazır: $HEDEF ($(wc -c < "$HEDEF") bayt)"
