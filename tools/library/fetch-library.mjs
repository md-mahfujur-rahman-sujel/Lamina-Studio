#!/usr/bin/env node
/**
 * Builds the bundled open-license library for Lamina Studio.
 *
 *   npm run library:smoke   -> tiny test run (4 fonts, 8 wallpapers, 3 themes)
 *   npm run library:fetch   -> full run (80 fonts, 150 wallpapers, 30 themes)
 *
 * Flags: --fonts N  --wallpapers N  --themes N  --only fonts|wallpapers  --help
 *
 * Sources (all openly licensed):
 *   Fonts       google/fonts on GitHub, SIL OFL 1.1 only (license text is copied next to each font)
 *   Wallpapers  The Met Open Access (CC0), Art Institute of Chicago public domain (CC0),
 *               Cleveland Museum of Art Open Access (CC0), SMK National Gallery of Denmark
 *               (Public Domain Mark), NASA (US government work, public domain)
 *
 * Output: public/library/**, src/data/libraryCatalog.generated.ts, public/library/NOTICES.md
 */
import { existsSync } from 'node:fs';
import { mkdir, writeFile, readFile, readdir, rm } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import sharp from 'sharp';
import {
  FONT_CANDIDATES,
  MET_PLAN,
  AIC_PLAN,
  CLEVELAND_PLAN,
  SMK_PLAN,
  NASA_PLAN,
  TITLE_EXCLUDE,
  TAG_EXCLUDE,
  SUBJECT_EXCLUDE,
  NASA_CENTERS,
  NASA_TEXT_EXCLUDE,
  NASA_TITLE_EXCLUDE,
} from './curation.mjs';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..', '..');
const OUT = path.join(ROOT, 'public', 'library');
const CATALOG_TS = path.join(ROOT, 'src', 'data', 'libraryCatalog.generated.ts');
const UA = 'LaminaStudio-LibraryBuilder/1.0 (open-licensed assets only)';

const args = process.argv.slice(2);
const flag = (n) => args.includes(`--${n}`);
const num = (n, d) => {
  const i = args.indexOf(`--${n}`);
  return i >= 0 && args[i + 1] !== undefined ? Number(args[i + 1]) : d;
};
const str = (n) => {
  const i = args.indexOf(`--${n}`);
  return i >= 0 ? args[i + 1] : undefined;
};

if (flag('help')) {
  console.log(
    'Usage: node tools/library/fetch-library.mjs [--smoke] [--fonts N] [--wallpapers N] [--themes N] [--only fonts|wallpapers]'
  );
  process.exit(0);
}

const smoke = flag('smoke');
const TARGET = {
  fonts: smoke ? 4 : num('fonts', 80),
  wallpapers: smoke ? 8 : num('wallpapers', 150),
  themes: smoke ? 3 : num('themes', 30),
};
const ONLY = str('only');

// Results of earlier runs, so a re-run does not download everything again.
const PREV = { fonts: new Map(), wallpapers: new Map() };

const log = (...a) => console.log(...a);
const warn = (...a) => console.warn('  !', ...a);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// ---- HTTP -------------------------------------------------------------------------------

async function http(url, { headers = {}, as = 'json', retries = 3, maxBytes = 70_000_000 } = {}) {
  let lastErr;
  for (let attempt = 0; attempt <= retries; attempt++) {
    try {
      const res = await fetch(url, { headers: { 'User-Agent': UA, ...headers }, redirect: 'follow' });
      if (res.status === 429 || res.status === 403 || res.status >= 500) {
        // 403/429 from museum firewalls usually means "too fast": wait longer and retry.
        const e = new Error(`HTTP ${res.status}`);
        e.slow = res.status === 403 || res.status === 429;
        throw e;
      }
      if (!res.ok) {
        const e = new Error(`HTTP ${res.status}`);
        e.status = res.status;
        e.fatal = true;
        throw e;
      }
      if (as === 'json') return await res.json();
      if (as === 'text') return await res.text();
      const declared = Number(res.headers.get('content-length') || 0);
      if (declared > maxBytes) {
        const e = new Error(`too large (${declared} bytes)`);
        e.fatal = true;
        throw e;
      }
      const buf = Buffer.from(await res.arrayBuffer());
      if (buf.length > maxBytes) {
        const e = new Error(`too large (${buf.length} bytes)`);
        e.fatal = true;
        throw e;
      }
      return buf;
    } catch (e) {
      lastErr = e;
      if (e.fatal) break;
      await sleep((e.slow ? 2500 : 700) * (attempt + 1) ** 2);
    }
  }
  throw lastErr;
}

/** Runs fn over items with limited concurrency; stops handing out work once `target` results exist. */
async function processUntil(items, target, concurrency, fn) {
  const results = [];
  const attempted = new Set();
  let next = 0;
  async function worker() {
    while (results.length < target) {
      const i = next++;
      if (i >= items.length) return;
      attempted.add(i);
      let r = null;
      try {
        r = await fn(items[i], i);
      } catch (e) {
        warn(`${items[i].label ?? items[i].id ?? i}: ${e.message}`);
      }
      if (r && results.length < target) results.push({ order: i, value: r });
      await sleep(120);
    }
  }
  await Promise.all(Array.from({ length: concurrency }, worker));
  return {
    built: results.sort((a, b) => a.order - b.order).map((r) => r.value),
    remaining: items.filter((_, i) => !attempted.has(i)),
  };
}

