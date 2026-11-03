#!/usr/bin/env bash
# ui.sh [serial] dump | tap-text <t> | tap-desc <d> | tap <x> <y> | swipe up|down|left|right | back
source "$(dirname "$0")/common.sh"
parse_serial "$@"; set -- "${REST[@]}"
cmd="${1:-}"; [ -n "$cmd" ] || die "usage: ui.sh [serial] dump|tap-text|tap-desc|tap|swipe|back"
case "$cmd" in
  dump)
    ui_dump || die "uiautomator dump failed (screen off, or a secure screen?)"
    echo "Full dump: $OUT/ui.xml   (* = clickable)"
    awk '{
      t = d = r = b = c = " "
      if (match($0, / text="[^"]*"/))         t = substr($0, RSTART+7, RLENGTH-8)
      if (match($0, / content-desc="[^"]*"/)) d = substr($0, RSTART+15, RLENGTH-16)
      if (match($0, / resource-id="[^"]*"/))  r = substr($0, RSTART+14, RLENGTH-15)
      if (match($0, / bounds="[^"]*"/))       b = substr($0, RSTART+9, RLENGTH-10)
      if (index($0, "clickable=\"true\"")) c = "*"
      if (t != " " || d != " " || c == "*") printf "%s text=[%s] desc=[%s] id=[%s] %s\n", c, t, d, r, b }' "$OUT/ui.nodes" ;;
  tap-text) tap_attr text "${2:?text}" ;;
  tap-desc) tap_attr content-desc "${2:?desc}" ;;
  tap) tap_xy "${2:?x}" "${3:?y}" ;;
  swipe) swipe_dir "${2:-}" ;;
  back) a shell input keyevent KEYCODE_BACK ;;
  *) die "unknown command $cmd" ;;
esac
