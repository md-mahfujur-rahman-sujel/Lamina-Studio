import React, { useEffect, useMemo, useState } from 'react';
import { Check, Search } from 'lucide-react';
import { LIBRARY_PRESETS } from '../engine/libraryPresets';
import {
  FONT_OPTIONS,
  WALLPAPERS,
  type SavedPreset,
  type ThemeConfig,
} from '../engine/themeEngine';

type LibraryTab = 'wallpapers' | 'fonts' | 'themes';

const PAGE_SIZE = 24;

interface LibraryPanelProps {
  config: ThemeConfig;
  onApplyWallpaper: (wallpaperId: string) => void;
  onApplyFont: (fontId: string) => void;
  onApplyTheme: (preset: SavedPreset) => void;
}

const TAB_LABELS: Record<LibraryTab, string> = {
  wallpapers: 'Wallpapers',
  fonts: 'Fonts',
  themes: 'Themes',
};

export function LibraryPanel({
  config,
  onApplyWallpaper,
  onApplyFont,
  onApplyTheme,
}: LibraryPanelProps) {
  const [tab, setTab] = useState<LibraryTab>('wallpapers');
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState('All');
  const [limit, setLimit] = useState(PAGE_SIZE);

  const wallpapers = useMemo(() => WALLPAPERS.filter((w) => w.source), []);
  const fonts = useMemo(() => FONT_OPTIONS.filter((f) => f.bundledUrl), []);

  useEffect(() => {
    setLimit(PAGE_SIZE);
    setCategory('All');
  }, [tab]);

  useEffect(() => {
    setLimit(PAGE_SIZE);
  }, [query, category]);

  const q = query.trim().toLowerCase();

  const wallpaperCategories = useMemo(
    () => ['All', ...Array.from(new Set(wallpapers.map((w) => w.category)))],
    [wallpapers]
  );
  const fontCategories = useMemo(
    () => ['All', ...Array.from(new Set(fonts.map((f) => f.category)))],
    [fonts]
  );

  const filteredWallpapers = useMemo(
    () =>
      wallpapers.filter(
        (w) =>
          (category === 'All' || w.category === category) &&
          (!q ||
            `${w.name} ${w.subtitle} ${w.credit ?? ''}`.toLowerCase().includes(q))
      ),
    [wallpapers, category, q]
  );
  const filteredFonts = useMemo(
    () =>
      fonts.filter(
        (f) =>
          (category === 'All' || f.category === category) &&
          (!q || `${f.label} ${f.category}`.toLowerCase().includes(q))
      ),
    [fonts, category, q]
  );
  const filteredThemes = useMemo(
    () =>
      LIBRARY_PRESETS.filter(
        (p) => !q || `${p.name} ${p.config.description}`.toLowerCase().includes(q)
      ),
    [q]
  );

  const total =
    tab === 'wallpapers'
      ? filteredWallpapers.length
      : tab === 'fonts'
        ? filteredFonts.length
        : filteredThemes.length;
  const categories =
    tab === 'wallpapers'
      ? wallpaperCategories
      : tab === 'fonts'
        ? fontCategories
        : [];
  const libraryEmpty =
    wallpapers.length === 0 && fonts.length === 0 && LIBRARY_PRESETS.length === 0;

  return (
    <div className="space-y-5">
      <div>
        <h2 className="text-lg font-semibold tracking-tight text-slate-900">
          Free Library
        </h2>
        <p className="mt-1 text-sm text-slate-500">
          Open-license wallpapers, fonts and ready-made themes bundled with the
          app (CC0, public domain, SIL OFL). Credits live in{' '}
          <code className="text-xs">public/library/NOTICES.md</code>.
        </p>
      </div>

      {libraryEmpty ? (
        <div className="rounded-xl border border-dashed border-slate-300 bg-slate-50 p-6 text-sm text-slate-600">
          The library has not been downloaded yet. Run{' '}
          <code className="rounded bg-white px-1.5 py-0.5 text-xs">
            npm run library:fetch
          </code>{' '}
          in the project folder, then restart the dev server.
        </div>
      ) : (
        <>
          <div className="flex flex-wrap items-center gap-2">
            <div
              role="tablist"
              aria-label="Library sections"
              className="inline-flex rounded-lg bg-slate-100 p-1"
            >
              {(Object.keys(TAB_LABELS) as LibraryTab[]).map((id) => (
                <button
                  key={id}
                  type="button"
                  role="tab"
                  aria-selected={tab === id}
                  onClick={() => setTab(id)}
                  className={`rounded-md px-3 py-1.5 text-sm transition-colors cursor-pointer ${
                    tab === id
                      ? 'bg-white font-medium text-slate-900 shadow-sm'
                      : 'text-slate-600 hover:text-slate-900'
                  }`}
                >
                  {TAB_LABELS[id]}
                </button>
              ))}
            </div>
            <label className="relative ml-auto min-w-[180px] flex-1 sm:flex-none">
              <Search className="pointer-events-none absolute left-2.5 top-2.5 h-4 w-4 text-slate-400" />
              <input
                type="search"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder={`Search ${TAB_LABELS[tab].toLowerCase()}`}
                className="w-full rounded-lg border border-slate-200 bg-white py-2 pl-8 pr-3 text-sm outline-none focus:border-blue-400"
              />
            </label>
          </div>

          {categories.length > 1 && (
            <div className="flex flex-wrap gap-1.5">
              {categories.map((c) => (
                <button
                  key={c}
                  type="button"
                  aria-pressed={category === c}
                  onClick={() => setCategory(c)}
                  className={`rounded-full border px-3 py-1 text-xs transition-colors cursor-pointer ${
                    category === c
                      ? 'border-slate-900 bg-slate-900 text-white'
                      : 'border-slate-200 bg-white text-slate-600 hover:border-slate-300'
                  }`}
                >
                  {c}
                </button>
              ))}
            </div>
          )}

          <p className="text-xs text-slate-500">
            Showing {Math.min(limit, total)} of {total}
          </p>

          {tab === 'wallpapers' && (
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
              {filteredWallpapers.slice(0, limit).map((w) => {
                const selected = config.wallpaperId === w.id;
                return (
                  <button
                    key={w.id}
                    type="button"
                    aria-pressed={selected}
                    onClick={() => onApplyWallpaper(w.id)}
                    title={w.credit}
                    className={`group overflow-hidden rounded-xl border text-left transition-all cursor-pointer ${
                      selected
                        ? 'border-blue-500 ring-2 ring-blue-500/30'
                        : 'border-slate-200 hover:border-slate-300 hover:shadow-md'
                    }`}
                  >
                    <div
                      className="relative aspect-[9/16] w-full bg-slate-100"
                      style={{ background: w.cssBackground }}
                    >
                      <img
                        src={w.thumbUrl ?? w.url}
                        alt={w.name}
                        loading="lazy"
                        decoding="async"
                        className="h-full w-full object-cover transition-transform duration-300 group-hover:scale-[1.03]"
                      />
                      {selected && (
                        <span className="absolute right-2 top-2 rounded-full bg-blue-500 p-1 text-white">
                          <Check className="h-3 w-3" />
                        </span>
                      )}
                    </div>
                    <div className="p-2.5">
                      <p className="truncate text-xs font-medium text-slate-900">
                        {w.name}
                      </p>
                      <p className="truncate text-[11px] text-slate-500">
                        {w.subtitle}
                      </p>
                      <p className="mt-1 text-[10px] uppercase tracking-wide text-slate-400">
                        {w.license}
                      </p>
                    </div>
                  </button>
                );
              })}
            </div>
          )}

          {tab === 'fonts' && (
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              {filteredFonts.slice(0, limit).map((f) => {
                const selected = config.font.family === f.id;
                return (
                  <button
                    key={f.id}
                    type="button"
                    aria-pressed={selected}
                    onClick={() => onApplyFont(f.id)}
                    className={`rounded-xl border p-4 text-left transition-all cursor-pointer ${
                      selected
                        ? 'border-blue-500 ring-2 ring-blue-500/30'
                        : 'border-slate-200 hover:border-slate-300 hover:shadow-md'
                    }`}
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div>
                        <p className="text-sm font-medium text-slate-900">
                          {f.label}
                        </p>
                        <p className="text-[11px] text-slate-500">{f.category}</p>
                      </div>
                      {selected && (
                        <span className="rounded-full bg-blue-500 p-1 text-white">
                          <Check className="h-3 w-3" />
                        </span>
                      )}
                    </div>
                    <p
                      className="mt-3 truncate text-2xl leading-tight text-slate-900"
                      style={{ fontFamily: f.cssFamily }}
                    >
                      Aa Quick brown fox 0123
                    </p>
                    <p className="mt-2 text-[10px] uppercase tracking-wide text-slate-400">
                      {f.license} · {f.description}
                    </p>
                  </button>
                );
              })}
            </div>
          )}

          {tab === 'themes' && (
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
              {filteredThemes.slice(0, limit).map((p) => {
                const wp = WALLPAPERS.find((w) => w.id === p.config.wallpaperId);
                const selected = config.id === p.config.id;
                return (
                  <button
                    key={p.id}
                    type="button"
                    aria-pressed={selected}
                    onClick={() => onApplyTheme(p)}
                    className={`group overflow-hidden rounded-xl border text-left transition-all cursor-pointer ${
                      selected
                        ? 'border-blue-500 ring-2 ring-blue-500/30'
                        : 'border-slate-200 hover:border-slate-300 hover:shadow-md'
                    }`}
                  >
                    <div
                      className="relative aspect-[9/16] w-full"
                      style={{ background: wp?.cssBackground }}
                    >
                      {wp && (
                        <img
                          src={wp.thumbUrl ?? wp.url}
                          alt=""
                          loading="lazy"
                          decoding="async"
                          className="h-full w-full object-cover"
                        />
                      )}
                      <span
                        className="absolute bottom-2 left-2 h-3 w-3 rounded-full ring-2 ring-white/80"
                        style={{ background: p.config.surface.accentTintHex }}
                      />
                      {selected && (
                        <span className="absolute right-2 top-2 rounded-full bg-blue-500 p-1 text-white">
                          <Check className="h-3 w-3" />
                        </span>
                      )}
                    </div>
                    <div className="p-2.5">
                      <p className="truncate text-xs font-medium text-slate-900">
                        {p.name}
                      </p>
                      <p className="truncate text-[11px] text-slate-500">
                        {p.category} · {p.config.appearance}
                      </p>
                    </div>
                  </button>
                );
              })}
            </div>
          )}

          {total > limit && (
            <button
              type="button"
              onClick={() => setLimit((n) => n + PAGE_SIZE)}
              className="w-full rounded-lg border border-slate-200 bg-white py-2 text-sm text-slate-700 transition-colors hover:bg-slate-50 cursor-pointer"
            >
              Show more
            </button>
          )}

          {total === 0 && (
            <p className="py-6 text-center text-sm text-slate-500">
              Nothing matches that search.
            </p>
          )}
        </>
      )}
    </div>
  );
}
