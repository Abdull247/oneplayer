#!/usr/bin/env bash
# media.sh [serial] push [dir] | clean
# Only ever touches /sdcard/Movies/Player1Test/. Never the user's own videos.
source "$(dirname "$0")/common.sh"
parse_serial "$@"; set -- "${REST[@]}"
DEST=/sdcard/Movies/Player1Test
case "${1:-}" in
  push)
    src="${2:-./testmedia}"
    [ -d "$src" ] || die "test media folder not found: $src"
    a shell mkdir -p "$DEST"
    a push "$(cygpath -m "$src" 2>/dev/null || echo "$src")/." "$DEST/" | tail -1
    for f in "$src"/*; do
      [ -f "$f" ] && a shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$DEST/$(basename "$f")" >/dev/null
    done
    echo "Pushed to $DEST. On Android 11+ the broadcast may be ignored; pull-to-refresh in the app's library if the files do not show." ;;
  clean)
    a shell rm -rf "$DEST"
    a shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$DEST" >/dev/null
    echo "Removed $DEST" ;;
  *) die "usage: media.sh [serial] push [dir] | clean" ;;
esac
