#!/bin/bash
# Prove della logica, senza telefono ne' stampante. Uso: esegui.sh json.jar   (org.json, da Maven Central)
set -euo pipefail; Q="$(cd "$(dirname "$0")/.." && pwd)"; J="$1"; export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21}"; export PATH="$JAVA_HOME/bin:$PATH"
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; P="$Q/src/it/magazzino/ponte"
javac -encoding UTF-8 -nowarn -cp "$J" -d "$T" "$P"/{Avviso,Scaffale,Domande,Correzione,Casa,Pallino,Scheda,Telegram,Comandi,Monitor,Quadro,Tracciatore,Slice,Rete,Mqtt,Abbina,Versione}.java "$Q"/prove/{Prova,ProvaMonitor,ProvaComandi,ProvaTelegram,ProvaVersione,ProvaQuadro,ProvaCorrezione,ProvaCasa,ProvaScaffale}.java
java -cp "$T:$J" it.magazzino.ponte.Prova </dev/null; java -cp "$T:$J" it.magazzino.ponte.ProvaMonitor; java -cp "$T:$J" it.magazzino.ponte.ProvaComandi; java -cp "$T:$J" it.magazzino.ponte.ProvaTelegram; java -cp "$T:$J" it.magazzino.ponte.ProvaVersione; java -cp "$T:$J" it.magazzino.ponte.ProvaQuadro; java -cp "$T:$J" it.magazzino.ponte.ProvaCorrezione; java -cp "$T:$J" it.magazzino.ponte.ProvaCasa; java -cp "$T:$J" it.magazzino.ponte.ProvaScaffale
