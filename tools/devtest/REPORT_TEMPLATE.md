# Devtest review: <phase / change>
Reviewer: read this file, open each screenshot listed, then decide ACCEPT or REVISE.

- Build: commit <hash>, assembleDebug / testDebugUnitTest / lintDebug: <pass/fail>
- Device: <serial> (<model>, Android <ver>, <w>x<h>, <abi>). Target: Redmi (ground truth) / WSA (software render, no HW codecs, blur not representative)
- Test media: /sdcard/Movies/Player1Test/ (<n> clips)
- Generated report: tools/devtest/out/<serial>/report.md

## Flow checklists (PASS / FAIL / not run)
### Library (flow-library.sh)
- [ ] App launches and keeps focus
- [ ] Library lists the test videos; header/nav pill render correctly
- Screenshots: out/<serial>/library-library.png
### Player (flow-player.sh)
- [ ] First video opens and plays
- [ ] Horizontal swipe scrubs; position/preview pill visible
- [ ] Back returns to the library, app alive
- Screenshots: player-play.png, player-scrub.png, player-after-back.png
### Settings (flow-settings.sh)
- [ ] Settings tab opens, scrolls, returns to Library
- Screenshots: settings-top.png, settings-scrolled.png
### Phase-specific checks
- [ ] <item from the plan's "Accept" line>

## Review of the four criteria
1. Spec met:
2. Fits the minimal/modern theme:
3. Consistent with the rest of the app:
4. Performs on par with other players (Redmi only):

## Logs
- out/<serial>/logcat-<flow>.txt; crash/ANR/StrictMode lines: <none / paste>

## Open issues
| # | Severity | Description | Screenshot/log | Owner |
|---|---|---|---|---|

## Not covered (needs the user / manual)
- Vault (FLAG_SECURE, PIN never typed by agents), PiP, background playback, rotation, notifications

## Decision
ACCEPT / REVISE: <reason>
