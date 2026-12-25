#!/bin/bash
# Compila la versione indicata in AndroidManifest.xml, senza dati personali, e la pubblica fra le Release di GitHub.
# FIRMA = cartella con firma.jks e firma.pass: sempre la stessa, altrimenti i telefoni rifiutano l'aggiornamento.
set -euo pipefail; Q="$(cd "$(dirname "$0")" && pwd)"; : "${FIRMA:?indica la cartella della firma}"; [ -f "$FIRMA/firma.jks" ] || { echo "firma non trovata"; exit 1; }
V=$(sed -nE 's/.*versionName="([^"]+)".*/\1/p' "$Q/AndroidManifest.xml"); mkdir -p "$Q/dist"; export FIRMA; "$Q/compila.sh" "$Q/dist/Magazzino.apk"
if unzip -l "$Q/dist/Magazzino.apk" | grep -q config.json; then echo "l'app contiene dati personali: mi fermo"; exit 1; fi
cd "$Q"; gh release create "v$V" dist/Magazzino.apk --title "Magazzino $V" --notes "Scarica Magazzino.apk sul telefono e aprilo per installarlo."
