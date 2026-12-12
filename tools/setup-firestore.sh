#!/usr/bin/env bash
# Run in Google Cloud Shell with the campus-sync-rapid project account.
set -euo pipefail
cd "$(dirname "$0")/.."
project=campus-sync-rapid
domain=mc.vjti.ac.in
url="https://firestore.googleapis.com/v1/projects/$project/databases/(default)/documents/colleges"
tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT

# Use the interactive deployment so the CLI can present any changes to existing indexes.
firebase deploy --only firestore --project "$project"
status=$(curl --silent --show-error --output "$tmp" --write-out '%{http_code}' "$url/$domain")
case "$status" in
  200) ;; # Preserve any existing campus data.
  404)
    payload=$(jq -n --arg domain "$domain" --arg now "$(date -u +%FT%TZ)" \
      '{fields: {name: {stringValue: "VJTI"}, emailDomains: {arrayValue: {values: [{stringValue: $domain}]}}, createdAt: {timestampValue: $now}}}')
    # createDocument cannot overwrite an existing document.
    status=$(curl --silent --show-error --output "$tmp" --write-out '%{http_code}' \
      -H "Authorization: Bearer $(gcloud auth print-access-token)" \
      -H 'Content-Type: application/json' --data "$payload" "$url?documentId=$domain")
    if [[ "$status" != 200 && "$status" != 409 ]]; then cat "$tmp" >&2; exit 1; fi
    ;;
  *) cat "$tmp" >&2; exit 1 ;;
esac
curl --fail --silent --show-error "$url/$domain" > "$tmp"
jq --exit-status --arg domain "$domain" \
  '(.fields.name.stringValue | length > 0) and any(.fields.emailDomains.arrayValue.values[]?; .stringValue == $domain)' \
  "$tmp" >/dev/null || { echo "Check the name and emailDomains fields on colleges/$domain." >&2; exit 1; }
echo "VJTI is readable by signup and accepts @$domain."
