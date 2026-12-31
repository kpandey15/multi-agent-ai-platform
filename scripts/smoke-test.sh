#!/usr/bin/env bash
# Signs up, starts a conversation and checks that a streamed reply arrives and is saved.
set -euo pipefail
BASE="${1:-http://localhost:3000}"
field() { python3 -c "import json,sys; print(json.load(sys.stdin)[sys.argv[1]])" "$1"; }

echo "Waiting for the API..."
for i in $(seq 1 60); do
  code=$(curl -s -o /dev/null -w '%{http_code}' "$BASE/api/conversations" || true)
  [ "$code" = 401 ] && break   # 401 means the gateway is up and protecting the route
  [ "$i" = 60 ] && { echo "API not ready (last status $code)"; exit 1; }
  sleep 3
done

email="smoke-$(date +%s)@example.com"
for i in $(seq 1 20); do
  auth=$(curl -sf -H 'Content-Type: application/json' "$BASE/api/auth/register" \
    -d "{\"name\":\"Smoke Test\",\"email\":\"$email\",\"password\":\"smoke-test-pass\"}") && break
  sleep 3
done
auth_header="Authorization: Bearer $(printf %s "$auth" | field token)"
id=$(curl -sf -X POST -H "$auth_header" "$BASE/api/conversations" | field id)

stream=$(curl -sfN --max-time 300 -H "$auth_header" -H 'Content-Type: application/json' \
  "$BASE/api/conversations/$id/messages" -d '{"content":"Write a Java method that reverses a string"}')
printf '%s\n' "$stream" | head -20
grep -q '^event: *token' <<<"$stream"
grep -q '^event: *done' <<<"$stream"

count=$(curl -sf -H "$auth_header" "$BASE/api/conversations/$id/messages" | python3 -c 'import json,sys; print(len(json.load(sys.stdin)))')
[ "$count" = 2 ] || { echo "Expected 2 saved messages, found $count"; exit 1; }
echo "Smoke test passed"