// ---- Small helpers ----------------------------------------------------------------------

const toHex = (r, g, b) =>
  '#' +
  [r, g, b]
    .map((v) => Math.round(Math.max(0, Math.min(255, v))).toString(16).padStart(2, '0'))
    .join('')
    .toUpperCase();

function rgbToHsl(r, g, b) {
  r /= 255; g /= 255; b /= 255;
  const max = Math.max(r, g, b);
  const min = Math.min(r, g, b);
  const l = (max + min) / 2;
  const d = max - min;
  let h = 0;
  let s = 0;
  if (d) {
    s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
    if (max === r) h = (g - b) / d + (g < b ? 6 : 0);
    else if (max === g) h = (b - r) / d + 2;
    else h = (r - g) / d + 4;
    h *= 60;
  }
  return { h, s, l };
}

function hslToRgb(h, s, l) {
  const a = s * Math.min(l, 1 - l);
  const f = (n) => {
    const k = (n + h / 30) % 12;
    return (l - a * Math.max(-1, Math.min(k - 3, 9 - k, 1))) * 255;
  };
  return [f(0), f(8), f(4)];
}

function shortName(title, max = 34) {
  const t = String(title || 'Untitled')
    .replace(/\s*\([^)]*\)\s*/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
  if (t.length <= max) return t;
  let out = '';
  for (const w of t.split(' ')) {
    const next = (out + ' ' + w).trim();
    if (next.length > max) break;
    out = next;
  }
  return out || t.slice(0, max);
}

async function readJsonSafe(file) {
  try {
    return JSON.parse(await readFile(file, 'utf8'));
  } catch {
    return null;
  }
}

// ---- Fonts ------------------------------------------------------------------------------

const RAW_FONTS = 'https://raw.githubusercontent.com/google/fonts/main/ofl';
const FONT_KIND = {
  sans: { category: 'Neo-Grotesque', alias: 'sans-serif', generic: 'sans-serif', label: 'sans-serif' },
  rounded: { category: 'Rounded', alias: 'sans-serif', generic: 'sans-serif', label: 'rounded sans' },
  serif: { category: 'Editorial Serif', alias: 'serif', generic: 'serif', label: 'serif' },
  mono: { category: 'Monospace', alias: 'monospace', generic: 'monospace', label: 'monospace' },
  display: { category: 'Display', alias: 'sans-serif', generic: 'sans-serif', label: 'display' },
};

function parseMetadata(txt) {
  const name = /^name:\s*"([^"]+)"/m.exec(txt)?.[1];
  const designer = /^designer:\s*"([^"]+)"/m.exec(txt)?.[1] ?? 'Unknown';
  const license = /^license:\s*"([^"]+)"/m.exec(txt)?.[1];
  const files = [];
  for (const m of txt.matchAll(/fonts\s*\{([^}]*)\}/g)) {
    const body = m[1];
    const filename = /filename:\s*"([^"]+)"/.exec(body)?.[1];
    if (!filename) continue;
    files.push({
      filename,
      style: /style:\s*"([^"]+)"/.exec(body)?.[1],
      weight: Number(/weight:\s*(\d+)/.exec(body)?.[1] ?? 400),
      copyright: /copyright:\s*"([^"]+)"/.exec(body)?.[1],
    });
  }
  return { name, designer, license, files };
}

function pickFontFile(files) {
  const normal = files.filter((f) => f.style === 'normal' && /\.(ttf|otf)$/i.test(f.filename));
  if (!normal.length) return null;
  return (
    normal.find((f) => f.weight === 400 && !f.filename.includes('[')) ??
    normal.find((f) => f.filename.includes('[')) ??
    [...normal].sort((a, b) => Math.abs(a.weight - 400) - Math.abs(b.weight - 400))[0]
  );
}

function isFontBinary(buf) {
  if (buf.length < 12) return false;
  const tag = buf.readUInt32BE(0);
  return tag === 0x00010000 || tag === 0x4f54544f || tag === 0x74727565;
}

function interleaveByKind(candidates) {
  const groups = new Map();
  for (const c of candidates) {
    if (!groups.has(c[1])) groups.set(c[1], []);
    groups.get(c[1]).push(c);
  }
  const lists = [...groups.values()];
  const out = [];
  for (let i = 0; lists.some((l) => i < l.length); i++) {
    for (const l of lists) if (i < l.length) out.push(l[i]);
  }
  return out;
}

