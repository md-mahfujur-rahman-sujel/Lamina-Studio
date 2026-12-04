import 'dotenv/config';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import express, { type NextFunction, type Request, type Response } from 'express';
import {
  BUILT_IN_PRESETS,
  buildStandardThemePackageWithHashes,
  buildZipBytes,
  type ThemeConfig,
} from './src/engine/themeEngine.ts';
import {
  MARKETPLACE_CATEGORIES,
  applyModerationTransition,
  compareSemver,
  computeUpdatedRating,
  filterAndSortMarketplaceThemes,
  normalizeCategorySlug,
  validateMarketplaceUploadPackage,
  type CreatorDeclaredCompatibility,
  type DeviceTestedReport,
  type FeaturedPlacementTier,
  type MarketplaceCategorySlug,
  type MarketplaceSort,
  type MarketplaceThemeDetail,
  type MarketplaceThemeSummary,
  type MarketplaceVersionRecord,
  type ModerationReportRecord,
  type ModerationStatus,
  type MonetizationTier,
  type PublisherSigningKey,
} from './src/engine/marketplaceEngine.ts';

interface StoredUser {
  id: string;
  email: string;
  displayName: string;
  handle: string;
  bio: string;
  portfolioUrl: string;
  passwordSalt: string;
  passwordHash: string;
  role: 'CREATOR' | 'ADMIN';
  verifiedCreator: boolean;
  suspiciousFlagged: boolean;
  totalDownloads: number;
  favoriteThemeIds: string[];
  createdAtIso: string;
}

interface StoredThemeRecord {
  summary: MarketplaceThemeSummary;
  description: string;
  ownerUserId: string;
  versions: MarketplaceVersionRecord[];
  deviceTestedReports: DeviceTestedReport[];
  archiveBase64ByVersion: Record<string, string>;
}

interface MarketplaceStore {
  users: StoredUser[];
  keys: PublisherSigningKey[];
  privateSeedKeysById: Record<string, string>;
  themes: StoredThemeRecord[];
  reports: ModerationReportRecord[];
}

const PORT = Number(process.env.PORT || 3000);
const SESSION_SECRET =
  process.env.SESSION_SECRET || crypto.randomBytes(32).toString('hex');
const STORAGE_DIR = path.resolve(process.cwd(), '.lamina-marketplace-store');
const STORE_PATH = path.join(STORAGE_DIR, 'marketplace.json');

function hashPassword(password: string, salt: string): string {
  return crypto.scryptSync(password, salt, 64).toString('hex');
}

function verifyPassword(
  password: string,
  salt: string,
  expectedHex: string
): boolean {
  const actual = Buffer.from(hashPassword(password, salt), 'hex');
  const expected = Buffer.from(expectedHex, 'hex');
  if (actual.length !== expected.length) return false;
  return crypto.timingSafeEqual(actual, expected);
}

function issueToken(user: StoredUser): string {
  const header = Buffer.from(
    JSON.stringify({ alg: 'HS256', typ: 'JWT' })
  ).toString('base64url');
  const payload = Buffer.from(
    JSON.stringify({
      sub: user.id,
      email: user.email,
      handle: user.handle,
      role: user.role,
      exp: Date.now() + 1000 * 60 * 60 * 24,
    })
  ).toString('base64url');
  const sig = crypto
    .createHmac('sha256', SESSION_SECRET)
    .update(`${header}.${payload}`)
    .digest('base64url');
  return `${header}.${payload}.${sig}`;
}

function verifyToken(authHeader: string | undefined): {
  sub: string;
  role: string;
} | null {
  if (!authHeader || !authHeader.startsWith('Bearer ')) return null;
  const token = authHeader.slice(7).trim();
  const parts = token.split('.');
  if (parts.length !== 3) return null;
  const [header, payload, sig] = parts;
  const expected = crypto
    .createHmac('sha256', SESSION_SECRET)
    .update(`${header}.${payload}`)
    .digest('base64url');
  const a = Buffer.from(sig);
  const b = Buffer.from(expected);
  if (a.length !== b.length || !crypto.timingSafeEqual(a, b)) return null;
  try {
    const decoded = JSON.parse(
      Buffer.from(payload, 'base64url').toString('utf8')
    ) as { sub?: string; role?: string; exp?: number };
    if (!decoded.sub || !decoded.exp || Date.now() > decoded.exp) return null;
    return { sub: decoded.sub, role: decoded.role ?? 'CREATOR' };
  } catch {
    return null;
  }
}

function generateEcSigningPair(): {
  spkiBase64: string;
  privatePem: string;
} {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('ec', {
    namedCurve: 'prime256v1',
  });
  const spkiDer = publicKey.export({ format: 'der', type: 'spki' });
  const privatePem = privateKey.export({ format: 'pem', type: 'pkcs8' }) as string;
  return {
    spkiBase64: Buffer.from(spkiDer).toString('base64'),
    privatePem,
  };
}

function signPayloadEcdsa(bytes: Uint8Array, privatePem: string): string {
  const sig = crypto.sign('sha256', Buffer.from(bytes), privatePem);
  return sig.toString('base64');
}

function verifyPayloadEcdsa(
  bytes: Uint8Array,
  signatureBase64: string,
  spkiBase64: string
): boolean {
  try {
    const keyObj = crypto.createPublicKey({
      key: Buffer.from(spkiBase64, 'base64'),
      format: 'der',
      type: 'spki',
    });
    return crypto.verify(
      'sha256',
      Buffer.from(bytes),
      keyObj,
      Buffer.from(signatureBase64, 'base64')
    );
  } catch {
    return false;
  }
}

