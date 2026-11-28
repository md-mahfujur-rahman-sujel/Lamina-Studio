import React, { useEffect, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  FileArchive,
  Info,
  RotateCcw,
  Search,
  Shield,
  ShieldAlert,
  ShieldCheck,
} from 'lucide-react';
import {
  filterRootHooks,
  generateThemeManifestJson,
  OperatingMode,
  parseZipBytes,
  ROOT_CAPABILITY_HOOKS,
  RootBackend,
  RootBypassConfig,
  ThemeConfig,
} from '../engine/themeEngine';
import {
  AuditLogEntry,
  BackupSnapshot,
  CompatibilityStatus,
  evaluateThemeCompatibilityReport,
  ManifestValidationResult,
  OEM_PROFILES,
  PackageArchiveValidationResult,
  STATUS_LABELS,
  validateThemeManifestJson,
  validateThemePackageArchive,
  VERIFICATION_TIER_LABELS,
  VerificationTier,
  verifyWorkspaceSnapshotIntegrity,
} from '../engine/securityEngine';

interface SecurityCompatibilityPanelProps {
  config: ThemeConfig;
  existingPackageIds: string[];
  backups: BackupSnapshot[];
  auditLogs: AuditLogEntry[];
  onRootConfigChange: (next: RootBypassConfig) => void;
  onCreateBackup: (label: string) => void | Promise<void>;
  onRestoreBackup: (snapshot: BackupSnapshot) => void;
  onDeleteBackup: (id: string) => void;
  onClearLogs: () => void;
  onImportThemeConfig: (imported: ThemeConfig, packageName: string) => void;
  onRecordAudit: (
    action: AuditLogEntry['action'],
    summary: string,
    status: AuditLogEntry['status']
  ) => void;
}

const BACKENDS: Array<{ id: RootBackend; label: string }> = [
  { id: 'magisk', label: 'Magisk Zygisk' },
  { id: 'kernelsu', label: 'KernelSU' },
  { id: 'apatch', label: 'APatch' },
];

const STATUS_STYLE: Record<CompatibilityStatus, string> = {
  supported: 'text-emerald-700',
  partial: 'text-amber-700',
  'requires-permission': 'text-sky-700',
  'requires-root': 'text-amber-700',
  'device-specific': 'text-amber-700',
  unverified: 'text-slate-600',
  unknown: 'text-slate-600',
  unsupported: 'text-rose-700',
};

const TIER_STYLE: Record<VerificationTier, string> = {
  simulated: 'text-slate-600',
  declared: 'text-sky-700',
  validated: 'text-emerald-700',
  'device-tested': 'text-emerald-800',
  unverified: 'text-amber-700',
};

export const SecurityCompatibilityPanel: React.FC<
  SecurityCompatibilityPanelProps