async function buildFonts(target) {
  log(`\n== Fonts (target ${target}) ==`);
  const ordered = interleaveByKind(FONT_CANDIDATES).map(([slug, kind]) => ({ id: slug, label: slug, slug, kind }));
  const { built: fonts } = await processUntil(ordered, target, 4, async ({ slug, kind }) => {
    const cachedFont = PREV.fonts.get(`lib-font-${slug}`);
    if (cachedFont && existsSync(path.join(OUT, 'fonts', slug, cachedFont.ttfFilename))) {
      log(`  font  ${cachedFont.label} (cached)`);
      return cachedFont;
    }
    const metaTxt = await http(`${RAW_FONTS}/${slug}/METADATA.pb`, { as: 'text' }).catch((e) => {
      if (e.status === 404) return null;
      throw e;
    });
    if (!metaTxt) return null;
    const meta = parseMetadata(metaTxt);
    if (meta.license !== 'OFL') {
      warn(`${slug}: license is "${meta.license}", skipped (OFL only)`);
      return null;
    }
    const file = pickFontFile(meta.files);
    if (!file || !meta.name) return null;
    const oflText = await http(`${RAW_FONTS}/${slug}/OFL.txt`, { as: 'text' }).catch(() => null);
    if (!oflText) {
      warn(`${slug}: no OFL.txt found, skipped`);
      return null;
    }
    const bin = await http(`${RAW_FONTS}/${slug}/${encodeURIComponent(file.filename)}`, {
      as: 'buffer',
      maxBytes: 3_500_000,
    });
    if (!isFontBinary(bin)) throw new Error('not a valid TTF/OTF file');

    const ext = path.extname(file.filename).toLowerCase();
    const safeFamily = meta.name.replace(/[^A-Za-z0-9]/g, '');
    const ttfFilename = `${safeFamily}-Regular${ext}`;
    const dir = path.join(OUT, 'fonts', slug);
    await mkdir(dir, { recursive: true });
    await writeFile(path.join(dir, ttfFilename), bin);
    await writeFile(path.join(dir, 'OFL.txt'), oflText);

    const k = FONT_KIND[kind];
    const entry = {
      id: `lib-font-${slug}`,
      label: meta.name,
      category: k.category,
      androidAlias: k.alias,
      cssFamily: `"lib-font-${slug}", ${k.generic}`,
      ttfFilename,
      url: `/library/fonts/${slug}/${ttfFilename}`,
      description: `${k.label} by ${meta.designer}`,
      license: 'OFL-1.1',
      credit: file.copyright ?? `${meta.name} by ${meta.designer}`,
      sourceUrl: `https://fonts.google.com/specimen/${encodeURIComponent(meta.name).replace(/%20/g, '+')}`,
      designer: meta.designer,
      kind,
      variable: file.filename.includes('['),
    };
    log(`  font  ${meta.name}`);
    return entry;
  });
  log(`Fonts ready: ${fonts.length}`);
  return fonts;
}

// ---- Wallpapers: candidate collection ---------------------------------------------------

// The Met retired /v1/search on 2026-10-01 (HTTP 410). Search now lives on /v1.1; objects stay on /v1.
const MET_ROOT = 'https://collectionapi.metmuseum.org/public/collection';
const MET = `${MET_ROOT}/v1`;

async function collectMet(want) {
  const seen = new Set();
  const out = [];
  for (const plan of MET_PLAN) {
    if (out.length >= want) break;
    const qs = new URLSearchParams({ hasImages: 'true', isPublicDomain: 'true', q: plan.q });
    if (plan.highlight) qs.set('isHighlight', 'true');
    qs.set('limit', '60');
    await sleep(900); // the Met's firewall answers 403 when searches arrive too fast
    let ids = [];
    try {
      ids = ((await http(`${MET_ROOT}/v1.1/search?${qs}`)).objectIDs ?? []).slice(0, 60);
    } catch (e) {
      warn(`Met search "${plan.q}": ${e.message}`);
      continue;
    }
    log(`   met "${plan.q}": scanning up to ${ids.length} objects (${out.length}/${want} candidates so far)`);
    let taken = 0;
    for (const id of ids) {
      if (taken >= plan.take || out.length >= want) break;
      if (seen.has(id)) continue;
      seen.add(id);
      let o;
      try {
        o = await http(`${MET}/objects/${id}`);
      } catch {
        continue;
      }
      await sleep(150);
      if (!o.isPublicDomain || !o.primaryImage) continue;
      const cls = `${o.classification ?? ''} ${o.objectName ?? ''}`;
      if (!/paint|print|drawing|photograph|woodblock|watercolor/i.test(cls)) continue;
      if (TITLE_EXCLUDE.test(o.title ?? '')) continue;
      if ((o.tags ?? []).some((t) => TAG_EXCLUDE.has(t.term))) continue;
      const isPaint = /paint/i.test(cls);
      const isPhoto = /photograph/i.test(cls);
      out.push({
        source: 'met',
        sourceId: String(o.objectID),
        label: `met:${o.title}`,
        title: o.title,
        artist: o.artistDisplayName || 'Unknown artist',
        date: o.objectDate || '',
        category: isPhoto ? 'Photography' : isPaint ? 'Fine Art' : 'Prints & Drawings',
        institution: 'The Metropolitan Museum of Art',
        license: 'CC0-1.0',
        licenseLabel: 'Open Access (CC0)',
        sourceUrl: o.objectURL,
        imageUrls: [o.primaryImage],
      });
      taken++;
    }
  }
  return out;
}

