import React, { useState } from 'react';
import { AlertCircle, Check, Upload } from 'lucide-react';
import {
  FONT_OPTIONS,
  FontConfig,
  FontFamilyOption,
  LockClockStyle,
  OperatingMode,
} from '../engine/themeEngine';
import { validateFontBinaryHeader } from '../engine/securityEngine';

interface TypographyPanelProps {
  font: FontConfig;
  operatingMode: OperatingMode;
  onChange: (next: FontConfig) => void;
  onCustomFontBinary?: (bytes: Uint8Array | undefined, filename?: string) => void;
}

const FONT_CATEGORIES = [
  'All',
  'Neo-Grotesque',
  'Rounded',
  'Editorial Serif',
  'Monospace',
] as const;

const CLOCK_STYLES: Array<{ id: LockClockStyle; label: string }> = [
  { id: 'classic-stack', label: 'Classic Stack' },
  { id: 'editorial-serif', label: 'Editorial Serif' },
  { id: 'compact-inline', label: 'Compact Inline' },
  { id: 'dual-tone', label: 'Dual-Tone Accent' },
];

export const TypographyPanel: React.FC<TypographyPanelProps> = ({
  font,
  operatingMode,
  onChange,
  onCustomFontBinary,
}) => {
  const [fontCategory, setFontCategory] =
    useState<(typeof FONT_CATEGORIES)[number]>('All');
  const [uploadStatus, setUploadStatus] = useState<{
    type: 'ok' | 'error';
    message: string;
  } | null>(null);

  const selectedMeta =
    FONT_OPTIONS.find((f) => f.id === font.family) ?? FONT_OPTIONS[0];

  const visibleFonts = FONT_OPTIONS.filter(
    (f) => fontCategory === 'All' || f.category === fontCategory
  );

  const handleFontFileChange = async (
    e: React.ChangeEvent<HTMLInputElement>
  ) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;

    try {
      const slice = file.slice(0, 16);
      const buffer = await slice.arrayBuffer();
      const headerBytes = new Uint8Array(buffer);
      const result = validateFontBinaryHeader(file.name, headerBytes, file.size);

      if (!result.valid) {
        setUploadStatus({
          type: 'error',
          message: result.error ?? 'Font validation failed.',
        });
        return;
      }

      // Load validated font safely into the browser FontFaceSet for live preview
      const fullBuffer = await file.arrayBuffer();
      const fullBytes = new Uint8Array(fullBuffer);
      const safeFaceName = `LaminaCustomFont_${Date.now()}`;
      const face = new FontFace(safeFaceName, fullBuffer);
      await face.load();
      document.fonts.add(face);

      onCustomFontBinary?.(fullBytes, file.name);
      onChange({
        ...font,
        customFontName: safeFaceName,
      });

      setUploadStatus({
        type: 'ok',
        message: `Verified ${result.formatLabel}: ${file.name} (${Math.round(
          file.size / 1024
        )} KB) loaded and ready for package bundling.`,
      });
    } catch {
      setUploadStatus({
        type: 'error',
        message: 'Could not read or decode font binary.',
      });
    }
  };

  return (
    <div className="space-y-5">
      <div>
        <h2 className="text-lg font-semibold text-slate-900">
          Typography &amp; Font Studio
        </h2>
        <p className="text-sm text-slate-600 mt-1">
          {operatingMode === 'root'
            ? 'Previewing in-app typography and staging systemless /system/etc/fonts.xml overrides for authorized root mounts.'
            : 'In Standard Mode, typography applies inside the launcher and companion preview without modifying Android system fonts.'}
        </p>
      </div>

      {/* Category Filter */}
      <div
        className="flex flex-wrap gap-1.5"
        role="group"
        aria-label="Font family category filter"
      >
        {FONT_CATEGORIES.map((cat) => (
          <button
            key={cat}
            type="button"
            onClick={() => setFontCategory(cat)}
            className={`px-2.5 py-1 text-xs font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
              fontCategory === cat
                ? 'bg-slate-900 text-white'
                : 'bg-slate-100 text-slate-700 hover:bg-slate-200'
            }`}
          >
            {cat}
          </button>
        ))}
      </div>

      {/* 10 Font Families */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5 max-h-[300px] overflow-y-auto pr-1">
        {visibleFonts.map((option) => {
          const active = !font.customFontName && font.family === option.id;
          return (
            <button
              key={option.id}
              type="button"
              onClick={() =>
                onChange({
                  ...font,
                  family: option.id as FontFamilyOption,
                  customFontName: undefined,
                })
              }
              className={`text-left p-3.5 rounded-xl border transition-colors cursor-pointer ${
                active
                  ? 'border-[#007AFF] bg-[#007AFF]/5'
                  : 'border-slate-200 bg-white hover:border-slate-300'
              }`}
            >
              <div className="flex items-baseline justify-between gap-2">
                <span
                  className="text-sm font-semibold text-slate-900 truncate"
                  style={{ fontFamily: option.cssFamily }}
                >
                  {option.label}
                </span>
                <span className="font-mono text-[10px] text-slate-500 shrink-0">
                  {option.category}
                </span>
              </div>
              <p className="text-[11px] text-slate-600 mt-1 line-clamp-2">
                {option.description}
              </p>
            </button>
          );
        })}
      </div>

      {/* Custom TTF/OTF Validated Import */}
      <div className="p-3.5 rounded-xl border border-slate-200 bg-slate-50 space-y-2.5">
        <div className="flex items-center justify-between gap-3">
          <div>
            <div className="text-xs font-semibold text-slate-900">
              Import Local TTF / OTF / WOFF2 Font
            </div>
            <div className="text-[11px] text-slate-500">
              Checks binary magic header bytes and enforces an 8 MB limit before
              rendering.
            </div>
          </div>
          <label className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-slate-800 bg-white border border-slate-200 rounded-lg hover:bg-slate-100 transition-colors whitespace-nowrap shrink-0 cursor-pointer">
            <Upload className="w-3.5 h-3.5" />
            <span>Choose Font</span>
            <input
              type="file"
              accept=".ttf,.otf,.woff2"
              onChange={handleFontFileChange}
              className="sr-only"
            />
          </label>
        </div>

        {uploadStatus && (
          <div
            role="status"
            className={`px-3 py-2 rounded-lg text-xs flex items-center gap-2 ${
              uploadStatus.type === 'ok'
                ? 'bg-emerald-50 text-emerald-800 border border-emerald-200'
                : 'bg-rose-50 text-rose-800 border border-rose-200'
            }`}
          >
            {uploadStatus.type === 'ok' ? (
              <Check className="w-3.5 h-3.5 shrink-0" />
            ) : (
              <AlertCircle className="w-3.5 h-3.5 shrink-0" />
            )}
            <span>{uploadStatus.message}</span>
          </div>
        )}
      </div>

      {/* Lock Screen Clock Style */}
      <div className="pt-2 border-t border-slate-200 space-y-2">
        <span className="block text-xs font-medium text-slate-700">
          Lock Screen Clock Style
        </span>
        <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
          {CLOCK_STYLES.map((cs) => (
            <button
              key={cs.id}
              type="button"
              onClick={() => onChange({ ...font, lockClockStyle: cs.id })}
              className={`px-2.5 py-2 text-xs font-medium rounded-lg border transition-colors whitespace-nowrap cursor-pointer ${
                font.lockClockStyle === cs.id
                  ? 'border-[#007AFF] bg-[#007AFF]/5 text-[#007AFF]'
                  : 'border-slate-200 bg-white text-slate-700 hover:border-slate-300'
              }`}
            >
              {cs.label}
            </button>
          ))}
        </div>
      </div>

      {/* Weights & Scale */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 pt-2 border-t border-slate-200">
        <div>
          <label
            htmlFor="display-weight-select"
            className="block text-xs font-medium text-slate-700 mb-1.5"
          >
            Display &amp; Clock Weight
          </label>
          <select
            id="display-weight-select"
            value={font.displayWeight}
            onChange={(e) =>
              onChange({
                ...font,
                displayWeight: Number(e.target.value) as 500 | 600 | 700,
              })
            }
            className="w-full px-3 py-2 text-sm bg-white border border-slate-200 rounded-lg text-slate-900 focus:outline-none focus:border-[#007AFF]"
          >
            <option value={500}>Medium (500)</option>
            <option value={600}>Semibold (600)</option>
            <option value={700}>Bold (700)</option>
          </select>
        </div>

        <div>
          <label
            htmlFor="body-weight-select"
            className="block text-xs font-medium text-slate-700 mb-1.5"
          >
            Body &amp; Label Weight
          </label>
          <select
            id="body-weight-select"
            value={font.bodyWeight}
            onChange={(e) =>
              onChange({
                ...font,
                bodyWeight: Number(e.target.value) as 400 | 500,
              })
            }
            className="w-full px-3 py-2 text-sm bg-white border border-slate-200 rounded-lg text-slate-900 focus:outline-none focus:border-[#007AFF]"
          >
            <option value={400}>Regular (400)</option>
            <option value={500}>Medium (500)</option>
          </select>
        </div>
      </div>

      {/* Scale & Tracking */}
      <div className="space-y-4 pt-2 border-t border-slate-200">
        <div>
          <div className="flex items-center justify-between mb-1.5">
            <label
              htmlFor="font-scale-range"
              className="text-xs font-medium text-slate-700"
            >
              Global UI Font Scale
            </label>
            <span className="font-mono text-xs text-slate-700 tabular-nums">
              {font.scale.toFixed(2)}x
            </span>
          </div>
          <input
            id="font-scale-range"
            type="range"
            min={0.85}
            max={1.25}
            step={0.05}
            value={font.scale}
            onChange={(e) =>
              onChange({ ...font, scale: Number(e.target.value) })
            }
            className="w-full accent-[#007AFF] cursor-pointer"
          />
        </div>

        <div>
          <div className="flex items-center justify-between mb-1.5">
            <label
              htmlFor="letter-spacing-range"
              className="text-xs font-medium text-slate-700"
            >
              Tracking (Letter Spacing)
            </label>
            <span className="font-mono text-xs text-slate-700 tabular-nums">
              {font.letterSpacingEm > 0 ? '+' : ''}
              {font.letterSpacingEm.toFixed(3)}em
            </span>
          </div>
          <input
            id="letter-spacing-range"
            type="range"
            min={-0.03}
            max={0.04}
            step={0.005}
            value={font.letterSpacingEm}
            onChange={(e) =>
              onChange({ ...font, letterSpacingEm: Number(e.target.value) })
            }
            className="w-full accent-[#007AFF] cursor-pointer"
          />
        </div>

        <div className="flex items-center justify-between gap-4">
          <div>
            <div className="text-sm font-medium text-slate-900">
              Enforce Tabular Numerals
            </div>
            <p className="text-xs text-slate-500 mt-0.5">
              Aligns clock digits and metric columns vertically.
            </p>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={font.tabularNumerals}
            aria-label="Enforce Tabular Numerals"
            onClick={() =>
              onChange({ ...font, tabularNumerals: !font.tabularNumerals })
            }
            className={`relative inline-flex h-6 w-11 shrink-0 rounded-full transition-colors cursor-pointer ${
              font.tabularNumerals ? 'bg-[#007AFF]' : 'bg-slate-300'
            }`}
          >
            <span
              className={`inline-block h-5 w-5 transform rounded-full bg-white shadow transition-transform mt-0.5 ${
                font.tabularNumerals ? 'translate-x-5.5' : 'translate-x-0.5'
              }`}
            />
          </button>
        </div>
      </div>

      {/* Specimen Preview */}
      <div className="p-4 rounded-xl border border-slate-200 bg-slate-50">
        <div className="text-xs text-slate-500 mb-2">
          In-App Specimen ·{' '}
          {font.customFontName ? 'Custom Imported Binary' : selectedMeta.ttfFilename}
        </div>
        <div
          className="text-2xl text-slate-900"
          style={{
            fontFamily: font.customFontName
              ? `"${font.customFontName}", ${selectedMeta.cssFamily}`
              : selectedMeta.cssFamily,
            fontWeight: font.displayWeight,
            letterSpacing: `${font.letterSpacingEm}em`,
            fontVariantNumeric: font.tabularNumerals ? 'tabular-nums' : 'normal',
          }}
        >
          09:41 · System Preferences
        </div>
      </div>
    </div>
  );
};
