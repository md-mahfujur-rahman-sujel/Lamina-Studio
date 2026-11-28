import {
  computeFileSha256Hex,
  OperatingMode,
  ParsedZipEntry,
  RootBypassConfig,
  THEME_PACKAGE_SCHEMA_VERSION,
  ThemeConfig,
} from './themeEngine.ts';

export type CompatibilityStatus =
  | 'supported'
  | 'partial'
  | 'requires-permission'
  | 'requires-root'
  | 'device-specific'
  | 'unverified'
  | 'unknown'
  | 'unsupported';

export type VerificationTier =
  | 'simulated'
  | 'declared'
  | 'validated'
  | 'device-tested'
  | 'unverified';

export interface CapabilityCheckResult {
  id: string;
  component: string;
  scope: 'App & Launcher' | 'Companion UI' | 'Android Framework';
  status: CompatibilityStatus;
  verificationTier: VerificationTier;
  requiredCapabilities: string[];
  explanation: string;
  requiredAction: string;
}

export interface CompatibilityReportSummary {
  isActualDeviceScan: false;
  verificationNote: string;
  declaredMetadata: {
    oemId: RootBypassConfig['targetOem'];
    manufacturer: string;
    model: string;
    androidApiLevel: number;
    firmwareFingerprint: string;
  };
  results: CapabilityCheckResult[];
}

export interface OemProfile {
  id: RootBypassConfig['targetOem'];
  manufacturer: string;
  name: string;
  uiName: string;
  securityNotes: string;
}

export interface ManifestValidationResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
  referencedPaths: string[];
  parsedSummary: {
    id: string;
    name: string;
    version: string;
    schemaVersion: number;
    rootRequired: boolean;
    minimumAndroidApi: number;
    componentCount: number;
  } | null;
}

export interface PackageArchiveValidationResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
  manifestResult: ManifestValidationResult | null;
  presentAssetCount: number;
  missingAssets: string[];
  verifiedSha256Count: number;
  importedConfig: ThemeConfig | null;
}

export interface BinaryValidationResult {
  valid: boolean;
  formatLabel: string | null;
  error: string | null;
}

export interface BackupSnapshot {
  id: string;
  label: string;
  createdAt: string;
  storageScope: 'browser-workspace';
  targetOem: RootBypassConfig['targetOem'];
  operatingMode: OperatingMode;
  hashAlgorithm: 'SHA-256';
  isSigned: false;
  checksum: string;
  config: ThemeConfig;
}

export interface AuditLogEntry {
  id: string;
  timestamp: string;
  action:
    | 'theme_applied'
    | 'manifest_validated'
    | 'manifest_rejected'
    | 'package_imported'
    | 'package_rejected'
    | 'snapshot_created'
    | 'snapshot_restored'
    | 'package_exported'
    | 'mode_changed';
  summary: string;
  status: 'ok' | 'blocked' | 'warning';
}

export const OEM_PROFILES: OemProfile[] = [
  {
    id: 'pixel-aosp',
    manufacturer: 'Google',
    name: 'Google Pixel / AOSP',
    uiName: 'Pixel UI / AOSP',
    securityNotes:
      'Simulated heuristic for AOSP builds. Resource overlay targets still depend on exact build fingerprint.',
  },
  {
    id: 'samsung-oneui',
    manufacturer: 'Samsung',
    name: 'Samsung Galaxy',
    uiName: 'One UI 7',
    securityNotes:
      'Knox and strict SystemUI resource signing restrict third-party SystemUI overlays; launcher & wallpaper APIs work normally.',
  },
  {
    id: 'xiaomi-hyperos',
    manufacturer: 'Xiaomi',
    name: 'Xiaomi / Poco / Redmi',
    uiName: 'HyperOS 2',
    securityNotes:
      'HyperOS theme engine enforces OEM signature checks; unverified third-party system packages remain unverified/restricted.',
  },
  {
    id: 'oplus-coloros',
    manufacturer: 'OnePlus / Oppo',
    name: 'OnePlus / Oppo',
    uiName: 'OxygenOS / ColorOS',
    securityNotes:
      'Protected SystemUI tiles and OPlus resource overlays vary by regional firmware build and require physical device testing.',
  },
  {
    id: 'vivo-funtouch',
    manufacturer: 'Vivo',
    name: 'Vivo / iQOO',
    uiName: 'Funtouch OS / OriginOS',
    securityNotes:
      'System overlays and lock-screen hooks are tightly OEM-scoped and marked unverified until tested on target hardware.',
  },
  {
    id: 'motorola-hello',
    manufacturer: 'Motorola',
    name: 'Motorola',
    uiName: 'Hello UI (Near-AOSP)',
    securityNotes:
      'Near-AOSP resource structure, though firmware-specific verification is required for framework overlays.',
  },
];

