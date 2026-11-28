import React from 'react';
import { ArrowRight, Layers, ShieldCheck, Smartphone } from 'lucide-react';
import {
  computeSpringMetrics,
  DeviceFormFactor,
  FONT_OPTIONS,
  GLASS_PRESETS,
  ICON_MASK_SHAPES,
  SavedPreset,
  ThemeConfig,
} from '../engine/themeEngine';
import { OEM_PROFILES } from '../engine/securityEngine';

interface OverviewPresetPanelProps {
  config: ThemeConfig;
  presets: SavedPreset[];
  formFactor: DeviceFormFactor;
  onSelectPreset: (preset: SavedPreset) => void;
  onFormFactorChange: (factor: DeviceFormFactor) => void;
  onNavigateSection: (
    section:
      | 'themes'
      | 'typography'
      | 'surfaces'
      | 'motion'
      | 'security'
      | 'export'
  ) => void;
}

export const OverviewPresetPanel: React.FC<OverviewPresetPanelProps> = ({
  config,
  presets,
  formFactor,
  onSelectPreset,
  onFormFactorChange,
  onNavigateSection,
}) => {
  const fontMeta =
    FONT_OPTIONS.find((f) => f.id === config.font.family) ?? FONT_OPTIONS[0];
  const glassMeta =
    GLASS_PRESETS.find((g) => g.id === config.surface.glassPreset) ??
    GLASS_PRESETS[0];
  const maskMeta =
    ICON_MASK_SHAPES.find((m) => m.id === config.surface.maskShape) ??
    ICON_MASK_SHAPES[0];
  const oemMeta =
    OEM_PROFILES.find((o) => o.id === config.root.targetOem) ??
    OEM_PROFILES[0];
  const spring = computeSpringMetrics(
    config.motion.stiffness,
    config.motion.damping,
    config.motion.speedScale
  );

  const featuredPresets = presets.slice(0, 4);

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-lg font-semibold text-slate-900">
          Theme Authoring Overview
        </h2>
        <p className="text-sm text-slate-600 mt-1">
          Lamina Studio is the visual theme workbench and package builder for
          the Lamina Android runtime (Kotlin + Jetpack Compose). Design
          packages once and inspect simulated layouts across phone, tablet, and
          desktop targets.
        </p>
      </div>

      {/* Featured Presets + Explorer Link */}
      <div className="space-y-2.5">
        <div className="flex items-center justify-between gap-2">
          <span className="text-xs font-medium text-slate-700">
            Featured Profiles
          </span>
          <button
            type="button"
            onClick={() => onNavigateSection('themes')}
            className="text-xs font-medium text-[#007AFF] hover:underline whitespace-nowrap cursor-pointer"
          >
            Browse All {presets.length} Themes
          </button>
        </div>

        <div className="grid grid-cols-1 gap-2.5">
          {featuredPresets.map((preset) => {
            const active = preset.config.id === config.id;
            return (
              <button
                key={preset.id}
                type="button"
                onClick={() => onSelectPreset(preset)}
                className={`w-full text-left px-4 py-3 rounded-xl border transition-colors flex items-center justify-between gap-3 cursor-pointer ${
                  active
                    ? 'border-[#007AFF] bg-[#007AFF]/5'
                    : 'border-slate-200 bg-white hover:border-slate-300'
                }`}
              >
                <div className="min-w-0">
                  <div className="text-sm font-medium text-slate-900 truncate">
                    {preset.name}
                  </div>
                  <div className="flex flex-wrap items-center gap-x-2 gap-y-0.5 text-xs text-slate-500 mt-0.5">
                    <span className="whitespace-nowrap">{preset.category}</span>
                    <span aria-hidden="true">·</span>
                    <span className="whitespace-nowrap">
                      {preset.config.appearance === 'dark'
                        ? 'Dark Surface'
                        : 'Light Surface'}
                    </span>
                    <span aria-hidden="true">·</span>
                    <span className="whitespace-nowrap">
                      {FONT_OPTIONS.find((f) => f.id === preset.config.font.family)
                        ?.label ?? 'SF Pro'}
                    </span>
                  </div>
                </div>
                <span
                  className="w-3.5 h-3.5 rounded-full shrink-0 border border-black/10"
                  style={{ backgroundColor: preset.config.surface.accentTintHex }}
                />
              </button>
            );
          })}
        </div>
      </div>

      {/* Active Configuration Summary */}
      <div className="divide-y divide-slate-200 border border-slate-200 rounded-xl bg-white">
        <button
          type="button"
          onClick={() => onNavigateSection('typography')}
          className="w-full px-4 py-3 text-left flex items-center justify-between gap-3 hover:bg-slate-50 transition-colors cursor-pointer"
        >
          <div>
            <div className="text-xs text-slate-500">Typography &amp; Clock</div>
            <div className="text-sm font-medium text-slate-900 mt-0.5">
              {fontMeta.label} · {config.font.scale.toFixed(2)}x
            </div>
          </div>
          <ArrowRight className="w-4 h-4 text-slate-400 shrink-0" />
        </button>

        <button
          type="button"
          onClick={() => onNavigateSection('surfaces')}
          className="w-full px-4 py-3 text-left flex items-center justify-between gap-3 hover:bg-slate-50 transition-colors cursor-pointer"
        >
          <div>
            <div className="text-xs text-slate-500">Wallpapers, Glass &amp; Icons</div>
            <div className="text-sm font-medium text-slate-900 mt-0.5 tabular-nums">
              {glassMeta.label} · {maskMeta.label} ({config.surface.gridColumns}{' '}
              cols)
            </div>
          </div>
          <ArrowRight className="w-4 h-4 text-slate-400 shrink-0" />
        </button>

        <button
          type="button"
          onClick={() => onNavigateSection('motion')}
          className="w-full px-4 py-3 text-left flex items-center justify-between gap-3 hover:bg-slate-50 transition-colors cursor-pointer"
        >
          <div>
            <div className="text-xs text-slate-500">Animation Physics</div>
            <div className="text-sm font-medium text-slate-900 mt-0.5 tabular-nums">
              {config.motion.reducedMotion
                ? 'Reduced Motion Active'
                : `${spring.estimatedDurationMs}ms · ζ=${spring.dampingRatio.toFixed(
                    2
                  )}`}
            </div>
          </div>
          <ArrowRight className="w-4 h-4 text-slate-400 shrink-0" />
        </button>

        <button
          type="button"
          onClick={() => onNavigateSection('security')}
          className="w-full px-4 py-3 text-left flex items-center justify-between gap-3 hover:bg-slate-50 transition-colors cursor-pointer"
        >
          <div>
            <div className="text-xs text-slate-500">Security &amp; Compatibility</div>
            <div className="text-sm font-medium text-slate-900 mt-0.5">
              {config.root.operatingMode === 'root'
                ? `Authorized Root (${config.root.backend.toUpperCase()})`
                : 'Standard Mode (No Root)'}{' '}
              · {oemMeta.name}
            </div>
          </div>
          <ArrowRight className="w-4 h-4 text-slate-400 shrink-0" />
        </button>
      </div>

      {/* Multi-Device Expansion */}
      <div className="p-4 rounded-xl border border-slate-200 bg-slate-50 space-y-3">
        <div className="flex items-center gap-2 text-xs font-semibold text-slate-800">
          <Layers className="w-4 h-4 text-[#007AFF]" />
          <span>Cross-Form-Factor Expansion</span>
        </div>
        <p className="text-xs text-slate-600 leading-relaxed">
          Inspect how your theme scales from handheld phone layouts to tablet
          split-view and macOS-styled Android Desktop windows.
        </p>
        <div className="grid grid-cols-3 gap-2">
          {(
            [
              { id: 'phone', label: 'Phone' },
              { id: 'tablet', label: 'Tablet' },
              { id: 'desktop', label: 'Desktop' },
            ] as const
          ).map((item) => (
            <button
              key={item.id}
              type="button"
              onClick={() => onFormFactorChange(item.id)}
              className={`px-2.5 py-2 text-xs font-medium rounded-lg border transition-colors whitespace-nowrap cursor-pointer ${
                formFactor === item.id
                  ? 'border-[#007AFF] bg-white text-[#007AFF] shadow-xs'
                  : 'border-slate-200 bg-white text-slate-700 hover:border-slate-300'
              }`}
            >
              {item.label}
            </button>
          ))}
        </div>
      </div>

      {/* Quick Action Footer */}
      <div className="flex items-center justify-between text-xs text-slate-500 pt-1">
        <span className="flex items-center gap-1.5">
          <ShieldCheck className="w-3.5 h-3.5 text-emerald-600" />
          Schema v2 Package Spec
        </span>
        <button
          type="button"
          onClick={() => onNavigateSection('export')}
          className="text-[#007AFF] font-medium hover:underline cursor-pointer flex items-center gap-1 whitespace-nowrap"
        >
          <Smartphone className="w-3.5 h-3.5" />
          <span>Export Package</span>
        </button>
      </div>
    </div>
  );
};
