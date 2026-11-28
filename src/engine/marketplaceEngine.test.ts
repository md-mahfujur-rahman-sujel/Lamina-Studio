import assert from 'node:assert/strict';
import test from 'node:test';
import {
  MARKETPLACE_CATEGORIES,
  applyModerationTransition,
  compareSemver,
  computeUpdatedRating,
  filterAndSortMarketplaceThemes,
  validateMarketplaceUploadPackage,
  type MarketplaceThemeSummary,
  type PublisherSigningKey,
} from './marketplaceEngine.ts';
import {
  DEFAULT_THEME_CONFIG,
  buildStandardThemePackageWithHashes,
  buildZipBytes,
} from './themeEngine.ts';

test('all 10 required marketplace categories are exposed', () => {
  assert.equal(MARKETPLACE_CATEGORIES.length, 10);
  const slugs = new Set(MARKETPLACE_CATEGORIES.map((c) => c.slug));
  assert.ok(slugs.has('ios-inspired'));
  assert.ok(slugs.has('macos-inspired'));
  assert.ok(slugs.has('custom-collections'));
});

test('validateMarketplaceUploadPackage accepts valid Standard Theme Package v2 and rejects scripts & root mods', async () => {
  const files = await buildStandardThemePackageWithHashes(DEFAULT_THEME_CONFIG);
  const zipBytes = buildZipBytes(files);

  const okRes = await validateMarketplaceUploadPackage({
    archiveBytes: zipBytes,
    existingPackageIds: [],
    requiresRoot: false,
    declaredCompatibility: {
      minAndroidApi: 29,
      targetOemFamilies: ['Google Pixel / AOSP'],
      targetFormFactors: ['phone'],
      requiresRoot: false,
      note: 'Declared by creator',
    },
  });
  assert.equal(okRes.valid, true);
  assert.equal(okRes.packageId, 'org.lamina.theme.cupertino-frost');
  assert.ok(okRes.verifiedSha256Files > 0);

  // Inject an executable script entry -> must block
  const maliciousZip = buildZipBytes([
    ...files,
    {
      path: 'assets/install.sh',
      language: 'bash',
      summary: 'bad',
      content: 'rm -rf /',
    },
  ]);
  const badScriptRes = await validateMarketplaceUploadPackage({
    archiveBytes: maliciousZip,
    existingPackageIds: [],
    requiresRoot: false,
    declaredCompatibility: {
      minAndroidApi: 29,
      targetOemFamilies: ['Google Pixel / AOSP'],
      targetFormFactors: ['phone'],
      requiresRoot: false,
      note: 'Declared',
    },
  });
  assert.equal(badScriptRes.valid, false);
  assert.ok(
    badScriptRes.errors.some((e) => e.includes('install.sh')),
    'Should block executable script upload'
  );

  // Root-requiring package without explicit review approval -> must block
  const rootUnapprovedRes = await validateMarketplaceUploadPackage({
    archiveBytes: zipBytes,
    existingPackageIds: [],
    requiresRoot: true,
    rootReviewApproved: false,
    declaredCompatibility: {
      minAndroidApi: 34,
      targetOemFamilies: ['Google Pixel / AOSP'],
      targetFormFactors: ['phone'],
      requiresRoot: true,
      note: 'Root module',
    },
  });
  assert.equal(rootUnapprovedRes.valid, false);
  assert.ok(
    rootUnapprovedRes.errors.some((e) => e.includes('explicit security review'))
  );
});

