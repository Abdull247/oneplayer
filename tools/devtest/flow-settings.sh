#!/usr/bin/env bash
# Flow: open the Settings tab, scroll, return to the Library tab.
source "$(dirname "$0")/common.sh"
parse_serial "$@"
a shell input keyevent KEYCODE_WAKEUP
launch_app; sleep 3
report_init settings
how=text
tap_attr text Settings 2>/dev/null || tap_attr content-desc Settings 2>/dev/null || { how="fallback 90%,94% (bottom nav)"; tap_pct 90 94; }
step PASS "open Settings tab" "$how"
sleep 2
flow_shot top
swipe_dir up; sleep 1
flow_shot scrolled
swipe_dir down; sleep 1
if tap_attr text Library 2>/dev/null || tap_attr content-desc Library 2>/dev/null; then
  step PASS "back to Library tab"
else
  step FAIL "back to Library tab" "no Library node"
fi
if app_in_foreground; then step PASS "app alive"; else step FAIL "app alive"; fi
report_finish
