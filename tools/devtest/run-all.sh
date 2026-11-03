#!/usr/bin/env bash
# run-all.sh [serial]: devices, install (no build), three flows, combined report.md
source "$(dirname "$0")/common.sh"
parse_serial "$@"
D="$DEVTEST_DIR"
"$D/devices.sh" || true
"$D/install.sh" "$SERIAL" || die "install failed"
sleep 3
rc=0
for f in library player settings; do "$D/flow-$f.sh" "$SERIAL" || rc=1; done
{
  echo "# Devtest report"
  echo "Date: $(date '+%Y-%m-%d %H:%M')  Device: $SERIAL ($(device_summary))"
  echo "Commit: $(git -C "$REPO_ROOT" rev-parse --short HEAD 2>/dev/null)"
  echo
  for f in library player settings; do cat "$OUT/report-$f.md"; echo; done
} > "$OUT/report.md"
echo "Combined report: $OUT/report.md"
exit $rc
