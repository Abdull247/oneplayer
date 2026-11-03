#!/usr/bin/env bash
# logcat.sh [serial] start|stop|crashes
# start clears the device log buffer; stop saves it to out/<serial>/logcat.txt;
# crashes saves it and prints FATAL EXCEPTION / ANR / StrictMode / app error lines.
source "$(dirname "$0")/common.sh"
parse_serial "$@"; set -- "${REST[@]}"
case "${1:-}" in
  start) logcat_start && echo "logcat buffer cleared on $SERIAL" ;;
  stop) logcat_stop && echo "$OUT/logcat.txt ($(wc -l < "$OUT/logcat.txt") lines)" ;;
  crashes)
    logcat_stop
    lines="$(crash_lines "$OUT/logcat.txt")"
    if [ -n "$lines" ]; then echo "$lines"; exit 1; else echo "no crashes/ANR/StrictMode/app errors"; fi ;;
  *) die "usage: logcat.sh [serial] start|stop|crashes" ;;
esac
