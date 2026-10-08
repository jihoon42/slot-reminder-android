#!/bin/sh
# Fails when app code uses something docs/design.md §2 forbids and a grep can see (design.md §8.2,
# app-android.md §2): colour literals and colour resources outside Tokens.kt, fixed font sizes and custom fonts
# outside Type.kt, shadows, gradients. A file opts out with a comment line containing "design-lint: allow" —
# ui/theme/Tokens.kt and ui/theme/Type.kt do, nothing else should.
#
# A name is matched only where it starts: `Color(0x` is forbidden, `Tokens.classColor(` is not.
# Test sources (app/src/test) are not checked: they may spell colours out to check the tokens.
#
# Usage: scripts/check-design.sh [directory]     default: app/src (main, debug and androidTest sources)
set -eu

here=$(cd "$(dirname "$0")/.." && pwd)
dir=${1:-$here/app/src}

if [ ! -d "$dir" ]; then
    echo "check-design: $dir is not a directory" >&2
    exit 2
fi

checked=$(mktemp)
trap 'rm -f "$checked"' EXIT
# Kotlin files outside the unit tests and without the opt-out marker, NUL-separated so any path survives.
find "$dir" -name '*.kt' -type f -not -path '*/src/test/*' -exec grep -L -F 'design-lint: allow' {} + \
    | tr '\n' '\0' > "$checked"

if [ ! -s "$checked" ]; then
    echo "check-design: no Kotlin files to check under $dir" >&2
    exit 2
fi

# Not the tail of a longer identifier.
start='(^|[^[:alnum:]_])'

findings=0
# Each line: what is forbidden, then the expression that finds it (@ = only where a name starts).
while IFS='|' read -r name expression; do
    [ -n "$name" ] || continue
    case $expression in
        @*) expression="$start${expression#@}" ;;
    esac
    # grep's own status is not used: with several xargs batches it only says that some batch had no match.
    matches=$(xargs -0 grep -n -E -e "$expression" /dev/null < "$checked" || true)
    if [ -n "$matches" ]; then
        printf '%s\n' "$matches" | while IFS= read -r line; do
            printf '%s    <- forbidden: %s\n' "${line#"$here"/}" "$name"
        done
        findings=$((findings + $(printf '%s\n' "$matches" | wc -l)))
    fi
done <<'PATTERNS'
Color(0x…) literal|@Color\(0[xX]
Color(red, green, blue) literal|@Color\([[:space:]]*[0-9.]+[fF]?[[:space:]]*,
Color(red = …) literal|@Color\([[:space:]]*(red|green|blue|alpha)[[:space:]]*=
Color.parseColor(|@Color\.parseColor\(
Color.Red … named colour|@Color\.(Red|Green|Blue|Yellow|Cyan|Magenta|Gray|LightGray|DarkGray)([^[:alnum:]_]|$)
colorResource(|@colorResource\(
fontSize =|@fontSize[[:space:]]*=
FontFamily(|@FontFamily\(
.shadow(|\.shadow\(
shadowElevation|@shadowElevation
gradient|[Gg]radient\(
PATTERNS

if [ "$findings" -gt 0 ]; then
    echo "check-design: $findings finding(s). Use a Material text style and a token from ui/theme/Tokens.kt (docs/design.md §2, §4, §8; app-android.md §2)." >&2
    exit 1
fi
