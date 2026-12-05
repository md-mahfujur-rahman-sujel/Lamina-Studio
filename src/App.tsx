import React, { useEffect, useMemo, useRef, useState } from 'react';
import { MotionConfig, motion } from 'motion/react';
import {
  Activity,
  Download,
  Layers,
  Library,
  LayoutGrid,
  Menu,
  Package,
  Palette,
  RotateCcw,
  Shield,
  Store,
  Type,
  UserCheck,
  X,
} from 'lucide-react';
import { CreatorAccountPanel } from './components/CreatorAccountPanel';
import { MarketplaceAdminPanel } from './components/MarketplaceAdminPanel';
import { DeviceSimulator } from './components/DeviceSimulator';
import { LibraryPanel } from './components/LibraryPanel';
import { MarketplacePanel } from './components/MarketplacePanel';
import { ModuleExportPanel } from './components/ModuleExportPanel';
import { MotionPhysicsPanel } from './components/MotionPhysicsPanel';
import { OverviewPresetPanel } from './components/OverviewPresetPanel';
import { SecurityCompatibilityPanel } from './components/SecurityCompatibilityPanel';
import { SurfaceIconsPanel } from './components/SurfaceIconsPanel';
import { ThemeExplorerPanel } from './components/ThemeExplorerPanel';
import { TypographyPanel } from './components/TypographyPanel';
import { LIBRARY_PRESETS } from './engine/libraryPresets';
import {
  type CreatorUser,
  fetchCreatorMe,
} from './engine/marketplaceClient';
import {
  type MarketplaceThemeSummary,
  type PublisherSigningKey,
} from './engine/marketplaceEngine';
import {
  AuditLogEntry,
  BackupSnapshot,
  createWorkspaceSnapshot,
} from './engine/securityEngine';
import {
  BUILT_IN_PRESETS,
  DEFAULT_THEME_CONFIG,
  FONT_OPTIONS,
  WALLPAPERS,
  DeviceFormFactor,
  DeviceScreenMode,
  PackageExportAssets,
  SavedPreset,
  ThemeConfig,
} from './engine/themeEngine';

type StudioSection =
  | 'overview'
  | 'themes'
  | 'library'
  | 'marketplace'
  | 'creator'
  | 'typography'
  | 'surfaces'
  | 'motion'
  | 'security'
  | 'export';

const STORAGE_CONFIG_KEY = 'lamina_active_config_v1';
const STORAGE_PRESETS_KEY = 'lamina_saved_presets_v1';
const STORAGE_DEVICE_KEY = 'lamina_form_factor_v1';
const STORAGE_FAVORITES_KEY = 'lamina_favorites_v1';
const STORAGE_BACKUPS_KEY = 'lamina_backups_v2';
const STORAGE_AUDIT_KEY = 'lamina_audit_logs_v1';

const NAV_ITEMS: Array<{
  id: StudioSection;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'overview', label: 'Overview', icon: Layers },
  { id: 'themes', label: 'Themes', icon: LayoutGrid },
  { id: 'library', label: 'Free Library', icon: Library },
  { id: 'marketplace', label: 'Marketplace', icon: Store },
  { id: 'creator', label: 'Creator Portal', icon: UserCheck },
  { id: 'typography', label: 'Typography', icon: Type },
  { id: 'surfaces', label: 'Wallpapers & Glass', icon: Palette },
  { id: 'motion', label: 'Motion Physics', icon: Activity },
  { id: 'security', label: 'Security & OEM', icon: Shield },
  { id: 'export', label: 'Package Export', icon: Package },
];

