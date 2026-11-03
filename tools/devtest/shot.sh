#!/usr/bin/env bash
# shot.sh [serial] <name>: screenshot to out/<serial>/<name>.png
source "$(dirname "$0")/common.sh"
parse_serial "$@"; set -- "${REST[@]}"
[ -n "${1:-}" ] || die "usage: shot.sh [serial] <name>"
take_shot "$1"
