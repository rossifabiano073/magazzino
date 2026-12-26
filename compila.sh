#!/bin/bash
# Uso: compila.sh uscita.apk [config.json]   (senza Gradle: solo strumenti ufficiali dell'SDK)
set -euo pipefail; umask 077
Q="$(cd "$(dirname "$0")" && pwd)"; FIRMA="${FIRMA:-$Q}"; SDK=~/Library/Android/sdk; BT=$SDK/build-tools/36.0.0; J=$SDK/platforms/android-36/android.jar
export JAVA_HOME=/opt/homebrew/opt/openjdk@21; export PATH="$JAVA_HOME/bin:$PATH"
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; mkdir "$T"/{assets,cls,gen}; if [ -n "${2:-}" ]; then cp "$2" "$T/assets/config.json"; fi # senza config.json l'app non contiene nessun segreto
[ -e "$FIRMA/firma.pass" ] || openssl rand -hex 24 > "$FIRMA/firma.pass"
[ -e "$FIRMA/firma.jks" ] || keytool -genkeypair -keystore "$FIRMA/firma.jks" -storepass:file "$FIRMA/firma.pass" -alias app -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Magazzino" 2>/dev/null
"$BT/aapt2" compile --dir "$Q/res" -o "$T/res.zip"
"$BT/aapt2" link -I "$J" --manifest "$Q/AndroidManifest.xml" -A "$T/assets" --java "$T/gen" --auto-add-overlay -o "$T/a.apk" "$T/res.zip"
JAVA=(); while IFS= read -r -d '' f; do JAVA+=("$f"); done < <(find "$Q/src" "$T/gen" -name '*.java' -print0)
javac -nowarn -source 11 -target 11 -Xlint:-options -encoding UTF-8 -classpath "$J:$Q/lib/core-3.5.3.jar" -d "$T/cls" "${JAVA[@]}"
CLS=(); while IFS= read -r -d '' f; do CLS+=("$f"); done < <(find "$T/cls" -name '*.class' -print0)
"$BT/d8" --release --min-api 29 --lib "$J" --output "$T" "$Q/lib/core-3.5.3.jar" "${CLS[@]}"
(cd "$T" && zip -qj a.apk classes.dex); "$BT/zipalign" -f 4 "$T/a.apk" "$T/b.apk"
"$BT/apksigner" sign --ks "$FIRMA/firma.jks" --ks-pass "file:$FIRMA/firma.pass" --out "$1" "$T/b.apk"; rm -f "$1.idsig"; "$BT/apksigner" verify "$1" && ls -l "$1"