export const STATUS_LABELS: Record<CompatibilityStatus, string> = {
  supported: 'Supported',
  partial: 'Partial Support',
  'requires-permission': 'Requires Permission',
  'requires-root': 'Requires Root',
  'device-specific': 'Device-Specific',
  unverified: 'Unverified',
  unknown: 'Unknown',
  unsupported: 'Unsupported',
};

export const VERIFICATION_TIER_LABELS: Record<VerificationTier, string> = {
  simulated: 'Simulated',
  declared: 'Declared',
  validated: 'Validated',
  'device-tested': 'Device-Tested',
  unverified: 'Unverified',
};

export function evaluateThemeCompatibilityReport(
  config: ThemeConfig,
  oemId: RootBypassConfig['targetOem'],
  mode: OperatingMode
): CompatibilityReportSummary {
  const isRootMode = mode === 'root';
  const isAospLike = oemId === 'pixel-aosp' || oemId === 'motorola-hello';
  const isSamsung = oemId === 'samsung-oneui';
  const isUnknownFingerprint =
    !config.root.firmwareFingerprint ||
    /unverified|unknown|not scanned/i.test(config.root.firmwareFingerprint);

  const results: CapabilityCheckResult[] = [
    {
      id: 'launcher-home',
      component: 'Home Screen, Dock & Vector Icons',
      scope: 'App & Launcher',
      status: 'supported',
      verificationTier: 'simulated',
      requiredCapabilities: ['android.intent.category.HOME'],
      explanation:
        'Delivered inside the standalone Lamina Android launcher (Kotlin + Jetpack Compose) without altering third-party system apps.',
      requiredAction: 'User opts into Lamina Android as default launcher.',
    },
    {
      id: 'wallpaper-dual',
      component: 'Home & Lock Screen Wallpapers',
      scope: 'App & Launcher',
      status: 'supported',
      verificationTier: 'declared',
      requiredCapabilities: ['android.permission.SET_WALLPAPER'],
      explanation:
        'Uses standard Android WallpaperManager APIs to assign independent Home and Lock screen assets.',
      requiredAction: 'Grant standard wallpaper permission on Android.',
    },
    {
      id: 'typography-preview',
      component: 'In-App & Launcher Typography',
      scope: 'App & Launcher',
      status: 'supported',
      verificationTier: 'validated',
      requiredCapabilities: ['compose.font.family'],
      explanation:
        'Applies bundled or validated TTF/OTF/WOFF2 font profiles inside Lamina Android screens.',
      requiredAction: 'Include font descriptor or validated font binary.',
    },
    {
      id: 'typography-system',
      component: 'System-Wide /system/etc/fonts.xml Mount',
      scope: 'Android Framework',
      status: isRootMode ? 'unverified' : 'requires-root',
      verificationTier: isRootMode ? 'unverified' : 'declared',
      requiredCapabilities: ['root.systemless.bind-mount'],
      explanation: isRootMode
        ? 'Development scaffold only: requires physical device testing and systemless TTF/OTF binaries before use.'
        : 'Standard Theme Packages cannot alter system-wide framework fonts outside Lamina Android.',
      requiredAction: isRootMode
        ? 'Compile and test root scaffold on target device build.'
        : 'Author Standard Package or switch to Root Development mode.',
    },
    {
      id: 'control-center-companion',
      component: 'Control Center Companion Surface',
      scope: 'Companion UI',
      status: 'requires-permission',
      verificationTier: 'simulated',
      requiredCapabilities: ['android.permission.SYSTEM_ALERT_WINDOW'],
      explanation:
        'Simulated preview of an optional companion surface; does not replace Android native Quick Settings shade.',
      requiredAction: 'Grant explicit overlay permission in Android companion.',
    },
    {
      id: 'framework-rro',
      component: 'Framework Corner Radius & Blur RRO',
      scope: 'Android Framework',
      status: !isRootMode
        ? 'requires-root'
        : isUnknownFingerprint
        ? 'unverified'
        : isAospLike
        ? 'device-specific'
        : 'unknown',
      verificationTier: !isRootMode ? 'declared' : 'unverified',
      requiredCapabilities: ['android.rro.compile-aapt2', 'root.overlay-install'],
      explanation: !isRootMode
        ? 'Framework Runtime Resource Overlays are excluded from Standard Theme Packages.'
        : 'Uncompiled RRO scaffold requires Android SDK compilation, APK signing, and device-tested build verification.',
      requiredAction: 'Compile APK with aapt2 and test on declared build.',
    },
    {
      id: 'systemui-status',
      component: 'SystemUI Status Bar & QS Overlay',
      scope: 'Android Framework',
      status: !isRootMode
        ? 'requires-root'
        : isSamsung
        ? 'device-specific'
        : 'unknown',
      verificationTier: 'unverified',
      requiredCapabilities: ['com.android.systemui.rro'],
      explanation: isSamsung
        ? 'Samsung One UI enforces strict SystemUI signatures; unverified on external builds.'
        : 'SystemUI resource layouts vary widely across OEM firmware releases and are unverified here.',
      requiredAction: 'Requires explicit device-tested firmware record.',
    },
    {
      id: 'lockscreen-security',
      component: 'Lock Screen Auth & Biometrics',
      scope: 'Android Framework',
      status: 'unsupported',
      verificationTier: 'declared',
      requiredCapabilities: [],
      explanation:
        'Protected OS boundary: Lamina never replaces, alters, or weakens Android PIN, pattern, password, or biometric locks.',
      requiredAction: 'Disabled by security policy.',
    },
  ];

  return {
    isActualDeviceScan: false,
    verificationNote:
      'Compatibility results combine simulated rules and manually declared target metadata. Lamina Studio does not scan physical Android hardware.',
    declaredMetadata: {
      oemId,
      manufacturer: config.root.declaredManufacturer || 'Unspecified',
      model: config.root.declaredModel || 'Generic / Unspecified',
      androidApiLevel: config.root.androidApiLevel,
      firmwareFingerprint:
        config.root.firmwareFingerprint || 'Unverified / Not Scanned',
    },
    results,
  };
}

