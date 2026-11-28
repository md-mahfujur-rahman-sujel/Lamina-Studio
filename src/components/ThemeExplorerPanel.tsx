import React, { useState } from 'react';
import { Heart, Search } from 'lucide-react';
import {
  filterThemes,
  FONT_OPTIONS,
  SavedPreset,
  ThemeCategory,
  ThemeConfig,
  WALLPAPERS,
} from '../engine/themeEngine';

interface ThemeExplorerPanelProps {
  config: ThemeConfig;
  presets: SavedPreset[];
  favoriteIds: string[];
  onToggleFavorite: (id: string) => void;
  onApplyFullTheme: (preset: SavedPreset) => void;
  onApplyComponent: (
    preset: SavedPreset,
    component: 'wallpapers' | 'font' | 'surface' | 'motion'
  ) => void;
}

const CATEGORIES: Array<ThemeCategory | 'All'> = [
  'All',
  'iOS-Inspired',
  'macOS-Inspired',
  'Glass',
  'Dark',
  'Minimal',
  'Editorial',
];

export const ThemeExplorerPanel: React.FC<ThemeExplorerPanelProps> = ({
  config,
  presets,
  favoriteIds,
  onToggleFavorite,
  onApplyFullTheme,
  onApplyComponent,
}) => {
  const [searchQuery, setSearchQuery] = useState('');
  const [category, setCategory] = useState<ThemeCategory | 'All'>('All');
  const [favoritesOnly, setFavoritesOnly] = useState(false);
  const [expandedComponentId, setExpandedComponentId] = useState<string | null>(
    null
  );

  const visiblePresets = filterThemes(
    presets,
    searchQuery,
    category,
    favoritesOnly,
    favoriteIds
  );

  return (
    <div className="space-y-5">
      <div>
        <h2 className="text-lg font-semibold text-slate-900">
          Theme Library &amp; Component Explorer
        </h2>
        <p className="text-sm text-slate-600 mt-1">
          Browse {presets.length} curated profiles or apply wallpapers, fonts,
          glass surfaces, and motion curves independently.
        </p>
      </div>

      {/* Search & Favorites Filter */}
      <div className="flex items-center gap-2">
        <div className="relative flex-1">
          <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="search"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search themes by name, style, or vibe..."
            aria-label="Search themes"
            className="w-full pl-9 pr-3 py-2 text-xs bg-white border border-slate-200 rounded-lg text-slate-900 placeholder:text-slate-400 focus:outline-none focus:border-[#007AFF]"
          />
        </div>
        <button
          type="button"
          onClick={() => setFavoritesOnly((v) => !v)}
          aria-pressed={favoritesOnly}
          className={`inline-flex items-center gap-1.5 px-3 py-2 text-xs font-medium rounded-lg border transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
            favoritesOnly
              ? 'border-[#007AFF] bg-[#007AFF]/5 text-[#007AFF]'
              : 'border-slate-200 bg-white text-slate-700 hover:bg-slate-50'
          }`}
        >
          <Heart
            className={`w-3.5 h-3.5 ${
              favoritesOnly ? 'fill-[#007AFF] text-[#007AFF]' : ''
            }`}
          />
          <span>Favorites</span>
        </button>
      </div>

      {/* Category Filter Bar */}
      <div
        className="flex flex-wrap gap-1.5"
        role="group"
        aria-label="Theme category filter"
      >
        {CATEGORIES.map((cat) => {
          const active = category === cat;
          return (
            <button
              key={cat}
              type="button"
              onClick={() => setCategory(cat)}
              className={`px-2.5 py-1.5 text-xs font-medium rounded-lg transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                active
                  ? 'bg-slate-900 text-white'
                  : 'bg-slate-100 text-slate-700 hover:bg-slate-200'
              }`}
            >
              {cat}
            </button>
          );
        })}
      </div>

      {/* Theme Cards */}
      {visiblePresets.length === 0 ? (
        <div className="p-8 rounded-xl border border-slate-200 bg-slate-50 text-center">
          <div className="text-sm font-medium text-slate-900">
            No matching themes
          </div>
          <p className="text-xs text-slate-500 mt-1">
            Adjust your search query, category filter, or favorites toggle.
          </p>
          <button
            type="button"
            onClick={() => {
              setSearchQuery('');
              setCategory('All');
              setFavoritesOnly(false);
            }}
            className="mt-3 px-3 py-1.5 text-xs font-medium text-slate-700 bg-white border border-slate-200 rounded-lg hover:bg-slate-100 cursor-pointer"
          >
            Reset Filters
          </button>
        </div>
      ) : (
        <div className="space-y-3 max-h-[540px] overflow-y-auto pr-1">
          {visiblePresets.map((preset) => {
            const isActive = preset.config.id === config.id;
            const isFav = favoriteIds.includes(preset.id);
            const wp =
              WALLPAPERS.find((w) => w.id === preset.config.wallpaperId) ??
              WALLPAPERS[0];
            const fontLabel =
              FONT_OPTIONS.find((f) => f.id === preset.config.font.family)
                ?.label ?? 'SF Pro';
            const isExpanded = expandedComponentId === preset.id;

            return (
              <div
                key={preset.id}
                className={`rounded-xl border p-3.5 transition-colors ${
                  isActive
                    ? 'border-[#007AFF] bg-[#007AFF]/[0.03]'
                    : 'border-slate-200 bg-white'
                }`}
              >
                <div className="flex items-start gap-3.5">
                  {/* Representative Swatch / Preview */}
                  <div className="w-16 h-20 rounded-lg overflow-hidden shrink-0 border border-slate-200 relative">
                    {wp.kind === 'image' && wp.url ? (
                      <img
                        src={wp.url}
                        alt={preset.name}
                        referrerPolicy="no-referrer"
                        className="w-full h-full object-cover"
                      />
                    ) : (
                      <div
                        className="w-full h-full"
                        style={{ background: wp.cssBackground }}
                      />
                    )}
                    <span
                      className="absolute bottom-1.5 right-1.5 w-2.5 h-2.5 rounded-full border border-white/80"
                      style={{
                        backgroundColor: preset.config.surface.accentTintHex,
                      }}
                    />
                  </div>

                  <div className="flex-1 min-w-0">
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <div className="text-sm font-semibold text-slate-900 truncate">
                          {preset.name}
                        </div>
                        <div className="flex flex-wrap items-center gap-1.5 text-xs text-slate-500 mt-0.5">
                          <span>{preset.category}</span>
                          <span aria-hidden="true">·</span>
                          <span>
                            {preset.config.appearance === 'dark'
                              ? 'Dark'
                              : 'Light'}
                          </span>
                          <span aria-hidden="true">·</span>
                          <span>{fontLabel}</span>
                        </div>
                      </div>

                      <button
                        type="button"
                        onClick={() => onToggleFavorite(preset.id)}
                        aria-label={
                          isFav
                            ? `Remove ${preset.name} from favorites`
                            : `Favorite ${preset.name}`
                        }
                        aria-pressed={isFav}
                        className="p-1.5 rounded-lg text-slate-400 hover:text-rose-500 hover:bg-slate-100 transition-colors cursor-pointer shrink-0"
                      >
                        <Heart
                          className={`w-4 h-4 ${
                            isFav ? 'fill-rose-500 text-rose-500' : ''
                          }`}
                        />
                      </button>
                    </div>

                    <p className="text-xs text-slate-600 mt-1.5 line-clamp-2 leading-relaxed">
                      {preset.config.description}
                    </p>

                    <div className="flex flex-wrap items-center gap-2 mt-3">
                      <button
                        type="button"
                        onClick={() => onApplyFullTheme(preset)}
                        className={`px-3 py-1.5 text-xs font-medium rounded-lg transition-colors whitespace-nowrap cursor-pointer ${
                          isActive
                            ? 'bg-[#007AFF] text-white'
                            : 'bg-slate-900 text-white hover:bg-slate-800'
                        }`}
                      >
                        {isActive ? 'Applied' : 'Apply Theme'}
                      </button>
                      <button
                        type="button"
                        onClick={() =>
                          setExpandedComponentId(isExpanded ? null : preset.id)
                        }
                        aria-expanded={isExpanded}
                        className="px-2.5 py-1.5 text-xs font-medium text-slate-700 bg-slate-100 rounded-lg hover:bg-slate-200 transition-colors whitespace-nowrap cursor-pointer"
                      >
                        {isExpanded ? 'Hide Components' : 'Apply Component'}
                      </button>
                    </div>
                  </div>
                </div>

                {isExpanded && (
                  <div className="mt-3 pt-3 border-t border-slate-200 flex flex-wrap gap-1.5">
                    {(
                      [
                        { key: 'wallpapers', label: 'Wallpaper Only' },
                        { key: 'font', label: 'Typography Only' },
                        { key: 'surface', label: 'Icons & Glass Only' },
                        { key: 'motion', label: 'Motion Only' },
                      ] as const
                    ).map((comp) => (
                      <button
                        key={comp.key}
                        type="button"
                        onClick={() => onApplyComponent(preset, comp.key)}
                        className="px-2.5 py-1 text-[11px] font-medium text-slate-700 bg-white border border-slate-200 rounded-md hover:border-[#007AFF] hover:text-[#007AFF] transition-colors cursor-pointer"
                      >
                        {comp.label}
                      </button>
                    ))}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};
