import {
  type MarketplaceCategorySlug,
  type MarketplaceSort,
  type MarketplaceThemeDetail,
  type MarketplaceThemeSummary,
  type PublisherSigningKey,
} from './marketplaceEngine';
import { validateThemePackageArchive } from './securityEngine';
import {
  type PackageExportAssets,
  type ThemeConfig,
  buildStandardThemePackageWithHashes,
  buildZipBytes,
  computeFileSha256Hex,
  parseZipBytes,
} from './themeEngine';

export interface CreatorUser {
  id: string;
  email: string;
  role?: 'CREATOR' | 'ADMIN';
  displayName: string;
  handle: string;
  bio: string;
  portfolioUrl: string;
  verifiedCreator: boolean;
  suspiciousFlagged?: boolean;
  totalDownloads: number;
  favoriteThemeIds: string[];
}

export interface CreatorMeResponse {
  user: CreatorUser;
  themes: MarketplaceThemeSummary[];
  keys: PublisherSigningKey[];
}

export interface VerifiedMarketplaceDownload {
  archiveBytes: Uint8Array;
  sha256Hex: string;
  signatureVerified: boolean;
  signingKeyRevoked: boolean;
  importedConfig: ThemeConfig;
  packageName: string;
  verifiedAssetCount: number;
}

// Held strictly in JavaScript memory (never localStorage/sessionStorage).
let inMemoryBearerToken: string | null = null;

const marketplaceApiBaseUrl = (import.meta.env?.VITE_MARKETPLACE_API_BASE_URL ?? '')
  .trim()
  .replace(/\/+$/, '');

