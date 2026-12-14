#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
(cd statemachine && node build.mjs)
mkdir -p backend/out
javac -encoding UTF-8 -d backend/out backend/src/machine/*.java
exec java -cp backend/out machine.Main . "${1:-8080}"