function persistStore(store: MarketplaceStore): void {
  fs.mkdirSync(STORAGE_DIR, { recursive: true });
  // Write to a temp file first, then rename, so a crash mid-write cannot corrupt the store.
  const tmpPath = `${STORE_PATH}.tmp`;
  fs.writeFileSync(tmpPath, JSON.stringify(store), 'utf8');
  fs.renameSync(tmpPath, STORE_PATH);
}

async function createSeedStore(): Promise<MarketplaceStore> {
  const creatorId = 'creator-cupertino-lab';
  const keyId = 'key-cupertino-v1';
  const keyPair = generateEcSigningPair();
  const seedSalt = crypto.randomBytes(16).toString('hex');
  // Seed creator account uses an unguessable runtime random password unless explicitly registered.
  const seedHash = hashPassword(crypto.randomBytes(24).toString('hex'), seedSalt);

  const seedUser: StoredUser = {
    id: creatorId,
    email: 'studio-lab@lamina.invalid',
    displayName: 'Cupertino Design Lab',
    handle: 'cupertino_lab',
    bio: 'Official reference theme publisher demonstrating signed Standard Theme Packages.',
    portfolioUrl: 'https://lamina.example/creators/cupertino_lab',
    passwordSalt: seedSalt,
    passwordHash: seedHash,
    role: 'CREATOR',
    verifiedCreator: true,
    suspiciousFlagged: false,
    totalDownloads: 4820,
    favoriteThemeIds: [],
    createdAtIso: '2026-11-20T10:00:00Z',
  };

  const seedKey: PublisherSigningKey = {
    keyId,
    ownerUserId: creatorId,
    algorithm: 'SHA256withECDSA',
    publicKeySpkiBase64: keyPair.spkiBase64,
    keyVersion: 1,
    revoked: false,
    revokedReason: null,
    createdAtIso: '2026-11-20T10:00:00Z',
    rotatedFromKeyId: null,
  };

  const categoryMap: Record<string, MarketplaceCategorySlug> = {
    'preset-cupertino-frost': 'ios-inspired',
    'preset-cupertino-midnight': 'dark',
    'preset-tahoe-liquid': 'glass',
    'preset-sequoia-editorial': 'productivity',
    'preset-paper-daylight': 'minimal',
    'preset-titanium-obsidian': 'macos-inspired',
    'preset-sierra-botanical': 'nature',
  };

  const themeRecords: StoredThemeRecord[] = [];
  for (let i = 0; i < BUILT_IN_PRESETS.length; i++) {
    const preset = BUILT_IN_PRESETS[i];
    const themeConfig: ThemeConfig = {
      ...preset.config,
      author: 'Cupertino Design Lab',
    };
    const files = await buildStandardThemePackageWithHashes(themeConfig);
    const zipBytes = buildZipBytes(files);
    const sha256Hex = crypto
      .createHash('sha256')
      .update(Buffer.from(zipBytes))
      .digest('hex');
    const signatureBase64 = signPayloadEcdsa(zipBytes, keyPair.privatePem);
    const themeId = `mkt-${preset.config.id}`;
    const packageId = `org.lamina.theme.${preset.config.id
      .replace(/[^a-z0-9_.-]/gi, '_')
      .toLowerCase()}`;
    const catSlug = categoryMap[preset.id] ?? 'ios-inspired';

    const testedReports: DeviceTestedReport[] =
      i < 2
        ? [
            {
              id: `dtr-${themeId}-pixel`,
              manufacturer: 'Google',
              model: 'Pixel 9 Pro',
              androidVersion: '15 (API 35)',
              oemFamily: 'Google Pixel / AOSP',
              buildFingerprint:
                'google/caiman/caiman:15/AP3A.241105.008/12485168:user/release-keys',
              outcome: 'PASSED',
              notes:
                'Standard Mode launcher, wallpaper, and icon pack verified on reference build.',
              testerHandle: 'qa_pixel_lab',
              testedAtIso: '2026-11-25T14:20:00Z',
              isRootTested: false,
              isDeviceTested: true,
            },
          ]
        : [];

    themeRecords.push({
      summary: {
        themeId,
        packageId,
        name: preset.name,
        summary: preset.config.description,
        categorySlug: catSlug,
        creatorHandle: seedUser.handle,
        creatorDisplayName: seedUser.displayName,
        latestVersion: '1.0.0',
        downloadCount: 1240 - i * 135,
        averageRating: Number((4.9 - i * 0.08).toFixed(2)),
        ratingCount: 38 - i * 4,
        monetizationTier: i === 2 ? 'SUBSCRIPTION_INCLUDED' : 'FREE',
        priceCents: 0,
        featuredPlacementTier: i < 2 ? 'CURATED' : 'ORGANIC',
        featured: i < 2,
        requiresRoot: false,
        rootReviewApproved: false,
        publisherSignaturePresent: true,
        signingKeyRevoked: false,
        accentHex: preset.config.surface.accentTintHex,
        declaredCompatibility: {
          minAndroidApi: preset.config.root.androidApiLevel,
          targetOemFamilies: [
            'Google Pixel / AOSP',
            'Samsung One UI',
            'Motorola',
          ],
          targetFormFactors: preset.targetDevices,
          requiresRoot: false,
          note: 'Creator-declared compatibility for Standard Mode Lamina Launcher & WallpaperManager.',
        },
        deviceTestedReportCount: testedReports.length,
        moderationStatus: 'PUBLISHED',
        updatedAtIso: '2026-11-25T16:00:00Z',
      },
      description: `${preset.config.description} Authored as a SHA-256 hashed, ECDSA-signed Standard Theme Package v2.`,
      ownerUserId: creatorId,
      versions: [
        {
          version: '1.0.0',
          schemaVersion: 2,
          changelog: 'Initial Marketplace verified Standard Package v2 release.',
          sha256Hex,
          publisherSignatureBase64: signatureBase64,
          signingKeyId: keyId,
          releasedAtIso: '2026-11-25T16:00:00Z',
          archiveUrl: `/api/v1/themes/${themeId}/download?version=1.0.0`,
          sizeBytes: zipBytes.byteLength,
        },
      ],
      deviceTestedReports: testedReports,
      archiveBase64ByVersion: {
        '1.0.0': Buffer.from(zipBytes).toString('base64'),
      },
    });
  }

  const store: MarketplaceStore = {
    users: [seedUser],
    keys: [seedKey],
    privateSeedKeysById: { [keyId]: keyPair.privatePem },
    themes: themeRecords,
    reports: [],
  };
  persistStore(store);
  return store;
}