export function marketplaceUrl(path: string): string {
  if (/^https?:\/\//i.test(path)) return path;
  const normalizedPath = path.startsWith('/') ? path : `/${path}`;
  return marketplaceApiBaseUrl ? `${marketplaceApiBaseUrl}${normalizedPath}` : normalizedPath;
}

export function getInMemorySessionActive(): boolean {
  return Boolean(inMemoryBearerToken);
}

export function clearInMemorySession(): void {
  inMemoryBearerToken = null;
}

function uint8ToBase64(bytes: Uint8Array): string {
  let binary = '';
  const chunkSize = 0x8000;
  for (let i = 0; i < bytes.length; i += chunkSize) {
    const chunk = bytes.subarray(i, i + chunkSize);
    binary += String.fromCharCode(...chunk);
  }
  return btoa(binary);
}

function base64ToUint8(b64: string): Uint8Array {
  const binary = atob(b64);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

async function apiJson<T>(
  url: string,
  init: RequestInit = {}
): Promise<T> {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...((init.headers as Record<string, string>) ?? {}),
  };
  if (inMemoryBearerToken) {
    headers.Authorization = `Bearer ${inMemoryBearerToken}`;
  }
  const resp = await fetch(marketplaceUrl(url), { ...init, headers });
  const data = (await resp.json().catch(() => ({}))) as Record<
    string,
    unknown
  >;
  if (!resp.ok) {
    throw new Error(
      typeof data.error === 'string'
        ? data.error
        : `Marketplace request failed (HTTP ${resp.status})`
    );
  }
  return data as T;
}

export async function fetchMarketplaceCatalog(params: {
  query?: string;
  categorySlug?: string | null;
  sort?: MarketplaceSort;
}): Promise<MarketplaceThemeSummary[]> {
  const qs = new URLSearchParams();
  if (params.query?.trim()) qs.set('q', params.query.trim());
  if (params.categorySlug) qs.set('category', params.categorySlug);
  if (params.sort) qs.set('sort', params.sort);
  const res = await apiJson<{ themes: MarketplaceThemeSummary[] }>(
    `/api/v1/themes?${qs.toString()}`
  );
  return res.themes;
}

export async function fetchMarketplaceDetail(
  themeId: string
): Promise<MarketplaceThemeDetail> {
  return apiJson<MarketplaceThemeDetail>(
    `/api/v1/themes/${encodeURIComponent(themeId)}`
  );
}

export async function verifyArchiveSignatureBrowser(
  archiveBytes: Uint8Array,
  signatureBase64: string | null,
  publisherKey: MarketplaceThemeDetail['publisherKey']
): Promise<{ verified: boolean; revoked: boolean }> {
  if (publisherKey?.revoked) {
    return { verified: false, revoked: true };
  }
  if (!signatureBase64 || !publisherKey?.publicKeySpkiBase64) {
    return { verified: false, revoked: false };
  }
  try {
    const spkiBytes = base64ToUint8(publisherKey.publicKeySpkiBase64);
    const sigBytes = base64ToUint8(signatureBase64);
    const key = await globalThis.crypto.subtle.importKey(
      'spki',
      spkiBytes.buffer as ArrayBuffer,
      { name: 'ECDSA', namedCurve: 'P-256' },
      false,
      ['verify']
    );
    // Note: Node crypto.sign('sha256') produces ASN.1 DER signatures whereas WebCrypto expects IEEE P1363 (r||s).
    // If signature length != 64 bytes (DER format), convert DER -> P1363 64 bytes cleanly.
    const rawSig =
      sigBytes.length === 64 ? sigBytes : derEcdsaToP1363(sigBytes);
    const ok = await globalThis.crypto.subtle.verify(
      { name: 'ECDSA', hash: 'SHA-256' },
      key,
      rawSig.buffer as ArrayBuffer,
      archiveBytes.buffer as ArrayBuffer
    );
    return { verified: ok, revoked: false };
  } catch {
    return { verified: false, revoked: false };
  }
}

function derEcdsaToP1363(der: Uint8Array): Uint8Array {
  if (der[0] !== 0x30) return der;
  let idx = 2;
  if (der[1] & 0x80) idx += der[1] & 0x7f;
  if (der[idx] !== 0x02) return der;
  const rLen = der[idx + 1];
  const r = der.subarray(idx + 2, idx + 2 + rLen);
  idx += 2 + rLen;
  if (der[idx] !== 0x02) return der;
  const sLen = der[idx + 1];
  const s = der.subarray(idx + 2, idx + 2 + sLen);

  const out = new Uint8Array(64);
  const rClean = r.length > 32 ? r.subarray(r.length - 32) : r;
  const sClean = s.length > 32 ? s.subarray(s.length - 32) : s;
  out.set(rClean, 32 - rClean.length);
  out.set(sClean, 64 - sClean.length);
  return out;
}

export async function downloadAndVerifyMarketplaceTheme(
  detail: MarketplaceThemeDetail,
  existingPackageIds: string[]
): Promise<VerifiedMarketplaceDownload> {
  const version = detail.versions[0];
  if (!version) {
    throw new Error('No downloadable version found for this theme.');
  }
  const resp = await fetch(marketplaceUrl(version.archiveUrl));
  if (!resp.ok) {
    const errBody = (await resp.json().catch(() => ({}))) as {
      error?: string;
    };
    throw new Error(
      errBody.error || `Download failed (HTTP ${resp.status})`
    );
  }
  const archiveBytes = new Uint8Array(await resp.arrayBuffer());
  const actualSha256 = await computeFileSha256Hex(archiveBytes);
  if (actualSha256 !== version.sha256Hex) {
    throw new Error(
      'SHA-256 verification failed: downloaded archive digest did not match Marketplace manifest.'
    );
  }

  const sigCheck = await verifyArchiveSignatureBrowser(
    archiveBytes,
    version.publisherSignatureBase64,
    detail.publisherKey
  );
  if (sigCheck.revoked) {
    throw new Error(
      'Publisher signing key has been revoked; package import blocked.'
    );
  }

  const entries = parseZipBytes(archiveBytes);
  const validation = await validateThemePackageArchive(
    entries,
    existingPackageIds.filter((id) => id !== detail.summary.packageId)
  );
  if (!validation.valid || !validation.importedConfig) {
    throw new Error(
      validation.errors[0] ||
        'Downloaded archive failed Standard Theme Package v2 structural validation.'
    );
  }

  return {
    archiveBytes,
    sha256Hex: actualSha256,
    signatureVerified: sigCheck.verified,
    signingKeyRevoked: sigCheck.revoked,
    importedConfig: validation.importedConfig,
    packageName:
      validation.manifestResult?.parsedSummary?.name || detail.summary.name,
    verifiedAssetCount: validation.verifiedSha256Count,
  };
}

export async function registerCreatorAccount(input: {
  email: string;
  password: string;
  displayName: string;
  handle: string;
  bio?: string;
  portfolioUrl?: string;
}): Promise<CreatorUser> {
  const res = await apiJson<{ token: string; user: CreatorUser }>(
    '/api/v1/auth/register',
    { method: 'POST', body: JSON.stringify(input) }
  );
  inMemoryBearerToken = res.token;
  return res.user;
}

export async function loginCreatorAccount(input: {
  email: string;
  password: string;
}): Promise<CreatorUser> {
  const res = await apiJson<{ token: string; user: CreatorUser }>(
    '/api/v1/auth/login',
    { method: 'POST', body: JSON.stringify(input) }
  );
  inMemoryBearerToken = res.token;
  return res.user;
}

export async function requestPasswordReset(email: string): Promise<{ message: string }> {
  return apiJson('/api/v1/auth/password-reset/request', {
    method: 'POST',
    body: JSON.stringify({ email }),
  });
}

export async function confirmPasswordReset(token: string, newPassword: string): Promise<void> {
  await apiJson('/api/v1/auth/password-reset/confirm', {
    method: 'POST',
    body: JSON.stringify({ token, newPassword }),
  });
}

export async function fetchCreatorMe(): Promise<CreatorMeResponse> {
  return apiJson<CreatorMeResponse>('/api/v1/auth/me');
}

export async function updateCreatorProfile(input: {
  displayName?: string;
  bio?: string;
  portfolioUrl?: string;
}): Promise<CreatorUser> {
  const res = await apiJson<{ user: CreatorUser }>('/api/v1/auth/me', {
    method: 'PATCH',
    body: JSON.stringify(input),
  });
  return res.user;
}

export async function rotateSigningKey(
  reason?: string
): Promise<PublisherSigningKey> {
  void reason;
  const pair = await globalThis.crypto.subtle.generateKey(
    { name: 'ECDSA', namedCurve: 'P-256' },
    true,
    ['sign', 'verify']
  );
  const publicSpki = new Uint8Array(
    await globalThis.crypto.subtle.exportKey('spki', pair.publicKey)
  );
  const privatePkcs8 = await globalThis.crypto.subtle.exportKey(
    'pkcs8',
    pair.privateKey
  );
  const localPrivateKey = await globalThis.crypto.subtle.importKey(
    'pkcs8',
    privatePkcs8,
    { name: 'ECDSA', namedCurve: 'P-256' },
    false,
    ['sign']
  );
  const existingKeys = await fetchCreatorMe();
  const previousKey = existingKeys.keys.find((key) => !key.revoked);
  const registration = await apiJson<{ key?: PublisherSigningKey } & PublisherSigningKey>(
    '/api/v1/keys/rotate',
    {
      method: 'POST',
      body: JSON.stringify({
        algorithm: 'SHA256withECDSA',
        publicKeySpkiBase64: uint8ToBase64(publicSpki),
        rotateFromKeyId: previousKey?.keyId,
        reason: reason || 'Creator requested local publisher key rotation',
      }),
    }
  );
  const registered = registration.key ?? registration;
  await storePublisherPrivateKey(registered.keyId, localPrivateKey);
  return registered;
}

export async function revokeSigningKey(
  keyId: string,
  reason: string
): Promise<PublisherSigningKey> {
  const response = await apiJson<{ key?: PublisherSigningKey } & PublisherSigningKey>(
    `/api/v1/keys/${encodeURIComponent(keyId)}/revoke`,
    {
      method: 'POST',
      body: JSON.stringify({ reason }),
    }
  );
  await deletePublisherPrivateKey(keyId);
  return response.key ?? response;
}

const SIGNING_KEY_DB = 'lamina-publisher-keys-v1';
const SIGNING_KEY_STORE = 'private-keys';

function openPublisherKeyDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(SIGNING_KEY_DB, 1);
    request.onupgradeneeded = () => {
      if (!request.result.objectStoreNames.contains(SIGNING_KEY_STORE)) {
        request.result.createObjectStore(SIGNING_KEY_STORE);
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error ?? new Error('Publisher key storage could not be opened.'));
  });
}

