import test from 'node:test';
import assert from 'node:assert/strict';
import {
  BUILT_IN_PRESETS,
  buildStandardThemePackageWithHashes,
  buildZipBytes,
  computeSpringMetrics,
  computeSquircleBorderRadius,
  DEFAULT_THEME_CONFIG,
  filterRootHooks,
  filterThemes,
  FONT_OPTIONS,
  generateRootDevScaffoldFiles,
  generateStandardThemePackageFiles,
  generateThemeManifestJson,
  generateThemeManifestObject,
  GLASS_PRESETS,
  ICON_PACK_OPTIONS,
  parseZipBytes,
  ROOT_CAPABILITY_HOOKS,
  STANDARD_ICON_SPECS,
  THEME_PACKAGE_SCHEMA_VERSION,
  validatePresetName,
  WALLPAPERS,
} from './themeEngine';
import {
  createWorkspaceSnapshot,
  evaluateThemeCompatibility,
  evaluateThemeCompatibilityReport,
  validateFontBinaryHeader,
  validateThemeManifestJson,
  validateThemePackageArchive,
  validateWallpaperUpload,
  verifyWorkspaceSnapshotIntegrity,
} from './securityEngine';

test('catalogues include expanded themes, wallpapers, icon packs, glass presets, and fonts', () => {
  assert.ok(BUILT_IN_PRESETS.length >= 10);
  assert.ok(WALLPAPERS.length >= 12);
  assert.ok(ICON_PACK_OPTIONS.length >= 8);
  assert.ok(GLASS_PRESETS.length >= 5);
  assert.ok(FONT_OPTIONS.length >= 10);
});

test('filterThemes filters by category, search query, and favorites', () => {
  const darkThemes = filterThemes(BUILT_IN_PRESETS, '', 'Dark', false, []);
  assert.ok(darkThemes.length >= 2);
  assert.ok(darkThemes.every((t) => t.category === 'Dark'));

  const favThemes = filterThemes(
    BUILT_IN_PRESETS,
    '',
    'All',
    true,
    ['preset-cupertino-midnight']
  );
  assert.equal(favThemes.length, 1);
  assert.equal(favThemes[0].id, 'preset-cupertino-midnight');
});

