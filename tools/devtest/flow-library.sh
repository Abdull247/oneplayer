#!/usr/bin/env bash
# Flow: cold-launch the app and screenshot the library.
source "$(dirname "$0")/common.sh"
parse_serial "$@"
a shell input keyevent KEYCODE_WAKEUP
a shell am force-stop "$PKG"
report_init library
launch_app; sleep 4
if app_in_foreground; then step PASS "app in foreground"; else step FAIL "app in foreground" "Player1 has no focus (permission dialog?)"; fi
flow_shot library
if ui_dump; then
  step PASS "ui dump" "$(wc -l < "$OUT/ui.nodes") nodes"
  if ui_find text Library >/dev/null || ui_find content-desc Library >/dev/null; then
    step PASS "Library tab visible"
  else
    step FAIL "Library tab visible" "no node named Library"
  fi
else
  step FAIL "ui dump" "uiautomator failed"
fi
report_finish
