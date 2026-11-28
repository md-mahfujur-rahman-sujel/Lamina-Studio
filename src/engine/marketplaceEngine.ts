import {
  ParsedZipEntry,
  ThemeConfig,
  parseZipBytes,
} from './themeEngine.ts';
import { validateThemePackageArchive } from './securityEngine.ts';

export type MarketplaceCategorySlug =
  | 'ios-inspired'
  | 'macos-inspired'
  | 'minimal'
  | 'dark'
  | 'glass'
  | 'material-inspired'
  | 'futuristic'
  | 'nature'
  | 'productivity'
  | 'custom-collections';

export interface MarketplaceCategoryMeta {
  slug: MarketplaceCategorySlug;
  label: string;
}

export const MARKETPLACE_CATEGORIES: MarketplaceCategoryMeta[] = [
  { slug: 'ios-inspired', label: 'iOS-inspired' },
  { slug: 'macos-inspired', label: 'macOS-inspired' },
  { slug: 'minimal', label: 'Minimal' },
  { slug: 'dark', label: 'Dark' },
  { slug: 'glass', label: 'Glass' },
  { slug: 'material-inspired', label: 'Material-inspired' },
  { slug: 'futuristic', label: 'Futuristic' },
  { slug: 'nature', label: 'Nature' },
  { slug: 'productivity', label: 'Productivity' },
  { slug: 'custom-collections', label: 'Custom collections' },
];

export type MarketplaceSort = 'popular' | 'rating' | 'recent' | 'title';
export type ModerationStatus =
  | 'PUBLISHED'
  | 'UNDER_REVIEW'
  | 'WITHDRAWN'
  | 'REVOKED_SECURITY';
export type MonetizationTier = 'FREE' | 'PREMIUM' | 'SUBSCRIPTION_INCLUDED';
export type FeaturedPlacementTier = 'ORGANIC' | 'CURATED' | 'SPONSORED_SLOT';

export interface PublisherSigningKey {
  keyId: string;
  ownerUserId: string;
  algorithm: 'SHA256withECDSA';
  publicKeySpkiBase64: string;
  keyVersion: number;
  revoked: boolean;
  revokedReason: string | null;
  createdAtIso: string;
  rotatedFromKeyId: string | null;
}

export interface CreatorDeclaredCompatibility {
  minAndroidApi: number;
  targetOemFamilies: string[];
  targetFormFactors: Array<'phone' | 'tablet' | 'desktop'>;
  requiresRoot: boolean;
  note: string;
}

export interface DeviceTestedReport {
  id: string;
  manufacturer: string;
  model: string;
  androidVersion: string;
  oemFamily: string;
  buildFingerprint: string;
  outcome: 'PASSED' | 'PARTIAL' | 'FAILED';
  notes: string;
  testerHandle: string;
  testedAtIso: string;
  isRootTested: boolean;
  isDeviceTested: true;
}

export interface MarketplaceVersionRecord {
  version: string;
  schemaVersion: number;
  changelog: string;
  sha256Hex: string;
  publisherSignatureBase64: string | null;
  signingKeyId: string | null;
  releasedAtIso: string;
  archiveUrl: string;
  sizeBytes: number;
}

export interface MarketplaceThemeSummary {
  themeId: string;
  packageId: string;
  name: string;
  summary: string;
  categorySlug: MarketplaceCategorySlug;
  creatorHandle: string;
  creatorDisplayName: string;
  latestVersion: string;
  downloadCount: number;
  averageRating: number;
  ratingCount: number;
  monetizationTier: MonetizationTier;
  priceCents: number;
  featuredPlacementTier: FeaturedPlacementTier;
  featured: boolean;
  requiresRoot: boolean;
  rootReviewApproved: boolean;
  publisherSignaturePresent: boolean;
  signingKeyRevoked: boolean;
  accentHex: string;
  declaredCompatibility: CreatorDeclaredCompatibility;
  deviceTestedReportCount: number;
  moderationStatus: ModerationStatus;
  updatedAtIso: string;
}

export interface MarketplaceThemeDetail {
  summary: MarketplaceThemeSummary;
  description: string;
  publisherKey: {
    keyId: string;
    algorithm: string;
    publicKeySpkiBase64: string;
    revoked: boolean;
    revokedReason: string | null;
  } | null;
  versions: MarketplaceVersionRecord[];
  deviceTestedReports: DeviceTestedReport[];
  monetizationReadiness: {
    tier: MonetizationTier;
    priceCents: number;
    paymentProcessingEnabled: false;
    statusNote: string;
  };
}

