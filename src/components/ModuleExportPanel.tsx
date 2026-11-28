import React, { useState } from 'react';
import {
  AlertTriangle,
  Check,
  Copy,
  Download,
  FileArchive,
  FileCode2,
  Plus,
  ShieldAlert,
  ShieldCheck,
  Trash2,
} from 'lucide-react';
import {
  buildStandardThemePackageWithHashes,
  buildZipBytes,
  generateRootDevScaffoldFiles,
  generateStandardThemePackageFiles,
  ModuleFile,
  PackageExportAssets,
  parseZipBytes,
  SavedPreset,
  ThemeConfig,
  validatePresetName,
  WALLPAPERS,
} from '../engine/themeEngine';
import {
  PackageArchiveValidationResult,
  validateThemePackageArchive,
} from '../engine/securityEngine';

interface ModuleExportPanelProps {
  config: ThemeConfig;
  presets: SavedPreset[];
  existingPackageIds: string[];
  exportAssets?: PackageExportAssets;
  onLoadPreset: (preset: SavedPreset) => void;
  onSavePreset: (name: string) => void;
  onDeletePreset: (id: string) => void;
  onImportThemeConfig: (imported: ThemeConfig, packageName: string) => void;
  onRecordExport?: (filename: string) => void;
  onRecordRejectedImport?: (reason: string) => void;
  onCreateBackup?: () => void;
}

async function fetchImageBytesSafe(
  url: string | undefined
): Promise<{ bytes: Uint8Array; ext: 'jpg' | 'png' | 'webp' } | null> {
  if (!url) return null;
  try {
    const res = await fetch(url);
    if (!res.ok) return null;
    const contentType = res.headers.get('content-type') || '';
    const buf = await res.arrayBuffer();
    const bytes = new Uint8Array(buf);
    if (bytes.byteLength === 0) return null;
    const ext = contentType.includes('png')
      ? 'png'
      : contentType.includes('webp')
      ? 'webp'
      : 'jpg';
    return { bytes, ext };
  } catch {
    return null;
  }
}