async function collectAic(want) {
  const seen = new Set();
  const out = [];
  for (const plan of AIC_PLAN) {
    if (out.length >= want) break;
    const qs = new URLSearchParams({
      q: plan.q,
      limit: '40',
      fields: 'id,title,artist_title,date_display,image_id,classification_title,subject_titles,is_public_domain',
    });
    qs.append('query[term][is_public_domain]', 'true');
    let data = [];
    try {
      data = (await http(`https://api.artic.edu/api/v1/artworks/search?${qs}`, { headers: { 'AIC-User-Agent': UA } })).data ?? [];
    } catch (e) {
      warn(`AIC search "${plan.q}": ${e.message}`);
      continue;
    }
    let taken = 0;
    for (const a of data) {
      if (taken >= plan.take || out.length >= want) break;
      if (!a.is_public_domain || !a.image_id || seen.has(a.id)) continue;
      seen.add(a.id);
      const cls = a.classification_title ?? '';
      if (!/paint|print|drawing|watercolor/i.test(cls)) continue;
      if (TITLE_EXCLUDE.test(a.title ?? '')) continue;
      if ((a.subject_titles ?? []).some((s) => SUBJECT_EXCLUDE.test(s))) continue;
      const base = `https://www.artic.edu/iiif/2/${a.image_id}`;
      out.push({
        source: 'aic',
        sourceId: String(a.id),
        label: `aic:${a.title}`,
        title: a.title,
        artist: a.artist_title || 'Unknown artist',
        date: a.date_display || '',
        category: /paint/i.test(cls) ? 'Fine Art' : 'Prints & Drawings',
        institution: 'Art Institute of Chicago',
        license: 'CC0-1.0',
        licenseLabel: 'Public Domain (CC0)',
        sourceUrl: `https://www.artic.edu/artworks/${a.id}`,
        imageUrls: [`${base}/full/!3000,3000/0/default.jpg`, `${base}/full/1686,/0/default.jpg`],
        headers: { 'AIC-User-Agent': UA },
      });
      taken++;
      await sleep(30);
    }
  }
  return out;
}

async function collectCleveland(want) {
  const seen = new Set();
  const out = [];
  for (const plan of CLEVELAND_PLAN) {
    if (out.length >= want) break;
    const qs = new URLSearchParams({ q: plan.q, has_image: '1', cc0: '1', limit: '40' });
    if (plan.type) qs.set('type', plan.type);
    let data = [];
    try {
      data = (await http(`https://openaccess-api.clevelandart.org/api/artworks/?${qs}`)).data ?? [];
    } catch (e) {
      warn(`Cleveland search "${plan.q}": ${e.message}`);
      continue;
    }
    let taken = 0;
    for (const a of data) {
      if (taken >= plan.take || out.length >= want) break;
      if (a.share_license_status !== 'CC0' || seen.has(a.id)) continue;
      seen.add(a.id);
      const img = a.images?.print?.url ?? a.images?.web?.url;
      if (!img) continue;
      if (TITLE_EXCLUDE.test(a.title ?? '')) continue;
      const artist = (a.creators?.[0]?.description ?? '').replace(/\s*\([^)]*\)\s*/g, ' ').trim() || 'Unknown artist';
      out.push({
        source: 'cma',
        sourceId: String(a.id),
        label: `cma:${a.title}`,
        title: a.title,
        artist,
        date: a.creation_date || '',
        category: /print|drawing/i.test(a.type ?? '') ? 'Prints & Drawings' : 'Fine Art',
        institution: 'The Cleveland Museum of Art',
        license: 'CC0-1.0',
        licenseLabel: 'Open Access (CC0)',
        sourceUrl: a.url,
        imageUrls: [img],
      });
      taken++;
    }
  }
  return out;
}