export function evaluateThemeCompatibility(
  config: ThemeConfig,
  oemId: RootBypassConfig['targetOem'],
  mode: OperatingMode
): CapabilityCheckResult[] {
  return evaluateThemeCompatibilityReport(config, oemId, mode).results;
}

const UNSAFE_PATH_RE = /(^\/|\\|\.\.|\0)/;
const UNSAFE_SCHEME_RE = /^(javascript|data|vbscript|file):/i;
const EXECUTABLE_EXT_RE = /\.(sh|apk|so|dex|bat|exe|bin|elf)$/i;

export function validateThemeManifestJson(
  rawText: string,
  existingThemeIds: string[] = []
): ManifestValidationResult {
  const trimmed = rawText.trim();
  if (!trimmed) {
    return {
      valid: false,
      errors: ['Manifest JSON input is empty.'],
      warnings: [],
      referencedPaths: [],
      parsedSummary: null,
    };
  }
  if (trimmed.length > 262144) {
    return {
      valid: false,
      errors: ['Manifest payload exceeds the 256 KB safety limit.'],
      warnings: [],
      referencedPaths: [],
      parsedSummary: null,
    };
  }

  let data: unknown;
  try {
    data = JSON.parse(trimmed);
  } catch (err) {
    return {
      valid: false,
      errors: [
        `Invalid JSON syntax: ${
          err instanceof Error ? err.message : 'Unable to parse'
        }`,
      ],
      warnings: [],
      referencedPaths: [],
      parsedSummary: null,
    };
  }

  if (!data || typeof data !== 'object' || Array.isArray(data)) {
    return {
      valid: false,
      errors: ['Manifest root must be a JSON object.'],
      warnings: [],
      referencedPaths: [],
      parsedSummary: null,
    };
  }

  const obj = data as Record<string, unknown>;
  const errors: string[] = [];
  const warnings: string[] = [];
  const referencedPaths: string[] = [];

  if (obj.schemaVersion !== THEME_PACKAGE_SCHEMA_VERSION) {
    errors.push(
      `Unsupported schemaVersion (${String(
        obj.schemaVersion
      )}). Lamina Studio requires schemaVersion ${THEME_PACKAGE_SCHEMA_VERSION}.`
    );
  }

  if (typeof obj.id !== 'string' || !/^[a-z0-9._-]{3,80}$/i.test(obj.id)) {
    errors.push(
      'id must be an alphanumeric package identifier (3-80 chars, e.g. org.lamina.theme.sample).'
    );
  } else {
    const normalizedId = obj.id.trim().toLowerCase();
    if (
      existingThemeIds.some((existing) => existing.trim().toLowerCase() === normalizedId)
    ) {
      errors.push(`Duplicate package identifier "${obj.id}" already exists.`);
    }
  }

  if (
    typeof obj.name !== 'string' ||
    obj.name.trim().length < 2 ||
    obj.name.trim().length > 48
  ) {
    errors.push('name must be a string between 2 and 48 characters.');
  }
  if (
    typeof obj.version !== 'string' ||
    !/^\d+\.\d+\.\d+(-[a-z0-9.]+)?$/i.test(obj.version)
  ) {
    errors.push('version must follow semantic versioning (e.g. 1.0.0).');
  }

  const checkPathSafety = (fieldName: string, val: string) => {
    const cleaned = val.trim();
    if (!cleaned) {
      errors.push(`Invalid empty resource reference in ${fieldName}.`);
      return;
    }
    if (UNSAFE_SCHEME_RE.test(cleaned)) {
      errors.push(`Blocked unsafe URI scheme in ${fieldName}: "${val}".`);
    } else if (UNSAFE_PATH_RE.test(cleaned)) {
      errors.push(
        `Blocked path traversal or absolute path in ${fieldName}: "${val}".`
      );
    } else if (EXECUTABLE_EXT_RE.test(cleaned)) {
      errors.push(
        `Blocked executable or script file reference in ${fieldName}: "${val}". Arbitrary executables inside theme packages are disallowed.`
      );
    } else if (cleaned.endsWith('/')) {
      errors.push(
        `Invalid directory-only resource reference in ${fieldName}: "${val}". Declare concrete asset files.`
      );
    } else {
      referencedPaths.push(cleaned);
    }
  };

  let componentCount = 0;
  if (
    !obj.components ||
    typeof obj.components !== 'object' ||
    Array.isArray(obj.components)
  ) {
    errors.push('components object is required.');
  } else {
    const comps = obj.components as Record<string, unknown>;
    for (const [key, val] of Object.entries(comps)) {
      if (key === 'root' || key === 'scripts') {
        errors.push(`Blocked unverified execution block "${key}" in components.`);
        continue;
      }
      if (typeof val === 'string') {
        checkPathSafety(`components.${key}`, val);
        componentCount++;
      } else if (Array.isArray(val)) {
        val.forEach((item, idx) => {
          if (typeof item !== 'string') {
            errors.push(`components.${key}[${idx}] must be a string path.`);
          } else {
            checkPathSafety(`components.${key}[${idx}]`, item);
            componentCount++;
          }
        });
      } else if (val !== undefined && val !== null) {
        errors.push(`components.${key} must be a path string or array of paths.`);
      }
    }
  }

  if (obj.root !== undefined) {
    errors.push(
      'Top-level "root" execution block is disallowed in imported manifests; root scaffolds are handled separately.'
    );
  }

  let rootRequired = false;
  let minimumAndroidApi = 33;
  if (obj.requirements && typeof obj.requirements === 'object') {
    const req = obj.requirements as Record<string, unknown>;
    if (typeof req.rootRequired === 'boolean') {
      rootRequired = req.rootRequired;
      if (rootRequired) {
        errors.push(
          'Standard Theme Package import does not accept rootRequired: true manifests.'
        );
      }
    }
    if (typeof req.minimumAndroidApi === 'number') {
      minimumAndroidApi = req.minimumAndroidApi;
      if (
        !Number.isInteger(minimumAndroidApi) ||
        minimumAndroidApi < 26 ||
        minimumAndroidApi > 36
      ) {
        errors.push(
          `Incompatible requirement: minimumAndroidApi (${minimumAndroidApi}) must be an integer between 26 and 36.`
        );
      }
    } else {
      errors.push('requirements.minimumAndroidApi integer is required.');
    }
  } else {
    warnings.push(
      'No requirements block declared; defaulting compatibility minimum to Android API 33.'
    );
  }

  if (errors.length > 0) {
    return {
      valid: false,
      errors,
      warnings,
      referencedPaths,
      parsedSummary: null,
    };
  }

  return {
    valid: true,
    errors: [],
    warnings,
    referencedPaths: Array.from(new Set(referencedPaths)),
    parsedSummary: {
      id: String(obj.id),
      name: String(obj.name).trim(),
      version: String(obj.version),
      schemaVersion: THEME_PACKAGE_SCHEMA_VERSION,
      rootRequired,
      minimumAndroidApi,
      componentCount,
    },
  };
}

