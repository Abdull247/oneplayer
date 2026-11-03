#!/usr/bin/env node
// Generates P1Icons.kt (Compose ImageVectors) and two notification vector drawables
// from the andrsrxn/icons SVGs in tools/icons/svg, as listed in tools/icons/icons.txt.
// Usage: node tools/icons/gen-icons.mjs [--fetch]
// icons.txt: "Name=svg" or "Name=svg!solid" (the translucent duotone fill layer is rendered opaque).
//   "!flipv" (combinable, e.g. "Name=chart-triangle!flipv") mirrors the icon top to bottom on the 24 grid.
//   "Name=custom:file" uses tools/icons/custom/file.svg (our own drawing, same style as the pack; never fetched).
//   --fetch  download missing pack SVGs (needs `gh`) at the pinned commit before generating.
// No npm dependencies.
import { readFileSync, writeFileSync, existsSync, mkdirSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const PINNED_SHA = 'a7ebcf8feefe68e639e07896e219d0c1385ee59c';
const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '..', '..');
const svgDir = join(here, 'svg');
const customDir = join(here, 'custom');
const outKt = join(root, 'app/src/main/java/com/player1/app/ui/icons/P1Icons.kt');
const drawableDir = join(root, 'app/src/main/res/drawable');

// ---------- mapping ----------
const mapping = []; // { app, svg }
const notifs = [];  // { file, svg }
for (const raw of readFileSync(join(here, 'icons.txt'), 'utf8').split(/\r?\n/)) {
  const line = raw.trim();
  if (!line || line.startsWith('#')) continue;
  if (line.startsWith('@notif')) {
    const [file, svg] = line.slice(6).trim().split('=');
    notifs.push({ file: file.trim(), svg: svg.trim() });
    continue;
  }
  const [app, rawSvg] = line.split('=');
  const [svg, ...flags] = rawSvg.trim().split('!');
  mapping.push({ app: app.trim(), svg, solid: flags.includes('solid'), flipv: flags.includes('flipv') });
}

if (process.argv.includes('--fetch')) {
  mkdirSync(svgDir, { recursive: true });
  for (const svg of new Set([...mapping, ...notifs].map((m) => m.svg))) {
    if (svg.startsWith('custom:')) continue;
    const f = join(svgDir, svg + '.svg');
    if (existsSync(f)) continue;
    const b64 = execFileSync('gh', ['api',
      `repos/andrsrxn/icons/contents/packages/raw-icons/src/ui/${svg}.svg?ref=${PINNED_SHA}`,
      '--jq', '.content']).toString().trim();
    writeFileSync(f, Buffer.from(b64, 'base64'));
  }
}

// ---------- affine transforms ----------
const I = [1, 0, 0, 1, 0, 0]; // a b c d e f
const mul = (m, n) => [
  m[0] * n[0] + m[2] * n[1], m[1] * n[0] + m[3] * n[1],
  m[0] * n[2] + m[2] * n[3], m[1] * n[2] + m[3] * n[3],
  m[0] * n[4] + m[2] * n[5] + m[4], m[1] * n[4] + m[3] * n[5] + m[5],
];
function parseTransform(s) {
  let m = I;
  if (!s) return m;
  for (const [, fn, args] of s.matchAll(/(\w+)\(([^)]*)\)/g)) {
    const a = args.trim().split(/[\s,]+/).map(Number);
    let t;
    if (fn === 'matrix') t = a;
    else if (fn === 'translate') t = [1, 0, 0, 1, a[0], a[1] ?? 0];
    else if (fn === 'scale') t = [a[0], 0, 0, a[1] ?? a[0], 0, 0];
    else if (fn === 'rotate') {
      const r = (a[0] * Math.PI) / 180, c = Math.cos(r), sn = Math.sin(r);
      t = [c, sn, -sn, c, 0, 0];
      if (a.length === 3) t = mul(mul([1, 0, 0, 1, a[1], a[2]], t), [1, 0, 0, 1, -a[1], -a[2]]);
    } else throw new Error('unsupported transform ' + fn);
    m = mul(m, t); // list order: leftmost is outermost
  }
  return m;
}
const apply = (m, x, y) => [m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]];
const num = (v) => {
  const r = Math.round(v * 1000) / 1000;
  return String(Object.is(r, -0) ? 0 : r);
};