async function collectSmk(want) {
  const seen = new Set();
  const out = [];
  const enc = (list) => list.map((f) => encodeURIComponent(f)).join(',');
  // First try paintings only; if that returns nothing, fall back to all public-domain works.
  const filterSets = [
    enc(['[public_domain:true]', '[has_image:true]', '[object_names:maleri]']),
    enc(['[public_domain:true]', '[has_image:true]']),
  ];
  for (const plan of SMK_PLAN) {
    if (out.length >= want) break;
    let items = [];
    for (const filters of filterSets) {
      const url = `https://api.smk.dk/api/v1/art/search/?keys=${encodeURIComponent(plan.q)}&filters=${filters}&offset=0&rows=60&lang=en`;
      try {
        items = (await http(url)).items ?? [];
        if (items.length) break;
      } catch (e) {
        warn(`SMK search "${plan.q}": ${e.message}`);
      }
      await sleep(300);
    }
    if (!items.length) {
      warn(`SMK "${plan.q}": no items returned`);
      continue;
    }
    let taken = 0;
    for (const a of items) {
      if (taken >= plan.take || out.length >= want) break;
      // The server-side filter already limits results to public-domain works.
      if (!a.object_number || seen.has(a.object_number)) continue;
      seen.add(a.object_number);
      const title = a.titles?.[0]?.title ?? '';
      if (!title || TITLE_EXCLUDE.test(title)) continue;
      const kinds = (a.object_names ?? []).map((n) => String(n?.name ?? '')).join(' ');
      if (kinds && !/maleri|painting|tegning|drawing|akvarel|watercolou?r|grafik|print/i.test(kinds)) continue;
      const urls = [
        a.image_native,
        a.image_iiif_id ? `${a.image_iiif_id}/full/!3000,3000/0/default.jpg` : null,
      ].filter(Boolean);
      if (!urls.length) continue;
      out.push({
        source: 'smk',
        sourceId: String(a.object_number).replace(/[^A-Za-z0-9_-]/g, '_'),
        label: `smk:${title}`,
        title,
        artist: a.production?.[0]?.creator || 'Unknown artist',
        date: a.production_date?.[0]?.period || '',
        category: 'Fine Art',
        institution: 'SMK, National Gallery of Denmark',
        license: 'PDM-1.0',
        licenseLabel: 'Public Domain Mark 1.0',
        sourceUrl: `https://open.smk.dk/artwork/image/${encodeURIComponent(a.object_number)}`,
        imageUrls: urls,
      });
      taken++;
    }
  }
  return out;
}

async function collectNasa(want) {
  const seen = new Set();
  const out = [];
  for (const plan of NASA_PLAN) {
    if (out.length >= want) break;
    const qs = new URLSearchParams({ q: plan.q, media_type: 'image', page_size: '30' });
    let items = [];
    try {
      items = (await http(`https://images-api.nasa.gov/search?${qs}`)).collection?.items ?? [];
    } catch (e) {
      warn(`NASA search "${plan.q}": ${e.message}`);
      continue;
    }
    let taken = 0;
    for (const it of items) {
      if (taken >= plan.take || out.length >= want) break;
      const d = it.data?.[0];
      if (!d?.nasa_id || seen.has(d.nasa_id)) continue;
      seen.add(d.nasa_id);
      if (!NASA_CENTERS.has(String(d.center ?? '').toUpperCase())) continue;
      if (NASA_TEXT_EXCLUDE.test(`${d.title ?? ''} ${d.description ?? ''} ${d.secondary_creator ?? ''}`)) continue;
      if (NASA_TITLE_EXCLUDE.test(d.title ?? '')) continue;
      let hrefs = [];
      try {
        hrefs = ((await http(`https://images-api.nasa.gov/asset/${encodeURIComponent(d.nasa_id)}`)).collection?.items ?? []).map((x) => x.href);
      } catch {
        continue;
      }
      const orig = hrefs.find((h) => /~orig\.jpe?g$/i.test(h));
      if (!orig) continue;
      out.push({
        source: 'nasa',
        sourceId: d.nasa_id.replace(/[^A-Za-z0-9_-]/g, '_'),
        label: `nasa:${d.title}`,
        title: d.title,
        artist: `NASA${d.center ? '/' + d.center : ''}`,
        date: (d.date_created ?? '').slice(0, 4),
        category: 'Cosmos',
        institution: 'NASA',
        license: 'Public-Domain-NASA',
        licenseLabel: 'Public domain (US government work; no NASA endorsement implied)',
        sourceUrl: `https://images.nasa.gov/details/${encodeURIComponent(d.nasa_id)}`,
        imageUrls: [orig.replace(/^http:/, 'https:')],
      });
      taken++;
      await sleep(80);
    }
  }
  return out;
}

// ---- Wallpapers: image processing -------------------------------------------------------

async function processImage(buf) {
  const base = sharp(buf, { limitInputPixels: 300_000_000, failOn: 'none' }).rotate();
  const meta = await base.metadata();
  const swap = (meta.orientation ?? 1) >= 5;
  const W = swap ? meta.height ?? 0 : meta.width ?? 0;
  const H = swap ? meta.width ?? 0 : meta.height ?? 0;
  if (H < 1500 || W < 1000) return { reject: `too small (${W}x${H})` };
  const aspect = W / H;
  if (aspect < 0.4 || aspect > 3.2) return { reject: `odd aspect ratio (${aspect.toFixed(2)})` };

  const portrait = await base
    .clone()
    .resize(1080, 2400, { fit: 'cover', position: sharp.strategy.attention })
    .jpeg({ quality: 84, mozjpeg: true })
    .toBuffer();
  const wide = await base
    .clone()
    .resize(1920, 1080, { fit: 'cover', position: sharp.strategy.attention })
    .jpeg({ quality: 84, mozjpeg: true })
    .toBuffer();
  const thumb = await sharp(portrait).resize(360, 780).jpeg({ quality: 72, mozjpeg: true }).toBuffer();

  const stats = await sharp(portrait).stats();
  const [r, g, b] = stats.channels;
  const spread = (r.stdev + g.stdev + b.stdev) / 3;
  if (spread < 16) return { reject: 'flat image' };
  if (portrait.length > 4_800_000) return { reject: 'file too large after processing' };

  const lum = (0.2126 * r.mean + 0.7152 * g.mean + 0.0722 * b.mean) / 255;
  const dom = stats.dominant;
  const hsl = rgbToHsl(dom.r, dom.g, dom.b);
  const accent = hslToRgb(hsl.h, Math.max(hsl.s, 0.55), Math.min(Math.max(hsl.l, 0.5), 0.64));
  const darkEnd = hslToRgb(hsl.h, Math.min(hsl.s, 0.6), Math.max(hsl.l * 0.45, 0.06));
  const lightEnd = hslToRgb(hsl.h, Math.min(hsl.s, 0.6), Math.min(hsl.l * 1.15 + 0.05, 0.92));

  return {
    portrait,
    wide,
    thumb,
    lum,
    hue: hsl.h,
    accentColor: toHex(...accent),
    cssBackground: `linear-gradient(160deg, ${toHex(...darkEnd)} 0%, ${toHex(...lightEnd)} 100%)`,
  };
}