test('computeSpringMetrics computes damping ratio and positive overshoot for underdamped spring', () => {
  const underdamped = computeSpringMetrics(340, 24, 1.0);
  assert.ok(underdamped.dampingRatio < 1);
  assert.ok(underdamped.overshootPercent > 0);
  assert.ok(underdamped.estimatedDurationMs > 200);
  assert.match(underdamped.cssCubicBezier, /^cubic-bezier\(/);
  assert.match(underdamped.androidInterpolatorXml, /pathInterpolator/);
});

test('computeSquircleBorderRadius scales linearly with icon size and clamps extremes', () => {
  assert.equal(computeSquircleBorderRadius(60, 25), 15);
  assert.equal(computeSquircleBorderRadius(60, 5), 7);
  assert.equal(computeSquircleBorderRadius(60, 90), 30);
});

test('filterRootHooks filters by OEM and search query', () => {
  const samsungHooks = filterRootHooks(ROOT_CAPABILITY_HOOKS, '', 'samsung-oneui');
  assert.ok(samsungHooks.every((h) => h.oems.includes('samsung-oneui')));
  assert.equal(
    samsungHooks.some((h) => h.id === 'systemui-status-companion'),
    false
  );
});

test('validatePresetName rejects empty, short, and duplicate names', () => {
  assert.equal(validatePresetName('', ['Cupertino Frost']).valid, false);
  assert.equal(validatePresetName('A', ['Cupertino Frost']).valid, false);
  assert.equal(
    validatePresetName('cupertino frost', ['Cupertino Frost']).valid,
    false
  );
  assert.equal(
    validatePresetName('Amber Titanium', ['Cupertino Frost']).valid,
    true
  );
});

test('theme manifest creation generates schemaVersion 2 metadata, author, and compatibility fields', () => {
  const manifest = generateThemeManifestObject(DEFAULT_THEME_CONFIG);
  assert.equal(manifest.schemaVersion, THEME_PACKAGE_SCHEMA_VERSION);
  assert.equal(THEME_PACKAGE_SCHEMA_VERSION, 2);
  assert.equal(manifest.packageType, 'standard-theme');
  assert.equal(manifest.author, DEFAULT_THEME_CONFIG.author);
  assert.equal(manifest.description, DEFAULT_THEME_CONFIG.description);
  const compat = manifest.compatibility as Record<string, unknown>;
  assert.equal(compat.isHardwareScan, false);
  assert.equal(compat.verificationTier, 'declared');
  const integrity = manifest.integrity as { signed: boolean; algorithm: string };
  assert.equal(integrity.algorithm, 'SHA-256');
  assert.equal(integrity.signed, false);
});

test('standard theme package generation includes every referenced wallpaper, icon, font descriptor, and config file', async () => {
  const dummyWall = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10]);
  const dummyFont = new Uint8Array([0x00, 0x01, 0x00, 0x00, 0x00, 0x0f]);

  const files = await buildStandardThemePackageWithHashes(DEFAULT_THEME_CONFIG, {
    homeWallpaperBytes: dummyWall,
    homeWallpaperExt: 'jpg',
    customFontBytes: dummyFont,
    customFontFilename: 'CustomDisplay.ttf',
  });

  const paths = new Set(files.map((f) => f.path));
  assert.ok(paths.has('manifest.json'));
  assert.ok(paths.has('assets/wallpapers/home.jpg'));
  assert.ok(paths.has('assets/wallpapers/lock.svg'));
  assert.ok(paths.has('assets/icons/pack.json'));
  assert.ok(paths.has('assets/fonts/font_descriptor.json'));
  assert.ok(paths.has('assets/fonts/CustomDisplay.ttf'));
  assert.ok(paths.has('config/launcher.json'));
  assert.ok(paths.has('config/typography.json'));
  assert.ok(paths.has('config/surface.json'));
  assert.ok(paths.has('config/animations.json'));
  assert.ok(paths.has('config/compatibility.json'));
  assert.ok(paths.has('config/system_spec.json'));

  for (const spec of STANDARD_ICON_SPECS) {
    assert.ok(paths.has(`assets/icons/${spec.id}.svg`));
  }

  const manifestFile = files.find((f) => f.path === 'manifest.json');
  assert.ok(manifestFile);
  const validation = validateThemeManifestJson(manifestFile.content);
  assert.equal(validation.valid, true);
  for (const refPath of validation.referencedPaths) {
    assert.ok(
      paths.has(refPath),
      `Manifest referenced "${refPath}" which is missing from Standard package files`
    );
  }
});

test('root development scaffold is explicitly marked non-installable, lists missing artifacts, and never weakens SELinux/AVB/RRO safety', () => {
  const rootConfig = {
    ...DEFAULT_THEME_CONFIG,
    root: {
      ...DEFAULT_THEME_CONFIG.root,
      operatingMode: 'root' as const,
      enabledHooks: ['systemless-fonts-mount', 'rro-framework-surface'],
    },
  };
  const files = generateRootDevScaffoldFiles(rootConfig);
  const combined = files.map((f) => f.content).join('\n');

  assert.doesNotMatch(combined, /magiskpolicy/i);
  assert.doesNotMatch(combined, /setenforce/i);
  assert.doesNotMatch(combined, /ro\.miui\.theme\.verify/i);
  assert.doesNotMatch(combined, /cmd overlay enable/i);

  assert.ok(files.some((f) => f.path === 'README_SCAFFOLD.md'));
  const scaffoldManifestFile = files.find(
    (f) => f.path === 'scaffold_manifest.json'
  );
  assert.ok(scaffoldManifestFile);
  const parsed = JSON.parse(scaffoldManifestFile.content) as {
    installableReady: boolean;
    missingArtifacts: string[];
    packageType: string;
  };
  assert.equal(parsed.packageType, 'root-development-scaffold');
  assert.equal(parsed.installableReady, false);
  assert.ok(parsed.missingArtifacts.length >= 2);
});

