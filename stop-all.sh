#!/usr/bin/env bash
cd "$(dirname "$0")"
[ -f .pids ] || { echo "nothing to stop"; exit 0; }
while read -r pid name; do
  # kill the maven process and the Spring Boot JVM it started
  pkill -TERM -P "$pid" 2>/dev/null; kill "$pid" 2>/dev/null && echo "stopped $name"
done < .pids
rm -f .pids