async function loadOrSeedStore(): Promise<MarketplaceStore> {
  if (fs.existsSync(STORE_PATH)) {
    try {
      const parsed = JSON.parse(
        fs.readFileSync(STORE_PATH, 'utf8')
      ) as MarketplaceStore;
      if (Array.isArray(parsed.themes) && Array.isArray(parsed.users)) {
        return parsed;
      }
    } catch {
      // Keep a copy of the unreadable store so data can be recovered before re-seeding.
      try {
        fs.copyFileSync(STORE_PATH, `${STORE_PATH}.corrupt-${Date.now()}`);
      } catch {
        // Best effort only.
      }
    }
  }
  return createSeedStore();
}

function toThemeDetail(
  rec: StoredThemeRecord,
  store: MarketplaceStore
): MarketplaceThemeDetail {
  const latestSigningKeyId = rec.versions[0]?.signingKeyId ?? null;
  const key = latestSigningKeyId
    ? store.keys.find((k) => k.keyId === latestSigningKeyId) ?? null
    : null;
  return {
    summary: {
      ...rec.summary,
      signingKeyRevoked: key?.revoked ?? rec.summary.signingKeyRevoked,
    },
    description: rec.description,
    publisherKey: key
      ? {
          keyId: key.keyId,
          algorithm: key.algorithm,
          publicKeySpkiBase64: key.publicKeySpkiBase64,
          revoked: key.revoked,
          revokedReason: key.revokedReason,
        }
      : null,
    versions: rec.versions,
    deviceTestedReports: rec.deviceTestedReports,
    monetizationReadiness: {
      tier: rec.summary.monetizationTier,
      priceCents: rec.summary.priceCents,
      paymentProcessingEnabled: false,
      statusNote:
        'Monetization metadata & entitlements ready; live checkout processing is intentionally disabled in this build.',
    },
  };
}

interface AuthedRequest extends Request {
  authUser?: StoredUser;
}

