#!/usr/bin/env node
// Generates the oneplayer logo assets from the Figma export geometry (tools/logo/figma/*.svg):
//   tools/logo/mark.svg, mark-circle.svg, wordmark.svg   master SVGs
//   app/.../ui/icons/P1Logo.kt                           Compose ImageVectors (Base, Accent, WordmarkBase, WordmarkAccent) + geometry constants
//   app/src/main/res/drawable/ic_launcher_foreground.xml, ic_launcher_monochrome.xml
// Usage: node tools/logo/gen-logo.mjs      (no dependencies; the outlined wordmark text comes from wordmark-text.json,
// produced by outline-text.mjs). Legacy launcher PNGs: render mark-circle.svg (see README.md).
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '..', '..');
const outKt = join(root, 'app/src/main/java/com/player1/app/ui/icons/P1Logo.kt');
const drawables = join(root, 'app/src/main/res/drawable');

// ---- geometry (Figma "oneplayer logo", 420 frame; identical to figma/mark-play.svg) ----
const BASE = 'M224.5 143.86L164.247 107.125C156.25 102.249 146 108.005 146 117.371V324.631'; // black, left + top-left edge
const ACCENT = 'M146 324.631L316.695 220.561C324.366 215.884 324.366 204.746 316.695 200.069L254.5 162.15'; // green
const FILL = 'M321.796 203.169C326.91 206.287 326.91 213.713 321.796 216.831L157.665 316.899C152.333 320.149 145.5 316.312 145.5 310.068V109.932C145.5 103.688 152.333 99.8509 157.664 103.101L321.796 203.169Z';
const STROKE = 20;
const COLOR_ACCENT = '#00630F';
const COLOR_BASE = '#000000';
const COLOR_CIRCLE = '#ECFFE8';
const FRAME = 420;
// Tight square viewport around the mark (ink bounds x 136..334, y 95..335 plus a little air), used for the no-circle mark
const VX = 107, VY = 87, VSIZE = 256;
const r1 = (n) => +n.toFixed(1);
// Rounded play triangle (sharp vertices would be x 146..333.5); its area centroid is the mark's optical centre: 1/3 from the flat left edge
const TRI_LEFT_X = 145.5, TRI_TIP_X = 330, TRI_TOP_Y = 100, TRI_BOTTOM_Y = 320.6;
const INK_CX = 235, INK_CY = 215;   // centre of the ink bounding box in the 420 frame (the no-circle viewport is centred on it)
const CX = r1((2 * TRI_LEFT_X + TRI_TIP_X) / 3), CY = r1((TRI_TOP_Y + TRI_BOTTOM_Y) / 2);   // optical centre
const MAX_R = 140;                  // farthest ink point (round cap included) from the optical centre (CX, CY)
const SAFE_DP = 33;                 // adaptive icon safe zone radius (66 dp circle of the 108 dp canvas)
const LAUNCHER_SCALE = 0.1376;      // 64% of the previous 0.215: more air around the mark inside the 72 dp visible circle (MAX_R * scale = 19.3 dp)
const VISIBLE_DP = 72;              // adaptive icon visible circle (mask) diameter of the 108 dp canvas
const CIRCLE_MARK_SCALE = +(LAUNCHER_SCALE * FRAME / VISIBLE_DP).toFixed(4);   // same mark-to-circle ratio in the 420 circle logo (intro)

// ---- wordmark: branding frame (500) = play frame shifted by (+42, +40), stem extended down ----
const text = JSON.parse(readFileSync(join(here, 'wordmark-text.json'), 'utf8'));
const BASELINE = 372;
const STEM_BOTTOM = 484;
const STEM_X = 188, TIP_X = 366.4;  // stem centre line, tip outer edge (branding frame)
const GAP_BEFORE = 48, GAP_AFTER = 32;   // air between "one" and the mark, and the mark and "layer" (was 34 / 20)
const oneX = STEM_X - STROKE / 2 - GAP_BEFORE - text.one.x2;
const layerX = TIP_X + GAP_AFTER - text.layer.x1;
const WX0 = Math.floor(oneX + text.one.x1 - 10), WX1 = Math.ceil(layerX + text.layer.x2 + 10);
const WY0 = 125, WY1 = STEM_BOTTOM + STROKE / 2 + 2;
const W_BASE = `M266.5 183.86L206.247 147.125C198.25 142.249 188 148.005 188 157.371V${STEM_BOTTOM}`;
const W_ACCENT = 'M188 364.631L358.695 260.561C366.366 255.884 366.366 244.746 358.695 240.069L296.5 202.15';
const W_FILL = 'M363.796 243.169C368.91 246.287 368.91 253.713 363.796 256.831L199.664 356.899C194.333 360.149 187.5 356.312 187.5 350.068V149.932C187.5 143.688 194.333 139.851 199.664 143.101L363.796 243.169Z';

