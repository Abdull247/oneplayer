#!/usr/bin/env bash
# List adb devices (tries to connect WSA first) with model, Android version, screen size, ABI.
source "$(dirname "$0")/common.sh"
"$ADB" connect "$WSA_ADDR" 2>&1 | tr -d '\r' | sed 's/^/WSA: /'
"$ADB" devices | tr -d '\r' | awk 'NR>1 && NF && $2!="device"' | sed 's/^/not usable: /'
devs="$(list_devices)"
[ -n "$devs" ] || die "no usable device. Phone: check USB/authorisation. WSA: start it and enable Developer mode (docs/TESTING.md)"
for s in $devs; do
  SERIAL="$s"
  echo "$s: $(device_summary)"
done
