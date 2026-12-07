#!/usr/bin/env node
/**
 * Turns the 30 library themes into ready Standard Theme Packages (schemaVersion 2) and writes them
 * where the native apps bundle them:
 *
 *   lamina-android/app/src/main/assets/library/*.zip      (portrait 1080x2400 wallpapers)
 *   lamina-desktop/src/main/resources/library/*.zip       (widescreen 1920x1080 wallpapers)
 *
 * Each ZIP carries the real wallpaper and the real font file, built with the same code Studio uses
 * for export, so Android and Windows import them through their normal, fully validated paths.
 *
 *   npm run library:packages      (run after npm run library:fetch)
 */
import { createHash } from 'node:crypto';
import { mkdir, readFile, readdir, rm, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..', '..');
const PUBLIC_DIR = path.join(ROOT, 'public');
const TARGETS = [
  {
    name: 'android',
    dir: path.join(ROOT, 'lamina-android', 'app', 'src', 'main', 'assets', 'library'),
    wallpaper: 'portrait',
  },
  {
    name: 'desktop',
    dir: path.join(ROOT, 'lamina-desktop', 'src', 'main', 'resources', 'library'),
    wallpaper: 'wide',
  },
];
// Android rejects archives above 25 MB; stay well below that.
const MAX_ZIP_BYTES = 20 * 1024 * 1024;

const { LIBRARY_PRESETS } = await import('../../src/engine/libraryPresets.ts');
const { LIBRARY_WALLPAPERS, LIBRARY_FONTS } = await import('../../src/data/libraryCatalog.generated.ts');
const { buildStandardThemePackageWithHashes, buildZipBytes } = await import('../../src/engine/themeEngine.ts');

const readPublic = (url) => readFile(path.join(PUBLIC_DIR, url.replace(/^\/+/, '')));
const sha256 = (bytes) => createHash('sha256').update(bytes).digest('hex');

async function main() {
  if (LIBRARY_PRESETS.length === 0) {
    console.error('No library themes found. Run "npm run library:fetch" first.');
    process.exit(1);
  }
  console.log(`Building packages for ${LIBRARY_PRESETS.length} themes...`);
  for (const t of TARGETS) await mkdir(t.dir, { recursive: true });

  const indexes = { android: [], desktop: [] };
  const sizes = { android: 0, desktop: 0 };
  const fontLabels = {};
  let skipped = 0;

  for (const preset of LIBRARY_PRESETS) {
    const config = preset.config;
    const wallpaper = LIBRARY_WALLPAPERS.find((w) => w.id === config.wallpaperId);
    const font = LIBRARY_FONTS.find((f) => f.id === config.font.family);
    if (!wallpaper || !font) {
      console.warn(`  ! ${preset.name}: wallpaper or font missing from the catalog, skipped`);
      skipped++;
      continue;
    }
    fontLabels[font.id] = font.label;
    const [portrait, wide, fontBytes] = await Promise.all([
      readPublic(wallpaper.url),
      readPublic(wallpaper.wideUrl),
      readPublic(font.url),
    ]);

    for (const target of TARGETS) {
      const wallpaperBytes = new Uint8Array(target.wallpaper === 'portrait' ? portrait : wide);
      const files = await buildStandardThemePackageWithHashes(config, {
        customFontBytes: new Uint8Array(fontBytes),
        customFontFilename: font.ttfFilename,
        homeWallpaperBytes: wallpaperBytes,
        homeWallpaperExt: 'jpg',
        lockWallpaperBytes: wallpaperBytes,
        lockWallpaperExt: 'jpg',
      });
      const manifestFile = files.find((f) => f.path === 'manifest.json');
      const manifest = JSON.parse(manifestFile.content);
      const zip = buildZipBytes(files);
      if (zip.length > MAX_ZIP_BYTES) {
        console.warn(`  ! ${preset.name} (${target.name}): ${(zip.length / 1048576).toFixed(1)} MB is too large, skipped`);
        skipped++;
        continue;
      }
      const file = `${manifest.id}.zip`;
      await writeFile(path.join(target.dir, file), zip);
      indexes[target.name].push({
        packageId: manifest.id,
        file,
        name: manifest.name,
        category: manifest.category,
        sizeBytes: zip.length,
        sha256: sha256(zip),
      });
      sizes[target.name] += zip.length;
    }
    console.log(`  pack  ${preset.name}`);
  }

  for (const target of TARGETS) {
    const themes = indexes[target.name];
    // The version changes whenever any package changes, which tells the apps to install what is new.
    const libraryVersion = sha256(themes.map((t) => `${t.packageId}:${t.sha256}`).join('\n')).slice(0, 16);
    await writeFile(
      path.join(target.dir, 'index.json'),
      JSON.stringify({ libraryVersion, generatedAt: new Date().toISOString(), themes }, null, 2)
    );
    // Lets the Windows preview show real font names instead of ids like lib-font-audiowide.
    if (target.name === 'desktop') {
      await writeFile(path.join(target.dir, 'font-labels.json'), JSON.stringify(fontLabels, null, 2));
    }
    // Remove ZIPs left over from earlier runs.
    const keep = new Set(themes.map((t) => t.file).concat('index.json', 'font-labels.json'));
    for (const name of await readdir(target.dir)) {
      if (!keep.has(name)) await rm(path.join(target.dir, name), { force: true });
    }
    console.log(`${target.name}: ${themes.length} packages, ${(sizes[target.name] / 1048576).toFixed(1)} MB -> ${path.relative(ROOT, target.dir)}`);
  }
  if (skipped) console.warn(`${skipped} package(s) were skipped; see warnings above.`);
}

main().catch((e) => {
  console.error('Package build failed:', e);
  process.exit(1);
});
