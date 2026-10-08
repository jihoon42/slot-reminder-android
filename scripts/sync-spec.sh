#!/bin/sh
# Copies the server's OpenAPI spec into api/ and records which server commit it came from
# (docs/app-android.md §2). The API models and calls are kept in line with that copy.
#
# Usage: scripts/sync-spec.sh [path-to-server-repo]     default: ../server (sibling of this repo), or $SERVER_DIR
set -eu

here=$(cd "$(dirname "$0")/.." && pwd)
server=${1:-${SERVER_DIR:-$here/../server}}
src="$server/api/openapi.yaml"
dst="$here/api"

if [ ! -f "$src" ]; then
    echo "sync-spec: $src not found — pass the server repo path as the first argument" >&2
    exit 1
fi

commit=$(git -C "$server" rev-parse HEAD)
suffix=""
if ! git -C "$server" diff --quiet HEAD -- api/openapi.yaml; then
    suffix="-dirty"
fi

mkdir -p "$dst"
cp "$src" "$dst/openapi.yaml"
chmod 644 "$dst/openapi.yaml"
printf '%s%s\n' "$commit" "$suffix" > "$dst/openapi.commit"
echo "sync-spec: copied api/openapi.yaml from server commit ${commit}${suffix}"