const r = (n) => +n.toFixed(3);
const strokeAttrs = (c) => `stroke="${c}" stroke-width="${STROKE}" stroke-linecap="round" stroke-linejoin="round" fill="none"`;

// ---------- SVG masters ----------
const markBody = `  <path id="fill" d="${FILL}" fill="${COLOR_ACCENT}" fill-opacity="0.2"/>
  <path id="base" d="${BASE}" ${strokeAttrs(COLOR_BASE)}/>
  <path id="accent" d="${ACCENT}" ${strokeAttrs(COLOR_ACCENT)}/>`;
writeFileSync(join(here, 'mark.svg'), `<svg xmlns="http://www.w3.org/2000/svg" width="${VSIZE}" height="${VSIZE}" viewBox="${VX} ${VY} ${VSIZE} ${VSIZE}">
${markBody}
</svg>
`);
writeFileSync(join(here, 'mark-circle.svg'), `<svg xmlns="http://www.w3.org/2000/svg" width="${FRAME}" height="${FRAME}" viewBox="0 0 ${FRAME} ${FRAME}">
  <circle cx="210" cy="210" r="210" fill="${COLOR_CIRCLE}"/>
  <circle cx="210" cy="210" r="207.5" fill="none" stroke="${COLOR_ACCENT}" stroke-opacity="0.5" stroke-width="5"/>
  <g transform="translate(${r(FRAME / 2 - CIRCLE_MARK_SCALE * CX)} ${r(FRAME / 2 - CIRCLE_MARK_SCALE * CY)}) scale(${CIRCLE_MARK_SCALE})">
${markBody}
  </g>
</svg>
`);
const wordBody = `  <path id="fill" d="${W_FILL}" fill="${COLOR_ACCENT}" fill-opacity="0.2"/>
  <path id="text-one" transform="translate(${r(oneX)} ${BASELINE})" d="${text.one.d}" fill="${COLOR_BASE}"/>
  <path id="text-layer" transform="translate(${r(layerX)} ${BASELINE})" d="${text.layer.d}" fill="${COLOR_BASE}"/>
  <path id="base" d="${W_BASE}" ${strokeAttrs(COLOR_BASE)}/>
  <path id="accent" d="${W_ACCENT}" ${strokeAttrs(COLOR_ACCENT)}/>`;
writeFileSync(join(here, 'wordmark.svg'), `<svg xmlns="http://www.w3.org/2000/svg" width="${WX1 - WX0}" height="${r(WY1 - WY0)}" viewBox="${WX0} ${WY0} ${WX1 - WX0} ${r(WY1 - WY0)}">
${wordBody}
</svg>
`);

// ---------- Android vector drawables ----------
const vd = (w, h, vw, vh, body) => `<?xml version="1.0" encoding="utf-8"?>
<!-- GENERATED by tools/logo/gen-logo.mjs. Do not edit by hand. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="${w}dp"
    android:height="${h}dp"
    android:viewportWidth="${vw}"
    android:viewportHeight="${vh}">
${body}
</vector>
`;
const vStroke = (d, color) => `        <path
            android:pathData="${d}"
            android:strokeColor="${color}"
            android:strokeWidth="${STROKE}"
            android:strokeLineCap="round"
            android:strokeLineJoin="round" />`;
const vFill = (color, alpha) => `        <path
            android:pathData="${FILL}"
            android:fillColor="${color}"
            android:fillAlpha="${alpha}" />`;
