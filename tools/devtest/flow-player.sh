#!/usr/bin/env bash
# Flow: open the first video, play, scrub with a horizontal swipe, go back.
# Needs at least one video in the library (see media.sh push).
source "$(dirname "$0")/common.sh"
parse_serial "$@"
a shell input keyevent KEYCODE_WAKEUP
launch_app; sleep 3
report_init player
screen_size

# First clickable, tile-sized node in the content area (20%-85% of the height); else proportional fallback.
how=uiautomator; xy=""
if ui_dump; then
  xy=$(awk -v W="$SW" -v H="$SH" '
    index($0, "clickable=\"true\"") && match($0, /bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"/) {
      b = substr($0, RSTART, RLENGTH); gsub(/[^0-9]+/, " ", b); split(b, n, " ")
      w = n[3] - n[1]; h = n[4] - n[2]; cy = (n[2] + n[4]) / 2
      if (w * h >= W * H * 0.04 && w < W * 0.98 && cy > H * 0.2 && cy < H * 0.85) {
        print int((n[1] + n[3]) / 2), int(cy); exit } }' "$OUT/ui.nodes")
fi
if [ -n "$xy" ]; then tap_xy $xy; else how="fallback 50%,35%"; tap_pct 50 35; fi
step PASS "tap first video" "$how"
sleep 4
if app_in_foreground; then step PASS "player open"; else step FAIL "player open"; fi
flow_shot play
a shell input swipe $((SW * 3 / 10)) $((SH / 2)) $((SW * 7 / 10)) $((SH / 2)) 800
sleep 1
flow_shot scrub
a shell input keyevent KEYCODE_BACK; sleep 2
if app_in_foreground; then step PASS "back to library, app alive"; else step FAIL "back to library, app alive"; fi
flow_shot after-back
report_finish
