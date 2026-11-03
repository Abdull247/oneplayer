# oneplayer Design Standards

## Icon set
Source: `ui/icons/P1Icons.kt` (generated, do not edit by hand). The andrsrxn/icons set (MIT): 24 dp grid, 1.5 stroke, round caps, duotone (a 20% alpha fill under the outline). Names match the old Material names (`P1Icons.PlayArrow`).
- **Tint:** use `Icon(tint = ...)`; the per-path alpha is kept, so duotone survives any tint state below.
- **Filled = active:** use the filled variant (`SubtitlesFilled`, `HeadphonesFilled`, `PipFilled`, `VideoFilled`, `ClosedCaptioningFilled`) only where an on/off state exists (e.g. background playback on).
- **Sizes:** 20 dp in list rows and menus, 24 dp in bars and nav, 28 to 32 dp for player transport (seek, skip, play/pause), larger only for gesture indicators and empty states.
- **RTL:** directional icons (back arrow, chevrons) take `Modifier.mirrorInRtl()` (`ui/icons/IconModifiers.kt`).
- **Two-tone set (round 5):** `Library`/`Video` = video, list view = table-rows, `Amoled` = circle, `BackToList` = playlist, `RefreshLibrary` = folder-refresh, `Resume` = history, `SelectItems` = list-todo, `PlayNext` = playlist-first, `AddToQueue` = playlist-queue, `Customize` = toggles, `SkipForwardSeconds`/`SkipBackSeconds` = rotate-360-right/left (no number). Play buttons use the oneplayer mark.
- **Regenerate:** edit `tools/icons/icons.txt`, then `node tools/icons/gen-icons.mjs [--fetch]` (also writes the notification drawables `ic_notif_play_v2`, `ic_notif_vault_v2`).

## Icon States
All icons used across the app must adhere to one of the following 3 states:

1. **Disabled**
   - **Color Rule:** Deactivated button color/state.
   - **Code mapping:** MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
   - **Usage:** For inactive/disabled states, like the centre play button in the navbar when there's no video to resume.

2. **Active**
   - **Color Rule:** Muted Material You / theme color.
   - **Code mapping:** MaterialTheme.colorScheme.onSurfaceVariant
   - **Usage:** For regular active icons, such as the navbar buttons and context menu icons.

3. **Colored**
   - **Color Rule:** Most vibrant Material You / theme color.
   - **Code mapping:** MaterialTheme.colorScheme.primary
   - **Usage:** For hollow stroked buttons or highly emphasized icon buttons.

## Blurred Backgrounds (Frosted Glass)
Source: `ui/components/FrostedGlass.kt` (`GlassTier`, `FrostedGlassSpec`). Call sites pick a tier; they never pass a raw opacity.

| Tier | Blur | Tint | Border (outline colour) | Used for |
|---|---|---|---|---|
| **Bars** | 24 dp | 0.38 (light 0.68) | 0.12 (light 0.30) | Nav pill and rail, top bars, headers, selection bar, search bar |
| **Surface** | 40 dp | 0.62 (+0.10 over video on API < 31) | 0.18 | Dialogs, menus, popups, centre play/pause flash, volume/brightness/seek pills, side panels |

- **Tint colour:** white in light mode, black in dark mode (`FrostedGlass.kt:137-138`).
- **No blur available (API < 31, or no HazeState):** a flat tint, +0.15 over the normal tint (`FrostedGlassSpec.FallbackExtraTint`).
- **Popup corners:** 16 dp for dialogs and menus; 24 dp is the `frostedGlass` default.

### Screen header (collapsing, Bars tier)
Source: `ui/components/FrostedHeader.kt` (`CollapsingFrostedHeader`, `FrostedHeaderScreen`), `ui/components/HeaderCollapse.kt` (maths).
- **Extended:** large title, height 18% of the screen (at least 50 dp taller than the short bar).
- **Collapsed:** short bar, status bar plus 54 dp (48 dp in compact/landscape windows, which never expand). The title scales to 20/32 and the icon to 24/28 of their extended size.
- **Collapse driver:** scroll offset of the content (`headerScrollPx`, `collapseProgress`). Progress is read in layout and draw lambdas only.
- **Mask fade:** a Haze mask (on every API level) keeps blur, backdrop and tint solid to 50% of the header height and fades them to transparent at the bottom edge. No hard line.
- **Glass fades in with scroll:** at the top of the list (progress 0) the header is fully transparent: only the title over the ambient background, no blur, tint or edge. The whole glass layer (blur, backdrop, tint and fade tail) is drawn at alpha = collapse progress (Haze `alpha`, read in the effect lambda, no recomposition) and is fully present once collapsed. Compact windows never expand, so they always show full glass.
- **No header on the vault PIN screens:** `VaultScreen` returns before `FrostedHeaderScreen` for setup and unlock.