async function startServer() {
  const store = await loadOrSeedStore();
  const app = express();
  app.use(express.json({ limit: '24mb' }));

  const requireAuth = (
    req: AuthedRequest,
    res: Response,
    next: NextFunction
  ): void => {
    const claims = verifyToken(req.headers.authorization);
    if (!claims) {
      res.status(401).json({ error: 'Authentication required.' });
      return;
    }
    const user = store.users.find((u) => u.id === claims.sub);
    if (!user) {
      res.status(401).json({ error: 'Account not found or session expired.' });
      return;
    }
    req.authUser = user;
    next();
  };

  app.get('/api/v1/health', (_req, res) => {
    res.json({
      status: 'ok',
      service: 'lamina-marketplace-api',
      categories: MARKETPLACE_CATEGORIES.length,
      themesPublished: store.themes.filter(
        (t) => t.summary.moderationStatus === 'PUBLISHED'
      ).length,
    });
  });

  app.get('/api/v1/categories', (_req, res) => {
    res.json({ categories: MARKETPLACE_CATEGORIES });
  });

  // Auth & Creator Profile Routes
  app.post('/api/v1/auth/register', (req, res) => {
    const email = String(req.body?.email ?? '').trim().toLowerCase();
    const password = String(req.body?.password ?? '');
    const displayName = String(req.body?.displayName ?? '').trim();
    const rawHandle = String(req.body?.handle ?? '')
      .trim()
      .toLowerCase()
      .replace(/[^a-z0-9_]/g, '_');

    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
      res.status(400).json({ error: 'Enter a valid email address.' });
      return;
    }
    if (password.length < 8) {
      res
        .status(400)
        .json({ error: 'Password must be at least 8 characters long.' });
      return;
    }
    if (displayName.length < 2 || rawHandle.length < 3) {
      res.status(400).json({
        error:
          'Display name (min 2 chars) and creator handle (min 3 alphanumeric/underscore chars) are required.',
      });
      return;
    }
    if (store.users.some((u) => u.email === email)) {
      res.status(409).json({ error: 'An account with this email exists.' });
      return;
    }
    if (store.users.some((u) => u.handle === rawHandle)) {
      res.status(409).json({ error: 'This creator handle is already taken.' });
      return;
    }

    const salt = crypto.randomBytes(16).toString('hex');
    const userId = `usr-${crypto.randomUUID().slice(0, 8)}`;
    const user: StoredUser = {
      id: userId,
      email,
      displayName,
      handle: rawHandle,
      bio: String(req.body?.bio ?? '').trim().slice(0, 280),
      portfolioUrl: String(req.body?.portfolioUrl ?? '').trim().slice(0, 200),
      passwordSalt: salt,
      passwordHash: hashPassword(password, salt),
      role: 'CREATOR',
      verifiedCreator: false,
      suspiciousFlagged: false,
      totalDownloads: 0,
      favoriteThemeIds: [],
      createdAtIso: new Date().toISOString(),
    };

    // Provision an initial ECDSA P-256 publisher signing keypair for the creator
    const keyId = `key-${rawHandle}-v1`;
    const pair = generateEcSigningPair();
    const key: PublisherSigningKey = {
      keyId,
      ownerUserId: userId,
      algorithm: 'SHA256withECDSA',
      publicKeySpkiBase64: pair.spkiBase64,
      keyVersion: 1,
      revoked: false,
      revokedReason: null,
      createdAtIso: new Date().toISOString(),
      rotatedFromKeyId: null,
    };

    store.users.push(user);
    store.keys.push(key);
    store.privateSeedKeysById[keyId] = pair.privatePem;
    persistStore(store);

    const token = issueToken(user);
    res.status(201).json({
      token,
      user: {
        id: user.id,
        email: user.email,
        displayName: user.displayName,
        handle: user.handle,
        bio: user.bio,
        portfolioUrl: user.portfolioUrl,
        verifiedCreator: user.verifiedCreator,
        totalDownloads: user.totalDownloads,
        favoriteThemeIds: user.favoriteThemeIds,
      },
    });
  });

  app.post('/api/v1/auth/login', (req, res) => {
    const email = String(req.body?.email ?? '').trim().toLowerCase();
    const password = String(req.body?.password ?? '');
    const user = store.users.find((u) => u.email === email);
    if (!user || !verifyPassword(password, user.passwordSalt, user.passwordHash)) {
      res.status(401).json({ error: 'Invalid email or password.' });
      return;
    }
    const token = issueToken(user);
    res.json({
      token,
      user: {
        id: user.id,
        email: user.email,
        displayName: user.displayName,
        handle: user.handle,
        bio: user.bio,
        portfolioUrl: user.portfolioUrl,
        verifiedCreator: user.verifiedCreator,
        totalDownloads: user.totalDownloads,
        favoriteThemeIds: user.favoriteThemeIds,
      },
    });
  });

  app.get('/api/v1/auth/me', requireAuth, (req: AuthedRequest, res) => {
    const user = req.authUser!;
    const myThemes = store.themes
      .filter((t) => t.ownerUserId === user.id)
      .map((t) => t.summary);
    const myKeys = store.keys.filter((k) => k.ownerUserId === user.id);
    res.json({
      user: {
        id: user.id,
        email: user.email,
        displayName: user.displayName,
        handle: user.handle,
        bio: user.bio,
        portfolioUrl: user.portfolioUrl,
        verifiedCreator: user.verifiedCreator,
        suspiciousFlagged: user.suspiciousFlagged,
        totalDownloads: user.totalDownloads,
        favoriteThemeIds: user.favoriteThemeIds,
      },
      themes: myThemes,
      keys: myKeys,
    });
  });

  app.patch('/api/v1/auth/me', requireAuth, (req: AuthedRequest, res) => {
    const user = req.authUser!;
    if (typeof req.body?.displayName === 'string' && req.body.displayName.trim().length >= 2) {
      user.displayName = req.body.displayName.trim().slice(0, 64);
    }
    if (typeof req.body?.bio === 'string') {
      user.bio = req.body.bio.trim().slice(0, 280);
    }
    if (typeof req.body?.portfolioUrl === 'string') {
      user.portfolioUrl = req.body.portfolioUrl.trim().slice(0, 200);
    }
    persistStore(store);
    res.json({
      user: {
        id: user.id,
        email: user.email,
        displayName: user.displayName,
        handle: user.handle,
        bio: user.bio,
        portfolioUrl: user.portfolioUrl,
        verifiedCreator: user.verifiedCreator,
        totalDownloads: user.totalDownloads,
        favoriteThemeIds: user.favoriteThemeIds,
      },
    });
  });

  app.get('/api/v1/creators/:handle', (req, res) => {
    const handle = String(req.params.handle ?? '').toLowerCase();
    const user = store.users.find((u) => u.handle === handle);
    if (!user) {
      res.status(404).json({ error: 'Creator profile not found.' });
      return;
    }
    const themes = store.themes
      .filter(
        (t) =>
          t.ownerUserId === user.id &&
          t.summary.moderationStatus === 'PUBLISHED'
      )
      .map((t) => t.summary);
    res.json({
      creator: {
        handle: user.handle,
        displayName: user.displayName,
        bio: user.bio,
        portfolioUrl: user.portfolioUrl,
        verifiedCreator: user.verifiedCreator,
        totalDownloads: user.totalDownloads,
      },
      themes,
    });
  });

  // Publisher Key Management (Registration, Rotation, Revocation)
  app.get('/api/v1/keys', requireAuth, (req: AuthedRequest, res) => {
    const myKeys = store.keys.filter((k) => k.ownerUserId === req.authUser!.id);
    res.json({ keys: myKeys });
  });

  app.post('/api/v1/keys/rotate', requireAuth, (req: AuthedRequest, res) => {
    const user = req.authUser!;
    const currentKeys = store.keys.filter((k) => k.ownerUserId === user.id);
    const activeOld = currentKeys.find((k) => !k.revoked) ?? null;
    if (activeOld) {
      activeOld.revoked = true;
      activeOld.revokedReason =
        String(req.body?.reason ?? '').trim() || 'Rotated to newer key version';
    }
    const nextVer = currentKeys.length + 1;
    const keyId = `key-${user.handle}-v${nextVer}`;
    let spkiBase64 = String(req.body?.publicKeySpkiBase64 ?? '').trim();
    if (!spkiBase64) {
      const pair = generateEcSigningPair();
      spkiBase64 = pair.spkiBase64;
      store.privateSeedKeysById[keyId] = pair.privatePem;
    }
    const nextKey: PublisherSigningKey = {
      keyId,
      ownerUserId: user.id,
      algorithm: 'SHA256withECDSA',
      publicKeySpkiBase64: spkiBase64,
      keyVersion: nextVer,
      revoked: false,
      revokedReason: null,
      createdAtIso: new Date().toISOString(),
      rotatedFromKeyId: activeOld?.keyId ?? null,
    };
    store.keys.push(nextKey);
    for (const rec of store.themes) {
      if (rec.ownerUserId === user.id && activeOld && rec.versions[0]?.signingKeyId === activeOld.keyId) {
        rec.summary.signingKeyRevoked = true;
      }
    }
    persistStore(store);
    res.status(201).json({ key: nextKey, previousKeyRevoked: activeOld?.keyId ?? null });
  });

  app.post('/api/v1/keys/:keyId/revoke', requireAuth, (req: AuthedRequest, res) => {
    const key = store.keys.find((k) => k.keyId === req.params.keyId);
    if (!key) {
      res.status(404).json({ error: 'Signing key not found.' });
      return;
    }
    if (key.ownerUserId !== req.authUser!.id && req.authUser!.role !== 'ADMIN') {
      res.status(403).json({ error: 'You may only revoke your own signing keys.' });
      return;
    }
    key.revoked = true;
    key.revokedReason =
      String(req.body?.reason ?? '').trim() || 'Revoked by publisher';
    for (const rec of store.themes) {
      if (rec.versions.some((v) => v.signingKeyId === key.keyId)) {
        rec.summary.signingKeyRevoked = true;
      }
    }
    persistStore(store);
    res.json({ key });
  });

  // Marketplace Catalog Search, Filter, Sort & Details
  app.get('/api/v1/themes', (req, res) => {
    const q = typeof req.query.q === 'string' ? req.query.q : '';
    const category =
      typeof req.query.category === 'string' ? req.query.category : null;
    const sort = (
      typeof req.query.sort === 'string' ? req.query.sort : 'popular'
    ) as MarketplaceSort;
    const creatorFilter =
      typeof req.query.creator === 'string' ? req.query.creator.toLowerCase() : null;

    let items = store.themes.map((t) => ({
      ...t.summary,
      signingKeyRevoked:
        store.keys.find((k) => k.keyId === t.versions[0]?.signingKeyId)
          ?.revoked ?? t.summary.signingKeyRevoked,
    }));
    if (creatorFilter) {
      items = items.filter((t) => t.creatorHandle === creatorFilter);
    }

    const filtered = filterAndSortMarketplaceThemes(items, {
      query: q,
      categorySlug: category,
      sort,
      includeUnpublished: false,
    });

    res.json({ themes: filtered, total: filtered.length });
  });

  app.get('/api/v1/themes/:themeId', (req, res) => {
    const rec = store.themes.find(
      (t) =>
        t.summary.themeId === req.params.themeId ||
        t.summary.packageId === req.params.themeId
    );
    if (!rec) {
      res.status(404).json({ error: 'Marketplace theme not found.' });
      return;
    }
    res.json(toThemeDetail(rec, store));
  });

  // Publish / Version-Update Theme Package
  app.post('/api/v1/themes/publish', requireAuth, async (req: AuthedRequest, res) => {
    const user = req.authUser!;
    const archiveBase64 = String(req.body?.archiveBase64 ?? '').trim();
    if (!archiveBase64) {
      res.status(400).json({ error: 'archiveBase64 ZIP payload is required.' });
      return;
    }

    const archiveBytes = new Uint8Array(Buffer.from(archiveBase64, 'base64'));
    const requestedVersion = String(req.body?.version ?? '1.0.0').trim();
    const changelog =
      String(req.body?.changelog ?? '').trim() || 'Published via Lamina Studio';
    const categorySlug = normalizeCategorySlug(
      typeof req.body?.categorySlug === 'string'
        ? req.body.categorySlug
        : undefined
    );
    const requiresRoot = Boolean(req.body?.requiresRoot);
    const monetizationTier: MonetizationTier =
      req.body?.monetizationTier === 'PREMIUM' ||
      req.body?.monetizationTier === 'SUBSCRIPTION_INCLUDED'
        ? req.body.monetizationTier
        : 'FREE';
    const priceCents =
      monetizationTier === 'PREMIUM'
        ? Math.max(99, Math.min(4999, Number(req.body?.priceCents) || 299))
        : 0;
    const featuredPlacementTier: FeaturedPlacementTier =
      req.body?.featuredPlacementTier === 'CURATED' ? 'CURATED' : 'ORGANIC';

    const declaredCompatibility: CreatorDeclaredCompatibility = {
      minAndroidApi: Number(req.body?.declaredCompatibility?.minAndroidApi) || 29,
      targetOemFamilies: Array.isArray(
        req.body?.declaredCompatibility?.targetOemFamilies
      )
        ? req.body.declaredCompatibility.targetOemFamilies.map(String)
        : ['Google Pixel / AOSP'],
      targetFormFactors: ['phone', 'tablet', 'desktop'],
      requiresRoot,
      note:
        String(req.body?.declaredCompatibility?.note ?? '').trim() ||
        'Creator-declared compatibility profile (not hardware-tested unless listed below).',
    };

    const existingOwnerTheme = store.themes.find(
      (t) =>
        t.ownerUserId === user.id &&
        t.summary.packageId === req.body?.packageId
    );
    const allPackageIds = store.themes.map((t) => t.summary.packageId);

    const activeKey =
      store.keys.find(
        (k) =>
          k.ownerUserId === user.id &&
          !k.revoked &&
          (!req.body?.signingKeyId || k.keyId === req.body.signingKeyId)
      ) ?? null;

    const check = await validateMarketplaceUploadPackage({
      archiveBytes,
      existingPackageIds: allPackageIds,
      allowExistingPackageId: existingOwnerTheme?.summary.packageId,
      requiresRoot,
      rootReviewApproved: false,
      declaredCompatibility,
      signingKey: activeKey,
      signatureBase64:
        typeof req.body?.publisherSignatureBase64 === 'string'
          ? req.body.publisherSignatureBase64
          : null,
    });

    if (!check.valid || !check.packageId || !check.packageName) {
      res.status(400).json({
        error: check.errors[0] ?? 'Package validation failed.',
        errors: check.errors,
      });
      return;
    }

    // Check duplicate package ownership across other creators
    const conflicting = store.themes.find(
      (t) =>
        t.summary.packageId === check.packageId && t.ownerUserId !== user.id
    );
    if (conflicting) {
      res.status(409).json({
        error: `Package ID "${check.packageId}" already belongs to another creator.`,
      });
      return;
    }

    const existingMine = store.themes.find(
      (t) => t.summary.packageId === check.packageId && t.ownerUserId === user.id
    );
    if (existingMine) {
      if (
        compareSemver(requestedVersion, existingMine.summary.latestVersion) <= 0
      ) {
        res.status(400).json({
          error: `New version (${requestedVersion}) must be greater than current version (${existingMine.summary.latestVersion}).`,
        });
        return;
      }
    }

    const sha256Hex = crypto
      .createHash('sha256')
      .update(Buffer.from(archiveBytes))
      .digest('hex');

    let signatureBase64: string | null =
      typeof req.body?.publisherSignatureBase64 === 'string' &&
      req.body.publisherSignatureBase64.trim()
        ? req.body.publisherSignatureBase64.trim()
        : null;

    if (signatureBase64 && activeKey) {
      const sigOk = verifyPayloadEcdsa(
        archiveBytes,
        signatureBase64,
        activeKey.publicKeySpkiBase64
      );
      if (!sigOk) {
        res.status(400).json({
          error: 'Provided ECDSA publisher signature did not match uploaded ZIP bytes.',
        });
        return;
      }
    } else if (activeKey && store.privateSeedKeysById[activeKey.keyId]) {
      signatureBase64 = signPayloadEcdsa(
        archiveBytes,
        store.privateSeedKeysById[activeKey.keyId]
      );
    }

    const nowIso = new Date().toISOString();
    const descriptionText =
      String(req.body?.description ?? '').trim() ||
      check.importedConfig?.description ||
      'Published from Lamina Studio.';
    const themeTitle =
      String(req.body?.name ?? '').trim() || check.packageName;

    if (existingMine) {
      const versionEntry: MarketplaceVersionRecord = {
        version: requestedVersion,
        schemaVersion: 2,
        changelog,
        sha256Hex,
        publisherSignatureBase64: signatureBase64,
        signingKeyId: activeKey?.keyId ?? null,
        releasedAtIso: nowIso,
        archiveUrl: `/api/v1/themes/${existingMine.summary.themeId}/download?version=${encodeURIComponent(requestedVersion)}`,
        sizeBytes: archiveBytes.byteLength,
      };
      existingMine.versions.unshift(versionEntry);
      existingMine.archiveBase64ByVersion[requestedVersion] =
        Buffer.from(archiveBytes).toString('base64');
      existingMine.description = descriptionText;
      existingMine.summary = {
        ...existingMine.summary,
        name: themeTitle,
        summary: descriptionText.slice(0, 140),
        categorySlug,
        latestVersion: requestedVersion,
        monetizationTier,
        priceCents,
        publisherSignaturePresent: Boolean(signatureBase64),
        signingKeyRevoked: activeKey?.revoked ?? false,
        accentHex: check.importedConfig?.surface?.accentTintHex ?? existingMine.summary.accentHex,
        declaredCompatibility,
        updatedAtIso: nowIso,
      };
      persistStore(store);
      res.status(200).json({ detail: toThemeDetail(existingMine, store) });
      return;
    }

    const themeId = `mkt-${crypto.randomUUID().slice(0, 8)}`;
    const newRecord: StoredThemeRecord = {
      summary: {
        themeId,
        packageId: check.packageId,
        name: themeTitle,
        summary: descriptionText.slice(0, 140),
        categorySlug,
        creatorHandle: user.handle,
        creatorDisplayName: user.displayName,
        latestVersion: requestedVersion,
        downloadCount: 0,
        averageRating: 0,
        ratingCount: 0,
        monetizationTier,
        priceCents,
        featuredPlacementTier,
        featured: false,
        requiresRoot,
        rootReviewApproved: false,
        publisherSignaturePresent: Boolean(signatureBase64),
        signingKeyRevoked: false,
        accentHex: check.importedConfig?.surface?.accentTintHex ?? '#007AFF',
        declaredCompatibility,
        deviceTestedReportCount: 0,
        moderationStatus: 'PUBLISHED',
        updatedAtIso: nowIso,
      },
      description: descriptionText,
      ownerUserId: user.id,
      versions: [
        {
          version: requestedVersion,
          schemaVersion: 2,
          changelog,
          sha256Hex,
          publisherSignatureBase64: signatureBase64,
          signingKeyId: activeKey?.keyId ?? null,
          releasedAtIso: nowIso,
          archiveUrl: `/api/v1/themes/${themeId}/download?version=${encodeURIComponent(requestedVersion)}`,
          sizeBytes: archiveBytes.byteLength,
        },
      ],
      deviceTestedReports: [],
      archiveBase64ByVersion: {
        [requestedVersion]: Buffer.from(archiveBytes).toString('base64'),
      },
    };

    store.themes.unshift(newRecord);
    persistStore(store);
    res.status(201).json({ detail: toThemeDetail(newRecord, store) });
  });

  // Update metadata (ownership enforced)
  app.patch('/api/v1/themes/:themeId', requireAuth, (req: AuthedRequest, res) => {
    const rec = store.themes.find(
      (t) => t.summary.themeId === req.params.themeId
    );
    if (!rec) {
      res.status(404).json({ error: 'Theme not found.' });
      return;
    }
    if (rec.ownerUserId !== req.authUser!.id && req.authUser!.role !== 'ADMIN') {
      res.status(403).json({ error: 'Only the theme creator may edit this listing.' });
      return;
    }
    if (typeof req.body?.name === 'string' && req.body.name.trim().length >= 2) {
      rec.summary.name = req.body.name.trim().slice(0, 64);
    }
    if (typeof req.body?.description === 'string' && req.body.description.trim().length >= 4) {
      rec.description = req.body.description.trim().slice(0, 600);
      rec.summary.summary = rec.description.slice(0, 140);
    }
    if (typeof req.body?.categorySlug === 'string') {
      rec.summary.categorySlug = normalizeCategorySlug(req.body.categorySlug);
    }
    rec.summary.updatedAtIso = new Date().toISOString();
    persistStore(store);
    res.json({ detail: toThemeDetail(rec, store) });
  });

  // Withdraw theme (ownership enforced)
  app.delete('/api/v1/themes/:themeId', requireAuth, (req: AuthedRequest, res) => {
    const rec = store.themes.find(
      (t) => t.summary.themeId === req.params.themeId
    );
    if (!rec) {
      res.status(404).json({ error: 'Theme not found.' });
      return;
    }
    if (rec.ownerUserId !== req.authUser!.id && req.authUser!.role !== 'ADMIN') {
      res.status(403).json({ error: 'Only the theme creator may withdraw this theme.' });
      return;
    }
    rec.summary.moderationStatus = applyModerationTransition(
      rec.summary.moderationStatus,
      'WITHDRAW'
    );
    rec.summary.updatedAtIso = new Date().toISOString();
    persistStore(store);
    res.json({ status: rec.summary.moderationStatus, themeId: rec.summary.themeId });
  });

  // Download ZIP Archive + SHA-256 + Publisher Signature Headers
  app.get('/api/v1/themes/:themeId/download', (req, res) => {
    const rec = store.themes.find(
      (t) => t.summary.themeId === req.params.themeId
    );
    if (!rec) {
      res.status(404).json({ error: 'Theme not found.' });
      return;
    }
    if (
      rec.summary.moderationStatus === 'REVOKED_SECURITY' ||
      rec.summary.moderationStatus === 'WITHDRAWN'
    ) {
      res.status(410).json({
        error: `Download blocked: package status is ${rec.summary.moderationStatus}.`,
      });
      return;
    }
    const verParam =
      typeof req.query.version === 'string'
        ? req.query.version
        : rec.summary.latestVersion;
    const versionEntry =
      rec.versions.find((v) => v.version === verParam) ?? rec.versions[0];
    const b64 = versionEntry
      ? rec.archiveBase64ByVersion[versionEntry.version]
      : undefined;
    if (!versionEntry || !b64) {
      res.status(404).json({ error: 'Requested archive version not found.' });
      return;
    }

    const buf = Buffer.from(b64, 'base64');
    rec.summary.downloadCount += 1;
    const owner = store.users.find((u) => u.id === rec.ownerUserId);
    if (owner) owner.totalDownloads += 1;
    persistStore(store);

    res.setHeader('Content-Type', 'application/zip');
    res.setHeader(
      'Content-Disposition',
      `attachment; filename="${rec.summary.packageId}-${versionEntry.version}.zip"`
    );
    res.setHeader('X-Package-Sha256', versionEntry.sha256Hex);
    if (versionEntry.publisherSignatureBase64) {
      res.setHeader(
        'X-Publisher-Signature',
        versionEntry.publisherSignatureBase64
      );
    }
    res.send(buf);
  });

  // Rate / Review
  app.post('/api/v1/themes/:themeId/rate', requireAuth, (req: AuthedRequest, res) => {
    const rec = store.themes.find(
      (t) => t.summary.themeId === req.params.themeId
    );
    if (!rec) {
      res.status(404).json({ error: 'Theme not found.' });
      return;
    }
    const score = Number(req.body?.rating);
    if (!Number.isFinite(score) || score < 1 || score > 5) {
      res.status(400).json({ error: 'Rating must be an integer between 1 and 5.' });
      return;
    }
    const updated = computeUpdatedRating(
      rec.summary.averageRating,
      rec.summary.ratingCount,
      score
    );
    rec.summary.averageRating = updated.averageRating;
    rec.summary.ratingCount = updated.ratingCount;
    persistStore(store);
    res.json({
      averageRating: rec.summary.averageRating,
      ratingCount: rec.summary.ratingCount,
    });
  });

  // Toggle Favorite
  app.post('/api/v1/themes/:themeId/favorite', requireAuth, (req: AuthedRequest, res) => {
    const user = req.authUser!;
    const tid = req.params.themeId;
    if (!store.themes.some((t) => t.summary.themeId === tid)) {
      res.status(404).json({ error: 'Theme not found.' });
      return;
    }
    const idx = user.favoriteThemeIds.indexOf(tid);
    if (idx >= 0) {
      user.favoriteThemeIds.splice(idx, 1);
    } else {
      user.favoriteThemeIds.push(tid);
    }
    persistStore(store);
    res.json({ favoriteThemeIds: user.favoriteThemeIds });
  });

  // Submit Device-Tested Compatibility Report (explicitly separated from creator-declared)
  app.post(
    '/api/v1/themes/:themeId/compatibility',
    requireAuth,
    (req: AuthedRequest, res) => {
      const rec = store.themes.find(
        (t) => t.summary.themeId === req.params.themeId
      );
      if (!rec) {
        res.status(404).json({ error: 'Theme not found.' });
        return;
      }
      const manufacturer = String(req.body?.manufacturer ?? '').trim();
      const model = String(req.body?.model ?? '').trim();
      const buildFingerprint = String(req.body?.buildFingerprint ?? '').trim();
      if (!manufacturer || !model || !buildFingerprint) {
        res.status(400).json({
          error: 'manufacturer, model, and exact buildFingerprint are required.',
        });
        return;
      }
      const outcome =
        req.body?.outcome === 'PARTIAL' || req.body?.outcome === 'FAILED'
          ? req.body.outcome
          : 'PASSED';

      const report: DeviceTestedReport = {
        id: `dtr-${crypto.randomUUID().slice(0, 8)}`,
        manufacturer,
        model,
        androidVersion: String(req.body?.androidVersion ?? 'Android 15 (API 35)'),
        oemFamily: String(req.body?.oemFamily ?? 'Generic Android'),
        buildFingerprint,
        outcome,
        notes: String(req.body?.notes ?? '').trim().slice(0, 240),
        testerHandle: req.authUser!.handle,
        testedAtIso: new Date().toISOString(),
        isRootTested: Boolean(req.body?.isRootTested),
        isDeviceTested: true,
      };
      rec.deviceTestedReports.unshift(report);
      rec.summary.deviceTestedReportCount = rec.deviceTestedReports.length;
      persistStore(store);
      res.status(201).json({ report, detail: toThemeDetail(rec, store) });
    }
  );

  // Moderation / Copyright / Malware Report
  app.post('/api/v1/themes/:themeId/report', requireAuth, (req: AuthedRequest, res) => {
    const rec = store.themes.find(
      (t) => t.summary.themeId === req.params.themeId
    );
    if (!rec) {
      res.status(404).json({ error: 'Theme not found.' });
      return;
    }
    const details = String(req.body?.details ?? '').trim();
    if (details.length < 6) {
      res.status(400).json({
        error: 'Provide at least 6 characters explaining the report.',
      });
      return;
    }
    const allowedTypes = [
      'MALWARE_SUSPECT',
      'COPYRIGHT_INFRINGEMENT',
      'MISLEADING_COMPATIBILITY',
      'SUSPICIOUS_CREATOR',
    ] as const;
    const reportType = allowedTypes.includes(req.body?.reportType)
      ? (req.body.reportType as ModerationReportRecord['reportType'])
      : 'MALWARE_SUSPECT';

    const report: ModerationReportRecord = {
      reportId: `mod-${crypto.randomUUID().slice(0, 8)}`,
      themeId: rec.summary.themeId,
      reporterHandle: req.authUser!.handle,
      reportType,
      details: details.slice(0, 400),
      status: 'OPEN',
      createdAtIso: new Date().toISOString(),
    };
    store.reports.unshift(report);

    const nextModStatus: ModerationStatus = applyModerationTransition(
      rec.summary.moderationStatus,
      'SUBMIT_REPORT'
    );
    rec.summary.moderationStatus = nextModStatus;

    if (reportType === 'SUSPICIOUS_CREATOR') {
      const targetCreator = store.users.find((u) => u.id === rec.ownerUserId);
      if (targetCreator) targetCreator.suspiciousFlagged = true;
    }
    persistStore(store);
    res.status(202).json({
      report,
      moderationStatus: rec.summary.moderationStatus,
    });
  });

  // Mount Vite middleware in development, static dist in production
  if (process.env.NODE_ENV === 'production' || process.argv.includes('--production')) {
    const distPath = path.resolve(process.cwd(), 'dist');
    app.use(express.static(distPath));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distPath, 'index.html'));
    });
  } else {
    const { createServer } = await import('vite');
    const vite = await createServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`Lamina Studio + Marketplace API listening on http://0.0.0.0:${PORT}`);
  });
}

void startServer();
