#!/usr/bin/env node
// Converts "one" and "layer" (Inter Regular, 250 px, baseline y = 0, x starting at 0) to outlined path data
// and writes tools/logo/wordmark-text.json. Needs opentype.js, which is NOT a project dependency:
//   npm i --prefix <any temp dir> opentype.js   then   NODE_PATH=<dir>/node_modules node tools/logo/outline-text.mjs
// (run rarely; the JSON is committed, gen-logo.mjs has no dependencies).
import { createRequire } from 'node:module';
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const require = createRequire(join(process.env.NODE_PATH || here, 'x.js'));
const opentype = require(process.env.NODE_PATH ? join(process.env.NODE_PATH, 'opentype.js') : 'opentype.js');
const buf = readFileSync(join(here, 'font/Inter-Regular-latin.woff'));
const font = opentype.parse(buf.buffer.slice(buf.byteOffset, buf.byteOffset + buf.byteLength));
const SIZE = 250;
const out = { fontSize: SIZE, unitsPerEm: font.unitsPerEm, xHeight: font.tables.os2.sxHeight * SIZE / font.unitsPerEm };
for (const [key, text] of [['one', 'one'], ['layer', 'layer']]) {
  // glyph by glyph (no GSUB shaping: opentype.js cannot run Inter's contextual lookups); kerning is applied by hand
  let x = 0, d = '', x1 = Infinity, x2 = -Infinity, y1 = Infinity, y2 = -Infinity;
  const glyphs = [...text].map((c) => font.charToGlyph(c));
  glyphs.forEach((g, i) => {
    const path = g.getPath(x, 0, SIZE);
    const bb = path.getBoundingBox();
    d += path.toPathData(2);
    x1 = Math.min(x1, bb.x1); x2 = Math.max(x2, bb.x2); y1 = Math.min(y1, bb.y1); y2 = Math.max(y2, bb.y2);
    x += g.advanceWidth * SIZE / font.unitsPerEm;
    if (i + 1 < glyphs.length) x += font.getKerningValue(g, glyphs[i + 1]) * SIZE / font.unitsPerEm;
  });
  out[key] = { d, advance: x, x1, x2, y1, y2 };
}
writeFileSync(join(here, 'wordmark-text.json'), JSON.stringify(out, null, 1));
console.log(JSON.stringify({ ...out, one: { ...out.one, d: '...' }, layer: { ...out.layer, d: '...' } }));