## Ambient background
Source: `ui/components/AmbientBackground.kt`, drawn once behind every screen (`AdaptiveNavShell.kt:275`).
- Two large soft radial glows, 85% of the short screen side in radius: blob 1 is the theme primary, blob 2 its complement (HSL hue + 180, kept visible with `ensureContrast` at 3:1; grey/white/black primaries fall back to a soft blue, hue 205). Their paths cross, so they overlap at times.
- **Animation:** each glow is its own layer, recorded once and moved by graphicsLayer translation (no re-record). The phase advances on a 16 ms tick (about 30 Hz with the frame wait) over a 36 s loop; the fastest axis takes 12 s and each axis swings 34% of the screen either side of its centre. Read only in the layer lambdas, so nothing recomposes.
- **Always animated** (there is no setting for it). **Static** (fixed phase, no ticking) when the system animator duration scale is 0, or when battery saver is on.
- **Glow alpha (primary / complement):** light 0.14 / 0.12 with both colours blended 35% toward white (`LightGlowLighten`; the contrast-darkened primary would muddy the near-white page); dark 0.26 / 0.22; AMOLED 0.17 / 0.15 (`ambientAlphas`).

## Glass cards
Source: `ui/components/GlassCard.kt` (`Modifier.glassCard`).
- Bars-tier tint and border, drawn flat. No blur per item (too expensive in lists).
- Dark mode uses a white 0.06 veil. Light mode uses the light Bars tint (0.68) and border (0.30).
- Corner radius 20 dp; the thumbnail inside uses 12 dp so the corners stay concentric.
- Selected card: primaryContainer at 0.5 alpha in place of the tint.