export interface ModerationReportRecord {
  reportId: string;
  themeId: string;
  reporterHandle: string;
  reportType:
    | 'MALWARE_SUSPECT'
    | 'COPYRIGHT_INFRINGEMENT'
    | 'MISLEADING_COMPATIBILITY'
    | 'SUSPICIOUS_CREATOR';
  details: string;
  status: 'OPEN' | 'ACTIONED_REVOKED' | 'DISMISSED';
  createdAtIso: string;
}

export function normalizeCategorySlug(
  input: string | undefined | null
): MarketplaceCategorySlug {
  const clean = (input ?? '').trim().toLowerCase();
  const match = MARKETPLACE_CATEGORIES.find(
    (c) => c.slug === clean || c.label.toLowerCase() === clean
  );
  return match?.slug ?? 'ios-inspired';
}

export function compareSemver(a: string, b: string): number {
  const pa = a
    .split('-')[0]
    .split('.')
    .map((n) => Number.parseInt(n, 10) || 0);
  const pb = b
    .split('-')[0]
    .split('.')
    .map((n) => Number.parseInt(n, 10) || 0);
  const len = Math.max(pa.length, pb.length);
  for (let i = 0; i < len; i++) {
    const diff = (pa[i] ?? 0) - (pb[i] ?? 0);
    if (diff !== 0) return diff;
  }
  return 0;
}

export interface MarketplacePublishCheckInput {
  archiveBytes: Uint8Array;
  existingPackageIds: string[];
  allowExistingPackageId?: string;
  requiresRoot: boolean;
  rootReviewApproved?: boolean;
  declaredCompatibility: CreatorDeclaredCompatibility;
  signingKey?: PublisherSigningKey | null;
  signatureBase64?: string | null;
}

export interface MarketplacePublishCheckResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
  packageId: string | null;
  packageName: string | null;
  version: string | null;
  importedConfig: ThemeConfig | null;
  parsedEntries: ParsedZipEntry[];
  verifiedSha256Files: number;
}

const MAX_ARCHIVE_BYTES = 15 * 1024 * 1024;
const BLOCKED_SCRIPT_ENTRY_RE = /\.(sh|py|js|mjs|bat|cmd|ps1|exe|dll|so|dex|apk|jar|bin)$/i;

export async function validateMarketplaceUploadPackage(
  input: MarketplacePublishCheckInput
): Promise<MarketplacePublishCheckResult> {
  const errors: string[] = [];
  const warnings: string[] = [];

  if (input.archiveBytes.byteLength === 0) {
    return {
      valid: false,
      errors: ['Uploaded theme archive is empty (0 bytes).'],
      warnings,
      packageId: null,
      packageName: null,
      version: null,
      importedConfig: null,
      parsedEntries: [],
      verifiedSha256Files: 0,
    };
  }
  if (input.archiveBytes.byteLength > MAX_ARCHIVE_BYTES) {
    return {
      valid: false,
      errors: ['Uploaded theme archive exceeds the 15 MB marketplace limit.'],
      warnings,
      packageId: null,
      packageName: null,
      version: null,
      importedConfig: null,
      parsedEntries: [],
      verifiedSha256Files: 0,
    };
  }

  let entries: ParsedZipEntry[] = [];
  try {
    entries = parseZipBytes(input.archiveBytes);
  } catch (err) {
    return {
      valid: false,
      errors: [
        err instanceof Error ? err.message : 'Unable to parse ZIP archive.',
      ],
      warnings,
      packageId: null,
      packageName: null,
      version: null,
      importedConfig: null,
      parsedEntries: [],
      verifiedSha256Files: 0,
    };
  }

  if (entries.length > 256) {
    errors.push('Archive contains too many entries (max 256).');
  }

  for (const entry of entries) {
    if (BLOCKED_SCRIPT_ENTRY_RE.test(entry.path)) {
      errors.push(
        `Blocked potentially dangerous script or binary inside archive: "${entry.path}".`
      );
    }
  }

  const existingToCheck = input.allowExistingPackageId
    ? input.existingPackageIds.filter((id) => id !== input.allowExistingPackageId)
    : input.existingPackageIds;

  const pkgValidation = await validateThemePackageArchive(
    entries,
    existingToCheck
  );
  errors.push(...pkgValidation.errors);
  warnings.push(...pkgValidation.warnings);

  if (input.requiresRoot && !input.rootReviewApproved) {
    errors.push(
      'Root-level theme packages require explicit security review approval and cannot be published into Standard public distribution automatically.'
    );
  }

  if (
    !input.declaredCompatibility ||
    input.declaredCompatibility.minAndroidApi < 26 ||
    input.declaredCompatibility.minAndroidApi > 36
  ) {
    errors.push(
      'Creator-declared compatibility must include a valid minimum Android API (26-36).'
    );
  }

  if (input.signingKey?.revoked) {
    errors.push(
      `Signing key "${input.signingKey.keyId}" has been revoked and cannot sign new uploads.`
    );
  }

  if (input.signatureBase64 && !input.signingKey) {
    errors.push('Signature provided without a registered publisher signing key.');
  }

  return {
    valid: errors.length === 0,
    errors,
    warnings,
    packageId: pkgValidation.manifestResult?.parsedSummary?.id ?? null,
    packageName: pkgValidation.manifestResult?.parsedSummary?.name ?? null,
    version: pkgValidation.manifestResult?.parsedSummary?.version ?? null,
    importedConfig: pkgValidation.importedConfig,
    parsedEntries: entries,
    verifiedSha256Files: pkgValidation.verifiedSha256Count,
  };
}

