#!/usr/bin/env bash
# install.sh [serial] [--build]: (build,) install -r, grant permissions, launch.
source "$(dirname "$0")/common.sh"
build=0; args=()
for x in "$@"; do if [ "$x" = "--build" ]; then build=1; else args+=("$x"); fi; done
parse_serial "${args[@]}"

APK="$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk"
if [ "$build" = 1 ]; then
  # MSYS_NO_PATHCONV (set in common.sh for adb paths) breaks java.exe's classpath under Git Bash
  (cd "$REPO_ROOT" && unset MSYS_NO_PATHCONV MSYS2_ARG_CONV_EXCL && export JAVA_HOME="${JAVA_HOME:-/c/Program Files/Android/Android Studio/jbr}" && ./gradlew --no-daemon assembleDebug) || die "build failed"
fi
[ -f "$APK" ] || die "no APK at $APK (run with --build)"

a install -r "$(cygpath -m "$APK" 2>/dev/null || echo "$APK")" | tr -d '\r' | tail -2
api="$(sh_ getprop ro.build.version.sdk)"
if [ "$api" -ge 33 ]; then
  a shell pm grant "$PKG" android.permission.READ_MEDIA_VIDEO
  a shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null
else
  a shell pm grant "$PKG" android.permission.READ_EXTERNAL_STORAGE
fi
a shell input keyevent KEYCODE_WAKEUP
launch_app
echo "Installed and launched on $SERIAL (API $api)"