## Navbar (icons only)
Source: `ui/components/AdaptiveNavShell.kt` (`NavPill`, `NavRail`, `NavItem`, `PlayCircle`), geometry constants in `FrostedGlass.kt` (`floatingBarHeight`, `floatingBarRaise`, `floatingBarReserve`).
- **Order:** pill left to right: Library, Vault, centre Play, Search, Settings. Rail top to bottom: Resume, Library, Vault, Search, Settings. The phone pill is icon only; the tablet rail shows an 11 sp label under each of the five icons (24 dp icon, active label in the primary colour, semibold). No sliding indicator.
- **Active item:** the filled variant (`LibraryActive`, `VaultActive`, `SearchActive`, `SettingsActive`, generated from `icons.txt`) in the theme primary, springing from 0.85 to 1 with `Motion.indicator()` while the tint cross-fades; inactive items are the two-tone icon in onSurfaceVariant. Search is the active item while the search bar is open. Re-tapping the active tab dips the icon to 0.82 and springs back.
- **Centre Play (resume last video, pill only):** a 58 dp circle (50 dp in short windows) that rises 29% of its diameter (`PlayButtonRaiseFraction`) above the pill; it is `frostedGlass(Bars, CircleShape)`, so it has exactly the pill's tint, blur and 1 dp outline; no ring, no glow, no drop shadow; `OnePlayMark` at half its size with `optical = true`; scales to 0.9 while pressed; alpha 0.38 and not clickable when there is nothing to resume.
- **No drop shadows:** the app chrome (nav, mini player, sheets, cards, bars) uses border plus tint for separation, never `.shadow()`, `shadowElevation` or glows; only the Material defaults of dialogs and menus remain.
- **Notch:** the glass is `NotchedBarShape` (`NotchedBarShape.kt`): a concave arc 5 dp (`PlayButtonNotchGap`) larger than the button, eased into the edge with a 12 dp fillet, so the glass flows around the button. Blur, tint and border all follow the shape; the button sits in the notch. **Rail:** plain Bars glass, no cutout; Resume is an ordinary item (`OnePlayMark`, optical, with the label "Resume"), alpha 0.38 and not clickable when there is nothing to resume.
- **Pill size:** at most 330 dp wide (four equal icon slots of about 60 dp, each a full-height touch target, plus a centre gap of button + 2 x 5 dp gap + 4 dp), centred; tablets in portrait use the same pill. The rail keeps its full height and is 92 dp wide (content and the mini player inset by exactly that). The five 72 dp icon+label slots form one evenly spaced group centred in the height (inside the system bar insets); on a short window the group scrolls.
- **Optical centring:** the play mark is placed by its area centroid (the triangle's centroid, 1/3 from the flat edge: `P1Logo.CENTRE_X/Y`, computed in `tools/logo/gen-logo.mjs`), not its bounding box, in the nav button (`markBoxNudge`), the circle logo (`markCircleNudge`), the launcher foreground; `OpticalNudgeTest` covers it. Play and pause share one fixed box (`PlayPauseGlyph`: pause bars at full size, play mark at 90% with `optical = true`), so toggling never shifts the glyph; used by the controls button, the centre flash and the mini player.
- **Insets:** every screen clears the nav with `floatingBarReserve()` (pill + bottom gap + the 29% raise); the mini player overlay uses the same value.
- Theme picker (`settings/theme`) is a Settings sub-screen: the chrome stays and Settings is the active item.

## Light theme contrast
Source: `ui/theme/Theme.kt` (`getSchemeForSeed`, `hardenLightScheme`), `ui/components/FrostedGlass.kt` (`glassTierTint`, `glassBorderAlpha`, `effectiveGlassColor`). Light only; dark and AMOLED are unchanged.
- **Ratios against the page:** onSurface at least 12:1 (`LightOnSurfaceContrast`), onSurfaceVariant at least 7:1 against both background and surfaceVariant (`LightVariantContrast`), outline 4.5:1, primary 5:1 (`LightPrimaryContrast`, so the active nav icon keeps 4.5:1 over the tinted glass).
- **Dynamic (System) scheme:** `hardenLightScheme` applies the same pass to `dynamicLightColorScheme`, so it is not exempt.
- **Glass:** the Bars tier is a 0.68 white veil with a 0.30 outline border in light mode (nav pill and rail, headers, selection/search bars, cards), so bars read brighter than the content under them. Surface tier is unchanged.
- **Secondary text:** `secondaryTextAlpha(alpha)` raises text alphas (empty states, vault hints, watched titles) to at least 0.75 in light mode.
- **Tests:** `LightThemeContrastTest` checks every preset seed and the extreme seeds, the inactive/active nav icon against `effectiveGlassColor` (also over a mid-grey backdrop), and the dynamic pass.

## Dropdown menus
Source: `FrostedGlassDropdownMenu`, `DropdownMenuItem` in `ui/components/FrostedGlass.kt`.
- Surface tier, 16 dp corners, minimum width 112 dp, scale-and-fade animation.
- Height is capped to the popup window minus 32 dp and the menu scrolls, so the last row stays reachable in landscape.
- **Rows:** minimum 48 dp high (touch target), 12 dp gap between icon and label, 8 dp rounded highlight.


## Springy segmented selectors
Source: `ui/components/SpringySegmentedRow.kt` (`SegmentGeometry`). Used for the seek-amount chips (Settings), library tab and view mode, sort, and the theme mode selector.
- ONE shared pill behind the options, the flat translucent look of `navIndicatorColors` (`NavIndicatorSpec`, no stroke, no gloss) on a faint onSurface track; light/dark aware.
- **Motion:** `Motion.indicator()` spring on one fractional position, nav-indicator stretch/squash, overshoot clamped inside the track. Label and icon colours crossfade; the selected option grows by 24 dp when it has a trailing icon (sort arrow, widths from `sortChipWidths()`), and re-tapping it rotates the arrow 180 degrees with the same spring.
- **Inset and concentric rule:** the pill sits 4 dp from the track on all four sides at rest. The track radius is fully round and the pill radius is the track radius minus the inset, so the corners are concentric. The pill stretches only along the travel axis (capped at the widest option plus the inset) and squashes only thinner; it is never taller than the track minus both insets, and horizontal overshoot stops at the track edge.
- **Springs (round 5, slower):** indicator damping 0.55 / stiffness 260; elastic switch thumb 0.45 / 350 with the lagging edge (`elasticTrail`) 0.75 / 120; toggle 0.8 / 420; spatial 0.85 / 400.
- **Accessibility:** each option is `selectable` with `Role.RadioButton`, at least 48 dp high; `tick()` haptic on every tap.

## Theme reveal (motion exception)
Source: `ui/theme/ThemeReveal.kt`. Changing the theme mode, palette or custom colour in Appearance snapshots the UI, applies the change underneath, then opens a circular hole from the tapped control to the farthest corner.
- **1100 ms with the emphasised easing (`ThemeReveal.DurationMs`): the one exception to the 320 ms motion cap.** The same reveal runs for mode, palette, custom colour and AMOLED black changes (the AMOLED reveal originates at the switch).
- **Ring:** a soft ring in the new theme's primary colour (28 dp wide, 0.5 peak alpha) straddles the circle's edge and fades out as the circle reaches the corners.
- Instant when the animator scale is 0 or battery saver is on. Touches are swallowed while it runs. Status/nav bar icon colours switch when it ends (`holdSystemBars`).

## Theme hint
Source: `ThemeHint` in `ui/components/AdaptiveNavShell.kt` (`themeHintColor`). A very slight, flat theme-colour tint (no stroke): primary at 5% alpha in light mode and 7% in dark mode. It is blended into the springy selector pill fills (`navIndicatorColors`) and into the Bars-tier glass tint (nav, headers, selection bar). The Surface tier stays neutral.

## Fixed-width value labels
Source: `ui/components/ValueLabel.kt` (`FixedValueLabel`). Any text whose value changes while the user watches (slider value labels, seek pill, time labels) uses `FixedValueLabel`: tabular digits (`fontFeatureSettings = "tnum"`), end-aligned, and sized for the widest sample (for example `+88:88`, or `+8:88:88` once an hour-long value shows; the plus sign is wider than the minus). The row and the bar next to it must not move as the value changes. Gesture indicator text is one line with an ellipsis at large font sizes.

## Logo (oneplayer)
Source: `ui/icons/P1Logo.kt` (generated by `tools/logo/gen-logo.mjs`, never hand-edit), composables `OnePlayMark` and `OnePlayerWordmark` in `ui/components/OnePlayMark.kt`. Masters and regeneration steps: `tools/logo/README.md`.
- **Two parts:** `base` is the black stroke (left and top-left edge), `accent` is the green stroke (bottom, tip, upper-right edge) plus the triangle fill at 20% alpha. The gap where the top edge meets the tip is part of the design.
- **Colours in the app:** accent = the active theme's primary, base = onSurface (dark in light mode, white in dark mode). Over video the controls pass their own base colour (white) and keep the primary accent. The Figma colours (`#00630F`, black, `#ECFFE8`) only appear in the launcher icon and the SVG masters.
- **Circle:** `withCircle = true` draws the mark on primary at 13% over the surface with a 5/420 ring of primary at 50%, not the fixed `#ECFFE8`. Use the circle for brand moments only; a play icon at 20-28 dp is the mark without the circle at the same size.
- **Where the mark replaces `P1Icons.Play`:** context menu Play, mini player and player controls play button, play flash, gesture guide, Settings Playback header. `P1Icons.Play` and `Pause` stay as stroke icons (Pause everywhere).
- **Launcher:** adaptive icon (background `#ECFFE8`; foreground a 1 dp accent ring at 50% on the 72 dp visible circle plus the two-part mark scaled by `P1Logo.LAUNCHER_SCALE` 0.1376, so its farthest ink point is about 53% of the visible radius; single-colour monochrome layer with the ring), legacy PNGs rendered from `tools/logo/mark-circle.svg` (mark at `P1Logo.CIRCLE_MARK_SCALE`, the same ratio). Notification icon stays the single white play outline.
- **Splash and intro:** system splash (`Theme.Player1.Starting`, core-splashscreen, exit animation removed) shows only the start background (`splash_background`, light/dark by system) with an empty icon, so no logo is ever shown in a non-theme colour; then `BrandIntro` (once per process, about 2.4 s, tap or Back ends it; skipped for VIEW intents, restored sessions, animator scale 0 and battery saver). Timeline (`BrandIntroTimeline`): 150 ms background settle to the app theme background (only when it differs from the splash colour, otherwise skipped), 220 ms the circle mark scales (0.8 to 1, small overshoot) and fades in at the centre (192 dp circle, already accent = primary, base = onSurface, circle = primary tint), then "one" and "layer" slide out of the mark (880 ms, clipped to the outside of the mark so they emerge from its edges, small overshoot) while the mark's pole grows into the stem of the p (640 ms) and the circle grows to the branding frame's circle; 330 ms hold. Then the logo lands in the navbar (about 810 ms, total about 2.4 s): the letters slide back into the mark (320 ms, clipped at the mark edges again) and the stem retracts to the plain pole (300 ms); from 120 ms on the mark shrinks and flies along a quadratic arc (20% sideways bulge, emphasised-decelerate easing, 540 ms) to the exact bounds of the real nav button, while the intro background fades out (160 to 560 ms) to reveal the app and navbar composed underneath. The target reports itself through `BrandLanding` / `LocalBrandLanding` (`onGloballyPositioned`: optical centre, mark size, circle radius): phone = the raised Play button (circle radius = the button, mark = half of it), tablet rail = the Resume mark (no circle: the intro's circle fades out on the way). The real button is drawn at alpha 0 until the last 150 ms, then fades in under the mark while the intro's circle fades out; both read the same clock, and the intro is removed on the frame the button is complete (no jump). With nothing to resume the button settles at 0.38: the intro's mark alpha is chosen so the combined opacity goes linearly from 1 to 0.38 (`glyphAlpha`). No navbar to land on (bounds unknown): fade out 250 ms as before. Tap or Back: ends at once with the real button shown. The full lockup ink (circle, descender of the y, stem cap) is never clipped. No colour is interpolated except the background. Lockup gaps: `P1Logo.ONE_GAP` 48 and `LAYER_GAP` 32 units (were 34 and 20). One clock, two Canvases (background, logo layer). For a slow-motion check use `settings put global animator_duration_scale 8`.
