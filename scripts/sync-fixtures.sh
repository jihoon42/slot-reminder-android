#!/bin/sh
# Copies the iOS test fixtures — server responses with tokens and login codes removed — into
# app/src/test/resources/fixtures/ so both apps decode the same files (docs/app-android.md §2). Fixtures the iOS
# folder no longer has are removed; the iOS commit they came from is written next to them.
#
# Usage: scripts/sync-fixtures.sh [path-to-ios-repo]     default: ../ios (sibling of this repo), or $IOS_DIR
set -eu

here=$(cd "$(dirname "$0")/.." && pwd)
ios=${1:-${IOS_DIR:-$here/../ios}}
src="$ios/SlotRemindTests/Fixtures"
dst="$here/app/src/test/resources/fixtures"

if [ ! -d "$src" ]; then
    echo "sync-fixtures: $src not found — pass the iOS repo path as the first argument" >&2
    exit 1
fi

commit=$(git -C "$ios" rev-parse HEAD)
suffix=""
if ! git -C "$ios" diff --quiet HEAD -- SlotRemindTests/Fixtures; then
    suffix="-dirty"
fi

mkdir -p "$dst"
find "$dst" -name '*.json' -type f -delete
cp "$src"/*.json "$dst"/
chmod 644 "$dst"/*.json
printf '%s%s\n' "$commit" "$suffix" > "$dst/ios.commit"
count=$(find "$dst" -name '*.json' -type f | wc -l | tr -d ' ')
echo "sync-fixtures: copied $count fixtures from iOS commit ${commit}${suffix}"