test('ZIP archive round-trip preserves text + binary payloads and parseZipBytes detects CRC corruption', async () => {
  const dummyWall = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  const files = await buildStandardThemePackageWithHashes(DEFAULT_THEME_CONFIG, {
    homeWallpaperBytes: dummyWall,
    homeWallpaperExt: 'png',
  });

  const zipBytes = buildZipBytes(files);
  assert.equal(zipBytes[0], 0x50);
  assert.equal(zipBytes[1], 0x4b);
  assert.equal(zipBytes[2], 0x03);
  assert.equal(zipBytes[3], 0x04);

  const parsedEntries = parseZipBytes(zipBytes);
  assert.equal(parsedEntries.length, files.length);

  const homeEntry = parsedEntries.find(
    (e) => e.path === 'assets/wallpapers/home.png'
  );
  assert.ok(homeEntry);
  assert.deepEqual(homeEntry.bytes, dummyWall);

  const validation = await validateThemePackageArchive(parsedEntries);
  assert.equal(validation.valid, true);
  assert.equal(validation.missingAssets.length, 0);
  assert.ok(validation.verifiedSha256Count >= files.length - 1);

  // Corrupt a payload byte inside the ZIP data area to verify CRC-32 failure
  const corrupted = new Uint8Array(zipBytes);
  corrupted[80] = corrupted[80] ^ 0xff;
  assert.throws(() => parseZipBytes(corrupted), /CRC-32|Invalid ZIP/);
});

test('package archive validation rejects missing assets, duplicate identifiers, unsupported schemas, invalid paths, and incompatible requirements', async () => {
  const files = await buildStandardThemePackageWithHashes(DEFAULT_THEME_CONFIG);
  const zipEntries = parseZipBytes(buildZipBytes(files));

  // 1. Missing asset rejection
  const missingEntries = zipEntries.filter(
    (e) => e.path !== 'assets/wallpapers/home.svg'
  );
  const missingResult = await validateThemePackageArchive(missingEntries);
  assert.equal(missingResult.valid, false);
  assert.ok(missingResult.missingAssets.includes('assets/wallpapers/home.svg'));
  assert.ok(
    missingResult.errors.some((e) => e.includes('Missing referenced asset'))
  );

  // 2. Duplicate package identifier rejection
  const dupResult = await validateThemePackageArchive(zipEntries, [
    'org.lamina.theme.cupertino-frost',
  ]);
  assert.equal(dupResult.valid, false);
  assert.ok(
    dupResult.errors.some((e) => e.includes('Duplicate package identifier'))
  );

  // 3. Unsupported schemaVersion, path traversal, directory ref, executable script, and rootRequired incompatibility
  const badManifest = JSON.stringify({
    schemaVersion: 99,
    id: 'org.evil.theme',
    name: 'Evil',
    version: '1.0.0',
    components: {
      fonts: ['../../system/etc/passwd', 'assets/fonts/'],
      installer: 'scripts/exploit.sh',
    },
    requirements: {
      rootRequired: true,
      minimumAndroidApi: 19,
    },
    root: { autoRun: true },
  });
  const badResult = validateThemeManifestJson(badManifest);
  assert.equal(badResult.valid, false);
  assert.ok(badResult.errors.some((e) => e.includes('Unsupported schemaVersion')));
  assert.ok(badResult.errors.some((e) => e.includes('path traversal')));
  assert.ok(badResult.errors.some((e) => e.includes('directory-only')));
  assert.ok(badResult.errors.some((e) => e.includes('executable or script')));
  assert.ok(badResult.errors.some((e) => e.includes('rootRequired: true')));
  assert.ok(badResult.errors.some((e) => e.includes('minimumAndroidApi')));
  assert.ok(badResult.errors.some((e) => e.includes('Top-level "root"')));
});

