# Shared helpers for tools/devtest scripts. Source this file; do not run it.
# Requires Git Bash on Windows. Override adb with $ADB.

ADB="${ADB:-adb}"
export JAVA_HOME="${JAVA_HOME:-/c/Program Files/Android/Android Studio/jbr}"
export MSYS_NO_PATHCONV=1 MSYS2_ARG_CONV_EXCL='*'   # keep /sdcard/... paths intact

PKG=com.player1.app
WSA_ADDR=127.0.0.1:58526
DEVTEST_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$DEVTEST_DIR/../.." && pwd)"
BLANK_MAX_BYTES="${BLANK_MAX_BYTES:-30000}"   # screenshots below this are flagged as probably blank/secure

die() { echo "ERROR: $*" >&2; exit 1; }

{ [ -x "$ADB" ] || command -v "$ADB" >/dev/null 2>&1; } || die "adb not found at $ADB (set \$ADB)"

list_devices() { "$ADB" devices | tr -d '\r' | awk 'NR>1 && $2=="device"{print $1}'; }

# Sets SERIAL, OUT and REST (remaining args). A first arg is taken as the serial
# if it is a connected device or looks like host:port; otherwise $ANDROID_SERIAL
# or the only connected device is used.
parse_serial() {
  REST=("$@")
  local first="${1:-}"
  if [ -n "$first" ] && { list_devices | grep -qxF -- "$first" || [[ "$first" == *:[0-9]* ]]; }; then
    SERIAL="$first"; REST=("${@:2}")
  elif [ -n "${ANDROID_SERIAL:-}" ]; then
    SERIAL="$ANDROID_SERIAL"
  else
    local devs n
    devs="$(list_devices)"
    n=$(printf '%s' "$devs" | grep -c .)
    [ "$n" -ge 1 ] || die "no device attached. Plug in the phone, or start WSA and run tools/devtest/devices.sh"
    [ "$n" -eq 1 ] || die "several devices attached; pass a serial or set ANDROID_SERIAL:"$'\n'"$devs"
    SERIAL="$devs"
  fi
  list_devices | grep -qxF -- "$SERIAL" || die "device '$SERIAL' is not connected/authorised (see devices.sh)"
  export ANDROID_SERIAL="$SERIAL"
  OUT="$DEVTEST_DIR/out/${SERIAL//:/_}"   # ':' is illegal in Windows file names
  mkdir -p "$OUT"
}

a() { "$ADB" -s "$SERIAL" "$@"; }
sh_() { a shell "$@" | tr -d '\r'; }

device_summary() {
  echo "$(sh_ getprop ro.product.model) | Android $(sh_ getprop ro.build.version.release) (API $(sh_ getprop ro.build.version.sdk)) | $(sh_ wm size | tail -1 | sed 's/.*: //') | $(sh_ getprop ro.product.cpu.abi)"
}

screen_size() { # sets SW SH
  local s; s="$(sh_ wm size | tail -1 | grep -o '[0-9]*x[0-9]*')"
  SW="${s%x*}"; SH="${s#*x}"
}

launch_app() { a shell am start -n com.player1.app/.MainActivity >/dev/null 2>&1; }
app_in_foreground() { sh_ dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | grep -q "$PKG"; }

# Screenshot to $OUT/<name>.png. Prints the path. Returns 2 if it looks blank/secure.
take_shot() {
  local f="$OUT/$1.png" size
  a exec-out screencap -p > "$f" 2>/dev/null || return 1
  size=$(wc -c < "$f")
  echo "$f"
  if [ "$size" -lt "$BLANK_MAX_BYTES" ]; then
    echo "WARNING: $f is only $size bytes: probably blank (FLAG_SECURE screen such as the vault, or screen off)" >&2
    return 2
  fi
}

# --- UI helpers (uiautomator) ---
ui_dump() {
  local i
  for i in 1 2 3; do
    if a shell uiautomator dump /sdcard/p1_ui.xml >/dev/null 2>&1 \
       && a pull /sdcard/p1_ui.xml "$(cygpath -m "$OUT/ui.xml" 2>/dev/null || echo "$OUT/ui.xml")" >/dev/null 2>&1; then
      sed 's/<node/\n<node/g' "$OUT/ui.xml" | grep '^<node' > "$OUT/ui.nodes"
      return 0
    fi
    sleep 1
  done
  return 1
}