async function buildWallpaper(c) {
  const id = `lib-${c.source}-${c.sourceId}`;
  const cached = PREV.wallpapers.get(id);
  if (cached && ['wallpapers', 'wide', 'thumbs'].every((d) => existsSync(path.join(OUT, d, `${id}.jpg`)))) {
    log(`  wall  ${cached.name} (cached)  [${c.source}]`);
    return cached;
  }
  let lastReject = 'no downloadable image';
  for (const url of c.imageUrls) {
    let buf;
    try {
      buf = await http(url, { as: 'buffer', maxBytes: 70_000_000, headers: c.headers ?? {} });
    } catch (e) {
      lastReject = e.message;
      continue;
    }
    const res = await processImage(buf).catch((e) => ({ reject: e.message }));
    if (res.reject) {
      lastReject = res.reject;
      continue;
    }
    await writeFile(path.join(OUT, 'wallpapers', `${id}.jpg`), res.portrait);
    await writeFile(path.join(OUT, 'wide', `${id}.jpg`), res.wide);
    await writeFile(path.join(OUT, 'thumbs', `${id}.jpg`), res.thumb);
    const credit = `${c.artist}, "${c.title}"${c.date ? ` (${c.date})` : ''}. ${c.institution}, ${c.licenseLabel}.`;
    log(`  wall  ${shortName(c.title, 50)}  [${c.source}]`);
    return {
      id,
      name: shortName(c.title, 40),
      subtitle: [c.artist, c.date].filter(Boolean).join(' · ').slice(0, 70),
      source: c.source,
      institution: c.institution,
      url: `/library/wallpapers/${id}.jpg`,
      thumbUrl: `/library/thumbs/${id}.jpg`,
      wideUrl: `/library/wide/${id}.jpg`,
      cssBackground: res.cssBackground,
      recommendedMode: res.lum < 0.46 ? 'dark' : 'light',
      accentColor: res.accentColor,
      category: c.category,
      credit,
      license: c.license,
      sourceUrl: c.sourceUrl,
      lum: Number(res.lum.toFixed(3)),
      hue: Math.round(res.hue),
    };
  }
  throw new Error(lastReject);
}

/** Mixes sources round-robin so the gallery does not show one museum at a time. */
function interleaveBySource(list) {
  const groups = new Map();
  for (const w of list) {
    if (!groups.has(w.source)) groups.set(w.source, []);
    groups.get(w.source).push(w);
  }
  const lists = [...groups.values()];
  const out = [];
  for (let i = 0; lists.some((l) => i < l.length); i++) {
    for (const l of lists) if (i < l.length) out.push(l[i]);
  }
  return out;
}

async function buildWallpapers(total) {
  log(`\n== Wallpapers (target ${total}) ==`);
  await mkdir(path.join(OUT, 'wallpapers'), { recursive: true });
  await mkdir(path.join(OUT, 'wide'), { recursive: true });
  await mkdir(path.join(OUT, 'thumbs'), { recursive: true });

  const shares = [
    ['met', 0.3, collectMet],
    ['aic', 0.22, collectAic],
    ['cma', 0.18, collectCleveland],
    ['smk', 0.17, collectSmk],
    ['nasa', 0.13, collectNasa],
  ];
  const t = {};
  let assigned = 0;
  for (const [src, share] of shares) {
    t[src] = Math.round(total * share);
    assigned += t[src];
  }
  t.nasa = Math.max(t.nasa + (total - assigned), 0); // absorb rounding

  const collectors = shares.map(([src, , collect]) => [src, collect]);
  const leftovers = [];
  const all = [];
  const seenWork = new Set();
  for (const [src, collect] of collectors) {
    if (t[src] <= 0) continue;
    log(`-- ${src}: collecting candidates for ${t[src]} wallpapers`);
    let cands = [];
    try {
      cands = await collect(Math.ceil(t[src] * 3));
    } catch (e) {
      warn(`${src}: ${e.message}`);
    }
    cands = cands.filter((c) => {
      const key = `${c.artist}|${c.title}`.toLowerCase();
      if (seenWork.has(key)) return false;
      seenWork.add(key);
      return true;
    });
    log(`   ${cands.length} candidates`);
    const { built, remaining } = await processUntil(cands, t[src], 2, buildWallpaper);
    if (built.length < t[src]) warn(`${src}: only ${built.length} of ${t[src]} usable`);
    all.push(...built);
    leftovers.push(...remaining);
  }

  // Second pass: if some source came up short, fill the gap from spare candidates of the others.
  if (all.length < total && leftovers.length) {
    const need = total - all.length;
    log(`-- filling a shortfall of ${need} from spare candidates`);
    const { built } = await processUntil(leftovers, need, 2, buildWallpaper);
    all.push(...built);
  }

  log(`Wallpapers ready: ${all.length}`);
  return interleaveBySource(all);
}