async function storePublisherPrivateKey(keyId: string, key: CryptoKey): Promise<void> {
  const db = await openPublisherKeyDb();
  await new Promise<void>((resolve, reject) => {
    const transaction = db.transaction(SIGNING_KEY_STORE, 'readwrite');
    transaction.objectStore(SIGNING_KEY_STORE).put(key, keyId);
    transaction.oncomplete = () => resolve();
    transaction.onerror = () => reject(transaction.error ?? new Error('Publisher key could not be saved locally.'));
    transaction.onabort = () => reject(transaction.error ?? new Error('Publisher key storage transaction was aborted.'));
  }).finally(() => db.close());
}

async function loadPublisherPrivateKey(keyId: string): Promise<CryptoKey | null> {
  const db = await openPublisherKeyDb();
  return new Promise<CryptoKey | null>((resolve, reject) => {
    const request = db.transaction(SIGNING_KEY_STORE, 'readonly').objectStore(SIGNING_KEY_STORE).get(keyId);
    request.onsuccess = () => resolve((request.result as CryptoKey | undefined) ?? null);
    request.onerror = () => reject(request.error ?? new Error('Publisher key could not be read locally.'));
  }).finally(() => db.close());
}

async function deletePublisherPrivateKey(keyId: string): Promise<void> {
  const db = await openPublisherKeyDb();
  await new Promise<void>((resolve, reject) => {
    const transaction = db.transaction(SIGNING_KEY_STORE, 'readwrite');
    transaction.objectStore(SIGNING_KEY_STORE).delete(keyId);
    transaction.oncomplete = () => resolve();
    transaction.onerror = () => reject(transaction.error ?? new Error('Publisher key could not be removed locally.'));
    transaction.onabort = () => reject(transaction.error ?? new Error('Publisher key removal was aborted.'));
  }).finally(() => db.close());
}