# ui_find <text|content-desc|resource-id> <value>: prints "x y" of the node centre (exact match first, then contains).
ui_find() {
  local mode out
  for mode in exact fuzzy; do
    out=$(awk -v a="$1" -v v="$2" -v mode="$mode" '
      { if (match($0, " " a "=\"[^\"]*\"")) {
          s = substr($0, RSTART + length(a) + 3, RLENGTH - length(a) - 4)
          ok = (mode == "exact") ? (s == v) : (v != "" && index(tolower(s), tolower(v)) > 0)
          if (ok && match($0, /bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"/)) {
            b = substr($0, RSTART, RLENGTH); gsub(/[^0-9]+/, " ", b); split(b, n, " ")
            print int((n[1] + n[3]) / 2), int((n[2] + n[4]) / 2); exit } } }' "$OUT/ui.nodes")
    [ -n "$out" ] && { echo "$out"; return 0; }
  done
  return 1
}

tap_xy() { a shell input tap "$1" "$2"; }
tap_pct() { screen_size; tap_xy $((SW * $1 / 100)) $((SH * $2 / 100)); }   # proportional fallback

# tap_attr <text|content-desc> <value>
tap_attr() {
  local c
  ui_dump || { echo "uiautomator dump failed" >&2; return 1; }
  c="$(ui_find "$1" "$2")" || { echo "no node with $1='$2'" >&2; return 1; }
  tap_xy $c
}

swipe_dir() { # up|down|left|right, in the middle of the screen
  screen_size
  local cx=$((SW / 2)) cy=$((SH / 2)) dx=$((SW / 3)) dy=$((SH / 3))
  case "$1" in
    up)    a shell input swipe $cx $((cy + dy)) $cx $((cy - dy)) 400 ;;
    down)  a shell input swipe $cx $((cy - dy)) $cx $((cy + dy)) 400 ;;
    left)  a shell input swipe $((cx + dx)) $cy $((cx - dx)) $cy 400 ;;
    right) a shell input swipe $((cx - dx)) $cy $((cx + dx)) $cy 400 ;;
    *) echo "swipe: up|down|left|right" >&2; return 1 ;;
  esac
}

# --- logcat ---
# start clears the device buffer; stop saves the buffer so far to a file (no background process).
logcat_start() { a logcat -c; }
logcat_stop() { a logcat -d -v time > "${1:-$OUT/logcat.txt}" 2>/dev/null; }
crash_lines() { # <logfile>
  grep -E 'FATAL EXCEPTION|ANR in|StrictMode' "$1"
  grep "$PKG" "$1" | grep -E ' [EF]/' | grep -vE 'FATAL EXCEPTION|ANR in|StrictMode'
}

# --- flow reports ---
report_init() { # <flow>
  FLOW="$1"; REPORT="$OUT/report-$FLOW.md"; FAILS=0; BODY=""
  logcat_start
}
step() { # PASS|FAIL <name> [detail]
  BODY+="| $1 | $2 | ${3:-} |"$'\n'
  [ "$1" = FAIL ] && FAILS=$((FAILS + 1))
  echo "$1: $2 ${3:-}"
}
flow_shot() { # <name>: screenshot as a step
  local p rc=0
  p="$(take_shot "$FLOW-$1")" || rc=$?
  case $rc in
    0) step PASS "screenshot $1" "${p#"$REPO_ROOT"/}" ;;
    2) step FAIL "screenshot $1" "${p#"$REPO_ROOT"/} looks blank" ;;
    *) step FAIL "screenshot $1" "screencap failed" ;;
  esac
}
report_finish() {
  local log="$OUT/logcat-$FLOW.txt" crashes
  logcat_stop "$log"
  crashes="$(crash_lines "$log" | head -40)"
  [ -z "$crashes" ] || FAILS=$((FAILS + 1))
  {
    echo "## Flow: $FLOW"
    echo "Device: $SERIAL ($(device_summary))"
    echo "Result: $([ "$FAILS" -eq 0 ] && echo PASS || echo "FAIL ($FAILS)")"
    echo
    echo "| Result | Step | Detail |"; echo "|---|---|---|"
    printf '%s' "$BODY"
    echo
    echo "Logcat: ${log#"$REPO_ROOT"/}"
    echo "Crash/ANR/StrictMode/app error lines:"
    echo '```'; echo "${crashes:-none}"; echo '```'
  } > "$REPORT"
  echo "Report: $REPORT"
  [ "$FAILS" -eq 0 ]
}