test('compatibility report clarifies non-hardware-scan status, verification tiers, and lock-screen protection', () => {
  const report = evaluateThemeCompatibilityReport(
    DEFAULT_THEME_CONFIG,
    'samsung-oneui',
    'standard'
  );
  assert.equal(report.isActualDeviceScan, false);
  assert.equal(report.declaredMetadata.oemId, 'samsung-oneui');

  const launcher = report.results.find((r) => r.id === 'launcher-home');
  assert.equal(launcher?.verificationTier, 'simulated');

  const wallpaper = report.results.find((r) => r.id === 'wallpaper-dual');
  assert.equal(wallpaper?.verificationTier, 'declared');

  const sysFont = report.results.find((r) => r.id === 'typography-system');
  assert.equal(sysFont?.status, 'requires-root');

  const lockAuth = report.results.find((r) => r.id === 'lockscreen-security');
  assert.equal(lockAuth?.status, 'unsupported');

  const rootChecks = evaluateThemeCompatibility(
    DEFAULT_THEME_CONFIG,
    'samsung-oneui',
    'root'
  );
  const sysUi = rootChecks.find((r) => r.id === 'systemui-status');
  assert.equal(sysUi?.status, 'device-specific');
  assert.equal(sysUi?.verificationTier, 'unverified');
});

test('validateFontBinaryHeader verifies TTF/OTF magic bytes and rejects spoofed binaries', () => {
  const ttfHeader = new Uint8Array([0x00, 0x01, 0x00, 0x00, 0x00, 0x10]);
  assert.equal(
    validateFontBinaryHeader('SF-Pro.ttf', ttfHeader, 42000).valid,
    true
  );

  const otfHeader = new Uint8Array([0x4f, 0x54, 0x54, 0x4f, 0x00]);
  assert.equal(
    validateFontBinaryHeader('NewYork.otf', otfHeader, 42000).valid,
    true
  );

  const spoofHeader = new Uint8Array([0x4d, 0x5a, 0x90, 0x00]);
  assert.equal(
    validateFontBinaryHeader('FakeFont.ttf', spoofHeader, 42000).valid,
    false
  );
});

test('validateWallpaperUpload enforces safe MIME types and 5MB cap', () => {
  assert.equal(
    validateWallpaperUpload('alpine.webp', 'image/webp', 1024 * 500).valid,
    true
  );
  assert.equal(
    validateWallpaperUpload('payload.svg', 'image/svg+xml', 1024).valid,
    false
  );
  assert.equal(
    validateWallpaperUpload('huge.png', 'image/png', 10 * 1024 * 1024).valid,
    false
  );
});

test('createWorkspaceSnapshot computes SHA-256 unsigned integrity hash and detects tampering', async () => {
  const snapshot = await createWorkspaceSnapshot(
    DEFAULT_THEME_CONFIG,
    'Pre-Edit Safe'
  );
  assert.equal(snapshot.storageScope, 'browser-workspace');
  assert.equal(snapshot.hashAlgorithm, 'SHA-256');
  assert.equal(snapshot.isSigned, false);
  assert.match(snapshot.checksum, /^[0-9a-f]{64}$/);
  assert.equal(await verifyWorkspaceSnapshotIntegrity(snapshot), true);

  const tampered = {
    ...snapshot,
    config: { ...snapshot.config, name: 'Tampered Theme' },
  };
  assert.equal(await verifyWorkspaceSnapshotIntegrity(tampered), false);
});