test('revoked publisher key is blocked from signing new uploads', async () => {
  const files = await buildStandardThemePackageWithHashes(DEFAULT_THEME_CONFIG);
  const zipBytes = buildZipBytes(files);
  const revokedKey: PublisherSigningKey = {
    keyId: 'key-old-1',
    ownerUserId: 'user-1',
    algorithm: 'SHA256withECDSA',
    publicKeySpkiBase64: 'MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEtest',
    keyVersion: 1,
    revoked: true,
    revokedReason: 'Rotated key',
    createdAtIso: '2026-11-26T00:00:00Z',
    rotatedFromKeyId: null,
  };

  const res = await validateMarketplaceUploadPackage({
    archiveBytes: zipBytes,
    existingPackageIds: [],
    requiresRoot: false,
    signingKey: revokedKey,
    signatureBase64: 'ZmFrZQ==',
    declaredCompatibility: {
      minAndroidApi: 29,
      targetOemFamilies: ['Google Pixel / AOSP'],
      targetFormFactors: ['phone'],
      requiresRoot: false,
      note: 'Declared',
    },
  });
  assert.equal(res.valid, false);
  assert.ok(res.errors.some((e) => e.includes('revoked')));
});

test('filter, semver comparison, rating calculation, and moderation transitions behave accurately', () => {
  assert.ok(compareSemver('1.2.0', '1.1.9') > 0);
  assert.equal(compareSemver('1.0.0', '1.0.0'), 0);
  assert.deepEqual(computeUpdatedRating(4.0, 2, 5), {
    averageRating: 4.33,
    ratingCount: 3,
  });

  assert.equal(
    applyModerationTransition('PUBLISHED', 'SUBMIT_REPORT'),
    'UNDER_REVIEW'
  );
  assert.equal(
    applyModerationTransition('UNDER_REVIEW', 'REVOKE_SECURITY'),
    'REVOKED_SECURITY'
  );
  assert.equal(
    applyModerationTransition('REVOKED_SECURITY', 'SUBMIT_REPORT'),
    'REVOKED_SECURITY'
  );

  const sample: MarketplaceThemeSummary[] = [
    {
      themeId: 't1',
      packageId: 'org.lamina.theme.a',
      name: 'Alpha Frost',
      summary: 'Glass theme',
      categorySlug: 'glass',
      creatorHandle: 'aurora',
      creatorDisplayName: 'Aurora Studio',
      latestVersion: '1.0.0',
      downloadCount: 400,
      averageRating: 4.9,
      ratingCount: 20,
      monetizationTier: 'FREE',
      priceCents: 0,
      featuredPlacementTier: 'CURATED',
      featured: true,
      requiresRoot: false,
      rootReviewApproved: false,
      publisherSignaturePresent: true,
      signingKeyRevoked: false,
      accentHex: '#007AFF',
      declaredCompatibility: {
        minAndroidApi: 29,
        targetOemFamilies: ['Google Pixel / AOSP'],
        targetFormFactors: ['phone'],
        requiresRoot: false,
        note: 'Creator declared',
      },
      deviceTestedReportCount: 1,
      moderationStatus: 'PUBLISHED',
      updatedAtIso: '2026-11-26T00:00:00Z',
    },
    {
      themeId: 't2',
      packageId: 'org.lamina.theme.b',
      name: 'Blocked Beta',
      summary: 'Revoked',
      categorySlug: 'glass',
      creatorHandle: 'bad',
      creatorDisplayName: 'Bad',
      latestVersion: '1.0.0',
      downloadCount: 9999,
      averageRating: 1.0,
      ratingCount: 1,
      monetizationTier: 'FREE',
      priceCents: 0,
      featuredPlacementTier: 'ORGANIC',
      featured: false,
      requiresRoot: false,
      rootReviewApproved: false,
      publisherSignaturePresent: false,
      signingKeyRevoked: true,
      accentHex: '#ef4444',
      declaredCompatibility: {
        minAndroidApi: 29,
        targetOemFamilies: ['Generic Android'],
        targetFormFactors: ['phone'],
        requiresRoot: false,
        note: 'Unverified',
      },
      deviceTestedReportCount: 0,
      moderationStatus: 'REVOKED_SECURITY',
      updatedAtIso: '2026-11-25T00:00:00Z',
    },
  ];

  const publishedOnly = filterAndSortMarketplaceThemes(sample, {
    categorySlug: 'glass',
    sort: 'popular',
  });
  assert.equal(publishedOnly.length, 1);
  assert.equal(publishedOnly[0].themeId, 't1');
});