// ---- Themes -----------------------------------------------------------------------------

function hueDistance(a, b) {
  const d = Math.abs(a - b) % 360;
  return d > 180 ? 360 - d : d;
}

function pickDiverse(items, n) {
  if (!items.length) return [];
  const pool = [...items];
  const chosen = [pool.shift()];
  const dist = (a, b) =>
    hueDistance(a.hue, b.hue) / 180 + Math.abs(a.lum - b.lum) * 0.8 + (a.category !== b.category ? 0.3 : 0);
  while (chosen.length < n && pool.length) {
    let best = 0;
    let bestScore = -1;
    pool.forEach((c, i) => {
      const score = Math.min(...chosen.map((x) => dist(x, c)));
      if (score > bestScore) {
        bestScore = score;
        best = i;
      }
    });
    chosen.push(pool.splice(best, 1)[0]);
  }
  return chosen;
}

function buildThemes(wallpapers, fonts, count) {
  if (!wallpapers.length || !fonts.length) return [];
  const picks = pickDiverse(wallpapers, Math.min(count, wallpapers.length));
  const pools = {};
  for (const f of fonts) (pools[f.kind] ??= []).push(f);
  const cursor = {};
  const fontFor = (kinds) => {
    for (const k of kinds) {
      if (pools[k]?.length) {
        cursor[k] = (cursor[k] ?? -1) + 1;
        return pools[k][cursor[k] % pools[k].length];
      }
    }
    cursor.any = (cursor.any ?? -1) + 1;
    return fonts[cursor.any % fonts.length];
  };
  const kindPlan = {
    'Fine Art': ['serif', 'serif', 'sans', 'serif', 'rounded'],
    'Prints & Drawings': ['serif', 'display', 'serif', 'sans'],
    Cosmos: ['sans', 'mono', 'sans', 'display', 'sans'],
    Photography: ['sans', 'rounded', 'sans'],
  };
  const darkPacks = ['obsidian-minimal', 'brushed-titanium', 'liquid-frosted'];
  const lightPacks = ['paper-daylight', 'cupertino-glass', 'monochrome-tint'];
  const darkGlass = ['obsidian-smoke', 'liquid-glass'];
  const lightGlass = ['subtle-frost', 'matte-acrylic'];
  const masks = ['squircle', 'rounded', 'squircle', 'circle', 'squircle', 'soft-hex'];
  const today = new Date().toISOString().slice(0, 10);
  const usedNames = new Set();

  return picks.map((w, i) => {
    const plan = kindPlan[w.category] ?? ['sans'];
    const wantKind = plan[i % plan.length];
    const font = fontFor([wantKind, 'sans', 'serif']);
    const dark = w.recommendedMode === 'dark';
    const serif = font.kind === 'serif';
    let name = shortName(w.name, 30);
    let n = 2;
    while (usedNames.has(name.toLowerCase())) name = `${shortName(w.name, 26)} ${n++}`;
    usedNames.add(name.toLowerCase());
    const category = dark ? (serif ? 'Editorial' : 'Dark') : serif ? 'Editorial' : i % 2 ? 'Minimal' : 'Glass';
    return {
      id: `lib-theme-${w.source}-${w.id.split('-').slice(2).join('-')}`,
      name,
      category,
      author: 'Lamina Library',
      description: `${w.subtitle ? w.subtitle + '. ' : ''}Open-license artwork from ${w.institution}, paired with ${font.label}.`.slice(0, 220),
      appearance: w.recommendedMode,
      wallpaperId: w.id,
      fontId: font.id,
      lockClockStyle: serif ? 'editorial-serif' : font.kind === 'mono' ? 'compact-inline' : font.kind === 'display' ? 'dual-tone' : i % 2 ? 'dual-tone' : 'classic-stack',
      packStyle: (dark ? darkPacks : lightPacks)[i % 3],
      maskShape: masks[i % masks.length],
      glassPreset: (dark ? darkGlass : lightGlass)[i % 2],
      accentHex: w.accentColor,
      updatedAt: today,
    };
  });
}

// ---- Output -----------------------------------------------------------------------------

async function pruneOrphans(dir, keepNames) {
  let names = [];
  try {
    names = await readdir(dir);
  } catch {
    return;
  }
  for (const n of names) if (!keepNames.has(n)) await rm(path.join(dir, n), { recursive: true, force: true });
}

