# Device testing harness

Scripts live in `tools/devtest/` (Git Bash). Output (screenshots, UI dumps, logs, reports) goes to `tools/devtest/out/<serial>/` and is gitignored (`:` in a serial becomes `_`).

## Targets
1. **Redmi over USB** (Android 14): ground truth for hardware decoding, blur quality, gestures, PiP, background playback, notifications. Enable USB debugging and accept the RSA prompt.
2. **WSA 2407.40000.4.0** (Android 13) at `127.0.0.1:58526`: quick PC-side iteration for layouts, navigation, settings, dialogs, library filters. Limits: software rendering and decoding (performance and blur quality are not representative), x86_64 with ARM translation (ARM-only native libraries such as a future FFmpeg may not run), no Google services, no PiP/biometrics guarantee.

## Starting WSA
1. Start WSA (open the WSA Settings app, or launch any Android app from the Start menu).
2. In WSA Settings turn on **Developer mode**. The address (normally `127.0.0.1:58526`) is shown under it. Accept the adb prompt if one appears.
3. `tools/devtest/devices.sh` runs `adb connect 127.0.0.1:58526` and lists every device.

## Choosing a device
Every script takes the serial as its first argument, or reads `ANDROID_SERIAL`. With one device attached it is picked automatically. Override adb with `ADB=...`.
```
tools/devtest/install.sh 127.0.0.1:58526 --build
ANDROID_SERIAL=<phone-serial> tools/devtest/run-all.sh
```

## Scripts
| Script | Use |
|---|---|
| `devices.sh` | connect WSA, list devices with model, Android, screen, ABI |
| `install.sh [serial] [--build]` | optional `assembleDebug`, `install -r`, grant media permission, launch |
| `shot.sh [serial] <name>` | screenshot; warns when blank (secure screen) |
| `ui.sh [serial] dump / tap-text / tap-desc / tap x y / swipe dir / back` | uiautomator driven input, screen-size independent |
| `logcat.sh [serial] start / stop / crashes` | clear, save, grep FATAL/ANR/StrictMode/app errors |
| `media.sh [serial] push [dir] / clean` | push test clips to `/sdcard/Movies/Player1Test/` (default `./testmedia`), remove only that folder |
| `flow-library.sh`, `flow-player.sh`, `flow-settings.sh` | scripted flows, write `report-<flow>.md` |
| `run-all.sh [serial]` | devices, install, three flows, combined `report.md` |

Flows need at least one video in the library (use `media.sh push`). Review with `tools/devtest/REPORT_TEMPLATE.md`.

## Guard rails
- Never touch the user's own videos. Test media lives only in `/sdcard/Movies/Player1Test/`.
- After any rotation test restore auto-rotate: `adb shell settings put system accelerometer_rotation 1`.
- Vault screens are FLAG_SECURE: screenshots are blank. Verify the vault by uiautomator dumps and logcat. Never type the PIN or recovery answers.
- One Gradle invocation at a time (memory-constrained machine).
- Do not install anything outside the SDK/WSA tools without asking.
- A passing flow is not proof that playback is right; separate "compiled", "tests passed" and "checked on device" in reports.