// ---------- shapes -> path data (cubic beziers only, so any affine transform is exact) ----------
const K = 0.5522847498;
function polyPath(cmds, m) {
  // cmds: [['M',x,y],['C',x1,y1,x2,y2,x,y],['Z']]
  return cmds.map(([c, ...p]) => {
    if (c === 'Z') return 'Z';
    const out = [];
    for (let i = 0; i < p.length; i += 2) out.push(apply(m, p[i], p[i + 1]).map(num).join(','));
    return c + out.join(' ');
  }).join(' ');
}
function rectPath(x, y, w, h, r, m) {
  r = Math.min(r, w / 2, h / 2);
  if (r <= 0) return polyPath([['M', x, y], ['L', x + w, y], ['L', x + w, y + h], ['L', x, y + h], ['Z']], m);
  const k = r * K;
  return polyPath([
    ['M', x + r, y],
    ['L', x + w - r, y],
    ['C', x + w - r + k, y, x + w, y + r - k, x + w, y + r],
    ['L', x + w, y + h - r],
    ['C', x + w, y + h - r + k, x + w - r + k, y + h, x + w - r, y + h],
    ['L', x + r, y + h],
    ['C', x + r - k, y + h, x, y + h - r + k, x, y + h - r],
    ['L', x, y + r],
    ['C', x, y + r - k, x + r - k, y, x + r, y],
    ['Z'],
  ], m);
}
function circlePath(cx, cy, r, m) {
  const k = r * K;
  return polyPath([
    ['M', cx + r, cy],
    ['C', cx + r, cy + k, cx + k, cy + r, cx, cy + r],
    ['C', cx - k, cy + r, cx - r, cy + k, cx - r, cy],
    ['C', cx - r, cy - k, cx - k, cy - r, cx, cy - r],
    ['C', cx + k, cy - r, cx + r, cy - k, cx + r, cy],
    ['Z'],
  ], m);
}

// Mirror path data top to bottom on the 24-unit grid (absolute y -> 24 - y, relative dy -> -dy, arc sweep toggled).
function flipPathV(d) {
  const out = [];
  let first = true;
  for (const [, c, body] of d.matchAll(/([a-zA-Z])([^a-zA-Z]*)/g)) {
    const rel = c === c.toLowerCase();
    const leadingM = first && c === 'm'; // a leading 'm' is an absolute position for its first pair
    first = false;
    const u = c.toUpperCase();
    const n = [...body.matchAll(/-?\d*\.?\d+(?:e-?\d+)?/gi)].map((m) => +m[0]);
    const fy = (v) => num(rel ? -v : 24 - v);
    const fy0 = (v) => num(24 - v);
    const o = [];
    if (u === 'Z') { out.push(c); continue; }
    if (u === 'H') o.push(...n.map(num));
    else if (u === 'V') o.push(...n.map(fy));
    else if (u === 'A') {
      if (n.length % 7) throw new Error('bad arc data ' + d);
      for (let i = 0; i < n.length; i += 7) o.push(num(n[i]), num(n[i + 1]), num(-n[i + 2]), n[i + 3], 1 - n[i + 4], num(n[i + 5]), fy(n[i + 6]));
    } else for (let i = 0; i < n.length; i += 2) o.push(num(n[i]), (leadingM && i === 0) ? fy0(n[i + 1]) : fy(n[i + 1]));
    out.push(c + o.join(' '));
  }
  return out.join('');
}

// ---------- SVG parsing ----------
function attrs(tag) {
  const o = {};
  for (const [, k, v] of tag.matchAll(/([\w:-]+)="([^"]*)"/g)) o[k] = v;
  return o;
}
function parseSvg(name) {
  const custom = name.startsWith('custom:');
  const f = custom ? join(customDir, name.slice(7) + '.svg') : join(svgDir, name + '.svg');
  if (!existsSync(f)) throw new Error(`missing SVG ${f}${custom ? '' : ' (run with --fetch)'}`);
  const src = readFileSync(f, 'utf8');
  const paths = [];
  for (const [, el, rest] of src.matchAll(/<(path|rect|circle)\b([^>]*?)\/?>/g)) {
    const a = attrs(rest);
    if (a.clip) continue;
    const m = parseTransform(a.transform);
    let d;
    if (el === 'path') d = a.d;
    else if (el === 'rect') d = rectPath(+(a.x ?? 0), +(a.y ?? 0), +a.width, +a.height, +(a.rx ?? a.ry ?? 0), m);
    else d = circlePath(+a.cx, +a.cy, +a.r, m);
    if (el === 'path' && a.transform) throw new Error(`${name}: transform on <path> unsupported`);
    const fillAttr = a.fill; // currentColor | none | undefined (inherits root none)
    const stroke = a.stroke === 'currentColor';
    const fill = fillAttr === 'currentColor';
    if (!fill && !stroke) continue;
    paths.push({
      d,
      fill,
      stroke,
      alpha: a.opacity !== undefined ? Number(a.opacity) : 1,
      evenOdd: a['fill-rule'] === 'evenodd',
      width: a['stroke-width'] !== undefined ? Number(a['stroke-width']) : 1.5,
    });
  }
  if (!paths.length) throw new Error(`${name}: no drawable elements`);
  return paths;
}