async function writeOutputs({ fonts, wallpapers, themes }) {
  await mkdir(OUT, { recursive: true });

  // Keep only files that belong to the final catalog.
  const wpFiles = new Set(wallpapers.map((w) => `${w.id}.jpg`));
  for (const d of ['wallpapers', 'wide', 'thumbs']) await pruneOrphans(path.join(OUT, d), wpFiles);
  await pruneOrphans(path.join(OUT, 'fonts'), new Set([...fonts.map((f) => f.id.replace('lib-font-', '')), 'fonts.css']));

  // @font-face rules
  const css = fonts
    .map((f) => {
      const slug = f.id.replace('lib-font-', '');
      const fmt = f.ttfFilename.toLowerCase().endsWith('.otf') ? 'opentype' : 'truetype';
      return `@font-face {\n  font-family: "lib-font-${slug}";\n  src: url("${f.url}") format("${fmt}");\n  font-weight: ${f.variable ? '100 900' : '400'};\n  font-style: normal;\n  font-display: swap;\n}`;
    })
    .join('\n\n');
  await mkdir(path.join(OUT, 'fonts'), { recursive: true });
  await writeFile(path.join(OUT, 'fonts', 'fonts.css'), `/* Generated by tools/library/fetch-library.mjs */\n${css}\n`);

  // Manifest (full data, including selection hints)
  await writeFile(
    path.join(OUT, 'manifest.json'),
    JSON.stringify({ generatedAt: new Date().toISOString(), counts: { fonts: fonts.length, wallpapers: wallpapers.length, themes: themes.length }, fonts, wallpapers, themes }, null, 2)
  );

  // Notices
  const notices = [
    '# Lamina Library: third-party notices',
    '',
    'Everything in this folder is openly licensed (CC0, public domain, or SIL OFL 1.1).',
    'Generated by tools/library/fetch-library.mjs. Re-run it to refresh this file.',
    '',
    `## Fonts (${fonts.length}), SIL Open Font License 1.1`,
    'Each font folder contains its own OFL.txt. Fonts are not sold on their own.',
    '',
    ...fonts.map((f) => `- **${f.label}**: ${f.credit}. [Source](${f.sourceUrl})`),
    '',
    `## Wallpapers (${wallpapers.length})`,
    'Artwork and photographs were cropped and recompressed for phone and desktop screens.',
    '',
    ...wallpapers.map((w) => `- **${w.name}**: ${w.credit} License: ${w.license}. [Source](${w.sourceUrl})`),
    '',
    '_NASA does not endorse Lamina or any product built with these images._',
    '',
  ].join('\n');
  await writeFile(path.join(OUT, 'NOTICES.md'), notices);

  // Typed catalog used by the app
  const stripWp = wallpapers.map(({ lum, hue, institution, ...rest }) => rest);
  const stripFont = fonts.map(({ kind, variable, ...rest }) => rest);
  const ts = [
    `// AUTO-GENERATED by tools/library/fetch-library.mjs on ${new Date().toISOString()}.`,
    '// Do not edit by hand. Re-run: npm run library:fetch',
    "import type {",
    '  LibraryFontEntry,',
    '  LibraryThemeRecipe,',
    '  LibraryWallpaperEntry,',
    "} from './libraryTypes.ts';",
    '',
    `export const LIBRARY_WALLPAPERS: LibraryWallpaperEntry[] = ${JSON.stringify(stripWp, null, 2)};`,
    '',
    `export const LIBRARY_FONTS: LibraryFontEntry[] = ${JSON.stringify(stripFont, null, 2)};`,
    '',
    `export const LIBRARY_THEME_RECIPES: LibraryThemeRecipe[] = ${JSON.stringify(themes, null, 2)};`,
    '',
  ].join('\n');
  await writeFile(CATALOG_TS, ts);
}

// ---- Main -------------------------------------------------------------------------------

async function main() {
  log(`Lamina library builder${smoke ? ' (smoke test)' : ''}`);
  log(`Output: ${OUT}`);
  await mkdir(OUT, { recursive: true });
  const previous = await readJsonSafe(path.join(OUT, 'manifest.json'));
  for (const f of previous?.fonts ?? []) PREV.fonts.set(f.id, f);
  for (const w of previous?.wallpapers ?? []) PREV.wallpapers.set(w.id, w);

  let fonts = previous?.fonts ?? [];
  let wallpapers = previous?.wallpapers ?? [];
  if (!ONLY || ONLY === 'fonts') fonts = await buildFonts(TARGET.fonts);
  if (!ONLY || ONLY === 'wallpapers') wallpapers = await buildWallpapers(TARGET.wallpapers);

  const themes = buildThemes(wallpapers, fonts, TARGET.themes);
  await writeOutputs({ fonts, wallpapers, themes });

  log('\nDone.');
  log(`  fonts      ${fonts.length}`);
  log(`  wallpapers ${wallpapers.length}`);
  log(`  themes     ${themes.length}`);
  log('Next: npm run lint && npm test && npm run dev');
}

main().catch((e) => {
  console.error('\nLibrary build failed:', e);
  process.exit(1);
});
