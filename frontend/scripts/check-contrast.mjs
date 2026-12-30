// Validates the MINSTREL contrast contract against tokens.css (light and dark).
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const css = readFileSync(join(root, 'src/styles/tokens.css'), 'utf8');

const blocks = [...css.replace(/\/\*[\s\S]*?\*\//g, '').matchAll(/([^{}]+)\{([^{}]*)\}/g)]
  .map((m) => ({ selector: m[1].trim(), body: m[2] }))
  .filter((b) => !b.selector.startsWith('@'));

const parseDecls = (body) =>
  Object.fromEntries(
    [...body.matchAll(/(--[a-z0-9-]+):\s*([^;]+);/g)].map((m) => [m[1], m[2].trim()]),
  );

const primitives = {};
const light = {};
const dark = {};
const components = {};
for (const { selector, body } of blocks) {
  const decls = parseDecls(body);
  if (selector.includes("[data-theme='dark']") && selector.includes("[data-theme='light']")) {
    Object.assign(components, decls);
  } else if (selector.includes("[data-theme='dark']")) {
    Object.assign(dark, decls);
  } else if (selector.includes("[data-theme='light']")) {
    Object.assign(light, decls);
  } else if (selector === ':root') {
    Object.assign(primitives, decls);
  }
}

function resolve(map, name, depth = 0) {
  const value = map[name];
  if (value === undefined) throw new Error(`missing token ${name}`);
  if (depth > 20) throw new Error(`var cycle at ${name}`);
  const match = value.match(/^var\((--[a-z0-9-]+)\)$/);
  return match ? resolve(map, match[1], depth + 1) : value;
}

function parseColor(value) {
  const hex = value.match(/^#([0-9a-f]{6})$/i);
  if (hex) {
    const n = parseInt(hex[1], 16);
    return [(n >> 16) & 255, (n >> 8) & 255, n & 255];
  }
  const rgb = value.match(/^rgba?\(\s*([\d.]+)[ ,]+([\d.]+)[ ,]+([\d.]+)/i);
  if (rgb) return [Number(rgb[1]), Number(rgb[2]), Number(rgb[3])];
  throw new Error(`unsupported color ${value}`);
}

function luminance([r, g, b]) {
  const lin = [r, g, b].map((c) => {
    const s = c / 255;
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2];
}

function contrast(a, b) {
  const [l1, l2] = [luminance(parseColor(a)), luminance(parseColor(b))].sort((x, y) => y - x);
  return (l1 + 0.05) / (l2 + 0.05);
}

const c = (name) => `--color-${name}`;
const TEXT_PAIRS = [
  [c('on-background'), c('background'), 4.5],
  [c('on-background'), c('surface'), 4.5],
  [c('on-surface'), c('background'), 4.5],
  [c('on-surface'), c('surface'), 4.5],
  [c('on-surface'), c('surface-alt'), 4.5],
  [c('on-surface'), c('info-subtle'), 4.5],
  [c('on-surface'), c('warning-subtle'), 4.5],
  [c('on-surface'), c('danger-subtle'), 4.5],
  [c('on-surface'), c('success-subtle'), 4.5],
  [c('on-surface-muted'), c('background'), 4.5],
  [c('on-surface-muted'), c('surface'), 4.5],
  [c('on-surface-muted'), c('surface-alt'), 4.5],
  [c('on-surface-muted'), c('surface-hover'), 4.5],
  [c('on-surface-muted'), c('surface-selected'), 4.5],
  [c('on-primary'), c('primary'), 4.5],
  [c('on-primary'), c('primary-hover'), 4.5],
  [c('on-primary'), c('primary-active'), 4.5],
  [c('on-secondary'), c('secondary'), 4.5],
  [c('on-secondary'), c('secondary-hover'), 4.5],
  [c('on-secondary'), c('secondary-active'), 4.5],
  [c('on-success'), c('success'), 4.5],
  [c('on-warning'), c('warning'), 4.5],
  [c('on-danger'), c('danger'), 4.5],
  [c('on-info'), c('info'), 4.5],
  [c('success'), c('success-subtle'), 4.5],
  [c('warning'), c('warning-subtle'), 4.5],
  [c('danger'), c('danger-subtle'), 4.5],
  [c('info'), c('info-subtle'), 4.5],
  [c('danger'), c('background'), 4.5],
  [c('danger'), c('surface'), 4.5],
  [c('success'), c('background'), 4.5],
  [c('success'), c('surface'), 4.5],
  [c('warning'), c('background'), 4.5],
  [c('warning'), c('surface'), 4.5],
  [c('info'), c('background'), 4.5],
  [c('info'), c('surface'), 4.5],
  [c('selection-text'), c('selection-bg'), 4.5],
  ...[
    'keyword', 'string', 'comment', 'number', 'function', 'type', 'variable', 'operator',
    'punctuation', 'property',
  ].map((role) => [c(`syntax-${role}`), '--code-field-bg', 4.5]),
];

const NON_TEXT_PAIRS = [
  [c('border'), c('background'), 3],
  [c('border'), c('surface'), 3],
  [c('border'), c('surface-alt'), 3],
  ['--focus-ring-color', c('background'), 3],
  ['--focus-ring-color', c('surface'), 3],
  ['--focus-ring-color', c('surface-alt'), 3],
  ...[1, 2, 3, 4, 5, 6].flatMap((n) => [
    [c(`chart-${n}`), c('surface'), 3],
    [c(`chart-${n}`), c('background'), 3],
  ]),
  [c('chart-axis'), c('surface'), 3],
  [c('chart-positive'), c('surface'), 3],
  [c('chart-negative'), c('surface'), 3],
];

let failures = 0;
for (const [themeName, theme] of [['light', light], ['dark', dark]]) {
  const map = { ...primitives, ...components, ...theme };
  const results = [];
  for (const [fg, bg, min] of [...TEXT_PAIRS, ...NON_TEXT_PAIRS]) {
    let ratio;
    try {
      ratio = contrast(resolve(map, fg), resolve(map, bg));
    } catch (error) {
      failures += 1;
      results.push(`FAIL ${fg} on ${bg}: ${error.message}`);
      continue;
    }
    const ok = ratio >= min;
    if (!ok) failures += 1;
    results.push(`${ok ? 'ok  ' : 'FAIL'} ${fg} on ${bg}: ${ratio.toFixed(2)} (min ${min})`);
  }
  console.log(`\n${themeName}`);
  console.log(results.join('\n'));
}

if (failures > 0) {
  console.error(`\n${failures} contrast check(s) failed.`);
  process.exit(1);
}
console.log('\nAll contrast checks passed.');
