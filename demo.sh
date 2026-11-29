#!/usr/bin/env bash
# Sends every sample invoice to a running prototype and prints where each one ends up.
#   ./demo.sh                       (app on http://localhost:8080, demo tenant)
#   BASE=http://host:8080 KEY=ek_... ./demo.sh
set -euo pipefail
BASE=${BASE:-http://localhost:8080}
KEY=${KEY:-demo-key-123}
cd "$(dirname "$0")"

for f in samples/*.xml; do
  res=$(curl -s -X POST "$BASE/api/v1/documents" -H "X-Api-Key: $KEY" -H "Content-Type: application/xml" --data-binary @"$f")
  id=$(echo "$res" | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
  st=$(echo "$res" | python3 -c 'import json,sys; print(json.load(sys.stdin)["status"])')
  printf '%-36s %-38s %s\n' "$(basename "$f")" "$id" "$st"
  echo "$id $(basename "$f")" >> /tmp/eroute-demo-ids.$$
done

echo; echo "Waiting 8 s for routing, transport and receipts..."; sleep 8; echo
while read -r id name; do
  curl -s "$BASE/api/v1/documents/$id" -H "X-Api-Key: $KEY" | python3 -c '
import json, sys
d = json.load(sys.stdin)
note = d.get("receiptRef") or d.get("lastError") or ""
print("%-36s %-10s %-7s %s" % (sys.argv[1], d["status"], d.get("channel") or "-", note))' "$name"
done < /tmp/eroute-demo-ids.$$
rm -f /tmp/eroute-demo-ids.$$