export const ModuleExportPanel: React.FC<ModuleExportPanelProps> = ({
  config,
  presets,
  existingPackageIds,
  exportAssets,
  onLoadPreset,
  onSavePreset,
  onDeletePreset,
  onImportThemeConfig,
  onRecordExport,
  onRecordRejectedImport,
  onCreateBackup,
}) => {
  const [exportTrack, setExportTrack] = useState<'standard' | 'root-scaffold'>(
    config.root.operatingMode === 'root' ? 'root-scaffold' : 'standard'
  );
  const standardFiles = generateStandardThemePackageFiles(config, exportAssets);
  const scaffoldFiles = generateRootDevScaffoldFiles(config, exportAssets);
  const files: ModuleFile[] =
    exportTrack === 'standard' ? standardFiles : scaffoldFiles;

  const [selectedPath, setSelectedPath] = useState<string>(files[0].path);
  const [copiedPath, setCopiedPath] = useState<string | null>(null);
  const [presetInput, setPresetInput] = useState('');
  const [presetError, setPresetError] = useState<string | null>(null);
  const [downloadNotice, setDownloadNotice] = useState<string | null>(null);
  const [importStatus, setImportStatus] =
    useState<PackageArchiveValidationResult | null>(null);

  const activeFile = files.find((f) => f.path === selectedPath) ?? files[0];

  const handleDownloadPackage = async () => {
    const slug =
      config.name
        .toLowerCase()
        .replace(/[^a-z0-9]+/g, '_')
        .replace(/^_|_$/g, '') || 'lamina_theme';

    let finalFiles: ModuleFile[] = files;
    let filename = `lamina_${slug}_root_dev_scaffold.zip`;

    if (exportTrack === 'standard') {
      const resolvedAssets: PackageExportAssets = { ...(exportAssets ?? {}) };
      if (!config.customGradient.enabled) {
        if (config.importedWallpaperUrl && !resolvedAssets.homeWallpaperBytes) {
          const imported = await fetchImageBytesSafe(config.importedWallpaperUrl);
          if (imported) {
            resolvedAssets.homeWallpaperBytes = imported.bytes;
            resolvedAssets.homeWallpaperExt = imported.ext;
            resolvedAssets.lockWallpaperBytes = imported.bytes;
            resolvedAssets.lockWallpaperExt = imported.ext;
          }
        } else {
          const homeWp = WALLPAPERS.find((w) => w.id === config.wallpaperId);
          const lockWp = WALLPAPERS.find((w) => w.id === config.lockWallpaperId);
          if (homeWp?.kind === 'image' && homeWp.url && !resolvedAssets.homeWallpaperBytes) {
            const img = await fetchImageBytesSafe(homeWp.url);
            if (img) {
              resolvedAssets.homeWallpaperBytes = img.bytes;
              resolvedAssets.homeWallpaperExt = img.ext;
            }
          }
          if (lockWp?.kind === 'image' && lockWp.url && !resolvedAssets.lockWallpaperBytes) {
            const img = await fetchImageBytesSafe(lockWp.url);
            if (img) {
              resolvedAssets.lockWallpaperBytes = img.bytes;
              resolvedAssets.lockWallpaperExt = img.ext;
            }
          }
        }
      }
      finalFiles = await buildStandardThemePackageWithHashes(
        config,
        resolvedAssets
      );
      filename = `lamina_${slug}_standard_v2.zip`;
    }

    const zipBytes = buildZipBytes(finalFiles);
    const buffer = new ArrayBuffer(zipBytes.byteLength);
    new Uint8Array(buffer).set(zipBytes);
    const blob = new Blob([buffer], { type: 'application/zip' });
    const url = URL.createObjectURL(blob);

    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);

    onRecordExport?.(filename);
    setDownloadNotice(
      `Exported ${filename} (${finalFiles.length} files, ${zipBytes.byteLength} bytes)`
    );
    window.setTimeout(() => setDownloadNotice(null), 5000);
  };

  const handleImportZip = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;

    try {
      const bytes = new Uint8Array(await file.arrayBuffer());
      const entries = parseZipBytes(bytes);
      const report = await validateThemePackageArchive(
        entries,
        existingPackageIds
      );
      setImportStatus(report);

      if (report.valid && report.importedConfig) {
        onImportThemeConfig(
          report.importedConfig,
          report.manifestResult?.parsedSummary?.name ?? file.name
        );
      } else {
        onRecordRejectedImport?.(
          `Rejected package "${file.name}": ${report.errors[0] ?? 'Invalid archive'}`
        );
      }
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Unable to read ZIP.';
      setImportStatus({
        valid: false,
        errors: [msg],
        warnings: [],
        manifestResult: null,
        presentAssetCount: 0,
        missingAssets: [],
        verifiedSha256Count: 0,
        importedConfig: null,
      });
      onRecordRejectedImport?.(`Rejected package "${file.name}": ${msg}`);
    }
  };

  const handleCopyFile = async () => {
    try {
      await navigator.clipboard.writeText(activeFile.content);
      setCopiedPath(activeFile.path);
      window.setTimeout(() => setCopiedPath(null), 2000);
    } catch {
      // Clipboard fallback ignored if blocked in headless environment
    }
  };

  const handleSaveSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const validation = validatePresetName(
      presetInput,
      presets.map((p) => p.name)
    );
    if (!validation.valid) {
      setPresetError(validation.error);
      return;
    }
    setPresetError(null);
    onSavePreset(presetInput.trim());
    setPresetInput('');
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">
            Theme Package &amp; Scaffold Export
          </h2>
          <p className="text-sm text-slate-600 mt-1">
            Export complete Standard Theme Packages for Lamina Android, or
            inspect uncompiled Root Development Scaffolds.
          </p>
        </div>

        <button
          type="button"
          onClick={() => void handleDownloadPackage()}
          className="inline-flex items-center gap-2 px-4 py-2 text-xs font-medium text-white bg-[#007AFF] rounded-lg hover:bg-[#0066D6] transition-colors whitespace-nowrap shrink-0 cursor-pointer"
        >
          <Download className="w-3.5 h-3.5" />
          {exportTrack === 'standard'
            ? 'Export Standard (.zip)'
            : 'Export Dev Scaffold (.zip)'}
        </button>
      </div>

      {/* Export Track Switcher */}
      <div
        className="grid grid-cols-2 gap-1 p-1 bg-slate-100 rounded-lg"
        role="tablist"
        aria-label="Export package format"
      >
        <button
          type="button"
          role="tab"
          aria-selected={exportTrack === 'standard'}
          onClick={() => {
            setExportTrack('standard');
            setSelectedPath(standardFiles[0].path);
          }}
          className={`min-w-0 px-2.5 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap truncate cursor-pointer ${
            exportTrack === 'standard'
              ? 'bg-white text-slate-900 shadow-xs'
              : 'text-slate-600 hover:text-slate-900'
          }`}
        >
          Standard Package
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={exportTrack === 'root-scaffold'}
          onClick={() => {
            setExportTrack('root-scaffold');
            setSelectedPath(scaffoldFiles[0].path);
          }}
          className={`min-w-0 px-2.5 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap truncate cursor-pointer ${
            exportTrack === 'root-scaffold'
              ? 'bg-white text-slate-900 shadow-xs'
              : 'text-slate-600 hover:text-slate-900'
          }`}
        >
          Root Dev Scaffold
        </button>
      </div>

      {/* Status Notice */}
      {exportTrack === 'standard' ? (
        <div className="p-3.5 rounded-xl border border-emerald-200 bg-emerald-50/70 flex flex-col items-start gap-3">
          <div className="flex items-start gap-2.5 text-xs text-emerald-950">
            <ShieldCheck className="w-4 h-4 text-emerald-700 shrink-0 mt-0.5" />
            <span>
              <strong>Complete Standard Package (Schema v2):</strong> Includes{' '}
              {files.length} verified files — manifest, launcher/surface/font/motion
              JSON configs, wallpapers, 12 SVG icons, and unsigned SHA-256
              content hashes.
            </span>
          </div>
          {onCreateBackup && (
            <button
              type="button"
              onClick={onCreateBackup}
              className="px-3 py-1.5 text-xs font-medium text-slate-700 bg-white border border-slate-200 rounded-lg hover:bg-slate-100 transition-colors whitespace-nowrap cursor-pointer"
            >
              Save Workspace Snapshot
            </button>
          )}
        </div>
      ) : (
        <div className="p-3.5 rounded-xl border border-amber-200 bg-amber-50 flex items-start gap-2.5 text-xs text-amber-950">
          <AlertTriangle className="w-4 h-4 text-amber-700 shrink-0 mt-0.5" />
          <span>
            <strong>Development Scaffold Only (Not Ready to Flash):</strong>{' '}
            This is not a production Magisk, KernelSU, or APatch module. RRO
            overlays are uncompiled source XML, incomplete RROs are not
            enabled, and SELinux/AVB remain untouched. See{' '}
            <code className="font-mono">README_SCAFFOLD.md</code>.
          </span>
        </div>
      )}

      {downloadNotice && (
        <div
          role="status"
          className="px-3.5 py-2.5 rounded-lg border border-emerald-200 bg-emerald-50 text-xs font-medium text-emerald-800 flex items-center gap-2"
        >
          <Check className="w-4 h-4 shrink-0" />
          <span>{downloadNotice}</span>
        </div>
      )}

      {/* Package File Browser + Source Viewer */}
      <div className="border border-slate-200 rounded-xl overflow-hidden bg-white">
        <div
          className="border-b border-slate-200 bg-slate-50/70 p-2.5 flex flex-wrap gap-1.5 max-h-[116px] overflow-y-auto"
          role="tablist"
          aria-label="Package files"
        >
          {files.map((file) => {
            const active = file.path === activeFile.path;
            return (
              <button
                key={file.path}
                type="button"
                role="tab"
                aria-selected={active}
                onClick={() => setSelectedPath(file.path)}
                className={`px-2.5 py-1 rounded-lg text-[11px] inline-flex items-center gap-1.5 transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                  active
                    ? 'bg-white text-slate-900 font-medium shadow-xs border border-slate-200'
                    : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900 border border-transparent'
                }`}
              >
                <FileCode2 className="w-3 h-3 shrink-0 text-slate-400" />
                <span className="font-mono">{file.path}</span>
              </button>
            );
          })}
        </div>

        <div className="flex flex-col min-w-0">
          <div className="flex items-center justify-between gap-2 px-4 py-2.5 border-b border-slate-200 bg-white">
            <div className="min-w-0">
              <div className="font-mono text-xs font-medium text-slate-900 truncate">
                {activeFile.path}
              </div>
              <div className="text-[11px] text-slate-500 truncate">
                {activeFile.summary}
              </div>
            </div>
            <button
              type="button"
              onClick={handleCopyFile}
              className="inline-flex items-center gap-1.5 px-2.5 py-1 text-xs font-medium text-slate-700 bg-slate-100 rounded-md hover:bg-slate-200 transition-colors whitespace-nowrap shrink-0 cursor-pointer"
            >
              {copiedPath === activeFile.path ? (
                <>
                  <Check className="w-3.5 h-3.5 text-emerald-600" />
                  Copied
                </>
              ) : (
                <>
                  <Copy className="w-3.5 h-3.5" />
                  Copy
                </>
              )}
            </button>
          </div>
          <pre className="p-4 text-xs font-mono text-slate-800 bg-slate-50/40 overflow-x-auto leading-relaxed max-h-[260px]">
            <code>{activeFile.content}</code>
          </pre>
        </div>
      </div>

      {/* Saved Profiles & Package Import */}
      <div className="pt-4 border-t border-slate-200 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h3 className="text-sm font-semibold text-slate-900">
              Saved Theme Profiles &amp; Package Import
            </h3>
            <p className="text-xs text-slate-500 mt-0.5">
              Save workspace profiles locally or import a validated Standard
              Theme Package (.zip).
            </p>
          </div>

          <label className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-slate-800 bg-white border border-slate-200 rounded-lg hover:bg-slate-50 transition-colors whitespace-nowrap shrink-0 cursor-pointer">
            <FileArchive className="w-3.5 h-3.5" />
            <span>Import Package (.zip)</span>
            <input
              type="file"
              accept=".zip,application/zip"
              onChange={handleImportZip}
              className="sr-only"
            />
          </label>
        </div>

        {importStatus && (
          <div
            role="status"
            className={`p-3 rounded-xl border text-xs space-y-1 ${
              importStatus.valid
                ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
                : 'border-rose-200 bg-rose-50 text-rose-900'
            }`}
          >
            <div className="font-semibold flex items-center gap-1.5">
              {importStatus.valid ? (
                <>
                  <ShieldCheck className="w-4 h-4 text-emerald-700" />
                  <span>
                    Imported &ldquo;{importStatus.manifestResult?.parsedSummary?.name}&rdquo; (
                    {importStatus.verifiedSha256Count} SHA-256 hashes verified)
                  </span>
                </>
              ) : (
                <>
                  <ShieldAlert className="w-4 h-4 text-rose-700" />
                  <span>Import Rejected</span>
                </>
              )}
            </div>
            {importStatus.errors.length > 0 && (
              <ul className="list-disc pl-4 space-y-0.5">
                {importStatus.errors.map((err, i) => (
                  <li key={i}>{err}</li>
                ))}
              </ul>
            )}
          </div>
        )}

        <form onSubmit={handleSaveSubmit} className="flex flex-col sm:flex-row gap-2">
          <div className="flex-1">
            <label htmlFor="new-preset-name" className="sr-only">
              Preset name
            </label>
            <input
              id="new-preset-name"
              type="text"
              value={presetInput}
              onChange={(e) => {
                setPresetInput(e.target.value);
                if (presetError) setPresetError(null);
              }}
              placeholder="Name this configuration (e.g. Titanium Sequoia)"
              className="w-full px-3 py-2 text-xs bg-white border border-slate-200 rounded-lg text-slate-900 placeholder:text-slate-400 focus:outline-none focus:border-[#007AFF]"
            />
          </div>
          <button
            type="submit"
            className="inline-flex items-center justify-center gap-1.5 px-4 py-2 text-xs font-medium text-white bg-slate-900 rounded-lg hover:bg-slate-800 transition-colors whitespace-nowrap shrink-0 cursor-pointer"
          >
            <Plus className="w-3.5 h-3.5" />
            Save Profile
          </button>
        </form>

        {presetError && (
          <p role="alert" className="text-xs text-rose-600 font-medium">
            {presetError}
          </p>
        )}

        <div className="divide-y divide-slate-200 border border-slate-200 rounded-xl bg-white overflow-hidden max-h-[300px] overflow-y-auto">
          {presets.map((preset) => {
            const isCurrent = preset.config.id === config.id;
            const isCustom = !preset.isBuiltIn && !preset.id.startsWith('preset-');
            return (
              <div
                key={preset.id}
                className="px-4 py-3 flex items-center justify-between gap-3"
              >
                <div className="min-w-0">
                  <div className="text-sm font-medium text-slate-900 truncate">
                    {preset.name}
                  </div>
                  <div className="flex flex-wrap items-center gap-1.5 text-xs text-slate-500 mt-0.5">
                    <span>{preset.category}</span>
                    <span aria-hidden="true">·</span>
                    <span>
                      {preset.config.appearance === 'dark' ? 'Dark' : 'Light'}
                    </span>
                    <span aria-hidden="true">·</span>
                    <span className="tabular-nums">{preset.updatedAt}</span>
                  </div>
                </div>
                <div className="flex items-center gap-2 shrink-0">
                  <button
                    type="button"
                    onClick={() => onLoadPreset(preset)}
                    className={`px-3 py-1.5 text-xs font-medium rounded-lg border transition-colors whitespace-nowrap cursor-pointer ${
                      isCurrent
                        ? 'border-[#007AFF] text-[#007AFF] bg-[#007AFF]/5'
                        : 'border-slate-200 text-slate-700 bg-white hover:bg-slate-50'
                    }`}
                  >
                    {isCurrent ? 'Active' : 'Apply'}
                  </button>
                  {isCustom && (
                    <button
                      type="button"
                      onClick={() => onDeletePreset(preset.id)}
                      aria-label={`Delete preset ${preset.name}`}
                      className="p-1.5 text-slate-400 hover:text-rose-600 rounded-lg hover:bg-rose-50 transition-colors cursor-pointer"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
};
