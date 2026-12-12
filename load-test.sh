#!/usr/bin/env bash
# usage: ./load-test.sh <auctionId> [equal|distinct]
# equal   : 100 users bid the SAME amount at the same instant -> exactly one 200, ninety-nine 409
# distinct: 100 users bid 101..200 at once                  -> final highest must be 200
# Goes through the gateway: registers/logs in user_1..user_100 first (slow on purpose, see sleep), then bids.
# The auction must be OPEN long enough: create it with durationSeconds=600 or more.
BASE=${BASE:-localhost:8080}
ID=${1:?auctionId}; MODE=${2:-equal}
TMP=$(mktemp)
for i in $(seq 1 100); do
  if [ "$MODE" = equal ]; then AMOUNT=5000; else AMOUNT=$((100 + i)); fi
  U=user_$i
  curl -s -o /dev/null -XPOST "$BASE/auth/register" -H 'Content-Type: application/json' \
       -d "{\"username\":\"$U\",\"email\":\"$U@load.test\",\"fullName\":\"Load $i\",\"password\":\"loadtest123\"}"   # ignored if it exists
  TOKEN=$(curl -s -XPOST "$BASE/auth/login" -H 'Content-Type: application/json' -d "{\"username\":\"$U\",\"password\":\"loadtest123\"}" \
          | sed -E 's/.*"token":"([^"]+)".*/\1/')
  echo "$TOKEN $AMOUNT" >> "$TMP"
  sleep 0.6      # /auth is rate limited per IP (2/s): setting up 100 users takes about a minute and a half
done
export BASE ID
xargs -P 100 -L1 sh -c 'curl -s -o /dev/null -w "%{http_code}\n" -X POST "$BASE/api/auctions/$ID/bids" \
  -H "Content-Type: application/json" -H "Authorization: Bearer $0" -d "{\"amount\": $1}"' < "$TMP" | sort | uniq -c
rm -f "$TMP"
echo; curl -s "$BASE/api/auctions/$ID"; echo