export function sanitizePackageSlug(raw: string): string {
  const cleaned = raw
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9_.-]+/g, '-')
    .replace(/\.{2,}/g, '-')
    .replace(/^[-._]+|[-._]+$/g, '');
  return (cleaned || 'custom-theme').slice(0, 60);
}

export async function publishWorkspaceTheme(input: {
  config: ThemeConfig;
  exportAssets?: PackageExportAssets;
  packageIdSlug?: string;
  author?: string;
  name: string;
  description: string;
  categorySlug: MarketplaceCategorySlug;
  version: string;
  changelog: string;
  minAndroidApi: number;
  targetOems: string[];
  monetizationTier: 'FREE' | 'PREMIUM' | 'SUBSCRIPTION_INCLUDED';
}): Promise<MarketplaceThemeDetail> {
  const cleanSlug = sanitizePackageSlug(input.packageIdSlug || input.config.id);
  const configForArchive: ThemeConfig = {
    ...input.config,
    id: cleanSlug,
    name: input.name,
    description: input.description,
    author: input.author?.trim() || input.config.author,
  };
  const files = await buildStandardThemePackageWithHashes(
    configForArchive,
    input.exportAssets
  );
  const zipBytes = buildZipBytes(files);
  const creator = await fetchCreatorMe();
  const publisherKey = creator.keys.find((key) => !key.revoked);
  const localPrivateKey = publisherKey
    ? await loadPublisherPrivateKey(publisherKey.keyId)
    : null;
  let publisherSignatureBase64: string | undefined;
  if (publisherKey && localPrivateKey) {
    const rawSignature = new Uint8Array(
      await globalThis.crypto.subtle.sign(
        { name: 'ECDSA', hash: 'SHA-256' },
        localPrivateKey,
        zipBytes.slice().buffer as ArrayBuffer
      )
    );
    publisherSignatureBase64 = uint8ToBase64(p1363EcdsaToDer(rawSignature));
  }
  const packageId = `org.lamina.theme.${cleanSlug
    .replace(/[^a-z0-9_.-]/gi, '_')
    .replace(/\.{2,}/g, '_')
    .toLowerCase()}`.slice(0, 80);

  const res = await apiJson<{ detail: MarketplaceThemeDetail }>(
    '/api/v1/themes/publish',
    {
      method: 'POST',
      body: JSON.stringify({
        packageId,
        name: input.name,
        description: input.description,
        categorySlug: input.categorySlug,
        version: input.version,
        changelog: input.changelog,
        requiresRoot: false,
        monetizationTier: input.monetizationTier,
        declaredCompatibility: {
          minAndroidApi: input.minAndroidApi,
          targetOemFamilies: input.targetOems,
          targetFormFactors: ['phone', 'tablet', 'desktop'],
          requiresRoot: false,
          note: 'Creator-declared compatibility profile from Lamina Studio.',
        },
        archiveBase64: uint8ToBase64(zipBytes),
        ...(publisherSignatureBase64 && publisherKey
          ? {
              publisherSignatureBase64,
              signingKeyId: publisherKey.keyId,
            }
          : {}),
      }),
    }
  );
  return res.detail;
}

function p1363EcdsaToDer(raw: Uint8Array): Uint8Array {
  if (raw.length !== 64) throw new Error('Unexpected ECDSA signature length.');
  const integer = (part: Uint8Array) => {
    let start = 0;
    while (start < part.length - 1 && part[start] === 0) start++;
    const value = part.subarray(start);
    const needsSignByte = (value[0] & 0x80) !== 0;
    const bytes = needsSignByte
      ? Uint8Array.from([0, ...value])
      : value;
    return Uint8Array.from([0x02, bytes.length, ...bytes]);
  };
  const r = integer(raw.subarray(0, 32));
  const s = integer(raw.subarray(32));
  const content = Uint8Array.from([...r, ...s]);
  return Uint8Array.from([0x30, content.length, ...content]);
}

