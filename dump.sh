#!/usr/bin/env bash
#
# dump.sh - write one text file with the whole project, for AI analysis.
#
#   ./dump.sh out.txt
#
# Source and text files are written as "path + contents". Binary and
# unrecognised files are written as a path only, under a separate heading.
# All paths are relative to the project root, which is printed at the top.

set -euo pipefail

if [ "$#" -ne 1 ]; then
  echo "usage: $(basename "$0") <output-file>" >&2
  exit 2
fi

root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

out="$1"
case "$out" in
  /*) : ;;
  *) out="$PWD/$out" ;;
esac
mkdir -p -- "$(dirname -- "$out")"
: > "$out"

list_tmp="$(mktemp "${TMPDIR:-/tmp}/dump.XXXXXX")"
trap 'rm -f -- "$list_tmp"' EXIT

# Files that are plain text and worth dumping with their contents.
is_text() {
  local name ext
  name="${1##*/}"
  case "$name" in
    gradlew|gradlew.bat|Makefile|Dockerfile|CMakeLists.txt) return 0 ;;
    LICENSE*|LICENCE*|NOTICE*|COPYING*|README*|CHANGELOG*|CONTRIBUTING*) return 0 ;;
  esac
  ext="${name##*.}"
  if [ "$ext" = "$name" ]; then
    return 1
  fi
  ext="$(printf '%s' "$ext" | tr 'ABCDEFGHIJKLMNOPQRSTUVWXYZ' 'abcdefghijklmnopqrstuvwxyz')"
  case "$ext" in
    kt|kts|java|xml|gradle|pro|toml|properties|yml|yaml|json|json5|\
    sh|bash|bat|cmd|ps1|c|h|cc|cpp|cxx|hpp|hh|cmake|mk|md|markdown|txt|\
    csv|tsv|ini|cfg|conf|sql|js|mjs|cjs|ts|tsx|jsx|html|htm|css|scss|\
    svg|gitignore|gitattributes|editorconfig|env|version|map|pem|pub|\
    patch|diff|rst) return 0 ;;
  esac
  return 1
}

{
  echo "################################################################################"
  echo "# project dump"
  echo "# root: $root"
  echo "# generated: $(date -u '+%Y-%m-%d %H:%M:%S UTC')"
  echo "# not walked: .git build .gradle .kotlin .idea captures .cxx .externalNativeBuild node_modules .aicode"
  echo "################################################################################"
} >> "$out"

count_text=0
count_listed=0

while IFS= read -r file; do
  if [ "$file" = "$out" ]; then
    continue
  fi
  rel="${file#"$root"/}"
  if is_text "$file"; then
    count_text=$((count_text + 1))
    {
      echo
      echo "================================================================================"
      echo "== FILE: $rel"
      echo "================================================================================"
      cat -- "$file"
      echo
    } >> "$out"
  else
    count_listed=$((count_listed + 1))
    printf '%s\n' "$rel" >> "$list_tmp"
  fi
done < <(
  find "$root" \
    \( -type d \( -name .git -o -name build -o -name .gradle -o -name .kotlin \
       -o -name .idea -o -name captures -o -name .cxx -o -name .externalNativeBuild \
       -o -name node_modules -o -name .aicode \) -prune \) \
    -o -type f -print | LC_ALL=C sort
)

{
  echo
  echo "================================================================================"
  echo "== NOT DUMPED (binary or unrecognised) - path only"
  echo "================================================================================"
  cat -- "$list_tmp"
  echo
  echo "================================================================================"
  echo "== summary: $count_text files with contents, $count_listed files path-only"
  echo "================================================================================"
} >> "$out"

echo "wrote $out ($count_text with contents, $count_listed path-only)"