export function filterAndSortMarketplaceThemes(
  themes: MarketplaceThemeSummary[],
  options: {
    query?: string;
    categorySlug?: string | null;
    sort?: MarketplaceSort;
    includeUnpublished?: boolean;
  }
): MarketplaceThemeSummary[] {
  const q = (options.query ?? '').trim().toLowerCase();
  const cat = options.categorySlug ? normalizeCategorySlug(options.categorySlug) : null;
  const sort = options.sort ?? 'popular';

  const filtered = themes.filter((t) => {
    if (!options.includeUnpublished && t.moderationStatus !== 'PUBLISHED') {
      return false;
    }
    if (cat && t.categorySlug !== cat) {
      return false;
    }
    if (!q) return true;
    return (
      t.name.toLowerCase().includes(q) ||
      t.summary.toLowerCase().includes(q) ||
      t.creatorHandle.toLowerCase().includes(q) ||
      t.creatorDisplayName.toLowerCase().includes(q) ||
      t.packageId.toLowerCase().includes(q)
    );
  });

  return [...filtered].sort((a, b) => {
    if (sort === 'rating') {
      return b.averageRating - a.averageRating || b.ratingCount - a.ratingCount;
    }
    if (sort === 'recent') {
      return b.updatedAtIso.localeCompare(a.updatedAtIso);
    }
    if (sort === 'title') {
      return a.name.localeCompare(b.name);
    }
    return b.downloadCount - a.downloadCount;
  });
}

export function computeUpdatedRating(
  currentAverage: number,
  currentCount: number,
  newScore: number
): { averageRating: number; ratingCount: number } {
  const clamped = Math.max(1, Math.min(5, Math.round(newScore)));
  const nextCount = currentCount + 1;
  const nextAvg = Number(
    ((currentAverage * currentCount + clamped) / nextCount).toFixed(2)
  );
  return { averageRating: nextAvg, ratingCount: nextCount };
}

export function applyModerationTransition(
  currentStatus: ModerationStatus,
  action: 'SUBMIT_REPORT' | 'APPROVE_PUBLISH' | 'WITHDRAW' | 'REVOKE_SECURITY'
): ModerationStatus {
  if (action === 'REVOKE_SECURITY') return 'REVOKED_SECURITY';
  if (action === 'WITHDRAW') return 'WITHDRAWN';
  if (action === 'SUBMIT_REPORT') {
    return currentStatus === 'REVOKED_SECURITY'
      ? 'REVOKED_SECURITY'
      : 'UNDER_REVIEW';
  }
  if (action === 'APPROVE_PUBLISH') {
    return currentStatus === 'WITHDRAWN' ? 'WITHDRAWN' : 'PUBLISHED';
  }
  return currentStatus;
}