const markVd = (cb, ca) => [vFill(ca, 0.2), vStroke(BASE, cb), vStroke(ACCENT, ca)].join('\n');
const ltx = r(54 - LAUNCHER_SCALE * CX), lty = r(54 - LAUNCHER_SCALE * CY);
// 1 dp accent ring (50%) on the edge of the visible circle, as the in-app Play button had
const launcherRing = (color) => `    <path
        android:pathData="M54,18.5 a35.5,35.5 0 1,0 0,71 a35.5,35.5 0 1,0 0,-71 z"
        android:strokeColor="${color}"
        android:strokeAlpha="0.5"
        android:strokeWidth="1" />`;
const group = (tx, ty, s, inner) => `    <group
        android:translateX="${tx}"
        android:translateY="${ty}"
        android:scaleX="${s}"
        android:scaleY="${s}">
${inner}
    </group>`;
writeFileSync(join(drawables, 'ic_launcher_foreground.xml'), vd(108, 108, 108, 108, launcherRing(COLOR_ACCENT) + '\n' + group(ltx, lty, LAUNCHER_SCALE, markVd(COLOR_BASE, COLOR_ACCENT))));
writeFileSync(join(drawables, 'ic_launcher_monochrome.xml'), vd(108, 108, 108, 108, launcherRing('#FF000000') + '\n' + group(ltx, lty, LAUNCHER_SCALE, markVd('#FF000000', '#FF000000'))));
// ---------- Kotlin ----------
const kt = `// GENERATED by tools/logo/gen-logo.mjs from the Figma "oneplayer logo" export (tools/logo/figma). Do not edit by hand.
// The wordmark text is Inter Regular outlined (SIL OFL 1.1, tools/logo/font/OFL.txt).
package com.player1.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * The oneplayer play mark in two layers: [Base] (black stroke: left and top-left edge) and [Accent] (green stroke:
 * bottom, tip and upper-right edge, plus the 20% fill). Black is a placeholder: tint each layer.
 * Mark viewport is [VIEWPORT] units square, [VIEWPORT_X]/[VIEWPORT_Y] being its origin in the 420-unit circle frame.
 */
object P1Logo {
    const val FRAME = ${FRAME}f
    const val VIEWPORT = ${VSIZE}f
    const val VIEWPORT_X = ${VX}f
    const val VIEWPORT_Y = ${VY}f
    const val STROKE = ${STROKE}f
    /** Optical centre of the mark (area centroid of the play triangle, 1/3 from its flat edge), the ink bounding-box centre, the triangle extent, and the farthest ink point from the optical centre; 420-frame units. */
    const val CENTRE_X = ${CX}f
    const val INK_CENTRE_X = ${INK_CX}f
    const val INK_CENTRE_Y = ${INK_CY}f
    const val TRI_LEFT_X = ${TRI_LEFT_X}f
    const val TRI_TIP_X = ${TRI_TIP_X}f
    const val CENTRE_Y = ${CY}f
    const val MAX_RADIUS = ${MAX_R}f
    /** Adaptive launcher icon: 108 dp canvas, safe zone radius 33 dp; the foreground scales the 420 frame by this. */
    const val SAFE_RADIUS_DP = ${SAFE_DP}f
    const val LAUNCHER_SCALE = ${LAUNCHER_SCALE}f
    /** Scale of the mark inside the 420 circle logo (intro start): the launcher's mark-to-circle ratio. */
    const val CIRCLE_MARK_SCALE = ${CIRCLE_MARK_SCALE}f
    const val WORDMARK_WIDTH = ${WX1 - WX0}f
    const val WORDMARK_HEIGHT = ${r(WY1 - WY0)}f
    /** Wordmark frame = play frame shifted by (WORD_DX, WORD_DY); WORD_X0/WORD_Y0 are the wordmark viewport origin in the wordmark frame. */
    const val WORD_DX = 42f
    const val WORD_DY = 40f
    const val WORD_X0 = ${WX0}f
    const val WORD_Y0 = ${WY0}f
    /** Stem of the p in the wordmark frame: the mark's pole ends at STEM_START_Y, the lockup's stem runs on to STEM_END_Y (round cap on top). */
    const val STEM_X = ${STEM_X}f
    const val STEM_START_Y = ${r(324.631 + 40)}f
    const val STEM_END_Y = ${STEM_BOTTOM}f
    /** Ink edges of the mark in the wordmark frame ("one" ends GAP_BEFORE left of MARK_LEFT, "layer" starts GAP_AFTER right of MARK_RIGHT). */
    const val MARK_LEFT = ${STEM_X - STROKE / 2}f
    const val MARK_RIGHT = ${TIP_X}f
    /** The mark's optical centre in the wordmark frame (the circle of the branding frame is centred on it). */
    const val MARK_CENTRE_X = ${r(CX + 42)}f
    const val MARK_CENTRE_Y = ${r(CY + 40)}f
    /** Circle behind the mark in the branding frame: radius 250 (a 500 frame). */
    const val BRAND_CIRCLE_RADIUS = 250f
    /** Gaps (units) between "one" and the mark's left edge, and between the mark's tip and "layer". */
    const val ONE_GAP = ${GAP_BEFORE}f
    const val LAYER_GAP = ${GAP_AFTER}f

    val Base: ImageVector by lazy {
        logo("LogoBase", VIEWPORT, VIEWPORT) {
            group(-VIEWPORT_X, -VIEWPORT_Y) {
                stroke("${BASE}")
            }
        }
    }

    val Accent: ImageVector by lazy {
        logo("LogoAccent", VIEWPORT, VIEWPORT) {
            group(-VIEWPORT_X, -VIEWPORT_Y) {
                fill("${FILL}", 0.2f)
                stroke("${ACCENT}")
            }
        }
    }

    /** "one" + "layer" outlines and the stem of the p. */
    val WordmarkBase: ImageVector by lazy {
        logo("WordmarkBase", WORDMARK_WIDTH, WORDMARK_HEIGHT) {
            group(${-WX0}f, ${-WY0}f) {
                group(${r(oneX)}f, ${BASELINE}f) { fill("${text.one.d}", 1f) }
                group(${r(layerX)}f, ${BASELINE}f) { fill("${text.layer.d}", 1f) }
                stroke("${W_BASE}")
            }
        }
    }

    /** "one" alone (same viewport as [WordmarkBase]). */
    val WordmarkOne: ImageVector by lazy {
        logo("WordmarkOne", WORDMARK_WIDTH, WORDMARK_HEIGHT) {
            group(${-WX0}f, ${-WY0}f) {
                group(${r(oneX)}f, ${BASELINE}f) { fill("${text.one.d}", 1f) }
            }
        }
    }

    /** "layer" alone (same viewport as [WordmarkBase]). */
    val WordmarkLayer: ImageVector by lazy {
        logo("WordmarkLayer", WORDMARK_WIDTH, WORDMARK_HEIGHT) {
            group(${-WX0}f, ${-WY0}f) {
                group(${r(layerX)}f, ${BASELINE}f) { fill("${text.layer.d}", 1f) }
            }
        }
    }

    /** The bowl of the p. */
    val WordmarkAccent: ImageVector by lazy {
        logo("WordmarkAccent", WORDMARK_WIDTH, WORDMARK_HEIGHT) {
            group(${-WX0}f, ${-WY0}f) {
                fill("${W_FILL}", 0.2f)
                stroke("${W_ACCENT}")
            }
        }
    }
}

private class LogoScope(val b: ImageVector.Builder) {
    fun group(tx: Float, ty: Float, block: LogoScope.() -> Unit) {
        b.addGroup(translationX = tx, translationY = ty)
        block()
        b.clearGroup()
    }

    fun stroke(d: String) {
        b.addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = P1Logo.STROKE,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }

    fun fill(d: String, alpha: Float) {
        b.addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = SolidColor(Color.Black),
            fillAlpha = alpha,
        )
    }
}

private fun logo(name: String, w: Float, h: Float, block: LogoScope.() -> Unit): ImageVector {
    val b = ImageVector.Builder(name = name, defaultWidth = w.dp, defaultHeight = h.dp, viewportWidth = w, viewportHeight = h)
    LogoScope(b).block()
    return b.build()
}
`;
writeFileSync(outKt, kt);
console.log('Wrote P1Logo.kt, 3 SVGs and 2 drawables. Wordmark viewBox', WX0, WY0, WX1 - WX0, WY1 - WY0);