export async function validateThemePackageArchive(
  entries: ParsedZipEntry[],
  existingThemeIds: string[] = []
): Promise<PackageArchiveValidationResult> {
  const errors: string[] = [];
  const warnings: string[] = [];
  const entryMap = new Map<string, Uint8Array>();

  for (const entry of entries) {
    if (UNSAFE_PATH_RE.test(entry.path)) {
      errors.push(`Blocked unsafe archive entry path: "${entry.path}".`);
      continue;
    }
    if (EXECUTABLE_EXT_RE.test(entry.path)) {
      errors.push(
        `Blocked executable file inside theme package archive: "${entry.path}".`
      );
      continue;
    }
    if (entryMap.has(entry.path)) {
      errors.push(`Duplicate entry path inside archive: "${entry.path}".`);
      continue;
    }
    entryMap.set(entry.path, entry.bytes);
  }

  const manifestBytes = entryMap.get('manifest.json');
  if (!manifestBytes) {
    return {
      valid: false,
      errors: [...errors, 'Missing required manifest.json at archive root.'],
      warnings,
      manifestResult: null,
      presentAssetCount: entryMap.size,
      missingAssets: ['manifest.json'],
      verifiedSha256Count: 0,
      importedConfig: null,
    };
  }

  const manifestText = new TextDecoder().decode(manifestBytes);
  const manifestResult = validateThemeManifestJson(manifestText, existingThemeIds);
  errors.push(...manifestResult.errors);
  warnings.push(...manifestResult.warnings);

  const missingAssets: string[] = [];
  for (const refPath of manifestResult.referencedPaths) {
    const assetBytes = entryMap.get(refPath);
    if (!assetBytes) {
      missingAssets.push(refPath);
      errors.push(`Missing referenced asset in package: "${refPath}".`);
    } else if (assetBytes.byteLength === 0) {
      missingAssets.push(refPath);
      errors.push(`Referenced asset is empty (0 bytes): "${refPath}".`);
    }
  }

  let verifiedSha256Count = 0;
  let importedConfig: ThemeConfig | null = null;
  try {
    const parsedManifest = JSON.parse(manifestText) as Record<string, unknown>;
    const integrity = parsedManifest.integrity as
      | { assets?: Record<string, string> }
      | undefined;
    if (integrity && integrity.assets && typeof integrity.assets === 'object') {
      for (const [assetPath, expectedHash] of Object.entries(integrity.assets)) {
        const assetBytes = entryMap.get(assetPath);
        if (!assetBytes) {
          errors.push(
            `Integrity map references missing file "${assetPath}".`
          );
          continue;
        }
        const actualHash = await computeFileSha256Hex(assetBytes);
        if (actualHash !== expectedHash) {
          errors.push(
            `SHA-256 content hash mismatch for "${assetPath}". Package may be corrupted or modified.`
          );
        } else {
          verifiedSha256Count++;
        }
      }
    }

    if (
      parsedManifest.studioConfigSnapshot &&
      typeof parsedManifest.studioConfigSnapshot === 'object'
    ) {
      importedConfig = parsedManifest.studioConfigSnapshot as ThemeConfig;
    }
  } catch {
    // Manifest JSON syntax error already captured above
  }

  return {
    valid: errors.length === 0,
    errors,
    warnings,
    manifestResult,
    presentAssetCount: entryMap.size,
    missingAssets,
    verifiedSha256Count,
    importedConfig,
  };
}

