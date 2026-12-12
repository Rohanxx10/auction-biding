#!/usr/bin/env bash
# Starts config-server, then discovery-server, then every other service in the background. Logs: logs/<service>.log
# Needs: docker compose up -d (Kafka, Redis, Zipkin) and a Maven build (the script builds it for you).
set -e
cd "$(dirname "$0")"
mkdir -p logs
mvn -q clean install -DskipTests

start() {
  nohup mvn -q -pl "$1" spring-boot:run > "logs/$1.log" 2>&1 &
  echo "$! $1" >> .pids
  echo "started $1 (pid $!)"
}
: > .pids
start config-server
sleep 15                                   # every other service reads its settings from here at startup
start discovery-server
sleep 15                                   # let Eureka come up before the others register
for s in user-service auction-service payment-service notification-service; do start "$s"; done
sleep 20
start api-gateway
echo "Eureka: http://localhost:8761   API: http://localhost:8080   (stop everything with ./stop-all.sh)"
