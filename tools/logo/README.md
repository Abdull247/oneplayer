# oneplayer logo assets

Source of truth: the Figma export in `figma/` (`mark-play.svg` 420x420 circle logo, `mark-branding.svg` 500x500 wordmark variant).

| File | What |
|---|---|
| `mark.svg` | Mark without the circle, 256 square viewBox (`107 87 256 256`), parts `fill`, `base`, `accent` |
| `mark-circle.svg` | The 420 circle logo (source for the legacy launcher PNGs) |
| `wordmark.svg` | "one" + mark as the p + "layer", text outlined (Inter Regular, SIL OFL 1.1, `font/OFL.txt`) |
| `wordmark-text.json` | Outlined glyph paths for "one" and "layer" (committed output of `outline-text.mjs`) |

Generated (never hand-edit): the three SVGs above, `app/.../ui/icons/P1Logo.kt`, `res/drawable/ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`.

## Regenerate
```
node tools/logo/gen-logo.mjs
```
No dependencies. To change the wordmark text or font size, run `outline-text.mjs` first (needs `opentype.js`, not a project dependency: `npm i --prefix <tmp> opentype.js`, then `NODE_PATH=<tmp>/node_modules node tools/logo/outline-text.mjs`).

Wordmark gaps: `GAP_BEFORE` 48 ("one" to the mark) and `GAP_AFTER` 32 (mark to "layer") units, exported as `P1Logo.ONE_GAP`/`LAYER_GAP`. Geometry constants (safe zone scale, viewport) are at the top of `gen-logo.mjs`; `P1LogoTest` checks them.

App-start intro (`BrandIntro`, timing in `BrandIntroTimeline`): the lockup is held, then the letters and the stem retract into the mark (the pole goes back to the plain play mark) and the mark shrinks onto the real nav Play button (phone) or Resume mark (rail) before handing over to it. The mark's optical centre `MARK_CENTRE_X/Y` of the wordmark frame is the pivot of the flight, so the landing size is `markSize / VIEWPORT` px per unit (see DESIGN_STANDARDS.md, Splash and intro).

## Legacy launcher PNGs (`mipmap-*/ic_launcher.png`, `ic_launcher_round.png`)
Render `mark-circle.svg` (the mark is drawn at `CIRCLE_MARK_SCALE`, the launcher's mark-to-circle ratio) at 48, 72, 96, 144, 192 px with a transparent background, for example with Edge headless:
`msedge --headless --default-background-color=00000000 --screenshot=out.png --window-size=192,192 file:///.../r.html` where `r.html` is an `<img src="mark-circle.svg" width=192 height=192>` page with `margin:0`. API 26+ uses the adaptive icon in `mipmap-anydpi-v26`.