> = ({
  config,
  existingPackageIds,
  backups,
  auditLogs,
  onRootConfigChange,
  onCreateBackup,
  onRestoreBackup,
  onDeleteBackup,
  onClearLogs,
  onImportThemeConfig,
  onRecordAudit,
}) => {
  const [activeTab, setActiveTab] = useState<
    'compatibility' | 'root' | 'validator' | 'backups'
  >('compatibility');
  const [hookQuery, setHookQuery] = useState('');
  const [manifestDraft, setManifestDraft] = useState(() =>
    generateThemeManifestJson(config)
  );
  const [manifestReport, setManifestReport] =
    useState<ManifestValidationResult | null>(null);
  const [archiveReport, setArchiveReport] =
    useState<PackageArchiveValidationResult | null>(null);
  const [backupLabel, setBackupLabel] = useState('');
  const [integrityMap, setIntegrityMap] = useState<Record<string, boolean>>({});

  useEffect(() => {
    let cancelled = false;
    async function checkAll() {
      const results: Record<string, boolean> = {};
      for (const snap of backups) {
        results[snap.id] = await verifyWorkspaceSnapshotIntegrity(snap);
      }
      if (!cancelled) {
        setIntegrityMap(results);
      }
    }
    void checkAll();
    return () => {
      cancelled = true;
    };
  }, [backups]);

  const root = config.root;
  const oemMeta =
    OEM_PROFILES.find((o) => o.id === root.targetOem) ?? OEM_PROFILES[0];
  const compatibilityReport = evaluateThemeCompatibilityReport(
    config,
    root.targetOem,
    root.operatingMode
  );
  const filteredHooks = filterRootHooks(
    ROOT_CAPABILITY_HOOKS,
    hookQuery,
    root.targetOem
  );

  const handleModeSwitch = (mode: OperatingMode) => {
    const nextHooks =
      mode === 'standard'
        ? ['launcher-home-preview']
        : root.enabledHooks.length > 0
        ? root.enabledHooks
        : ['launcher-home-preview', 'systemless-fonts-mount'];
    onRootConfigChange({
      ...root,
      operatingMode: mode,
      enabledHooks: nextHooks,
    });
    onRecordAudit(
      'mode_changed',
      `Switched package authoring mode to ${
        mode === 'root' ? 'Root Development Mode' : 'Standard Theme Mode'
      }.`,
      'ok'
    );
  };

  const toggleHook = (hookId: string, requiresRoot: boolean) => {
    if (requiresRoot && root.operatingMode !== 'root') {
      return;
    }
    const exists = root.enabledHooks.includes(hookId);
    const nextHooks = exists
      ? root.enabledHooks.filter((id) => id !== hookId)
      : [...root.enabledHooks, hookId];
    onRootConfigChange({ ...root, enabledHooks: nextHooks });
  };

  const handleValidateManifest = () => {
    setArchiveReport(null);
    const res = validateThemeManifestJson(manifestDraft, existingPackageIds);
    setManifestReport(res);
    onRecordAudit(
      res.valid ? 'manifest_validated' : 'manifest_rejected',
      res.valid
        ? `Manifest "${res.parsedSummary?.name}" passed schema v2 & path safety validation.`
        : `Manifest validation blocked ${res.errors.length} unsafe or invalid field(s).`,
      res.valid ? 'ok' : 'blocked'
    );
  };

  const handleArchiveFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;

    setManifestReport(null);
    try {
      const bytes = new Uint8Array(await file.arrayBuffer());
      const entries = parseZipBytes(bytes);
      const report = await validateThemePackageArchive(
        entries,
        existingPackageIds
      );
      setArchiveReport(report);

      if (report.valid && report.importedConfig) {
        onImportThemeConfig(
          report.importedConfig,
          report.manifestResult?.parsedSummary?.name ?? file.name
        );
      } else {
        onRecordAudit(
          'package_rejected',
          `Rejected package archive "${file.name}": ${
            report.errors[0] ?? 'Validation failed'
          }`,
          'blocked'
        );
      }
    } catch (err) {
      const msg =
        err instanceof Error ? err.message : 'Unable to parse ZIP archive.';
      setArchiveReport({
        valid: false,
        errors: [msg],
        warnings: [],
        manifestResult: null,
        presentAssetCount: 0,
        missingAssets: [],
        verifiedSha256Count: 0,
        importedConfig: null,
      });
      onRecordAudit('package_rejected', `Rejected "${file.name}": ${msg}`, 'blocked');
    }
  };

  const loadUnsafeTestPayload = () => {
    const unsafeSample = JSON.stringify(
      {
        schemaVersion: 99,
        id: 'org.untrusted.sample',
        name: 'Untrusted Script Sample',
        version: '1.0.0',
        components: {
          fonts: ['../../system/etc/hosts'],
          installer: 'scripts/patch.sh',
        },
        requirements: {
          rootRequired: true,
          minimumAndroidApi: 99,
        },
        root: {
          autoExecute: true,
        },
      },
      null,
      2
    );
    setArchiveReport(null);
    setManifestDraft(unsafeSample);
    setManifestReport(null);
  };

  const handleCreateBackup = (e: React.FormEvent) => {
    e.preventDefault();
    void onCreateBackup(backupLabel.trim() || `${config.name} Snapshot`);
    setBackupLabel('');
  };

  return (
    <div className="space-y-5">
      <div>
        <h2 className="text-lg font-semibold text-slate-900">
          Security, Compatibility &amp; Workspace Snapshots
        </h2>
        <p className="text-sm text-slate-600 mt-1">
          Simulated &amp; declared Android compatibility checks, package schema
          v2 enforcement, and SHA-256 browser snapshots.
        </p>
      </div>

      {/* Authoring Mode Switch */}
      <div className="p-3.5 rounded-xl border border-slate-200 bg-slate-50 space-y-2.5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <div className="text-xs font-semibold text-slate-900">
              Package Authoring Scope
            </div>
            <div className="text-[11px] text-slate-600">
              {root.operatingMode === 'standard'
                ? 'Standard Theme Package: complete launcher, wallpaper, icon, font & motion assets.'
                : 'Root Development Mode: exports uncompiled overlay scaffold (requires Android SDK aapt2).'}
            </div>
          </div>

          <div
            className="inline-flex items-center gap-1 p-1 bg-white border border-slate-200 rounded-lg"
            role="group"
            aria-label="Package Authoring Scope"
          >
            <button
              type="button"
              onClick={() => handleModeSwitch('standard')}
              className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap cursor-pointer ${
                root.operatingMode === 'standard'
                  ? 'bg-slate-900 text-white'
                  : 'text-slate-600 hover:text-slate-900'
              }`}
            >
              Standard Package
            </button>
            <button
              type="button"
              onClick={() => handleModeSwitch('root')}
              className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap cursor-pointer ${
                root.operatingMode === 'root'
                  ? 'bg-[#007AFF] text-white'
                  : 'text-slate-600 hover:text-slate-900'
              }`}
            >
              Root Dev Scaffold
            </button>
          </div>
        </div>
      </div>

      {/* Section Tabs */}
      <div
        className="grid grid-cols-2 sm:grid-cols-4 gap-1 p-1 bg-slate-100 rounded-lg"
        role="tablist"
        aria-label="Security and compatibility sections"
      >
        {(
          [
            { id: 'compatibility', label: 'OEM Matrix' },
            { id: 'root', label: 'Hooks' },
            { id: 'validator', label: 'Validate' },
            { id: 'backups', label: 'Snapshots' },
          ] as const
        ).map((tab) => (
          <button
            key={tab.id}
            type="button"
            role="tab"
            aria-selected={activeTab === tab.id}
            onClick={() => setActiveTab(tab.id)}
            className={`min-w-0 px-2 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap cursor-pointer ${
              activeTab === tab.id
                ? 'bg-white text-slate-900 shadow-xs'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {activeTab === 'compatibility' && (
        <div className="space-y-4">
          <div className="p-3 rounded-xl border border-sky-200 bg-sky-50/70 text-xs text-sky-900 flex items-start gap-2">
            <Info className="w-4 h-4 shrink-0 mt-0.5 text-sky-700" />
            <span>
              <strong>Simulated &amp; Declared Metadata Only:</strong>{' '}
              {compatibilityReport.verificationNote}
            </span>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label
                htmlFor="target-oem-select"
                className="block text-xs font-medium text-slate-700 mb-1.5"
              >
                Declared Target Profile (Manual — Not a Device Scan)
              </label>
              <select
                id="target-oem-select"
                value={root.targetOem}
                onChange={(e) => {
                  const nextOem = e.target.value as RootBypassConfig['targetOem'];
                  const profile = OEM_PROFILES.find((o) => o.id === nextOem);
                  onRootConfigChange({
                    ...root,
                    targetOem: nextOem,
                    declaredManufacturer:
                      profile?.manufacturer ?? root.declaredManufacturer,
                  });
                }}
                className="w-full px-3 py-2 text-xs bg-white border border-slate-200 rounded-lg text-slate-900 focus:outline-none focus:border-[#007AFF]"
              >
                {OEM_PROFILES.map((oem) => (
                  <option key={oem.id} value={oem.id}>
                    {oem.name} ({oem.uiName})
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label
                htmlFor="android-api-select"
                className="block text-xs font-medium text-slate-700 mb-1.5"
              >
                Declared Minimum Android API
              </label>
              <select
                id="android-api-select"
                value={root.androidApiLevel}
                onChange={(e) =>
                  onRootConfigChange({
                    ...root,
                    androidApiLevel: Number(e.target.value) as
                      | 33
                      | 34
                      | 35
                      | 36,
                  })
                }
                className="w-full px-3 py-2 text-xs bg-white border border-slate-200 rounded-lg text-slate-900 focus:outline-none focus:border-[#007AFF]"
              >
                <option value={33}>Android 13 (API 33)</option>
                <option value={34}>Android 14 (API 34)</option>
                <option value={35}>Android 15 (API 35)</option>
                <option value={36}>Android 16 (API 36)</option>
              </select>
            </div>

            <div>
              <label
                htmlFor="declared-model-input"
                className="block text-xs font-medium text-slate-700 mb-1.5"
              >
                Declared Device Model
              </label>
              <input
                id="declared-model-input"
                type="text"
                value={root.declaredModel}
                onChange={(e) =>
                  onRootConfigChange({
                    ...root,
                    declaredModel: e.target.value,
                  })
                }
                placeholder="e.g. Pixel 9 Pro or Generic"
                className="w-full px-3 py-2 text-xs bg-white border border-slate-200 rounded-lg text-slate-900 focus:outline-none focus:border-[#007AFF]"
              />
            </div>

            <div>
              <label
                htmlFor="declared-fingerprint-input"
                className="block text-xs font-medium text-slate-700 mb-1.5"
              >
                Firmware Build Fingerprint
              </label>
              <input
                id="declared-fingerprint-input"
                type="text"
                value={root.firmwareFingerprint}
                onChange={(e) =>
                  onRootConfigChange({
                    ...root,
                    firmwareFingerprint: e.target.value,
                  })
                }
                placeholder="Unverified / Not Scanned"
                className="w-full px-3 py-2 text-xs bg-white border border-slate-200 rounded-lg text-slate-900 focus:outline-none focus:border-[#007AFF]"
              />
            </div>
          </div>

          <div className="p-3 rounded-xl border border-slate-200 bg-slate-50 text-xs text-slate-600">
            <span className="font-semibold text-slate-900">
              {oemMeta.name} Security Boundary:{' '}
            </span>
            {oemMeta.securityNotes}
          </div>

          {/* Feature-by-Feature Capability & Verification Tier Matrix */}
          <div className="divide-y divide-slate-200 border border-slate-200 rounded-xl bg-white overflow-hidden">
            {compatibilityReport.results.map((item) => (
              <div key={item.id} className="p-3.5 space-y-1">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-slate-900">
                    {item.component}
                  </span>
                  <div className="flex items-center gap-2 shrink-0">
                    <span
                      className={`text-[11px] font-medium whitespace-nowrap ${
                        TIER_STYLE[item.verificationTier]
                      }`}
                    >
                      {VERIFICATION_TIER_LABELS[item.verificationTier]}
                    </span>
                    <span className="text-slate-300" aria-hidden="true">
                      ·
                    </span>
                    <span
                      className={`text-[11px] font-semibold whitespace-nowrap ${
                        STATUS_STYLE[item.status]
                      }`}
                    >
                      {STATUS_LABELS[item.status]}
                    </span>
                  </div>
                </div>
                <div className="text-[11px] text-slate-500">
                  Scope: {item.scope} · Action: {item.requiredAction}
                </div>
                <p className="text-xs text-slate-600 leading-relaxed">
                  {item.explanation}
                </p>
              </div>
            ))}
          </div>
        </div>
      )}

      {activeTab === 'root' && (
        <div className="space-y-4">
          <div className="grid grid-cols-3 gap-2">
            {BACKENDS.map((b) => (
              <button
                key={b.id}
                type="button"
                onClick={() => onRootConfigChange({ ...root, backend: b.id })}
                className={`px-3 py-2 text-xs font-medium rounded-lg border transition-colors cursor-pointer ${
                  root.backend === b.id
                    ? 'border-[#007AFF] bg-[#007AFF]/5 text-slate-900'
                    : 'border-slate-200 bg-white text-slate-700 hover:border-slate-300'
                }`}
              >
                {b.label}
              </button>
            ))}
          </div>

          <div className="relative">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="search"
              value={hookQuery}
              onChange={(e) => setHookQuery(e.target.value)}
              placeholder="Filter scaffold capabilities..."
              aria-label="Filter scaffold capabilities"
              className="w-full pl-9 pr-3 py-2 text-xs bg-white border border-slate-200 rounded-lg text-slate-900 placeholder:text-slate-400 focus:outline-none focus:border-[#007AFF]"
            />
          </div>

          {root.operatingMode === 'standard' && (
            <div className="px-3.5 py-2.5 rounded-lg border border-amber-200 bg-amber-50 text-xs text-amber-900 flex items-start gap-2">
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
              <span>
                Standard Package mode is active. Root scaffold specifications
                are excluded unless you switch to Root Dev Scaffold mode above.
              </span>
            </div>
          )}

          <div className="divide-y divide-slate-200 border border-slate-200 rounded-xl bg-white overflow-hidden">
            {filteredHooks.map((hook) => {
              const enabled = root.enabledHooks.includes(hook.id);
              const lockedByMode =
                hook.requiresRoot && root.operatingMode !== 'root';
              return (
                <div
                  key={hook.id}
                  className="p-3.5 flex items-start justify-between gap-3"
                >
                  <div className="min-w-0">
                    <div className="text-xs font-semibold text-slate-900">
                      {hook.title}
                    </div>
                    <div className="flex flex-wrap items-center gap-2 text-[11px] text-slate-500 mt-0.5">
                      <span>{hook.layer}</span>
                      <span aria-hidden="true">·</span>
                      <span className="font-mono">{hook.targetPackage}</span>
                      <span aria-hidden="true">·</span>
                      <span>
                        {hook.requiresRoot ? 'Scaffold Spec (Requires Build)' : 'Standard API'}
                      </span>
                    </div>
                    <p className="text-xs text-slate-600 mt-1 leading-relaxed">
                      {hook.description} {hook.safetyNote}
                    </p>
                  </div>

                  <button
                    type="button"
                    role="switch"
                    aria-checked={enabled && !lockedByMode}
                    aria-label={`Toggle ${hook.title}`}
                    disabled={lockedByMode}
                    onClick={() => toggleHook(hook.id, hook.requiresRoot)}
                    className={`relative inline-flex h-6 w-11 shrink-0 rounded-full transition-colors mt-0.5 ${
                      lockedByMode
                        ? 'bg-slate-200 cursor-not-allowed opacity-60'
                        : enabled
                        ? 'bg-[#007AFF] cursor-pointer'
                        : 'bg-slate-300 cursor-pointer'
                    }`}
                  >
                    <span
                      className={`inline-block h-5 w-5 transform rounded-full bg-white shadow transition-transform mt-0.5 ${
                        enabled && !lockedByMode
                          ? 'translate-x-5.5'
                          : 'translate-x-0.5'
                      }`}
                    />
                  </button>
                </div>
              );
            })}
          </div>
        </div>
      )}

      {activeTab === 'validator' && (
        <div className="space-y-4">
          {/* Archive (.zip) Import & Validation */}
          <div className="p-3.5 rounded-xl border border-slate-200 bg-slate-50 flex flex-wrap items-center justify-between gap-3">
            <div>
              <div className="text-xs font-semibold text-slate-900">
                Validate &amp; Import Theme Package Archive (.zip)
              </div>
              <div className="text-[11px] text-slate-600 mt-0.5">
                Verifies schema v2, missing assets, duplicate IDs, and SHA-256
                content hashes before importing.
              </div>
            </div>
            <label className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-white bg-[#007AFF] rounded-lg hover:bg-[#0066D6] transition-colors whitespace-nowrap shrink-0 cursor-pointer">
              <FileArchive className="w-3.5 h-3.5" />
              <span>Import .zip Package</span>
              <input
                type="file"
                accept=".zip,application/zip"
                onChange={handleArchiveFile}
                className="sr-only"
              />
            </label>
          </div>

          {archiveReport && (
            <div
              role="status"
              className={`p-3.5 rounded-xl border text-xs space-y-1.5 ${
                archiveReport.valid
                  ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
                  : 'border-rose-200 bg-rose-50 text-rose-900'
              }`}
            >
              <div className="font-semibold flex items-center gap-1.5">
                {archiveReport.valid ? (
                  <>
                    <ShieldCheck className="w-4 h-4 text-emerald-700" />
                    <span>
                      Archive Validated &amp; Imported ({archiveReport.presentAssetCount}{' '}
                      files, {archiveReport.verifiedSha256Count} SHA-256 hashes verified)
                    </span>
                  </>
                ) : (
                  <>
                    <ShieldAlert className="w-4 h-4 text-rose-700" />
                    <span>Package Archive Rejected</span>
                  </>
                )}
              </div>
              {archiveReport.errors.length > 0 && (
                <ul className="list-disc pl-4 space-y-1">
                  {archiveReport.errors.map((err, i) => (
                    <li key={i}>{err}</li>
                  ))}
                </ul>
              )}
            </div>
          )}

          {/* Raw Manifest JSON Validator */}
          <div className="space-y-2.5 pt-2 border-t border-slate-200">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-xs font-medium text-slate-700">
                Manifest JSON Inspector (Schema v2)
              </span>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => {
                    setManifestDraft(generateThemeManifestJson(config));
                    setManifestReport(null);
                  }}
                  className="px-2.5 py-1 text-[11px] font-medium text-slate-700 bg-slate-100 rounded-md hover:bg-slate-200 cursor-pointer"
                >
                  Load Current
                </button>
                <button
                  type="button"
                  onClick={loadUnsafeTestPayload}
                  className="px-2.5 py-1 text-[11px] font-medium text-amber-800 bg-amber-50 border border-amber-200 rounded-md hover:bg-amber-100 cursor-pointer"
                >
                  Test Unsafe Payload
                </button>
              </div>
            </div>

            <textarea
              value={manifestDraft}
              onChange={(e) => setManifestDraft(e.target.value)}
              rows={9}
              aria-label="Theme manifest JSON input"
              className="w-full p-3 text-xs font-mono bg-slate-50 border border-slate-200 rounded-xl text-slate-800 focus:outline-none focus:border-[#007AFF]"
            />

            <button
              type="button"
              onClick={handleValidateManifest}
              className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-medium text-white bg-slate-900 rounded-lg hover:bg-slate-800 transition-colors cursor-pointer"
            >
              <Shield className="w-3.5 h-3.5" />
              <span>Validate Manifest</span>
            </button>

            {manifestReport && (
              <div
                role="status"
                className={`p-3.5 rounded-xl border text-xs space-y-2 ${
                  manifestReport.valid
                    ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
                    : 'border-rose-200 bg-rose-50 text-rose-900'
                }`}
              >
                <div className="font-semibold flex items-center gap-1.5">
                  {manifestReport.valid ? (
                    <>
                      <ShieldCheck className="w-4 h-4 text-emerald-700" />
                      <span>
                        Manifest Passed Schema v2 &amp; Path Safety Validation
                      </span>
                    </>
                  ) : (
                    <>
                      <ShieldAlert className="w-4 h-4 text-rose-700" />
                      <span>Manifest Rejected</span>
                    </>
                  )}
                </div>

                {manifestReport.parsedSummary && (
                  <div className="text-[11px] text-emerald-800">
                    {manifestReport.parsedSummary.name} ·{' '}
                    {manifestReport.parsedSummary.id} · v
                    {manifestReport.parsedSummary.version} ·{' '}
                    {manifestReport.parsedSummary.componentCount} resource paths
                    checked
                  </div>
                )}

                {manifestReport.errors.length > 0 && (
                  <ul className="list-disc pl-4 space-y-1">
                    {manifestReport.errors.map((err, i) => (
                      <li key={i}>{err}</li>
                    ))}
                  </ul>
                )}
              </div>
            )}
          </div>
        </div>
      )}

      {activeTab === 'backups' && (
        <div className="space-y-5">
          <div className="p-3 rounded-xl border border-slate-200 bg-slate-50 text-xs text-slate-600">
            <strong className="text-slate-900">
              Browser Workspace Snapshots (Not Android Device Backups):
            </strong>{' '}
            Stored locally in browser storage with unsigned SHA-256 content
            hashes to detect accidental payload modification.
          </div>

          <form onSubmit={handleCreateBackup} className="flex gap-2">
            <input
              type="text"
              value={backupLabel}
              onChange={(e) => setBackupLabel(e.target.value)}
              placeholder="Snapshot label (e.g. Before Glass Edit)"
              aria-label="Workspace snapshot label"
              className="flex-1 px-3 py-2 text-xs bg-white border border-slate-200 rounded-lg text-slate-900 placeholder:text-slate-400 focus:outline-none focus:border-[#007AFF]"
            />
            <button
              type="submit"
              className="px-3.5 py-2 text-xs font-medium text-white bg-[#007AFF] rounded-lg hover:bg-[#0066D6] whitespace-nowrap cursor-pointer"
            >
              Save Snapshot
            </button>
          </form>

          <div className="space-y-2">
            <div className="text-xs font-semibold text-slate-900">
              Browser Workspace Snapshots ({backups.length})
            </div>
            {backups.length === 0 ? (
              <div className="p-6 rounded-xl border border-slate-200 bg-slate-50 text-center text-xs text-slate-500">
                No workspace snapshots saved yet.
              </div>
            ) : (
              <div className="divide-y divide-slate-200 border border-slate-200 rounded-xl bg-white overflow-hidden">
                {backups.map((bkp) => {
                  const intact = integrityMap[bkp.id] ?? false;
                  return (
                    <div
                      key={bkp.id}
                      className="p-3.5 flex items-center justify-between gap-3"
                    >
                      <div className="min-w-0">
                        <div className="text-xs font-semibold text-slate-900 truncate flex items-center gap-1.5">
                          <CheckCircle2
                            className={`w-3.5 h-3.5 shrink-0 ${
                              intact ? 'text-emerald-600' : 'text-rose-600'
                            }`}
                          />
                          <span>{bkp.label}</span>
                        </div>
                        <div className="text-[11px] text-slate-500 font-mono tabular-nums mt-0.5 truncate">
                          {bkp.createdAt} · SHA-256:{bkp.checksum.slice(0, 12)}… ·{' '}
                          {intact
                            ? 'Integrity OK (Unsigned)'
                            : 'Integrity Mismatch'}
                        </div>
                      </div>
                      <div className="flex items-center gap-2 shrink-0">
                        <button
                          type="button"
                          disabled={!intact}
                          onClick={() => onRestoreBackup(bkp)}
                          className="inline-flex items-center gap-1 px-2.5 py-1.5 text-xs font-medium text-slate-700 bg-slate-100 rounded-md hover:bg-slate-200 disabled:opacity-50 cursor-pointer"
                        >
                          <RotateCcw className="w-3 h-3" />
                          Restore
                        </button>
                        <button
                          type="button"
                          onClick={() => onDeleteBackup(bkp.id)}
                          className="px-2 py-1.5 text-xs text-rose-600 hover:bg-rose-50 rounded-md cursor-pointer"
                        >
                          Delete
                        </button>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          <div className="space-y-2 pt-2 border-t border-slate-200">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-slate-900">
                Security &amp; Operation Audit Log ({auditLogs.length})
              </span>
              {auditLogs.length > 0 && (
                <button
                  type="button"
                  onClick={onClearLogs}
                  className="text-xs text-slate-500 hover:text-slate-900 cursor-pointer"
                >
                  Clear Logs
                </button>
              )}
            </div>

            {auditLogs.length === 0 ? (
              <div className="p-4 rounded-xl border border-slate-200 bg-slate-50 text-center text-xs text-slate-500">
                No operations logged in this session yet.
              </div>
            ) : (
              <div className="divide-y divide-slate-200 border border-slate-200 rounded-xl bg-white max-h-[200px] overflow-y-auto">
                {auditLogs.map((entry) => (
                  <div key={entry.id} className="px-3.5 py-2.5 text-xs">
                    <div className="flex items-center justify-between gap-2">
                      <span
                        className={`font-medium ${
                          entry.status === 'blocked'
                            ? 'text-rose-700'
                            : entry.status === 'warning'
                            ? 'text-amber-700'
                            : 'text-slate-900'
                        }`}
                      >
                        {entry.summary}
                      </span>
                      <span className="font-mono text-[10px] text-slate-400 tabular-nums shrink-0">
                        {entry.timestamp}
                      </span>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