test('generateStandardThemePackageFiles fallback produces valid SVG placeholders without network bytes', () => {
  const files = generateStandardThemePackageFiles(DEFAULT_THEME_CONFIG);
  const paths = new Set(files.map((f) => f.path));
  assert.ok(paths.has('assets/wallpapers/home.svg'));
  assert.ok(paths.has('assets/wallpapers/lock.svg'));
  const manifestJson = generateThemeManifestJson(DEFAULT_THEME_CONFIG);
  assert.equal(validateThemeManifestJson(manifestJson).valid, true);
});

test('Studio exports satisfy Android Central Directory, SVG safety, and filename sanitization invariants across all presets', async () => {
  const unsafeSvgRe =
    /<script\b|\bon[a-z]+\s*=|javascript:|vbscript:|data:text\/html|data:image\/svg\+xml|<!DOCTYPE\b|<!ENTITY\b|<foreignObject\b|<iframe\b|<object\b|<embed\b/i;

  for (const preset of BUILT_IN_PRESETS) {
    const files = await buildStandardThemePackageWithHashes(preset.config);
    const zipBytes = buildZipBytes(files);
    const view = new DataView(
      zipBytes.buffer,
      zipBytes.byteOffset,
      zipBytes.byteLength
    );

    let eocdIdx = -1;
    for (let i = zipBytes.length - 22; i >= 0; i--) {
      if (view.getUint32(i, true) === 0x06054b50) {
        eocdIdx = i;
        break;
      }
    }
    assert.ok(eocdIdx > 0, `Missing EOCD in ${preset.id}`);
    const totalEntries = view.getUint16(eocdIdx + 10, true);
    const cdSize = view.getUint32(eocdIdx + 12, true);
    const cdOffset = view.getUint32(eocdIdx + 16, true);
    const commentLen = view.getUint16(eocdIdx + 20, true);
    assert.equal(totalEntries, files.length);
    assert.equal(commentLen, 0);
    assert.equal(cdOffset + cdSize, eocdIdx);
    assert.equal(eocdIdx + 22, zipBytes.length);

    let pos = cdOffset;
    let parsedCd = 0;
    while (pos < cdOffset + cdSize) {
      assert.equal(view.getUint32(pos, true), 0x02014b50);
      const hostOs = (view.getUint16(pos + 4, true) >> 8) & 0xff;
      assert.equal(hostOs, 0);
      const localHeaderOffset = view.getUint32(pos + 42, true);
      assert.ok(localHeaderOffset < cdOffset);
      const fnLen = view.getUint16(pos + 28, true);
      const exLen = view.getUint16(pos + 30, true);
      const cmLen = view.getUint16(pos + 32, true);
      pos += 46 + fnLen + exLen + cmLen;
      parsedCd++;
    }
    assert.equal(parsedCd, files.length);
    assert.equal(pos, cdOffset + cdSize);

    for (const file of files) {
      if (file.path.endsWith('.svg')) {
        assert.equal(unsafeSvgRe.test(file.content), false);
      }
    }

    const validation = await validateThemePackageArchive(parseZipBytes(zipBytes));
    assert.equal(validation.valid, true, `Validation failed for ${preset.id}: ${validation.errors.join(', ')}`);
    assert.equal(validation.verifiedSha256Count, files.length - 1);
  }

  // Traversal & double-dot font filename sanitization
  const dummyFont = new Uint8Array([0x00, 0x01, 0x00, 0x00, 0x00, 0x08]);
  const fontFiles = await buildStandardThemePackageWithHashes(DEFAULT_THEME_CONFIG, {
    customFontBytes: dummyFont,
    customFontFilename: '../../My..Display Font.ttf',
  });
  const fontEntry = fontFiles.find((f) => f.path.startsWith('assets/fonts/') && f.path.endsWith('.ttf'));
  assert.ok(fontEntry);
  assert.equal(fontEntry.path.includes('..'), false);
  assert.equal(fontEntry.path, 'assets/fonts/My_Display_Font.ttf');
});

