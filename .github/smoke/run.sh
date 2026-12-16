#!/usr/bin/env bash
# Startet einen echten BungeeCord mit dem BungeeSystem + MySQL und prüft das Log.
set -u
mkdir -p proxy/plugins && cd proxy
curl -fsSL -o BungeeCord.jar "https://ci.md-5.net/job/BungeeCord/lastSuccessfulBuild/artifact/bootstrap/target/BungeeCord.jar"
JAR=$(ls ../bungee/target/*.jar | grep -v original | head -1)
cp "$JAR" plugins/

run() {
  mkfifo in.fifo 2>/dev/null || true
  ( sleep 45; echo "bungeesystem"; sleep 3; echo "end" ) > in.fifo &
  timeout 120 java -Xmx1G -jar BungeeCord.jar < in.fifo > "$1" 2>&1
  rm -f in.fifo
}

run log1.txt   # 1. Start: Configs anlegen
CFG=plugins/BungeeSystem/config.yml
if [ -f "$CFG" ]; then
  sed -i "0,/password: ''/s//password: 'smoke'/" "$CFG"
  sed -i "0,/host: localhost/s//host: 127.0.0.1/" "$CFG"
fi
run log.txt    # 2. Start: mit Datenbank
echo "================ LOG ================"
cat log.txt
echo "================ CHECK ================"
FAIL=0
grep -qi "BungeeSystem" log.txt || { echo "::error::BungeeSystem nicht geladen"; FAIL=1; }
if grep -q "at de.crafterteam" log.txt; then grep -n -B3 "at de.crafterteam" log.txt | head -40; echo "::error::Stacktrace aus dem BungeeSystem"; FAIL=1; fi
grep -nE "Exception encountered when loading plugin|Error loading plugin BungeeSystem" log.txt && { echo "::error::Plugin-Ladefehler"; FAIL=1; }
grep -nE "SEVERE|WARNING" log.txt | head -30
exit $FAIL