function mergeThemeConfig(raw: Partial<ThemeConfig> | null | undefined): ThemeConfig {
  if (!raw || typeof raw !== 'object') return DEFAULT_THEME_CONFIG;
  return {
    ...DEFAULT_THEME_CONFIG,
    ...raw,
    importedWallpaperUrl: undefined,
    importedWallpaperName: undefined,
    customGradient: {
      ...DEFAULT_THEME_CONFIG.customGradient,
      ...(raw.customGradient ?? {}),
    },
    font: {
      ...DEFAULT_THEME_CONFIG.font,
      ...(raw.font ?? {}),
      customFontName: undefined,
    },
    surface: {
      ...DEFAULT_THEME_CONFIG.surface,
      ...(raw.surface ?? {}),
    },
    motion: {
      ...DEFAULT_THEME_CONFIG.motion,
      ...(raw.motion ?? {}),
    },
    root: {
      ...DEFAULT_THEME_CONFIG.root,
      ...(raw.root ?? {}),
      declaredManufacturer:
        raw.root?.declaredManufacturer ??
        DEFAULT_THEME_CONFIG.root.declaredManufacturer,
      declaredModel:
        raw.root?.declaredModel ?? DEFAULT_THEME_CONFIG.root.declaredModel,
      firmwareFingerprint:
        raw.root?.firmwareFingerprint ??
        DEFAULT_THEME_CONFIG.root.firmwareFingerprint,
      enabledHooks: Array.isArray(raw.root?.enabledHooks)
        ? raw.root.enabledHooks
        : DEFAULT_THEME_CONFIG.root.enabledHooks,
    },
  };
}

function loadInitialConfig(): ThemeConfig {
  try {
    const raw = localStorage.getItem(STORAGE_CONFIG_KEY);
    if (!raw) return DEFAULT_THEME_CONFIG;
    const parsed = JSON.parse(raw) as Partial<ThemeConfig>;
    return mergeThemeConfig(parsed);
  } catch {
    return DEFAULT_THEME_CONFIG;
  }
}

function loadInitialPresets(): SavedPreset[] {
  try {
    const raw = localStorage.getItem(STORAGE_PRESETS_KEY);
    if (!raw) return BUILT_IN_PRESETS;
    const parsed = JSON.parse(raw) as SavedPreset[];
    if (Array.isArray(parsed)) {
      const customPresets = parsed
        .filter((p) => p && !p.isBuiltIn && !p.id.startsWith('preset-'))
        .map((p) => ({
          ...p,
          category: p.category ?? p.config?.category ?? 'iOS-Inspired',
          config: mergeThemeConfig(p.config),
        }));
      return [...customPresets, ...BUILT_IN_PRESETS];
    }
  } catch {
    // Ignore invalid storage
  }
  return BUILT_IN_PRESETS;
}

function loadInitialFormFactor(): DeviceFormFactor {
  try {
    const raw = localStorage.getItem(STORAGE_DEVICE_KEY);
    if (raw === 'phone' || raw === 'tablet' || raw === 'desktop') {
      return raw;
    }
  } catch {
    // Ignore invalid storage
  }
  return 'phone';
}

function loadInitialFavorites(): string[] {
  try {
    const raw = localStorage.getItem(STORAGE_FAVORITES_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      if (Array.isArray(parsed)) return parsed;
    }
  } catch {
    // Ignore invalid storage
  }
  return ['preset-cupertino-midnight', 'preset-tahoe-liquid'];
}

function loadInitialBackups(): BackupSnapshot[] {
  try {
    const raw = localStorage.getItem(STORAGE_BACKUPS_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      if (Array.isArray(parsed)) return parsed;
    }
  } catch {
    // Ignore invalid storage
  }
  return [];
}

function loadInitialAuditLogs(): AuditLogEntry[] {
  try {
    const raw = localStorage.getItem(STORAGE_AUDIT_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      if (Array.isArray(parsed)) return parsed;
    }
  } catch {
    // Ignore invalid storage
  }
  return [];
}

function withLibraryPresets(list: SavedPreset[]): SavedPreset[] {
  const known = new Set(list.map((p) => p.id));
  return [...list, ...LIBRARY_PRESETS.filter((p) => !known.has(p.id))];
}

