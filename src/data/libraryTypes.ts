/**
 * Shapes of the bundled open-license library (see tools/library).
 * Hand-written; the data itself lives in libraryCatalog.generated.ts.
 */

export interface LibraryWallpaperEntry {
  id: string;
  name: string;
  subtitle: string;
  /** Portrait 1080x2400 JPEG. */
  url: string;
  /** 360x780 preview. */
  thumbUrl: string;
  /** Landscape 1920x1080 JPEG for desktop. */
  wideUrl: string;
  cssBackground: string;
  recommendedMode: 'light' | 'dark';
  accentColor: string;
  category: 'Fine Art' | 'Prints & Drawings' | 'Cosmos' | 'Photography';
  credit: string;
  license: string;
  sourceUrl: string;
  source: string;
}

export interface LibraryFontEntry {
  id: string;
  label: string;
  category:
    | 'Neo-Grotesque'
    | 'Rounded'
    | 'Editorial Serif'
    | 'Monospace'
    | 'Display';
  androidAlias: string;
  cssFamily: string;
  ttfFilename: string;
  url: string;
  description: string;
  license: string;
  credit: string;
  sourceUrl: string;
  designer: string;
}

export interface LibraryThemeRecipe {
  id: string;
  name: string;
  category:
    | 'iOS-Inspired'
    | 'macOS-Inspired'
    | 'Glass'
    | 'Dark'
    | 'Minimal'
    | 'Editorial';
  author: string;
  description: string;
  appearance: 'light' | 'dark';
  wallpaperId: string;
  fontId: string;
  lockClockStyle:
    | 'classic-stack'
    | 'editorial-serif'
    | 'compact-inline'
    | 'dual-tone';
  packStyle:
    | 'cupertino-glass'
    | 'sonoma-depth'
    | 'liquid-frosted'
    | 'monochrome-tint'
    | 'classic-aqua'
    | 'obsidian-minimal'
    | 'paper-daylight'
    | 'brushed-titanium';
  maskShape: 'squircle' | 'rounded' | 'circle' | 'teardrop' | 'soft-hex';
  glassPreset:
    | 'subtle-frost'
    | 'liquid-glass'
    | 'matte-acrylic'
    | 'obsidian-smoke'
    | 'high-contrast';
  accentHex: string;
  updatedAt: string;
}
