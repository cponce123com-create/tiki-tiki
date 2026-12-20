#!/usr/bin/env bash
set -euo pipefail
umask 077
: "${KEY:?}" "${PASS:?}" "${ALIAS:?}" "${CERT:?}"
ks=$(mktemp)
trap 'rm -f "$ks"' EXIT
printf %s "$KEY" | base64 -d > "$ks"
unset KEY
signer=$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -1)
"$signer" sign --ks "$ks" --ks-key-alias "$ALIAS" --ks-pass env:PASS --key-pass env:PASS --out "$2" "$1"
"$signer" verify "$2"
digest=$(java -cp "$(dirname "$signer")/lib/apksigner.jar" scripts/CheckApk.java "$2")
if [[ -z "$digest" || "$digest" != "$CERT" ]]; then
  rm -f "$2" "$2.idsig"
  echo "Certificado distinto al registrado" >&2
  exit 1
fi
echo "Certificado verificado: $digest"
