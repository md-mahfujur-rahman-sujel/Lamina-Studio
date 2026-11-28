import React, { useState } from 'react';
import { AlertCircle, Check, Upload } from 'lucide-react';
import {
  AppearanceMode,
  CustomGradientConfig,
  GLASS_PRESETS,
  ICON_MASK_SHAPES,
  ICON_PACK_OPTIONS,
  IconSurfaceConfig,
  WALLPAPERS,
} from '../engine/themeEngine';
import { validateWallpaperUpload } from '../engine/securityEngine';

interface SurfaceIconsPanelProps {
  appearance: AppearanceMode;
  wallpaperId: string;
  lockWallpaperId: string;
  customGradient: CustomGradientConfig;
  importedWallpaperName?: string;
  surface: IconSurfaceConfig;
  onAppearanceChange: (mode: AppearanceMode) => void;
  onWallpaperAssign: (
    target: 'both' | 'home' | 'lock',
    wallpaperId: string
  ) => void;
  onCustomGradientChange: (next: CustomGradientConfig) => void;
  onImportedWallpaper: (url: string | undefined, name?: string) => void;
  onSurfaceChange: (next: IconSurfaceConfig) => void;
}

const ACCENT_SWATCHES = [
  { hex: '#007AFF', label: 'Cupertino Blue' },
  { hex: '#0A84FF', label: 'Glacier' },
  { hex: '#6366F1', label: 'Indigo' },
  { hex: '#D97706', label: 'Amber' },
  { hex: '#10B981', label: 'Emerald' },
  { hex: '#475569', label: 'Graphite' },
];

const WP_CATEGORIES = [
  'All',
  'Photography',
  'Architectural Glass',
  'Ambient Mesh',
] as const;