export async function updateMarketplaceListing(
  themeId: string,
  patch: { name?: string; description?: string; categorySlug?: MarketplaceCategorySlug }
): Promise<MarketplaceThemeDetail> {
  const res = await apiJson<{ detail: MarketplaceThemeDetail }>(
    `/api/v1/themes/${encodeURIComponent(themeId)}`,
    { method: 'PATCH', body: JSON.stringify(patch) }
  );
  return res.detail;
}

export async function withdrawMarketplaceTheme(themeId: string): Promise<void> {
  await apiJson(`/api/v1/themes/${encodeURIComponent(themeId)}`, {
    method: 'DELETE',
  });
}

export async function rateMarketplaceTheme(
  themeId: string,
  rating: number
): Promise<{ averageRating: number; ratingCount: number }> {
  return apiJson(`/api/v1/themes/${encodeURIComponent(themeId)}/rate`, {
    method: 'POST',
    body: JSON.stringify({ rating }),
  });
}

export async function toggleMarketplaceFavorite(
  themeId: string
): Promise<string[]> {
  const res = await apiJson<{ favoriteThemeIds: string[] }>(
    `/api/v1/themes/${encodeURIComponent(themeId)}/favorite`,
    { method: 'POST' }
  );
  return res.favoriteThemeIds;
}

export async function submitDeviceCompatibilityReport(
  themeId: string,
  input: {
    manufacturer: string;
    model: string;
    androidVersion: string;
    androidApi: number;
    oemFamily: string;
    buildFingerprint: string;
    rootEnvironment: 'NONE' | 'MAGISK' | 'KERNEL_SU' | 'APATCH' | 'OTHER';
    outcome: 'PASSED' | 'PARTIAL' | 'FAILED';
    testedFeatures: string[];
    notes: string;
  }
): Promise<{ submissionId: string; status: 'PENDING_REVIEW'; deviceTested: false; message: string }> {
  const creator = await fetchCreatorMe();
  const signingKey = creator.keys.find((key) => !key.revoked);
  if (!signingKey) {
    throw new Error('Create a publisher signing key in the Creator Portal before submitting compatibility evidence.');
  }
  const privateKey = await loadPublisherPrivateKey(signingKey.keyId);
  if (!privateKey) {
    throw new Error('The local private key for this publisher key is unavailable. Rotate the key in the Creator Portal before submitting evidence.');
  }
  const normalized = {
    manufacturer: input.manufacturer.trim(),
    model: input.model.trim(),
    androidVersion: input.androidVersion.trim(),
    androidApi: input.androidApi,
    oemFamily: input.oemFamily.trim(),
    buildFingerprint: input.buildFingerprint.trim(),
    rootEnvironment: input.rootEnvironment,
    outcome: input.outcome,
    testedFeatures: [...new Set(input.testedFeatures.map((feature) => feature.trim()).filter(Boolean))].sort(),
    notes: input.notes.trim(),
  };
  const canonical = canonicalCompatibilityEvidenceBytes(themeId, normalized);
  const evidenceSha256 = await computeFileSha256Hex(canonical);
  const rawSignature = new Uint8Array(await globalThis.crypto.subtle.sign(
    { name: 'ECDSA', hash: 'SHA-256' },
    privateKey,
    canonical.buffer as ArrayBuffer
  ));
  const signatureBase64 = uint8ToBase64(p1363EcdsaToDer(rawSignature));
  return apiJson(`/api/v1/themes/${encodeURIComponent(themeId)}/compatibility-reports`, {
    method: 'POST',
    body: JSON.stringify({ ...normalized, evidenceSha256, signingKeyId: signingKey.keyId, signatureBase64 }),
  });
}

export function canonicalCompatibilityEvidenceBytes(
  themeId: string,
  report: {
    manufacturer: string;
    model: string;
    androidVersion: string;
    androidApi: number;
    oemFamily: string;
    buildFingerprint: string;
    rootEnvironment: string;
    outcome: string;
    testedFeatures: string[];
    notes: string;
  }
): Uint8Array {
  const sortedFeatures = [...new Set(report.testedFeatures.map((feature) => feature.trim()).filter(Boolean))].sort();
  return new TextEncoder().encode(JSON.stringify([
    'lamina-compatibility-report-v1',
    themeId,
    report.manufacturer.trim(),
    report.model.trim(),
    report.androidVersion.trim(),
    report.oemFamily.trim(),
    report.buildFingerprint.trim(),
    String(report.androidApi),
    report.rootEnvironment.trim().toUpperCase(),
    report.outcome.trim().toUpperCase(),
    JSON.stringify(sortedFeatures),
    report.notes.trim(),
  ]));
}