// ---------- Kotlin emit ----------
const names = new Set();
for (const m of mapping) {
  if (!/^[A-Z][A-Za-z0-9]*$/.test(m.app)) throw new Error('bad app name ' + m.app);
  if (names.has(m.app)) throw new Error('duplicate app name ' + m.app);
  names.add(m.app);
}
const f = (v) => (Number.isInteger(v) ? `${v}f` : `${v}f`);
let kt = `// GENERATED by tools/icons/gen-icons.mjs from andrsrxn/icons @ ${PINNED_SHA} (MIT, see tools/icons/LICENSE-andrsrxn-icons).
// Entries mapped as custom:<name> are our own drawings from tools/icons/custom/.
// Do not edit by hand; edit tools/icons/icons.txt and re-run the script.
package com.player1.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Icon set (andrsrxn/icons, 24dp, 1.5 stroke, round caps). Black is a placeholder: tint with
 * \`Icon(tint = ...)\`. Duotone icons carry a 20% alpha fill under the stroke outline.
 */
object P1Icons {
`;
for (const { app, svg, solid, flipv } of mapping) {
  const paths = parseSvg(svg);
  if (flipv) for (const p of paths) p.d = flipPathV(p.d);
  if (solid) for (const p of paths) if (p.fill) p.alpha = 1; // 'Name=svg!solid': duotone fill layer rendered opaque
  kt += `    val ${app}: ImageVector by lazy {\n        icon("${app}") {\n`;
  for (const p of paths) {
    const args = [`"${p.d}"`];
    if (p.fill) args.push(p.alpha !== 1 ? `fillAlpha = ${f(p.alpha)}` : 'fill = true');
    if (p.stroke) args.push('stroke = true');
    if (p.evenOdd) args.push('evenOdd = true');
    kt += `            p(${args.join(', ')})\n`;
  }
  kt += `        }\n    }\n\n`;
}
kt += `    /** Every icon in the set, name to vector (used by tests and previews). */
    val all: Map<String, ImageVector> by lazy {
        mapOf(
${mapping.map((m) => `            "${m.app}" to ${m.app},`).join('\n')}
        )
    }
}

private class IconScope(val b: ImageVector.Builder) {
    fun p(
        d: String,
        fillAlpha: Float = 1f,
        fill: Boolean = false,
        stroke: Boolean = false,
        evenOdd: Boolean = false,
    ) {
        val hasFill = fill || fillAlpha != 1f
        b.addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            pathFillType = if (evenOdd) PathFillType.EvenOdd else PathFillType.NonZero,
            fill = if (hasFill) SolidColor(Color.Black) else null,
            fillAlpha = fillAlpha,
            stroke = if (stroke) SolidColor(Color.Black) else null,
            strokeLineWidth = if (stroke) 1.5f else 0f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
}

private fun icon(name: String, block: IconScope.() -> Unit): ImageVector {
    val b = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    IconScope(b).block()
    return b.build()
}
`;
mkdirSync(dirname(outKt), { recursive: true });
writeFileSync(outKt, kt);

// ---------- notification drawables (stroke-only, white, opaque outline paths) ----------
for (const { file, svg } of notifs) {
  const paths = parseSvg(svg).filter((p) => p.stroke);
  let xml = `<?xml version="1.0" encoding="utf-8"?>
<!-- GENERATED by tools/icons/gen-icons.mjs from andrsrxn/icons "${svg}" (MIT). -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
`;
  for (const p of paths) {
    xml += `    <path
        android:pathData="${p.d}"
        android:strokeColor="#FFFFFFFF"
        android:strokeWidth="1.5"
        android:strokeLineCap="round"
        android:strokeLineJoin="round" />
`;
  }
  xml += `</vector>\n`;
  writeFileSync(join(drawableDir, file + '.xml'), xml);
}
console.log(`Wrote ${mapping.length} icons to ${outKt} and ${notifs.length} notification drawables.`);