export function validateFontBinaryHeader(
  fileName: string,
  headerBytes: Uint8Array,
  sizeBytes: number
): BinaryValidationResult {
  const cleanName = fileName.trim();
  const extMatch = /\.(ttf|otf|woff2)$/i.test(cleanName);
  if (!extMatch) {
    return {
      valid: false,
      formatLabel: null,
      error: 'Only .ttf, .otf, and .woff2 font binaries are accepted.',
    };
  }
  if (sizeBytes <= 0 || sizeBytes > 8 * 1024 * 1024) {
    return {
      valid: false,
      formatLabel: null,
      error: 'Font file size must be between 1 byte and 8 MB.',
    };
  }
  if (headerBytes.length < 4) {
    return {
      valid: false,
      formatLabel: null,
      error: 'Font header is truncated or unreadable.',
    };
  }

  const b0 = headerBytes[0];
  const b1 = headerBytes[1];
  const b2 = headerBytes[2];
  const b3 = headerBytes[3];

  const isTtf =
    (b0 === 0x00 && b1 === 0x01 && b2 === 0x00 && b3 === 0x00) ||
    (b0 === 0x74 && b1 === 0x72 && b2 === 0x75 && b3 === 0x65);
  const isOtf = b0 === 0x4f && b1 === 0x54 && b2 === 0x54 && b3 === 0x4f;
  const isWoff2 = b0 === 0x77 && b1 === 0x4f && b2 === 0x46 && b3 === 0x32;

  if (isTtf) {
    return { valid: true, formatLabel: 'TrueType Font (TTF)', error: null };
  }
  if (isOtf) {
    return { valid: true, formatLabel: 'OpenType Font (OTF)', error: null };
  }
  if (isWoff2) {
    return { valid: true, formatLabel: 'Web Open Font 2 (WOFF2)', error: null };
  }

  return {
    valid: false,
    formatLabel: null,
    error:
      'File signature failed binary font header verification (expected TTF, OTF, or WOFF2 magic bytes).',
  };
}