export default function App() {
  const [activeSection, setActiveSection] = useState<StudioSection>('overview');
  const [config, setConfig] = useState<ThemeConfig>(loadInitialConfig);
  const [presets, setPresets] = useState<SavedPreset[]>(() =>
    withLibraryPresets(loadInitialPresets())
  );
  const [formFactor, setFormFactor] = useState<DeviceFormFactor>(
    loadInitialFormFactor
  );
  const [screenMode, setScreenMode] = useState<DeviceScreenMode>('home');
  const [favoriteIds, setFavoriteIds] = useState<string[]>(loadInitialFavorites);
  const [backups, setBackups] = useState<BackupSnapshot[]>(loadInitialBackups);
  const [auditLogs, setAuditLogs] = useState<AuditLogEntry[]>(loadInitialAuditLogs);
  const [motionTriggerCount, setMotionTriggerCount] = useState(0);
  const [mobileNavOpen, setMobileNavOpen] = useState(false);
  const [customFontBinary, setCustomFontBinary] = useState<{
    bytes: Uint8Array;
    filename: string;
  } | null>(null);
  const [creatorUser, setCreatorUser] = useState<CreatorUser | null>(null);
  const [creatorThemes, setCreatorThemes] = useState<MarketplaceThemeSummary[]>([]);
  const [creatorKeys, setCreatorKeys] = useState<PublisherSigningKey[]>([]);

  const refreshCreatorSession = async () => {
    try {
      const me = await fetchCreatorMe();
      setCreatorUser(me.user);
      setCreatorThemes(me.themes);
      setCreatorKeys(me.keys);
    } catch {
      setCreatorUser(null);
      setCreatorThemes([]);
      setCreatorKeys([]);
    }
  };

  const activeBlobUrlRef = useRef<string | undefined>(undefined);

  // Bundled library fonts (@font-face rules generated by tools/library). Missing file is harmless.
  useEffect(() => {
    const link = document.createElement('link');
    link.rel = 'stylesheet';
    link.href = '/library/fonts/fonts.css';
    document.head.appendChild(link);
    return () => link.remove();
  }, []);

  // Ensure an initial SHA-256 workspace snapshot exists on fresh load
  useEffect(() => {
    if (backups.length === 0) {
      void createWorkspaceSnapshot(
        DEFAULT_THEME_CONFIG,
        'Initial Baseline Snapshot'
      ).then((snap) => {
        setBackups((prev) => (prev.length === 0 ? [snap] : prev));
      });
    }
  }, [backups.length]);

  useEffect(() => {
    try {
      const persistable: ThemeConfig = {
        ...config,
        importedWallpaperUrl: undefined,
        importedWallpaperName: undefined,
        font: { ...config.font, customFontName: undefined },
      };
      localStorage.setItem(STORAGE_CONFIG_KEY, JSON.stringify(persistable));
    } catch {
      // Ignore quota errors
    }
  }, [config]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_PRESETS_KEY, JSON.stringify(presets));
    } catch {
      // Ignore quota errors
    }
  }, [presets]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_DEVICE_KEY, formFactor);
    } catch {
      // Ignore quota errors
    }
  }, [formFactor]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_FAVORITES_KEY, JSON.stringify(favoriteIds));
    } catch {
      // Ignore quota errors
    }
  }, [favoriteIds]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_BACKUPS_KEY, JSON.stringify(backups));
    } catch {
      // Ignore quota errors
    }
  }, [backups]);

  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_AUDIT_KEY, JSON.stringify(auditLogs));
    } catch {
      // Ignore quota errors
    }
  }, [auditLogs]);

  useEffect(() => {
    return () => {
      if (activeBlobUrlRef.current) {
        URL.revokeObjectURL(activeBlobUrlRef.current);
      }
    };
  }, []);

  const existingPackageIds = useMemo(
    () =>
      presets.map(
        (p) =>
          `org.lamina.theme.${p.config.id
            .replace(/[^a-z0-9_.-]/gi, '_')
            .toLowerCase()}`
      ),
    [presets]
  );

  // Bytes for bundled library fonts/wallpapers so exported packages carry the real files.
  const [libraryFontBinary, setLibraryFontBinary] = useState<{
    bytes: Uint8Array;
    filename: string;
  } | null>(null);
  const [libraryWallpaperBytes, setLibraryWallpaperBytes] = useState<{
    home?: Uint8Array;
    lock?: Uint8Array;
  }>({});

  useEffect(() => {
    const option = FONT_OPTIONS.find((f) => f.id === config.font.family);
    if (!option?.bundledUrl) {
      setLibraryFontBinary(null);
      return;
    }
    let cancelled = false;
    fetch(option.bundledUrl)
      .then((r) => (r.ok ? r.arrayBuffer() : Promise.reject(new Error('font'))))
      .then((buf) => {
        if (!cancelled) {
          setLibraryFontBinary({
            bytes: new Uint8Array(buf),
            filename: option.ttfFilename,
          });
        }
      })
      .catch(() => {
        if (!cancelled) setLibraryFontBinary(null);
      });
    return () => {
      cancelled = true;
    };
  }, [config.font.family]);

  useEffect(() => {
    const home = WALLPAPERS.find((w) => w.id === config.wallpaperId);
    const lock = WALLPAPERS.find((w) => w.id === config.lockWallpaperId);
    const load = async (url?: string) => {
      if (!url) return undefined;
      try {
        const r = await fetch(url);
        return r.ok ? new Uint8Array(await r.arrayBuffer()) : undefined;
      } catch {
        return undefined;
      }
    };
    let cancelled = false;
    void (async () => {
      const homeBytes = await load(home?.source ? home.url : undefined);
      const lockBytes =
        lock?.id === home?.id
          ? homeBytes
          : await load(lock?.source ? lock.url : undefined);
      if (!cancelled) setLibraryWallpaperBytes({ home: homeBytes, lock: lockBytes });
    })();
    return () => {
      cancelled = true;
    };
  }, [config.wallpaperId, config.lockWallpaperId]);

  const exportAssets: PackageExportAssets | undefined = useMemo(() => {
    const assets: PackageExportAssets = {};
    const font = customFontBinary ?? libraryFontBinary;
    if (font) {
      assets.customFontBytes = font.bytes;
      assets.customFontFilename = font.filename;
    }
    if (libraryWallpaperBytes.home && !config.importedWallpaperUrl) {
      assets.homeWallpaperBytes = libraryWallpaperBytes.home;
      assets.homeWallpaperExt = 'jpg';
    }
    if (libraryWallpaperBytes.lock && !config.importedWallpaperUrl) {
      assets.lockWallpaperBytes = libraryWallpaperBytes.lock;
      assets.lockWallpaperExt = 'jpg';
    }
    return Object.keys(assets).length > 0 ? assets : undefined;
  }, [
    customFontBinary,
    libraryFontBinary,
    libraryWallpaperBytes,
    config.importedWallpaperUrl,
  ]);

  const recordAudit = (
    action: AuditLogEntry['action'],
    summary: string,
    status: AuditLogEntry['status'] = 'ok'
  ) => {
    const entry: AuditLogEntry = {
      id: `log-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
      timestamp: new Date().toISOString().slice(11, 19),
      action,
      summary,
      status,
    };
    setAuditLogs((prev) => [entry, ...prev].slice(0, 60));
  };

  const revokeActiveWallpaperBlob = () => {
    if (activeBlobUrlRef.current) {
      URL.revokeObjectURL(activeBlobUrlRef.current);
      activeBlobUrlRef.current = undefined;
    }
  };

  const activeNavMeta =
    NAV_ITEMS.find((item) => item.id === activeSection) ?? NAV_ITEMS[0];

  const handleSelectPreset = (preset: SavedPreset) => {
    revokeActiveWallpaperBlob();
    setCustomFontBinary(null);
    setConfig((prev) => ({
      ...mergeThemeConfig(preset.config),
      root: {
        ...prev.root,
        enabledHooks: [...prev.root.enabledHooks],
      },
    }));
    recordAudit('theme_applied', `Applied theme profile "${preset.name}".`);
  };

  const handleApplyComponent = (
    preset: SavedPreset,
    component: 'wallpapers' | 'font' | 'surface' | 'motion'
  ) => {
    setConfig((prev) => {
      if (component === 'wallpapers') {
        revokeActiveWallpaperBlob();
        return {
          ...prev,
          appearance: preset.config.appearance,
          wallpaperId: preset.config.wallpaperId,
          lockWallpaperId: preset.config.lockWallpaperId,
          customGradient: { ...preset.config.customGradient },
          importedWallpaperUrl: undefined,
          importedWallpaperName: undefined,
        };
      }
      if (component === 'font') {
        setCustomFontBinary(null);
        return {
          ...prev,
          font: { ...preset.config.font },
        };
      }
      if (component === 'surface') {
        return {
          ...prev,
          appearance: preset.config.appearance,
          surface: { ...preset.config.surface },
        };
      }
      return {
        ...prev,
        motion: { ...preset.config.motion },
      };
    });
    recordAudit(
      'theme_applied',
      `Applied ${component} layer from "${preset.name}".`
    );
  };

  const handleSavePreset = (name: string) => {
    const id = `custom-${Date.now()}`;
    const today = new Date().toISOString().slice(0, 10);
    const updatedConfig: ThemeConfig = {
      ...config,
      id,
      name,
      importedWallpaperUrl: undefined,
      importedWallpaperName: undefined,
    };
    const nextPreset: SavedPreset = {
      id,
      name,
      category: config.category,
      updatedAt: today,
      targetDevices: ['phone', 'tablet', 'desktop'],
      isBuiltIn: false,
      config: updatedConfig,
    };
    setConfig(updatedConfig);
    setPresets((prev) => [nextPreset, ...prev]);
    recordAudit('theme_applied', `Saved custom theme profile "${name}".`);
  };

  const handleImportThemeConfig = (
    imported: ThemeConfig,
    packageName: string
  ) => {
    revokeActiveWallpaperBlob();
    setCustomFontBinary(null);
    const normalized = mergeThemeConfig(imported);
    const today = new Date().toISOString().slice(0, 10);
    const presetId = `imported-${Date.now()}`;
    const nextPreset: SavedPreset = {
      id: presetId,
      name: normalized.name || packageName,
      category: normalized.category || 'iOS-Inspired',
      updatedAt: today,
      targetDevices: ['phone', 'tablet', 'desktop'],
      isBuiltIn: false,
      config: normalized,
    };
    setConfig(normalized);
    setPresets((prev) => [nextPreset, ...prev]);
    recordAudit(
      'package_imported',
      `Validated & imported Standard Theme Package "${nextPreset.name}".`
    );
  };

  const handleDeletePreset = (id: string) => {
    setPresets((prev) => prev.filter((p) => p.id !== id));
    setFavoriteIds((prev) => prev.filter((fid) => fid !== id));
  };

  const handleToggleFavorite = (id: string) => {
    setFavoriteIds((prev) =>
      prev.includes(id) ? prev.filter((fid) => fid !== id) : [...prev, id]
    );
  };

  const handleWallpaperAssign = (
    target: 'both' | 'home' | 'lock',
    wallpaperId: string
  ) => {
    setConfig((prev) => ({
      ...prev,
      wallpaperId: target === 'lock' ? prev.wallpaperId : wallpaperId,
      lockWallpaperId: target === 'home' ? prev.lockWallpaperId : wallpaperId,
    }));
  };

  const handleImportedWallpaper = (url: string | undefined, name?: string) => {
    revokeActiveWallpaperBlob();
    if (url) {
      activeBlobUrlRef.current = url;
    }
    setConfig((prev) => ({
      ...prev,
      importedWallpaperUrl: url,
      importedWallpaperName: name,
    }));
  };

  const handleCreateBackup = async (label: string) => {
    const snapshot = await createWorkspaceSnapshot(
      {
        ...config,
        importedWallpaperUrl: undefined,
        importedWallpaperName: undefined,
        font: { ...config.font, customFontName: undefined },
      },
      label
    );
    setBackups((prev) => [snapshot, ...prev].slice(0, 20));
    recordAudit(
      'snapshot_created',
      `Saved SHA-256 browser snapshot "${snapshot.label}".`
    );
  };

  const handleRestoreBackup = (snapshot: BackupSnapshot) => {
    revokeActiveWallpaperBlob();
    setCustomFontBinary(null);
    setConfig(mergeThemeConfig(snapshot.config));
    recordAudit(
      'snapshot_restored',
      `Restored workspace snapshot "${snapshot.label}".`
    );
  };

  const handleDeleteBackup = (id: string) => {
    setBackups((prev) => prev.filter((b) => b.id !== id));
  };

  const handleResetDefault = () => {
    revokeActiveWallpaperBlob();
    setCustomFontBinary(null);
    setConfig(DEFAULT_THEME_CONFIG);
    recordAudit('snapshot_restored', 'Reset active workspace to Cupertino Frost.');
  };

  const handleLibraryWallpaper = (wallpaperId: string) => {
    const wp = WALLPAPERS.find((w) => w.id === wallpaperId);
    if (!wp) return;
    revokeActiveWallpaperBlob();
    setConfig((prev) => ({
      ...prev,
      appearance: wp.recommendedMode,
      wallpaperId: wp.id,
      lockWallpaperId: wp.id,
      importedWallpaperUrl: undefined,
      importedWallpaperName: undefined,
      surface: { ...prev.surface, accentTintHex: wp.accentColor },
    }));
    recordAudit('theme_applied', `Applied library wallpaper "${wp.name}".`);
  };

  const handleLibraryFont = (fontId: string) => {
    const option = FONT_OPTIONS.find((f) => f.id === fontId);
    if (!option) return;
    setCustomFontBinary(null);
    setConfig((prev) => ({
      ...prev,
      font: { ...prev.font, family: option.id, customFontName: undefined },
    }));
    recordAudit('theme_applied', `Applied library font "${option.label}".`);
  };

  const handleSelectNav = (section: StudioSection) => {
    setActiveSection(section);
    setMobileNavOpen(false);
  };

  const renderSidebarContent = () => (
    <div className="flex flex-col h-full justify-between p-4">
      <div className="space-y-6">
        <div className="px-2 pt-1 flex items-center justify-between">
          <span className="flex items-center gap-2.5 shrink-0">
            <svg viewBox="0 0 32 32" className="w-7 h-7" aria-hidden="true">
              <path d="M16 18 L28 24 L16 30 L4 24 Z" fill="#007AFF" fillOpacity="0.3" />
              <path d="M16 11 L28 17 L16 23 L4 17 Z" fill="#007AFF" fillOpacity="0.6" />
              <path d="M16 4 L28 10 L16 16 L4 10 Z" fill="#007AFF" />
            </svg>
            <span className="text-lg font-bold tracking-tight text-slate-900 whitespace-nowrap">
              Lamina
            </span>
          </span>
          <button
            type="button"
            onClick={() => setMobileNavOpen(false)}
            aria-label="Close navigation menu"
            className="lg:hidden p-1.5 text-slate-500 hover:text-slate-900 rounded-lg cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <nav aria-label="Studio workspace navigation" className="space-y-1">
          {NAV_ITEMS.map((item) => {
            const IconComp = item.icon;
            const active = activeSection === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => handleSelectNav(item.id)}
                aria-current={active ? 'page' : undefined}
                className={`relative w-full flex items-center gap-2.5 px-3 py-2 text-sm rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                  active
                    ? 'text-white font-medium'
                    : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900'
                }`}
              >
                {active && (
                  <motion.span
                    layoutId="studio-nav-pill"
                    className="absolute inset-0 rounded-lg bg-slate-900"
                    transition={{ type: 'spring', stiffness: 500, damping: 38 }}
                  />
                )}
                <IconComp className="relative w-4 h-4 shrink-0" />
                <span className="relative">{item.label}</span>
              </button>
            );
          })}
        </nav>
      </div>

      <div className="pt-4 border-t border-slate-200">
        <button
          type="button"
          onClick={handleResetDefault}
          className="w-full flex items-center gap-2 px-3 py-2 text-xs font-medium text-slate-600 hover:text-slate-900 hover:bg-slate-100 rounded-lg transition-colors whitespace-nowrap cursor-pointer"
        >
          <RotateCcw className="w-3.5 h-3.5 shrink-0" />
          <span>Reset to Default</span>
        </button>
      </div>
    </div>
  );

  return (
    <MotionConfig reducedMotion="user">
    <div className="min-h-screen bg-[#F6F7F9] text-slate-900 flex">
      {/* Desktop Sidebar */}
      <aside className="hidden lg:block w-[240px] shrink-0 bg-white border-r border-slate-200">
        <div className="sticky top-0 h-screen">{renderSidebarContent()}</div>
      </aside>

      {/* Mobile Drawer */}
      {mobileNavOpen && (
        <div className="fixed inset-0 z-50 lg:hidden flex">
          <div
            className="fixed inset-0 bg-slate-900/40"
            onClick={() => setMobileNavOpen(false)}
          />
          <aside className="relative z-10 w-[260px] bg-white h-full border-r border-slate-200 shadow-xl">
            {renderSidebarContent()}
          </aside>
        </div>
      )}

      {/* Main Content Shell */}
      <div className="flex-1 min-w-0 flex flex-col">
        {/* Top Bar */}
        <header className="bg-white/80 backdrop-blur-md border-b border-slate-200 px-4 sm:px-6 py-3.5 flex items-center justify-between gap-4 sticky top-0 z-30">
          <div className="flex items-center gap-3 min-w-0">
            <button
              type="button"
              onClick={() => setMobileNavOpen(true)}
              aria-label="Open navigation menu"
              className="lg:hidden p-2 -ml-1 text-slate-600 hover:text-slate-900 rounded-lg hover:bg-slate-100 cursor-pointer"
            >
              <Menu className="w-4 h-4" />
            </button>
            <div className="flex items-center gap-2 text-sm min-w-0">
              <span className="hidden sm:inline text-slate-500 whitespace-nowrap">
                Lamina Studio
              </span>
              <span className="hidden sm:inline text-slate-300" aria-hidden="true">
                /
              </span>
              <h1 className="font-semibold text-slate-900 whitespace-nowrap">
                {activeNavMeta.label}
              </h1>
            </div>
          </div>

          <button
            type="button"
            onClick={() => setActiveSection('export')}
            className="inline-flex items-center gap-1.5 px-4 py-2 text-xs font-medium text-white bg-[#007AFF] rounded-lg hover:bg-[#0066D6] active:scale-[0.97] shadow-sm shadow-blue-500/30 transition-all whitespace-nowrap shrink-0 cursor-pointer"
          >
            <Download className="w-3.5 h-3.5" />
            <span>Export Package</span>
          </button>
        </header>

        {/* Two-Column Studio Grid (or Full-Width Marketplace / Creator Portal) */}
        <main className="flex-1 p-4 sm:p-6 max-w-[1440px] w-full mx-auto">
          <div className="grid grid-cols-1 xl:grid-cols-12 gap-6 items-start">
            <section
              aria-label={activeNavMeta.label}
              className={`${
                activeSection === 'marketplace' || activeSection === 'creator'
                  ? 'xl:col-span-12'
                  : 'xl:col-span-5'
              } bg-white border border-slate-200 rounded-2xl p-5 sm:p-6 shadow-[0_1px_2px_rgba(15,23,42,0.04),0_12px_28px_-16px_rgba(15,23,42,0.12)]`}
            >
              <motion.div
                key={activeSection}
                initial={{ opacity: 0, y: 10 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ type: 'spring', stiffness: 380, damping: 32 }}
              >
              {activeSection === 'overview' && (
                <OverviewPresetPanel
                  config={config}
                  presets={presets}
                  formFactor={formFactor}
                  onSelectPreset={handleSelectPreset}
                  onFormFactorChange={setFormFactor}
                  onNavigateSection={(sec) => setActiveSection(sec)}
                />
              )}

              {activeSection === 'themes' && (
                <ThemeExplorerPanel
                  config={config}
                  presets={presets}
                  favoriteIds={favoriteIds}
                  onToggleFavorite={handleToggleFavorite}
                  onApplyFullTheme={handleSelectPreset}
                  onApplyComponent={handleApplyComponent}
                />
              )}

              {activeSection === 'library' && (
                <LibraryPanel
                  config={config}
                  onApplyWallpaper={handleLibraryWallpaper}
                  onApplyFont={handleLibraryFont}
                  onApplyTheme={handleSelectPreset}
                />
              )}

              {activeSection === 'marketplace' && (
                <MarketplacePanel
                  existingPackageIds={existingPackageIds}
                  currentUser={creatorUser}
                  onImportThemeConfig={(imported, pkgName) => {
                    handleImportThemeConfig(imported, pkgName);
                  }}
                  onOpenCreatorPortal={() => setActiveSection('creator')}
                  onRefreshUser={refreshCreatorSession}
                />
              )}

              {activeSection === 'creator' && (
                <>
                  <CreatorAccountPanel
                    config={config}
                    exportAssets={exportAssets}
                    currentUser={creatorUser}
                    myThemes={creatorThemes}
                    myKeys={creatorKeys}
                    onAuthUpdated={refreshCreatorSession}
                    onLoggedOut={() => {
                      setCreatorUser(null);
                      setCreatorThemes([]);
                      setCreatorKeys([]);
                    }}
                    onBrowseMarketplace={() => setActiveSection('marketplace')}
                  />
                  {creatorUser?.role === 'ADMIN' && <MarketplaceAdminPanel />}
                </>
              )}

              {activeSection === 'typography' && (
                <TypographyPanel
                  font={config.font}
                  operatingMode={config.root.operatingMode}
                  onChange={(nextFont) =>
                    setConfig((prev) => ({ ...prev, font: nextFont }))
                  }
                  onCustomFontBinary={(bytes, filename) =>
                    setCustomFontBinary(
                      bytes && filename ? { bytes, filename } : null
                    )
                  }
                />
              )}

              {activeSection === 'surfaces' && (
                <SurfaceIconsPanel
                  appearance={config.appearance}
                  wallpaperId={config.wallpaperId}
                  lockWallpaperId={config.lockWallpaperId}
                  customGradient={config.customGradient}
                  importedWallpaperName={config.importedWallpaperName}
                  surface={config.surface}
                  onAppearanceChange={(appearance) =>
                    setConfig((prev) => ({ ...prev, appearance }))
                  }
                  onWallpaperAssign={handleWallpaperAssign}
                  onCustomGradientChange={(customGradient) =>
                    setConfig((prev) => ({ ...prev, customGradient }))
                  }
                  onImportedWallpaper={handleImportedWallpaper}
                  onSurfaceChange={(nextSurface) =>
                    setConfig((prev) => ({ ...prev, surface: nextSurface }))
                  }
                />
              )}

              {activeSection === 'motion' && (
                <MotionPhysicsPanel
                  motion={config.motion}
                  onChange={(nextMotion) =>
                    setConfig((prev) => ({ ...prev, motion: nextMotion }))
                  }
                  onTriggerMotion={() =>
                    setMotionTriggerCount((c) => c + 1)
                  }
                />
              )}

              {activeSection === 'security' && (
                <SecurityCompatibilityPanel
                  config={config}
                  existingPackageIds={existingPackageIds}
                  backups={backups}
                  auditLogs={auditLogs}
                  onRootConfigChange={(nextRoot) =>
                    setConfig((prev) => ({ ...prev, root: nextRoot }))
                  }
                  onCreateBackup={handleCreateBackup}
                  onRestoreBackup={handleRestoreBackup}
                  onDeleteBackup={handleDeleteBackup}
                  onClearLogs={() => setAuditLogs([])}
                  onImportThemeConfig={handleImportThemeConfig}
                  onRecordAudit={recordAudit}
                />
              )}

              {activeSection === 'export' && (
                <ModuleExportPanel
                  config={config}
                  presets={presets}
                  existingPackageIds={existingPackageIds}
                  exportAssets={exportAssets}
                  onLoadPreset={handleSelectPreset}
                  onSavePreset={handleSavePreset}
                  onDeletePreset={handleDeletePreset}
                  onImportThemeConfig={handleImportThemeConfig}
                  onRecordExport={(filename) =>
                    recordAudit('package_exported', `Exported archive ${filename}.`)
                  }
                  onRecordRejectedImport={(reason) =>
                    recordAudit('package_rejected', reason, 'blocked')
                  }
                  onCreateBackup={() =>
                    void handleCreateBackup(`${config.name} Pre-Export`)
                  }
                />
              )}
              </motion.div>
            </section>

            {activeSection !== 'marketplace' && activeSection !== 'creator' && (
              <section
                aria-label="Simulated Device Preview"
                className="xl:col-span-7 bg-white border border-slate-200 rounded-2xl p-5 sm:p-6 xl:sticky xl:top-[76px] shadow-[0_1px_2px_rgba(15,23,42,0.04),0_12px_28px_-16px_rgba(15,23,42,0.12)]"
              >
                <DeviceSimulator
                  config={config}
                  formFactor={formFactor}
                  onFormFactorChange={setFormFactor}
                  screenMode={screenMode}
                  onScreenModeChange={setScreenMode}
                  motionTriggerCount={motionTriggerCount}
                  onTriggerMotion={() => setMotionTriggerCount((c) => c + 1)}
                />
              </section>
            )}
          </div>
        </main>
      </div>
    </div>
    </MotionConfig>
  );
}