export const SurfaceIconsPanel: React.FC<SurfaceIconsPanelProps> = ({
  appearance,
  wallpaperId,
  lockWallpaperId,
  customGradient,
  importedWallpaperName,
  surface,
  onAppearanceChange,
  onWallpaperAssign,
  onCustomGradientChange,
  onImportedWallpaper,
  onSurfaceChange,
}) => {
  const [wpTarget, setWpTarget] = useState<'both' | 'home' | 'lock'>('both');
  const [wpCategory, setWpCategory] =
    useState<(typeof WP_CATEGORIES)[number]>('All');
  const [subTab, setSubTab] = useState<'wallpapers' | 'glass' | 'icons'>(
    'wallpapers'
  );
  const [uploadNotice, setUploadNotice] = useState<{
    type: 'ok' | 'error';
    message: string;
  } | null>(null);

  const visibleWallpapers = WALLPAPERS.filter(
    (w) => wpCategory === 'All' || w.category === wpCategory
  );

  const handleWallpaperFile = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;

    const validation = validateWallpaperUpload(file.name, file.type, file.size);
    if (!validation.valid) {
      setUploadNotice({
        type: 'error',
        message: validation.error ?? 'Invalid image upload.',
      });
      return;
    }

    const objectUrl = URL.createObjectURL(file);
    onCustomGradientChange({ ...customGradient, enabled: false });
    onImportedWallpaper(objectUrl, validation.sanitizedName);
    setUploadNotice({
      type: 'ok',
      message: `Validated ${validation.sanitizedName} (${Math.round(
        file.size / 1024
      )} KB) for preview.`,
    });
  };

  const applyGlassPreset = (presetId: IconSurfaceConfig['glassPreset']) => {
    const preset = GLASS_PRESETS.find((g) => g.id === presetId);
    if (!preset) return;
    onSurfaceChange({
      ...surface,
      glassPreset: preset.id,
      glassBlurPx: preset.blurPx,
      glassOpacity: preset.opacity,
      glassSaturationPercent: preset.saturation,
      specularBorderOpacity: preset.specular,
    });
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">
            Wallpapers, Glass &amp; Icon Studio
          </h2>
          <p className="text-sm text-slate-600 mt-0.5">
            Customize 12 wallpapers, custom gradients, glassmorphism optics, and
            8 icon pack styles.
          </p>
        </div>

        <div
          className="inline-flex items-center gap-1 p-1 bg-slate-100 rounded-lg"
          role="group"
          aria-label="Target OS Appearance"
        >
          <button
            type="button"
            onClick={() => onAppearanceChange('light')}
            className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
              appearance === 'light'
                ? 'bg-white text-slate-900 shadow-sm'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            Light
          </button>
          <button
            type="button"
            onClick={() => onAppearanceChange('dark')}
            className={`px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
              appearance === 'dark'
                ? 'bg-white text-slate-900 shadow-sm'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            Dark
          </button>
        </div>
      </div>

      {/* Studio Sub-Navigation */}
      <div
        className="grid grid-cols-3 gap-1 p-1 bg-slate-100 rounded-lg"
        role="tablist"
        aria-label="Surface studio sections"
      >
        {(
          [
            { id: 'wallpapers', label: 'Wallpapers (12)' },
            { id: 'glass', label: 'Glassmorphism' },
            { id: 'icons', label: 'Icons & Grid' },
          ] as const
        ).map((tab) => (
          <button
            key={tab.id}
            type="button"
            role="tab"
            aria-selected={subTab === tab.id}
            onClick={() => setSubTab(tab.id)}
            className={`px-2.5 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap cursor-pointer ${
              subTab === tab.id
                ? 'bg-white text-slate-900 shadow-sm'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {subTab === 'wallpapers' && (
        <div className="space-y-4">
          {/* Assignment Slot + Category */}
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div
              className="inline-flex items-center gap-1 p-1 bg-slate-100 rounded-lg"
              role="group"
              aria-label="Wallpaper target screen"
            >
              {(
                [
                  { id: 'both', label: 'Both Screens' },
                  { id: 'home', label: 'Home Only' },
                  { id: 'lock', label: 'Lock Only' },
                ] as const
              ).map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setWpTarget(t.id)}
                  className={`px-2.5 py-1 text-[11px] font-medium rounded-md transition-colors whitespace-nowrap cursor-pointer ${
                    wpTarget === t.id
                      ? 'bg-white text-slate-900 shadow-xs'
                      : 'text-slate-600 hover:text-slate-900'
                  }`}
                >
                  {t.label}
                </button>
              ))}
            </div>

            <label className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-slate-700 bg-white border border-slate-200 rounded-lg hover:bg-slate-50 transition-colors whitespace-nowrap cursor-pointer">
              <Upload className="w-3.5 h-3.5" />
              <span>Import Image</span>
              <input
                type="file"
                accept="image/png,image/jpeg,image/webp"
                onChange={handleWallpaperFile}
                className="sr-only"
              />
            </label>
          </div>

          {uploadNotice && (
            <div
              role="status"
              className={`px-3 py-2 rounded-lg text-xs flex items-center justify-between gap-2 ${
                uploadNotice.type === 'ok'
                  ? 'bg-emerald-50 text-emerald-800 border border-emerald-200'
                  : 'bg-rose-50 text-rose-800 border border-rose-200'
              }`}
            >
              <span className="flex items-center gap-1.5">
                {uploadNotice.type === 'ok' ? (
                  <Check className="w-3.5 h-3.5 shrink-0" />
                ) : (
                  <AlertCircle className="w-3.5 h-3.5 shrink-0" />
                )}
                <span>{uploadNotice.message}</span>
              </span>
              {importedWallpaperName && (
                <button
                  type="button"
                  onClick={() => onImportedWallpaper(undefined, undefined)}
                  className="underline font-medium shrink-0 cursor-pointer"
                >
                  Clear
                </button>
              )}
            </div>
          )}

          {/* Wallpaper Category Chips */}
          <div className="flex flex-wrap gap-1.5">
            {WP_CATEGORIES.map((cat) => (
              <button
                key={cat}
                type="button"
                onClick={() => setWpCategory(cat)}
                className={`px-2.5 py-1 text-[11px] font-medium rounded-lg transition-colors whitespace-nowrap cursor-pointer ${
                  wpCategory === cat
                    ? 'bg-slate-900 text-white'
                    : 'bg-slate-100 text-slate-700 hover:bg-slate-200'
                }`}
              >
                {cat}
              </button>
            ))}
          </div>

          {/* 12 Wallpaper Grid */}
          <div className="grid grid-cols-3 gap-2.5 max-h-[290px] overflow-y-auto pr-1">
            {visibleWallpapers.map((wp) => {
              const active =
                !customGradient.enabled &&
                (wpTarget === 'lock'
                  ? wp.id === lockWallpaperId
                  : wp.id === wallpaperId);
              return (
                <button
                  key={wp.id}
                  type="button"
                  onClick={() => {
                    onCustomGradientChange({
                      ...customGradient,
                      enabled: false,
                    });
                    onImportedWallpaper(undefined, undefined);
                    onWallpaperAssign(wpTarget, wp.id);
                  }}
                  className={`group text-left rounded-xl overflow-hidden border transition-colors cursor-pointer ${
                    active
                      ? 'border-[#007AFF] ring-2 ring-[#007AFF]/20'
                      : 'border-slate-200 hover:border-slate-300'
                  }`}
                >
                  <div className="aspect-video w-full bg-slate-200 overflow-hidden">
                    {wp.kind === 'image' && wp.url ? (
                      <img
                        src={wp.url}
                        alt={wp.name}
                        referrerPolicy="no-referrer"
                        className="w-full h-full object-cover group-hover:scale-105 transition-transform"
                      />
                    ) : (
                      <div
                        className="w-full h-full group-hover:scale-105 transition-transform"
                        style={{ background: wp.cssBackground }}
                      />
                    )}
                  </div>
                  <div className="p-2 bg-white">
                    <div className="text-[11px] font-medium text-slate-900 truncate">
                      {wp.name}
                    </div>
                    <div className="text-[10px] text-slate-500 truncate">
                      {wp.subtitle}
                    </div>
                  </div>
                </button>
              );
            })}
          </div>

          {/* Custom Gradient Generator */}
          <div className="p-3.5 rounded-xl border border-slate-200 bg-slate-50 space-y-3">
            <div className="flex items-center justify-between gap-3">
              <div>
                <div className="text-xs font-semibold text-slate-900">
                  Custom Gradient Generator
                </div>
                <div className="text-[11px] text-slate-500">
                  Synthesize a 3-stop smooth gradient wallpaper locally.
                </div>
              </div>
              <button
                type="button"
                role="switch"
                aria-checked={customGradient.enabled}
                aria-label="Enable Custom Gradient Wallpaper"
                onClick={() =>
                  onCustomGradientChange({
                    ...customGradient,
                    enabled: !customGradient.enabled,
                  })
                }
                className={`relative inline-flex h-6 w-11 shrink-0 rounded-full transition-colors cursor-pointer ${
                  customGradient.enabled ? 'bg-[#007AFF]' : 'bg-slate-300'
                }`}
              >
                <span
                  className={`inline-block h-5 w-5 transform rounded-full bg-white shadow transition-transform mt-0.5 ${
                    customGradient.enabled ? 'translate-x-5.5' : 'translate-x-0.5'
                  }`}
                />
              </button>
            </div>

            <div className="grid grid-cols-3 gap-2">
              {(
                [
                  { key: 'stop1', label: 'Top' },
                  { key: 'stop2', label: 'Mid' },
                  { key: 'stop3', label: 'Base' },
                ] as const
              ).map((stop) => (
                <label
                  key={stop.key}
                  className="flex items-center gap-2 px-2.5 py-1.5 bg-white border border-slate-200 rounded-lg text-xs text-slate-700 cursor-pointer"
                >
                  <input
                    type="color"
                    value={customGradient[stop.key]}
                    onChange={(e) =>
                      onCustomGradientChange({
                        ...customGradient,
                        enabled: true,
                        [stop.key]: e.target.value,
                      })
                    }
                    className="w-5 h-5 rounded border-0 bg-transparent cursor-pointer"
                  />
                  <span>{stop.label}</span>
                </label>
              ))}
            </div>

            <div>
              <div className="flex items-center justify-between text-[11px] text-slate-600 mb-1">
                <label htmlFor="gradient-angle-range">Gradient Angle</label>
                <span className="font-mono tabular-nums">
                  {customGradient.angleDeg}°
                </span>
              </div>
              <input
                id="gradient-angle-range"
                type="range"
                min={0}
                max={360}
                step={5}
                value={customGradient.angleDeg}
                onChange={(e) =>
                  onCustomGradientChange({
                    ...customGradient,
                    enabled: true,
                    angleDeg: Number(e.target.value),
                  })
                }
                className="w-full accent-[#007AFF] cursor-pointer"
              />
            </div>
          </div>
        </div>
      )}

      {subTab === 'glass' && (
        <div className="space-y-4">
          <div className="space-y-2">
            <span className="block text-xs font-medium text-slate-700">
              Glassmorphism Material Presets
            </span>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
              {GLASS_PRESETS.map((gp) => {
                const active = surface.glassPreset === gp.id;
                return (
                  <button
                    key={gp.id}
                    type="button"
                    onClick={() => applyGlassPreset(gp.id)}
                    className={`text-left p-3 rounded-xl border transition-colors cursor-pointer ${
                      active
                        ? 'border-[#007AFF] bg-[#007AFF]/5'
                        : 'border-slate-200 bg-white hover:border-slate-300'
                    }`}
                  >
                    <div className="text-xs font-semibold text-slate-900">
                      {gp.label}
                    </div>
                    <p className="text-[11px] text-slate-600 mt-0.5">
                      {gp.description}
                    </p>
                  </button>
                );
              })}
            </div>
          </div>

          <div className="space-y-3.5 pt-2 border-t border-slate-200">
            <div>
              <div className="flex items-center justify-between mb-1">
                <label
                  htmlFor="glass-blur-range"
                  className="text-xs font-medium text-slate-700"
                >
                  Backdrop Blur Radius
                </label>
                <span className="font-mono text-xs text-slate-700 tabular-nums">
                  {surface.glassBlurPx}px
                </span>
              </div>
              <input
                id="glass-blur-range"
                type="range"
                min={0}
                max={40}
                step={1}
                value={surface.glassBlurPx}
                onChange={(e) =>
                  onSurfaceChange({
                    ...surface,
                    glassBlurPx: Number(e.target.value),
                  })
                }
                className="w-full accent-[#007AFF] cursor-pointer"
              />
            </div>

            <div>
              <div className="flex items-center justify-between mb-1">
                <label
                  htmlFor="glass-opacity-range"
                  className="text-xs font-medium text-slate-700"
                >
                  Surface Translucency Opacity
                </label>
                <span className="font-mono text-xs text-slate-700 tabular-nums">
                  {Math.round(surface.glassOpacity * 100)}%
                </span>
              </div>
              <input
                id="glass-opacity-range"
                type="range"
                min={0.25}
                max={0.95}
                step={0.05}
                value={surface.glassOpacity}
                onChange={(e) =>
                  onSurfaceChange({
                    ...surface,
                    glassOpacity: Number(e.target.value),
                  })
                }
                className="w-full accent-[#007AFF] cursor-pointer"
              />
            </div>

            <div>
              <div className="flex items-center justify-between mb-1">
                <label
                  htmlFor="glass-sat-range"
                  className="text-xs font-medium text-slate-700"
                >
                  Color Refraction Saturation
                </label>
                <span className="font-mono text-xs text-slate-700 tabular-nums">
                  {surface.glassSaturationPercent}%
                </span>
              </div>
              <input
                id="glass-sat-range"
                type="range"
                min={100}
                max={180}
                step={5}
                value={surface.glassSaturationPercent}
                onChange={(e) =>
                  onSurfaceChange({
                    ...surface,
                    glassSaturationPercent: Number(e.target.value),
                  })
                }
                className="w-full accent-[#007AFF] cursor-pointer"
              />
            </div>

            <div>
              <div className="flex items-center justify-between mb-1">
                <label
                  htmlFor="glass-border-range"
                  className="text-xs font-medium text-slate-700"
                >
                  Specular Rim Highlight
                </label>
                <span className="font-mono text-xs text-slate-700 tabular-nums">
                  {Math.round(surface.specularBorderOpacity * 100)}%
                </span>
              </div>
              <input
                id="glass-border-range"
                type="range"
                min={0}
                max={0.9}
                step={0.05}
                value={surface.specularBorderOpacity}
                onChange={(e) =>
                  onSurfaceChange({
                    ...surface,
                    specularBorderOpacity: Number(e.target.value),
                  })
                }
                className="w-full accent-[#007AFF] cursor-pointer"
              />
            </div>

            <div className="flex items-center justify-between gap-4 pt-1">
              <div>
                <div className="text-sm font-medium text-slate-900">
                  Reduced Transparency (Accessibility &amp; Battery)
                </div>
                <p className="text-xs text-slate-500 mt-0.5">
                  Disables real-time backdrop blur shaders for maximum legibility
                  and lower GPU load.
                </p>
              </div>
              <button
                type="button"
                role="switch"
                aria-checked={surface.reducedTransparency}
                aria-label="Reduced Transparency Mode"
                onClick={() =>
                  onSurfaceChange({
                    ...surface,
                    reducedTransparency: !surface.reducedTransparency,
                  })
                }
                className={`relative inline-flex h-6 w-11 shrink-0 rounded-full transition-colors cursor-pointer ${
                  surface.reducedTransparency ? 'bg-[#007AFF]' : 'bg-slate-300'
                }`}
              >
                <span
                  className={`inline-block h-5 w-5 transform rounded-full bg-white shadow transition-transform mt-0.5 ${
                    surface.reducedTransparency
                      ? 'translate-x-5.5'
                      : 'translate-x-0.5'
                  }`}
                />
              </button>
            </div>
          </div>
        </div>
      )}

      {subTab === 'icons' && (
        <div className="space-y-4">
          <div className="space-y-2">
            <span className="block text-xs font-medium text-slate-700">
              Icon Pack Designs (8 Styles)
            </span>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5 max-h-[240px] overflow-y-auto pr-1">
              {ICON_PACK_OPTIONS.map((pack) => {
                const active = surface.packStyle === pack.id;
                return (
                  <button
                    key={pack.id}
                    type="button"
                    onClick={() =>
                      onSurfaceChange({ ...surface, packStyle: pack.id })
                    }
                    className={`text-left p-3 rounded-xl border transition-colors cursor-pointer ${
                      active
                        ? 'border-[#007AFF] bg-[#007AFF]/5'
                        : 'border-slate-200 bg-white hover:border-slate-300'
                    }`}
                  >
                    <div className="text-xs font-semibold text-slate-900">
                      {pack.title}
                    </div>
                    <p className="text-[11px] text-slate-600 mt-0.5">
                      {pack.subtitle}
                    </p>
                  </button>
                );
              })}
            </div>
          </div>

          {/* Icon Mask Shape */}
          <div className="space-y-2 pt-2 border-t border-slate-200">
            <span className="block text-xs font-medium text-slate-700">
              Launcher Icon Mask Shape
            </span>
            <div className="grid grid-cols-3 sm:grid-cols-5 gap-2">
              {ICON_MASK_SHAPES.map((shape) => {
                const active = surface.maskShape === shape.id;
                return (
                  <button
                    key={shape.id}
                    type="button"
                    onClick={() =>
                      onSurfaceChange({
                        ...surface,
                        maskShape: shape.id,
                        squircleCurvature: shape.defaultCurvature,
                      })
                    }
                    className={`px-2 py-1.5 text-xs font-medium rounded-lg border transition-colors whitespace-nowrap cursor-pointer ${
                      active
                        ? 'border-[#007AFF] bg-[#007AFF]/5 text-[#007AFF]'
                        : 'border-slate-200 bg-white text-slate-700 hover:border-slate-300'
                    }`}
                  >
                    {shape.label}
                  </button>
                );
              })}
            </div>
          </div>

          {/* Curvature, Icon Size & Grid Columns */}
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 pt-2 border-t border-slate-200">
            <div>
              <div className="flex items-center justify-between mb-1">
                <label
                  htmlFor="squircle-curvature-range"
                  className="text-xs font-medium text-slate-700"
                >
                  Corner Curvature
                </label>
                <span className="font-mono text-xs text-slate-700 tabular-nums">
                  {surface.squircleCurvature}%
                </span>
              </div>
              <input
                id="squircle-curvature-range"
                type="range"
                min={14}
                max={50}
                step={1}
                value={surface.squircleCurvature}
                onChange={(e) =>
                  onSurfaceChange({
                    ...surface,
                    squircleCurvature: Number(e.target.value),
                  })
                }
                className="w-full accent-[#007AFF] cursor-pointer"
              />
            </div>

            <div>
              <div className="flex items-center justify-between mb-1">
                <label
                  htmlFor="icon-size-range"
                  className="text-xs font-medium text-slate-700"
                >
                  Icon Tile Size
                </label>
                <span className="font-mono text-xs text-slate-700 tabular-nums">
                  {surface.iconSizePx}px
                </span>
              </div>
              <input
                id="icon-size-range"
                type="range"
                min={40}
                max={54}
                step={2}
                value={surface.iconSizePx}
                onChange={(e) =>
                  onSurfaceChange({
                    ...surface,
                    iconSizePx: Number(e.target.value),
                  })
                }
                className="w-full accent-[#007AFF] cursor-pointer"
              />
            </div>
          </div>

          {/* Grid Columns + Accent Color */}
          <div className="space-y-3 pt-2 border-t border-slate-200">
            <div className="flex items-center justify-between gap-4">
              <span className="text-xs font-medium text-slate-700">
                Phone Home Grid Columns
              </span>
              <div className="inline-flex items-center gap-1 p-1 bg-slate-100 rounded-lg">
                {([4, 5] as const).map((cols) => (
                  <button
                    key={cols}
                    type="button"
                    onClick={() =>
                      onSurfaceChange({ ...surface, gridColumns: cols })
                    }
                    className={`px-3 py-1 text-xs font-medium rounded-md transition-colors cursor-pointer ${
                      surface.gridColumns === cols
                        ? 'bg-white text-slate-900 shadow-xs'
                        : 'text-slate-600 hover:text-slate-900'
                    }`}
                  >
                    {cols} Columns
                  </button>
                ))}
              </div>
            </div>

            <div>
              <span className="block text-xs font-medium text-slate-700 mb-2">
                System Accent Color
              </span>
              <div className="flex flex-wrap items-center gap-2">
                {ACCENT_SWATCHES.map((swatch) => {
                  const active =
                    surface.accentTintHex.toLowerCase() ===
                    swatch.hex.toLowerCase();
                  return (
                    <button
                      key={swatch.hex}
                      type="button"
                      onClick={() =>
                        onSurfaceChange({
                          ...surface,
                          accentTintHex: swatch.hex,
                        })
                      }
                      aria-label={`Select ${swatch.label} accent`}
                      className={`flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg border text-xs font-medium transition-colors cursor-pointer ${
                        active
                          ? 'border-slate-900 bg-slate-100 text-slate-900'
                          : 'border-slate-200 bg-white text-slate-700 hover:border-slate-300'
                      }`}
                    >
                      <span
                        className="w-3 h-3 rounded-full"
                        style={{ backgroundColor: swatch.hex }}
                      />
                      <span>{swatch.label}</span>
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="flex items-center justify-between gap-4">
              <span className="text-xs font-medium text-slate-700">
                Dock Hover Magnification
              </span>
              <button
                type="button"
                role="switch"
                aria-checked={surface.dockMagnification}
                aria-label="Dock Hover Magnification"
                onClick={() =>
                  onSurfaceChange({
                    ...surface,
                    dockMagnification: !surface.dockMagnification,
                  })
                }
                className={`relative inline-flex h-6 w-11 shrink-0 rounded-full transition-colors cursor-pointer ${
                  surface.dockMagnification ? 'bg-[#007AFF]' : 'bg-slate-300'
                }`}
              >
                <span
                  className={`inline-block h-5 w-5 transform rounded-full bg-white shadow transition-transform mt-0.5 ${
                    surface.dockMagnification
                      ? 'translate-x-5.5'
                      : 'translate-x-0.5'
                  }`}
                />
              </button>
            </div>

            <div className="flex items-center justify-between gap-4">
              <span className="text-xs font-medium text-slate-700">
                Show Home Screen App Labels
              </span>
              <button
                type="button"
                role="switch"
                aria-checked={surface.showIconLabels}
                aria-label="Show Home Screen App Labels"
                onClick={() =>
                  onSurfaceChange({
                    ...surface,
                    showIconLabels: !surface.showIconLabels,
                  })
                }
                className={`relative inline-flex h-6 w-11 shrink-0 rounded-full transition-colors cursor-pointer ${
                  surface.showIconLabels ? 'bg-[#007AFF]' : 'bg-slate-300'
                }`}
              >
                <span
                  className={`inline-block h-5 w-5 transform rounded-full bg-white shadow transition-transform mt-0.5 ${
                    surface.showIconLabels ? 'translate-x-5.5' : 'translate-x-0.5'
                  }`}
                />
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