export async function reportMarketplaceTheme(
  themeId: string,
  input: {
    reportType:
      | 'MALWARE_SUSPECT'
      | 'COPYRIGHT_INFRINGEMENT'
      | 'MISLEADING_COMPATIBILITY'
      | 'SUSPICIOUS_CREATOR';
    details: string;
  }
): Promise<{ moderationStatus: string }> {
  return apiJson(`/api/v1/themes/${encodeURIComponent(themeId)}/report`, {
    method: 'POST',
    body: JSON.stringify(input),
  });
}

export interface AdminCompatibilitySubmission {
  submissionId: string;
  themeId: string;
  reporterUserId: string;
  manufacturer: string;
  model: string;
  androidVersion: string;
  oemFamily: string;
  buildFingerprint: string;
  androidApi: number;
  rootEnvironment: string;
  outcome: string;
  testedFeatures: string[];
  notes: string;
  evidenceSha256: string;
  signingKeyId: string;
  status: string;
  createdAt: string;
}

export interface AdminRootReviewItem {
  themeId: string;
  packageId: string;
  name: string;
  description: string;
  creatorId: string;
  latestVersion: string | null;
  sha256: string | null;
  signingKeyId: string | null;
  signatureVerifiedAtPublish: boolean;
  updatedAt: string;
}

export interface AdminModerationReport {
  reportId: string;
  themeId: string;
  reportType: string;
  status: string;
  details: string;
  createdAt: string;
}

export interface AdminMalwareScanVersion {
  themeId: string;
  version: string;
  status: string;
  summary: string;
  sha256: string;
  byteSize: number;
}

export interface AdminReviewQueues {
  compatibility: AdminCompatibilitySubmission[];
  root: AdminRootReviewItem[];
  reports: AdminModerationReport[];
  malware: AdminMalwareScanVersion[];
}

export async function fetchAdminReviewQueues(): Promise<AdminReviewQueues> {
  const [compatibility, root, reports, malware] = await Promise.all([
    apiJson<{ submissions: AdminCompatibilitySubmission[] }>('/api/v1/admin/compatibility-review-queue'),
    apiJson<{ themes: AdminRootReviewItem[] }>('/api/v1/admin/root-review-queue'),
    apiJson<{ reports: AdminModerationReport[] }>('/api/v1/admin/reports?status=OPEN'),
    apiJson<{ versions: AdminMalwareScanVersion[] }>('/api/v1/admin/malware-review-queue'),
  ]);
  return { compatibility: compatibility.submissions, root: root.themes, reports: reports.reports, malware: malware.versions };
}

export async function scanAdminPackageVersion(themeId: string, version: string): Promise<void> {
  await apiJson(`/api/v1/admin/themes/${encodeURIComponent(themeId)}/versions/${encodeURIComponent(version)}/malware-scan`, {
    method: 'POST',
  });
}

export async function reviewAdminCompatibilitySubmission(
  submissionId: string,
  approve: boolean,
  note: string
): Promise<void> {
  await apiJson(`/api/v1/admin/compatibility-submissions/${encodeURIComponent(submissionId)}`, {
    method: 'PATCH',
    body: JSON.stringify({ approve, note }),
  });
}

export async function reviewAdminRootTheme(themeId: string, approve: boolean, note: string): Promise<void> {
  await apiJson(`/api/v1/admin/themes/${encodeURIComponent(themeId)}/root-review`, {
    method: 'PATCH',
    body: JSON.stringify({ approve, note }),
  });
}

export type ModerationThemeAction = 'NONE' | 'HOLD' | 'REVOKE_SECURITY' | 'RESTORE';

export async function resolveAdminModerationReport(
  reportId: string,
  status: 'RESOLVED' | 'REJECTED',
  resolutionNote: string,
  themeAction?: ModerationThemeAction
): Promise<void> {
  await apiJson(`/api/v1/admin/reports/${encodeURIComponent(reportId)}`, {
    method: 'PATCH',
    body: JSON.stringify({ status, resolutionNote, themeAction }),
  });
}