export function validateWallpaperUpload(
  fileName: string,
  mimeType: string,
  sizeBytes: number
): { valid: boolean; sanitizedName: string; error: string | null } {
  const allowedMimes = ['image/png', 'image/jpeg', 'image/webp'];
  if (!allowedMimes.includes(mimeType)) {
    return {
      valid: false,
      sanitizedName: '',
      error: 'Only PNG, JPEG, and WebP images are permitted.',
    };
  }
  if (sizeBytes <= 0 || sizeBytes > 5 * 1024 * 1024) {
    return {
      valid: false,
      sanitizedName: '',
      error: 'Wallpaper image must be under 5 MB.',
    };
  }
  const sanitized = fileName.replace(/[^a-zA-Z0-9._-]/g, '_').slice(0, 64);
  return {
    valid: true,
    sanitizedName: sanitized || 'custom_wallpaper.webp',
    error: null,
  };
}

export async function computeSha256TextHex(input: string): Promise<string> {
  const bytes = new TextEncoder().encode(input);
  return computeFileSha256Hex(bytes);
}

export async function createWorkspaceSnapshot(
  config: ThemeConfig,
  label: string
): Promise<BackupSnapshot> {
  const cloned = JSON.parse(JSON.stringify(config)) as ThemeConfig;
  const serialized = JSON.stringify(cloned);
  const checksum = await computeSha256TextHex(serialized);
  return {
    id: `snap-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
    label: label.trim() || `${config.name} Snapshot`,
    createdAt: new Date().toISOString().replace('T', ' ').slice(0, 19),
    storageScope: 'browser-workspace',
    targetOem: config.root.targetOem,
    operatingMode: config.root.operatingMode,
    hashAlgorithm: 'SHA-256',
    isSigned: false,
    checksum,
    config: cloned,
  };
}

export async function verifyWorkspaceSnapshotIntegrity(
  snapshot: BackupSnapshot
): Promise<boolean> {
  if (!snapshot || !snapshot.config || !snapshot.checksum) return false;
  if (!/^[0-9a-f]{64}$/i.test(snapshot.checksum)) return false;
  const recomputed = await computeSha256TextHex(
    JSON.stringify(snapshot.config)
  );
  return recomputed === snapshot.checksum;
}
