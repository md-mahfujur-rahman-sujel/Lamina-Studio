import {
  LIBRARY_FONTS,
  LIBRARY_WALLPAPERS,
} from '../data/libraryCatalog.generated.ts';

export type DeviceFormFactor = 'phone' | 'tablet' | 'desktop';
export type DeviceScreenMode = 'home' | 'control-center' | 'lock-screen';
export type AppearanceMode = 'light' | 'dark';
export type OperatingMode = 'standard' | 'root';
export type RootBackend = 'magisk' | 'kernelsu' | 'apatch';

export type IconPackStyle =
  | 'cupertino-glass'
  | 'sonoma-depth'
  | 'liquid-frosted'
  | 'monochrome-tint'
  | 'classic-aqua'
  | 'obsidian-minimal'
  | 'paper-daylight'
  | 'brushed-titanium';

export type IconMaskShape =
  | 'squircle'
  | 'rounded'
  | 'circle'
  | 'teardrop'
  | 'soft-hex';

export type GlassPresetId =
  | 'subtle-frost'
  | 'liquid-glass'
  | 'matte-acrylic'
  | 'obsidian-smoke'
  | 'high-contrast';

export type FontFamilyOption =
  | 'sf-pro-style'
  | 'sf-rounded-style'
  | 'dm-grotesque'
  | 'manrope-ui'
  | 'urbanist-light'
  | 'new-york-serif'
  | 'fraunces-display'
  | 'playfair-classic'
  | 'sf-mono-tech'
  | 'ibm-plex-mono'
  // Library fonts use ids like "lib-font-inter"; the intersection keeps editor autocomplete.
  | (string & {});

export type LockClockStyle =
  | 'classic-stack'
  | 'editorial-serif'
  | 'compact-inline'
  | 'dual-tone';

export type ThemeCategory =
  | 'iOS-Inspired'
  | 'macOS-Inspired'
  | 'Glass'
  | 'Dark'
  | 'Minimal'
  | 'Editorial';

export interface CustomGradientConfig {
  enabled: boolean;
  stop1: string;
  stop2: string;
  stop3: string;
  angleDeg: number;
}

export interface WallpaperOption {
  id: string;
  name: string;
  subtitle: string;
  kind: 'image' | 'mesh';
  url?: string;
  cssBackground: string;
  recommendedMode: AppearanceMode;
  accentColor: string;
  category:
    | 'Photography'
    | 'Architectural Glass'
    | 'Ambient Mesh'
    | 'Fine Art'
    | 'Prints & Drawings'
    | 'Cosmos';
  /** Library-only extras (open-licensed bundled assets). */
  thumbUrl?: string;
  wideUrl?: string;
  credit?: string;
  license?: string;
  sourceUrl?: string;
  source?: string;
}

export interface FontOptionEntry {
  id: FontFamilyOption;
  label: string;
  category: 'Neo-Grotesque' | 'Rounded' | 'Editorial Serif' | 'Monospace' | 'Display';
  androidAlias: string;
  cssFamily: string;
  ttfFilename: string;
  description: string;
  /** Library-only extras (OFL fonts bundled with the app). */
  bundledUrl?: string;
  license?: string;
  credit?: string;
  sourceUrl?: string;
}

const LIBRARY_WALLPAPER_OPTIONS: WallpaperOption[] = LIBRARY_WALLPAPERS.map((w) => ({
  id: w.id,
  name: w.name,
  subtitle: w.subtitle,
  kind: 'image' as const,
  url: w.url,
  thumbUrl: w.thumbUrl,
  wideUrl: w.wideUrl,
  cssBackground: w.cssBackground,
  recommendedMode: w.recommendedMode,
  accentColor: w.accentColor,
  category: w.category,
  credit: w.credit,
  license: w.license,
  sourceUrl: w.sourceUrl,
  source: w.source,
}));

const LIBRARY_FONT_OPTIONS: FontOptionEntry[] = LIBRARY_FONTS.map((f) => ({
  id: f.id,
  label: f.label,
  category: f.category,
  androidAlias: f.androidAlias,
  cssFamily: f.cssFamily,
  ttfFilename: f.ttfFilename,
  description: f.description,
  bundledUrl: f.url,
  license: f.license,
  credit: f.credit,
  sourceUrl: f.sourceUrl,
}));

export interface FontConfig {
  family: FontFamilyOption;
  displayWeight: 500 | 600 | 700;
  bodyWeight: 400 | 500;
  scale: number; // 0.85 to 1.25
  letterSpacingEm: number; // -0.03 to 0.04
  tabularNumerals: boolean;
  lockClockStyle: LockClockStyle;
  systemlessFontPath: string;
  customFontName?: string;
}

export interface IconSurfaceConfig {
  packStyle: IconPackStyle;
  maskShape: IconMaskShape;
  squircleCurvature: number; // 14 to 50 (% border-radius equivalent)
  iconSizePx: number; // 40 to 56
  gridColumns: 4 | 5;
  glassPreset: GlassPresetId;
  glassBlurPx: number; // 0 to 40
  glassOpacity: number; // 0.25 to 0.95
  glassSaturationPercent: number; // 100 to 180
  specularBorderOpacity: number; // 0 to 0.9
  reducedTransparency: boolean;
  dockMagnification: boolean;
  showIconLabels: boolean;
  accentTintHex: string;
}

export interface MotionConfig {
  stiffness: number; // 180 to 520
  damping: number; // 16 to 44
  speedScale: number; // 0.5 to 1.6
  reducedMotion: boolean;
  dynamicIslandMorph: boolean;
  predictiveBackCurve: boolean;
  windowScaleHook: boolean;
}

export const THEME_PACKAGE_SCHEMA_VERSION = 2;

export interface RootBypassConfig {
  operatingMode: OperatingMode;
  backend: RootBackend;
  androidApiLevel: 33 | 34 | 35 | 36;
  targetOem:
    | 'pixel-aosp'
    | 'samsung-oneui'
    | 'xiaomi-hyperos'
    | 'oplus-coloros'
    | 'vivo-funtouch'
    | 'motorola-hello';
  declaredManufacturer: string;
  declaredModel: string;
  firmwareFingerprint: string;
  enabledHooks: string[];
}

export interface ThemeConfig {
  id: string;
  name: string;
  category: ThemeCategory;
  author: string;
  description: string;
  appearance: AppearanceMode;
  wallpaperId: string;
  lockWallpaperId: string;
  customGradient: CustomGradientConfig;
  importedWallpaperUrl?: string;
  importedWallpaperName?: string;
  font: FontConfig;
  surface: IconSurfaceConfig;
  motion: MotionConfig;
  root: RootBypassConfig;
}

export interface SavedPreset {
  id: string;
  name: string;
  category: ThemeCategory;
  updatedAt: string;
  targetDevices: DeviceFormFactor[];
  isBuiltIn?: boolean;
  config: ThemeConfig;
}

export interface RootCapabilityHook {
  id: string;
  title: string;
  layer: 'RRO' | 'Systemless' | 'WindowManager' | 'Companion';
  targetPackage: string;
  oems: Array<RootBypassConfig['targetOem']>;
  requiresRoot: boolean;
  description: string;
  safetyNote: string;
}

export interface SpringMetrics {
  dampingRatio: number;
  estimatedDurationMs: number;
  overshootPercent: number;
  cssCubicBezier: string;
  androidInterpolatorXml: string;
}

export interface ModuleFile {
  path: string;
  language: 'properties' | 'bash' | 'xml' | 'json' | 'markdown' | 'svg' | 'binary';
  summary: string;
  content: string;
  binaryBytes?: Uint8Array;
}

export interface PackageExportAssets {
  homeWallpaperBytes?: Uint8Array;
  homeWallpaperExt?: 'jpg' | 'png' | 'webp';
  lockWallpaperBytes?: Uint8Array;
  lockWallpaperExt?: 'jpg' | 'png' | 'webp';
  customFontBytes?: Uint8Array;
  customFontFilename?: string;
}

const CORE_WALLPAPERS: WallpaperOption[] = [
  {
    id: 'cupertino-glass',
    name: 'Cupertino Glass',
    subtitle: 'Frosted architectural ribbons',
    kind: 'image',
    url: '/src/assets/images/wallpaper_cupertino_glass_1795613496296.jpg',
    cssBackground: 'linear-gradient(155deg, #e0f2fe 0%, #f8fafc 55%, #cbd5e1 100%)',
    recommendedMode: 'light',
    accentColor: '#007AFF',
    category: 'Architectural Glass',
  },
  {
    id: 'sonoma-horizon',
    name: 'Sonoma Horizon',
    subtitle: 'Alpine twilight ridge',
    kind: 'image',
    url: '/src/assets/images/wallpaper_sonoma_horizon_1795613496556.jpg',
    cssBackground: 'linear-gradient(160deg, #1e293b 0%, #334155 55%, #0f172a 100%)',
    recommendedMode: 'dark',
    accentColor: '#0A84FF',
    category: 'Photography',
  },
  {
    id: 'sequoia-dusk',
    name: 'Sequoia Dusk',
    subtitle: 'Obsidian satin waves',
    kind: 'image',
    url: '/src/assets/images/wallpaper_sequoia_dusk_1795613496838.jpg',
    cssBackground: 'linear-gradient(160deg, #09090b 0%, #27272a 55%, #18181b 100%)',
    recommendedMode: 'dark',
    accentColor: '#D97706',
    category: 'Architectural Glass',
  },
  {
    id: 'midnight-aurora',
    name: 'Cupertino Midnight',
    subtitle: 'Deep indigo & slate aurora',
    kind: 'mesh',
    cssBackground:
      'radial-gradient(circle at 22% 18%, rgba(56, 189, 248, 0.34), transparent 48%), radial-gradient(circle at 82% 72%, rgba(37, 99, 235, 0.36), transparent 52%), linear-gradient(165deg, #050814 0%, #0b1224 52%, #111827 100%)',
    recommendedMode: 'dark',
    accentColor: '#38BDF8',
    category: 'Ambient Mesh',
  },
  {
    id: 'ventura-amber',
    name: 'Ventura Amber',
    subtitle: 'Warm sand & terracotta dusk',
    kind: 'mesh',
    cssBackground:
      'radial-gradient(circle at 75% 22%, rgba(245, 158, 11, 0.42), transparent 46%), radial-gradient(circle at 25% 78%, rgba(234, 88, 12, 0.28), transparent 52%), linear-gradient(160deg, #1f1612 0%, #3a2318 50%, #1c1917 100%)',
    recommendedMode: 'dark',
    accentColor: '#F59E0B',
    category: 'Ambient Mesh',
  },
  {
    id: 'monterey-waves',
    name: 'Monterey Slate',
    subtitle: 'Layered sapphire contours',
    kind: 'mesh',
    cssBackground:
      'radial-gradient(circle at 30% 25%, rgba(99, 102, 241, 0.38), transparent 48%), radial-gradient(circle at 75% 65%, rgba(14, 165, 233, 0.32), transparent 50%), linear-gradient(150deg, #0f172a 0%, #1e1b4b 55%, #020617 100%)',
    recommendedMode: 'dark',
    accentColor: '#6366F1',
    category: 'Ambient Mesh',
  },
  {
    id: 'glacier-mesh',
    name: 'Tahoe Liquid Frost',
    subtitle: 'Crisp glacier & pearl daylight',
    kind: 'mesh',
    cssBackground:
      'radial-gradient(circle at 18% 20%, rgba(14, 165, 233, 0.28), transparent 45%), radial-gradient(circle at 82% 76%, rgba(59, 130, 246, 0.22), transparent 48%), linear-gradient(145deg, #f8fafc 0%, #e0f2fe 52%, #f1f5f9 100%)',
    recommendedMode: 'light',
    accentColor: '#0284C7',
    category: 'Architectural Glass',
  },
  {
    id: 'sage-botanical',
    name: 'Sierra Sage',
    subtitle: 'Eucalyptus & mineral mist',
    kind: 'mesh',
    cssBackground:
      'radial-gradient(circle at 25% 24%, rgba(16, 185, 129, 0.26), transparent 46%), radial-gradient(circle at 78% 72%, rgba(20, 184, 166, 0.22), transparent 48%), linear-gradient(160deg, #0b1f1a 0%, #133129 55%, #091512 100%)',
    recommendedMode: 'dark',
    accentColor: '#10B981',
    category: 'Ambient Mesh',
  },
  {
    id: 'paper-daylight',
    name: 'Editorial Parchment',
    subtitle: 'Warm architectural stone',
    kind: 'mesh',
    cssBackground:
      'radial-gradient(circle at 72% 20%, rgba(148, 163, 184, 0.25), transparent 45%), radial-gradient(circle at 20% 80%, rgba(203, 213, 225, 0.35), transparent 50%), linear-gradient(160deg, #f5f5f4 0%, #e7e5e4 55%, #d6d3d1 100%)',
    recommendedMode: 'light',
    accentColor: '#334155',
    category: 'Architectural Glass',
  },
  {
    id: 'graphite-grid',
    name: 'Mac Pro Graphite',
    subtitle: 'Precision anodized aluminum',
    kind: 'mesh',
    cssBackground:
      'repeating-linear-gradient(90deg, rgba(255,255,255,0.025) 0px, rgba(255,255,255,0.025) 1px, transparent 1px, transparent 28px), repeating-linear-gradient(0deg, rgba(255,255,255,0.025) 0px, rgba(255,255,255,0.025) 1px, transparent 1px, transparent 28px), linear-gradient(160deg, #0f172a 0%, #1e293b 55%, #090d16 100%)',
    recommendedMode: 'dark',
    accentColor: '#64748B',
    category: 'Architectural Glass',
  },
  {
    id: 'solaris-horizon',
    name: 'Big Sur Horizon',
    subtitle: 'Golden hour coastal ridge',
    kind: 'mesh',
    cssBackground:
      'radial-gradient(circle at 50% 30%, rgba(251, 191, 36, 0.35), transparent 52%), radial-gradient(circle at 20% 75%, rgba(244, 63, 94, 0.26), transparent 50%), linear-gradient(170deg, #1e1b4b 0%, #4c1d95 45%, #7c2d12 100%)',
    recommendedMode: 'dark',
    accentColor: '#F59E0B',
    category: 'Ambient Mesh',
  },
  {
    id: 'nordic-ice',
    name: 'Nordic Polar Mist',
    subtitle: 'Soft ice silver & cobalt tint',
    kind: 'mesh',
    cssBackground:
      'radial-gradient(circle at 75% 25%, rgba(96, 165, 250, 0.26), transparent 48%), radial-gradient(circle at 22% 80%, rgba(165, 180, 252, 0.28), transparent 48%), linear-gradient(155deg, #f1f5f9 0%, #dbeafe 55%, #e2e8f0 100%)',
    recommendedMode: 'light',
    accentColor: '#2563EB',
    category: 'Ambient Mesh',
  },
];

export const WALLPAPERS: WallpaperOption[] = [
  ...CORE_WALLPAPERS,
  ...LIBRARY_WALLPAPER_OPTIONS,
];

const CORE_FONT_OPTIONS: FontOptionEntry[] = [
  {
    id: 'sf-pro-style',
    label: 'San Francisco Pro',
    category: 'Neo-Grotesque',
    androidAlias: 'sans-serif',
    cssFamily: '"Plus Jakarta Sans", -apple-system, BlinkMacSystemFont, sans-serif',
    ttfFilename: 'SF-Pro-Display-Regular.ttf',
    description: 'Balanced geometric neo-grotesque for system menus and labels.',
  },
  {
    id: 'sf-rounded-style',
    label: 'SF Pro Rounded',
    category: 'Rounded',
    androidAlias: 'sans-serif-medium',
    cssFamily: '"Outfit", "Plus Jakarta Sans", sans-serif',
    ttfFilename: 'SF-Pro-Rounded-Medium.ttf',
    description: 'Softened terminal curves tailored for lock-screen clocks and badges.',
  },
  {
    id: 'dm-grotesque',
    label: 'Cupertino DM Sans',
    category: 'Neo-Grotesque',
    androidAlias: 'sans-serif',
    cssFamily: '"DM Sans", sans-serif',
    ttfFilename: 'Cupertino-DM-Regular.ttf',
    description: 'High-legibility small-size UI sans for dense desktop & tablet panels.',
  },
  {
    id: 'manrope-ui',
    label: 'Manrope System',
    category: 'Neo-Grotesque',
    androidAlias: 'sans-serif-light',
    cssFamily: '"Manrope", sans-serif',
    ttfFilename: 'Manrope-System.ttf',
    description: 'Modern macOS-inspired proportions with crisp tabular numerals.',
  },
  {
    id: 'urbanist-light',
    label: 'Urbanist Air',
    category: 'Rounded',
    androidAlias: 'sans-serif-thin',
    cssFamily: '"Urbanist", sans-serif',
    ttfFilename: 'Urbanist-Display.ttf',
    description: 'Airy architectural geometric display face for minimalist setups.',
  },
  {
    id: 'new-york-serif',
    label: 'New York Editorial',
    category: 'Editorial Serif',
    androidAlias: 'serif',
    cssFamily: '"Lora", Georgia, serif',
    ttfFilename: 'NewYork-Regular.ttf',
    description: 'High-contrast serif face for Lock Screen typography and reader overlays.',
  },
  {
    id: 'fraunces-display',
    label: 'Fraunces Display',
    category: 'Editorial Serif',
    androidAlias: 'serif',
    cssFamily: '"Fraunces", Georgia, serif',
    ttfFilename: 'Fraunces-Display.ttf',
    description: 'Expressive soft-serif headline face for large lock-screen clocks.',
  },
  {
    id: 'playfair-classic',
    label: 'Playfair Classic',
    category: 'Editorial Serif',
    androidAlias: 'serif',
    cssFamily: '"Playfair Display", Georgia, serif',
    ttfFilename: 'Playfair-LockClock.ttf',
    description: 'Refined editorial serif pairing cleanly with monochrome themes.',
  },
  {
    id: 'sf-mono-tech',
    label: 'SF Mono Precision',
    category: 'Monospace',
    androidAlias: 'monospace',
    cssFamily: '"JetBrains Mono", ui-monospace, monospace',
    ttfFilename: 'SF-Mono-Regular.ttf',
    description: 'Fixed-width tabular glyphs for developer and desktop workspaces.',
  },
  {
    id: 'ibm-plex-mono',
    label: 'Plex Technical Mono',
    category: 'Monospace',
    androidAlias: 'monospace',
    cssFamily: '"IBM Plex Mono", ui-monospace, monospace',
    ttfFilename: 'Plex-Mono-Regular.ttf',
    description: 'Crisp technical monospace designed for system telemetry and logs.',
  },
];

export const FONT_OPTIONS: FontOptionEntry[] = [
  ...CORE_FONT_OPTIONS,
  ...LIBRARY_FONT_OPTIONS,
];

export const ICON_PACK_OPTIONS: Array<{
  id: IconPackStyle;
  title: string;
  subtitle: string;
}> = [
  {
    id: 'cupertino-glass',
    title: 'Cupertino Glass',
    subtitle: 'Soft diagonal gradients with crisp white specular edge.',
  },
  {
    id: 'sonoma-depth',
    title: 'Sonoma Depth',
    subtitle: 'Layered ambient elevation shadows for macOS desktop clarity.',
  },
  {
    id: 'liquid-frosted',
    title: 'Liquid Frosted',
    subtitle: 'Translucent glass tiles that let wallpaper hues refract through.',
  },
  {
    id: 'monochrome-tint',
    title: 'Adaptive Monochrome',
    subtitle: 'Unified neutral tile surface tinted with your system accent.',
  },
  {
    id: 'classic-aqua',
    title: 'Classic Aqua',
    subtitle: 'Rich vertical tonal gradient inspired by early OS X.',
  },
  {
    id: 'obsidian-minimal',
    title: 'Obsidian Minimal',
    subtitle: 'Matte charcoal surfaces with muted crisp iconography.',
  },
  {
    id: 'paper-daylight',
    title: 'Paper Daylight',
    subtitle: 'Clean off-white tactile tiles with deep ink glyphs.',
  },
  {
    id: 'brushed-titanium',
    title: 'Brushed Titanium',
    subtitle: 'Metallic graphite gradients with fine hairline rim bevels.',
  },
];

export const ICON_MASK_SHAPES: Array<{
  id: IconMaskShape;
  label: string;
  defaultCurvature: number;
}> = [
  { id: 'squircle', label: 'Squircle', defaultCurvature: 24 },
  { id: 'rounded', label: 'Rounded', defaultCurvature: 18 },
  { id: 'circle', label: 'Circle', defaultCurvature: 50 },
  { id: 'teardrop', label: 'Teardrop', defaultCurvature: 34 },
  { id: 'soft-hex', label: 'Soft Pill', defaultCurvature: 38 },
];

export const GLASS_PRESETS: Array<{
  id: GlassPresetId;
  label: string;
  description: string;
  blurPx: number;
  opacity: number;
  saturation: number;
  specular: number;
}> = [
  {
    id: 'subtle-frost',
    label: 'Subtle Frost',
    description: 'Balanced Cupertino translucency with crisp readability.',
    blurPx: 22,
    opacity: 0.72,
    saturation: 125,
    specular: 0.55,
  },
  {
    id: 'liquid-glass',
    label: 'Liquid Glass',
    description: 'Deep optical blur with vibrant color refraction and bright rim.',
    blurPx: 32,
    opacity: 0.44,
    saturation: 160,
    specular: 0.8,
  },
  {
    id: 'matte-acrylic',
    label: 'Matte Acrylic',
    description: 'Dense diffused frost ideal for busy wallpapers.',
    blurPx: 28,
    opacity: 0.84,
    saturation: 115,
    specular: 0.35,
  },
  {
    id: 'obsidian-smoke',
    label: 'Obsidian Smoke',
    description: 'Low-glare dark tint tailored for OLED displays.',
    blurPx: 24,
    opacity: 0.58,
    saturation: 130,
    specular: 0.25,
  },
  {
    id: 'high-contrast',
    label: 'Solid High-Contrast',
    description: 'Minimal transparency for maximum accessibility and battery life.',
    blurPx: 0,
    opacity: 0.95,
    saturation: 100,
    specular: 0.15,
  },
];

export const ROOT_CAPABILITY_HOOKS: RootCapabilityHook[] = [
  {
    id: 'launcher-home-preview',
    title: 'Launcher & Companion Theme Engine',
    layer: 'Companion',
    targetPackage: 'org.lamina.launcher',
    oems: [
      'pixel-aosp',
      'samsung-oneui',
      'xiaomi-hyperos',
      'oplus-coloros',
      'vivo-funtouch',
      'motorola-hello',
    ],
    requiresRoot: false,
    description:
      'Applies custom icon packs, squircle masks, dock blur, widgets, and app transitions in Standard Mode.',
    safetyNote: 'No elevated privileges required. Fully reversible.',
  },
  {
    id: 'systemless-fonts-mount',
    title: 'Systemless /system/etc/fonts.xml Mount',
    layer: 'Systemless',
    targetPackage: '/system/etc/fonts.xml',
    oems: [
      'pixel-aosp',
      'samsung-oneui',
      'xiaomi-hyperos',
      'oplus-coloros',
      'vivo-funtouch',
      'motorola-hello',
    ],
    requiresRoot: true,
    description:
      'Bind-mounts validated TTF/OTF typography profiles systemlessly via Magisk or KernelSU.',
    safetyNote: 'Preserves original /system partition and verified boot integrity.',
  },
  {
    id: 'rro-framework-surface',
    title: 'Framework-Res RRO Surface Overlay',
    layer: 'RRO',
    targetPackage: 'android',
    oems: [
      'pixel-aosp',
      'xiaomi-hyperos',
      'oplus-coloros',
      'motorola-hello',
    ],
    requiresRoot: true,
    description:
      'Supplies allowlisted corner radii, surface blur constants, and accent color tokens via Runtime Resource Overlay.',
    safetyNote: 'Requires device-specific build verification and pre-apply backup.',
  },
  {
    id: 'systemui-status-companion',
    title: 'SystemUI Status & Quick Settings Overlay',
    layer: 'RRO',
    targetPackage: 'com.android.systemui',
    oems: ['pixel-aosp', 'xiaomi-hyperos', 'motorola-hello'],
    requiresRoot: true,
    description:
      'Adjusts status bar padding and QS tile geometry on compatible AOSP-aligned builds.',
    safetyNote: 'Marked Device-Specific on Samsung OneUI and Oppo ColorOS.',
  },
  {
    id: 'window-manager-spring',
    title: 'WindowManager Animation Scale Profile',
    layer: 'WindowManager',
    targetPackage: 'settings_global',
    oems: [
      'pixel-aosp',
      'samsung-oneui',
      'xiaomi-hyperos',
      'oplus-coloros',
      'vivo-funtouch',
      'motorola-hello',
    ],
    requiresRoot: true,
    description:
      'Configures allowlisted global window/transition duration scales to align with spring timings.',
    safetyNote: 'Uses standard Settings.Global keys; reversible via restore script.',
  },
];

export const DEFAULT_THEME_CONFIG: ThemeConfig = {
  id: 'cupertino-frost',
  name: 'Cupertino Frost',
  category: 'iOS-Inspired',
  author: 'Lamina Design System',
  description:
    'Bright architectural glass ribbons paired with San Francisco Pro typography and subtle frosted control surfaces.',
  appearance: 'light',
  wallpaperId: 'cupertino-glass',
  lockWallpaperId: 'cupertino-glass',
  customGradient: {
    enabled: false,
    stop1: '#0f172a',
    stop2: '#1e3a8a',
    stop3: '#0ea5e9',
    angleDeg: 145,
  },
  font: {
    family: 'sf-pro-style',
    displayWeight: 600,
    bodyWeight: 400,
    scale: 1.0,
    letterSpacingEm: -0.015,
    tabularNumerals: true,
    lockClockStyle: 'classic-stack',
    systemlessFontPath: '/data/adb/modules/lamina_theme/system/fonts',
  },
  surface: {
    packStyle: 'cupertino-glass',
    maskShape: 'squircle',
    squircleCurvature: 24,
    iconSizePx: 48,
    gridColumns: 4,
    glassPreset: 'subtle-frost',
    glassBlurPx: 22,
    glassOpacity: 0.72,
    glassSaturationPercent: 125,
    specularBorderOpacity: 0.55,
    reducedTransparency: false,
    dockMagnification: true,
    showIconLabels: true,
    accentTintHex: '#007AFF',
  },
  motion: {
    stiffness: 340,
    damping: 28,
    speedScale: 1.0,
    reducedMotion: false,
    dynamicIslandMorph: true,
    predictiveBackCurve: true,
    windowScaleHook: true,
  },
  root: {
    operatingMode: 'standard',
    backend: 'magisk',
    androidApiLevel: 35,
    targetOem: 'pixel-aosp',
    declaredManufacturer: 'Google',
    declaredModel: 'Generic / Unspecified',
    firmwareFingerprint: 'Unverified / Not Scanned',
    enabledHooks: ['launcher-home-preview'],
  },
};

function makePresetConfig(
  overrides: Partial<ThemeConfig> & {
    id: string;
    name: string;
    category: ThemeCategory;
    author: string;
    description: string;
  },
  fontOverrides: Partial<FontConfig> = {},
  surfaceOverrides: Partial<IconSurfaceConfig> = {},
  motionOverrides: Partial<MotionConfig> = {}
): ThemeConfig {
  return {
    ...DEFAULT_THEME_CONFIG,
    ...overrides,
    customGradient: {
      ...DEFAULT_THEME_CONFIG.customGradient,
      ...(overrides.customGradient ?? {}),
    },
    font: {
      ...DEFAULT_THEME_CONFIG.font,
      ...fontOverrides,
    },
    surface: {
      ...DEFAULT_THEME_CONFIG.surface,
      ...surfaceOverrides,
    },
    motion: {
      ...DEFAULT_THEME_CONFIG.motion,
      ...motionOverrides,
    },
    root: {
      ...DEFAULT_THEME_CONFIG.root,
      ...(overrides.root ?? {}),
    },
  };
}

export const BUILT_IN_PRESETS: SavedPreset[] = [
  {
    id: 'preset-cupertino-frost',
    name: 'Cupertino Frost',
    category: 'iOS-Inspired',
    updatedAt: '2026-11-25',
    targetDevices: ['phone', 'tablet', 'desktop'],
    isBuiltIn: true,
    config: DEFAULT_THEME_CONFIG,
  },
  {
    id: 'preset-cupertino-midnight',
    name: 'Cupertino Midnight',
    category: 'Dark',
    updatedAt: '2026-11-25',
    targetDevices: ['phone', 'tablet', 'desktop'],
    isBuiltIn: true,
    config: makePresetConfig(
      {
        id: 'cupertino-midnight',
        name: 'Cupertino Midnight',
        category: 'Dark',
        author: 'Lamina Design System',
        description:
          'Deep OLED midnight palette with glowing indigo aurora mesh and rounded Cupertino typography.',
        appearance: 'dark',
        wallpaperId: 'midnight-aurora',
        lockWallpaperId: 'midnight-aurora',
      },
      { family: 'sf-rounded-style', displayWeight: 600, lockClockStyle: 'dual-tone' },
      {
        packStyle: 'obsidian-minimal',
        glassPreset: 'obsidian-smoke',
        glassBlurPx: 26,
        glassOpacity: 0.56,
        accentTintHex: '#38BDF8',
      },
      { stiffness: 360, damping: 29 }
    ),
  },
  {
    id: 'preset-sonoma-twilight',
    name: 'Sonoma Twilight',
    category: 'macOS-Inspired',
    updatedAt: '2026-11-25',
    targetDevices: ['phone', 'tablet', 'desktop'],
    isBuiltIn: true,
    config: makePresetConfig(
      {
        id: 'sonoma-slate',
        name: 'Sonoma Twilight',
        category: 'macOS-Inspired',
        author: 'Lamina Design System',
        description:
          'Alpine dusk photography paired with deep layered desktop shadows and translucent slate sidebars.',
        appearance: 'dark',
        wallpaperId: 'sonoma-horizon',
        lockWallpaperId: 'sonoma-horizon',
      },
      { family: 'sf-pro-style', displayWeight: 600, letterSpacingEm: -0.01 },
      {
        packStyle: 'sonoma-depth',
        squircleCurvature: 26,
        glassPreset: 'subtle-frost',
        glassBlurPx: 26,
        glassOpacity: 0.58,
        accentTintHex: '#0A84FF',
      },
      { stiffness: 380, damping: 30 }
    ),
  },
  {
    id: 'preset-tahoe-liquid',
    name: 'Tahoe Liquid Glass',
    category: 'Glass',
    updatedAt: '2026-11-25',
    targetDevices: ['phone', 'tablet', 'desktop'],
    isBuiltIn: true,
    config: makePresetConfig(
      {
        id: 'tahoe-liquid',
        name: 'Tahoe Liquid Glass',
        category: 'Glass',
        author: 'Lamina Design System',
        description:
          'High-refraction liquid glass panels with bright specular edges and soft rounded geometry.',
        appearance: 'light',
        wallpaperId: 'glacier-mesh',
        lockWallpaperId: 'nordic-ice',
      },
      { family: 'urbanist-light', displayWeight: 600, lockClockStyle: 'compact-inline' },
      {
        packStyle: 'liquid-frosted',
        squircleCurvature: 28,
        glassPreset: 'liquid-glass',
        glassBlurPx: 32,
        glassOpacity: 0.44,
        glassSaturationPercent: 160,
        specularBorderOpacity: 0.8,
        accentTintHex: '#0284C7',
      },
      { stiffness: 320, damping: 24 }
    ),
  },
  {
    id: 'preset-sequoia-editorial',
    name: 'Sequoia Editorial',
    category: 'Editorial',
    updatedAt: '2026-11-25',
    targetDevices: ['phone', 'desktop'],
    isBuiltIn: true,
    config: makePresetConfig(
      {
        id: 'sequoia-editorial',
        name: 'Sequoia Editorial',
        category: 'Editorial',
        author: 'Lamina Design System',
        description:
          'Obsidian silk ripples combined with New York Editorial serif typography and warm bronze accents.',
        appearance: 'dark',
        wallpaperId: 'sequoia-dusk',
        lockWallpaperId: 'sequoia-dusk',
      },
      {
        family: 'new-york-serif',
        displayWeight: 600,
        letterSpacingEm: 0,
        lockClockStyle: 'editorial-serif',
      },
      {
        packStyle: 'monochrome-tint',
        squircleCurvature: 22,
        glassPreset: 'obsidian-smoke',
        glassBlurPx: 20,
        glassOpacity: 0.54,
        accentTintHex: '#D97706',
      },
      { stiffness: 290, damping: 26, speedScale: 1.05 }
    ),
  },
  {
    id: 'preset-ventura-warmth',
    name: 'Ventura Warmth',
    category: 'macOS-Inspired',
    updatedAt: '2026-11-25',
    targetDevices: ['phone', 'tablet', 'desktop'],
    isBuiltIn: true,
    config: makePresetConfig(
      {
        id: 'ventura-warmth',
        name: 'Ventura Warmth',
        category: 'macOS-Inspired',
        author: 'Lamina Design System',
        description:
          'Warm amber sunset gradient matched with Fraunces display headings and matte acrylic docks.',
        appearance: 'dark',
        wallpaperId: 'ventura-amber',
        lockWallpaperId: 'solaris-horizon',
      },
      { family: 'fraunces-display', displayWeight: 600, lockClockStyle: 'editorial-serif' },
      {
        packStyle: 'classic-aqua',
        glassPreset: 'matte-acrylic',
        glassBlurPx: 26,
        glassOpacity: 0.68,
        accentTintHex: '#F59E0B',
      }
    ),
  },
  {
    id: 'preset-monterey-slate',
    name: 'Monterey Indigo',
    category: 'iOS-Inspired',
    updatedAt: '2026-11-25',
    targetDevices: ['phone', 'tablet'],
    isBuiltIn: true,
    config: makePresetConfig(
      {
        id: 'monterey-slate',
        name: 'Monterey Indigo',
        category: 'iOS-Inspired',
        author: 'Lamina Design System',
        description:
          'Layered sapphire waves with crisp DM Sans neo-grotesque readability for everyday phones.',
        appearance: 'dark',
        wallpaperId: 'monterey-waves',
        lockWallpaperId: 'monterey-waves',
      },
      { family: 'dm-grotesque', displayWeight: 600 },
      {
        packStyle: 'sonoma-depth',
        glassPreset: 'subtle-frost',
        glassBlurPx: 22,
        glassOpacity: 0.62,
        accentTintHex: '#6366F1',
      }
    ),
  },
  {
    id: 'preset-paperback-minimal',
    name: 'Paperback Daylight',
    category: 'Minimal',
    updatedAt: '2026-11-25',
    targetDevices: ['phone', 'tablet', 'desktop'],
    isBuiltIn: true,
    config: makePresetConfig(
      {
        id: 'paperback-minimal',
        name: 'Paperback Daylight',
        category: 'Minimal',
        author: 'Lamina Design System',
        description:
          'Distraction-free architectural stone surface with solid high-contrast tiles and Playfair clock.',
        appearance: 'light',
        wallpaperId: 'paper-daylight',
        lockWallpaperId: 'paper-daylight',
      },
      { family: 'playfair-classic', displayWeight: 600, lockClockStyle: 'editorial-serif' },
      {
        packStyle: 'paper-daylight',
        maskShape: 'rounded',
        squircleCurvature: 18,
        glassPreset: 'high-contrast',
        glassBlurPx: 8,
        glassOpacity: 0.9,
        accentTintHex: '#334155',
      },
      { stiffness: 410, damping: 36 }
    ),
  },
  {
    id: 'preset-titanium-obsidian',
    name: 'Titanium Workstation',
    category: 'Minimal',
    updatedAt: '2026-11-25',
    targetDevices: ['tablet', 'desktop', 'phone'],
    isBuiltIn: true,
    config: makePresetConfig(
      {
        id: 'titanium-obsidian',
        name: 'Titanium Workstation',
        category: 'Minimal',
        author: 'Lamina Design System',
        description:
          'Anodized graphite grid with brushed titanium icon shells and SF Mono tabular precision.',
        appearance: 'dark',
        wallpaperId: 'graphite-grid',
        lockWallpaperId: 'graphite-grid',
      },
      { family: 'sf-mono-tech', displayWeight: 600, tabularNumerals: true },
      {
        packStyle: 'brushed-titanium',
        maskShape: 'squircle',
        squircleCurvature: 22,
        glassPreset: 'matte-acrylic',
        glassBlurPx: 20,
        glassOpacity: 0.72,
        accentTintHex: '#64748B',
      }
    ),
  },
  {
    id: 'preset-sierra-botanical',
    name: 'Sierra Botanical',
    category: 'Dark',
    updatedAt: '2026-11-25',
    targetDevices: ['phone', 'tablet'],
    isBuiltIn: true,
    config: makePresetConfig(
      {
        id: 'sierra-botanical',
        name: 'Sierra Botanical',
        category: 'Dark',
        author: 'Lamina Design System',
        description:
          'Deep eucalyptus mist paired with Manrope system typography and muted emerald accents.',
        appearance: 'dark',
        wallpaperId: 'sage-botanical',
        lockWallpaperId: 'sage-botanical',
      },
      { family: 'manrope-ui', displayWeight: 600 },
      {
        packStyle: 'cupertino-glass',
        glassPreset: 'subtle-frost',
        glassBlurPx: 24,
        glassOpacity: 0.64,
        accentTintHex: '#10B981',
      }
    ),
  },
];

export function computeSpringMetrics(
  stiffness: number,
  damping: number,
  speedScale: number
): SpringMetrics {
  const safeStiffness = Math.max(100, Math.min(600, stiffness));
  const safeDamping = Math.max(10, Math.min(60, damping));
  const safeSpeed = Math.max(0.4, Math.min(2.0, speedScale));

  const mass = 1.0;
  const dampingRatio = Number(
    (safeDamping / (2 * Math.sqrt(safeStiffness * mass))).toFixed(3)
  );

  const omega = Math.sqrt(safeStiffness / mass);
  const rawDurationSec =
    dampingRatio < 1 ? 4.0 / (dampingRatio * omega) : 4.5 / omega;

  const estimatedDurationMs = Math.round((rawDurationSec * 1000) / safeSpeed);

  let overshootPercent = 0;
  if (dampingRatio < 1) {
    const exp = Math.exp(
      (-dampingRatio * Math.PI) / Math.sqrt(1 - dampingRatio * dampingRatio)
    );
    overshootPercent = Number((exp * 100).toFixed(1));
  }

  const p1x = 0.16;
  const p1y = Number(Math.min(1.22, 0.92 + overshootPercent * 0.015).toFixed(3));
  const p2x = Number(
    Math.max(0.18, 0.36 - (safeStiffness - 250) * 0.0003).toFixed(3)
  );
  const p2y = 1.0;
  const cssCubicBezier = `cubic-bezier(${p1x}, ${p1y}, ${p2x}, ${p2y})`;

  const androidInterpolatorXml = `<pathInterpolator xmlns:android="http://schemas.android.com/apk/res/android"
    android:controlX1="${p1x}"
    android:controlY1="${Math.min(1.0, p1y)}"
    android:controlX2="${p2x}"
    android:controlY2="${p2y}" />`;

  return {
    dampingRatio,
    estimatedDurationMs,
    overshootPercent,
    cssCubicBezier,
    androidInterpolatorXml,
  };
}

export function computeSquircleBorderRadius(
  iconSizePx: number,
  curvaturePercent: number
): number {
  const clampedCurvature = Math.max(12, Math.min(50, curvaturePercent));
  return Math.round((iconSizePx * clampedCurvature) / 100);
}

export function filterThemes(
  presets: SavedPreset[],
  query: string,
  category: ThemeCategory | 'All',
  favoritesOnly: boolean,
  favoriteIds: string[]
): SavedPreset[] {
  const q = query.trim().toLowerCase();
  return presets.filter((preset) => {
    if (favoritesOnly && !favoriteIds.includes(preset.id)) return false;
    if (category !== 'All' && preset.category !== category) return false;
    if (!q) return true;
    return (
      preset.name.toLowerCase().includes(q) ||
      preset.category.toLowerCase().includes(q) ||
      preset.config.description.toLowerCase().includes(q)
    );
  });
}

export function filterRootHooks(
  hooks: RootCapabilityHook[],
  query: string,
  targetOem: RootBypassConfig['targetOem']
): RootCapabilityHook[] {
  const trimmed = query.trim().toLowerCase();
  return hooks.filter((hook) => {
    const matchesOem = hook.oems.includes(targetOem);
    if (!matchesOem) return false;
    if (!trimmed) return true;
    return (
      hook.title.toLowerCase().includes(trimmed) ||
      hook.targetPackage.toLowerCase().includes(trimmed) ||
      hook.layer.toLowerCase().includes(trimmed) ||
      hook.description.toLowerCase().includes(trimmed)
    );
  });
}

export function validatePresetName(
  name: string,
  existingNames: string[]
): { valid: boolean; error: string | null } {
  const trimmed = name.trim();
  if (!trimmed) {
    return { valid: false, error: 'Enter a preset name before saving.' };
  }
  if (trimmed.length < 2) {
    return { valid: false, error: 'Preset name must be at least 2 characters.' };
  }
  if (trimmed.length > 36) {
    return { valid: false, error: 'Preset name must be 36 characters or fewer.' };
  }
  const normalized = trimmed.toLowerCase();
  if (existingNames.some((n) => n.trim().toLowerCase() === normalized)) {
    return { valid: false, error: 'A preset with this name already exists.' };
  }
  return { valid: true, error: null };
}

export const STANDARD_ICON_SPECS: Array<{
  id: string;
  label: string;
  glyphChar: string;
  colorLight: string;
  colorDark: string;
}> = [
  { id: 'messages', label: 'Messages', glyphChar: 'M', colorLight: '#34C759', colorDark: '#28A745' },
  { id: 'safari', label: 'Safari', glyphChar: 'S', colorLight: '#007AFF', colorDark: '#0A84FF' },
  { id: 'mail', label: 'Mail', glyphChar: '@', colorLight: '#2563EB', colorDark: '#3B82F6' },
  { id: 'camera', label: 'Camera', glyphChar: 'C', colorLight: '#475569', colorDark: '#334155' },
  { id: 'calendar', label: 'Calendar', glyphChar: '25', colorLight: '#FFFFFF', colorDark: '#1E293B' },
  { id: 'notes', label: 'Notes', glyphChar: 'N', colorLight: '#F59E0B', colorDark: '#D97706' },
  { id: 'maps', label: 'Maps', glyphChar: 'P', colorLight: '#10B981', colorDark: '#059669' },
  { id: 'clock', label: 'Clock', glyphChar: '9', colorLight: '#1E293B', colorDark: '#0F172A' },
  { id: 'music', label: 'Music', glyphChar: '♪', colorLight: '#F43F5E', colorDark: '#E11D48' },
  { id: 'files', label: 'Files', glyphChar: 'F', colorLight: '#38BDF8', colorDark: '#0284C7' },
  { id: 'weather', label: 'Weather', glyphChar: '☀', colorLight: '#0EA5E9', colorDark: '#0369A1' },
  { id: 'settings', label: 'Settings', glyphChar: '⚙', colorLight: '#64748B', colorDark: '#475569' },
];

function escapeXmlText(val: string): string {
  return val
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;');
}

export function generateIconSvgAsset(
  spec: (typeof STANDARD_ICON_SPECS)[number],
  config: ThemeConfig
): string {
  const isDark = config.appearance === 'dark';
  const radius = Math.min(48, Math.max(8, config.surface.squircleCurvature));
  const rx = config.surface.maskShape === 'circle' ? 50 : radius;
  const fill =
    config.surface.packStyle === 'monochrome-tint'
      ? isDark
        ? '#1e293b'
        : '#f1f5f9'
      : config.surface.packStyle === 'obsidian-minimal'
      ? '#18181b'
      : config.surface.packStyle === 'paper-daylight'
      ? '#fafaf9'
      : isDark
      ? spec.colorDark
      : spec.colorLight;
  const fg =
    config.surface.packStyle === 'monochrome-tint'
      ? config.surface.accentTintHex
      : config.surface.packStyle === 'paper-daylight'
      ? '#0f172a'
      : spec.id === 'calendar' && !isDark
      ? '#e11d48'
      : '#ffffff';

  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100" width="100" height="100" role="img" aria-label="${escapeXmlText(
    spec.label
  )}">
  <rect x="4" y="4" width="92" height="92" rx="${rx}" fill="${fill}" stroke="rgba(255,255,255,0.28)" stroke-width="2" />
  <text x="50" y="59" text-anchor="middle" font-family="sans-serif" font-size="34" font-weight="600" fill="${fg}">${escapeXmlText(
    spec.glyphChar
  )}</text>
</svg>
`;
}

export function generateWallpaperSvgAsset(
  wallpaperId: string,
  config: ThemeConfig
): string {
  const wp = WALLPAPERS.find((w) => w.id === wallpaperId) ?? WALLPAPERS[0];
  const stop1 = config.customGradient.enabled
    ? config.customGradient.stop1
    : wp.recommendedMode === 'dark'
    ? '#0b1224'
    : '#e0f2fe';
  const stop2 = config.customGradient.enabled
    ? config.customGradient.stop2
    : wp.accentColor;
  const stop3 = config.customGradient.enabled
    ? config.customGradient.stop3
    : wp.recommendedMode === 'dark'
    ? '#111827'
    : '#f8fafc';

  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1080 2400" width="1080" height="2400">
  <defs>
    <linearGradient id="bg" x1="0%" y1="0%" x2="100%" y2="100%">
      <stop offset="0%" stop-color="${stop1}" />
      <stop offset="52%" stop-color="${stop2}" />
      <stop offset="100%" stop-color="${stop3}" />
    </linearGradient>
  </defs>
  <rect width="1080" height="2400" fill="url(#bg)" />
</svg>
`;
}

export function sanitizeArchiveFilename(raw: string): string {
  const leaf = raw.split(/[\\/]/).pop() ?? '';
  const cleaned = leaf
    .replace(/[^a-zA-Z0-9._-]/g, '_')
    .replace(/\.{2,}/g, '_')
    .replace(/^[._-]+/, '');
  return cleaned.length >= 3 ? cleaned.slice(0, 64) : 'custom_font.ttf';
}

export function generateThemeManifestObject(
  config: ThemeConfig,
  assets?: PackageExportAssets,
  integrityHashes?: Record<string, string>
): Record<string, unknown> {
  const fontMeta =
    FONT_OPTIONS.find((f) => f.id === config.font.family) ?? FONT_OPTIONS[0];

  const homeExt = assets?.homeWallpaperBytes
    ? assets.homeWallpaperExt ?? 'jpg'
    : 'svg';
  const lockExt = assets?.lockWallpaperBytes
    ? assets.lockWallpaperExt ?? 'jpg'
    : 'svg';

  const homeWallpaperPath = `assets/wallpapers/home.${homeExt}`;
  const lockWallpaperPath = `assets/wallpapers/lock.${lockExt}`;

  const safeCustomFont =
    assets?.customFontBytes && assets.customFontFilename
      ? `assets/fonts/${sanitizeArchiveFilename(assets.customFontFilename)}`
      : null;

  const iconPaths = STANDARD_ICON_SPECS.map((s) => `assets/icons/${s.id}.svg`);
  const safePkgId = `org.lamina.theme.${config.id
    .replace(/[^a-z0-9_.-]/gi, '_')
    .replace(/\.{2,}/g, '_')
    .toLowerCase()}`.slice(0, 80);
  const safeName = config.name.trim().slice(0, 48) || 'Lamina Theme';

  return {
    schemaVersion: THEME_PACKAGE_SCHEMA_VERSION,
    format: 'lamina-theme-package',
    packageType: 'standard-theme',
    authoredBy: 'Lamina Studio (Authoring Workbench)',
    targetRuntime: 'Lamina Android (Kotlin + Jetpack Compose)',
    id: safePkgId,
    name: safeName,
    version: '1.0.0',
    category: config.category,
    description: config.description,
    author: config.author,
    appearance: config.appearance,
    components: {
      wallpapers: [homeWallpaperPath, lockWallpaperPath],
      iconPackConfig: 'assets/icons/pack.json',
      icons: iconPaths,
      fontDescriptor: 'assets/fonts/font_descriptor.json',
      fonts: safeCustomFont ? [safeCustomFont] : [],
      launcher: 'config/launcher.json',
      typography: 'config/typography.json',
      surface: 'config/surface.json',
      animations: 'config/animations.json',
      compatibility: 'config/compatibility.json',
      systemSpec: 'config/system_spec.json',
    },
    requirements: {
      rootRequired: false,
      minimumAndroidApi: config.root.androidApiLevel,
      recommendedCapabilities: ['launcher-api', 'wallpaper-manager'],
    },
    compatibility: {
      verificationTier: 'declared',
      isHardwareScan: false,
      manufacturers: [config.root.declaredManufacturer || config.root.targetOem],
      declaredProfile: {
        oemId: config.root.targetOem,
        manufacturer: config.root.declaredManufacturer,
        model: config.root.declaredModel,
        androidApiLevel: config.root.androidApiLevel,
        firmwareFingerprint: config.root.firmwareFingerprint,
      },
      deviceTestedBuilds: [],
    },
    integrity: {
      algorithm: 'SHA-256',
      signed: false,
      note: 'Unsigned SHA-256 content hashes verify payload integrity only, not cryptographic author authenticity.',
      assets: integrityHashes ?? {},
    },
    studioConfigSnapshot: {
      ...config,
      importedWallpaperUrl: undefined,
      importedWallpaperName: undefined,
      font: {
        ...config.font,
        customFontName: undefined,
      },
    },
  };
}

export function generateThemeManifestJson(
  config: ThemeConfig,
  assets?: PackageExportAssets,
  integrityHashes?: Record<string, string>
): string {
  return JSON.stringify(
    generateThemeManifestObject(config, assets, integrityHashes),
    null,
    2
  );
}

/**
 * Generates a complete, self-contained Standard Theme Package (schemaVersion 2).
 * Every path referenced in manifest.json is guaranteed to be included in the returned files.
 */
export function generateStandardThemePackageFiles(
  config: ThemeConfig,
  assets?: PackageExportAssets,
  integrityHashes?: Record<string, string>
): ModuleFile[] {
  const fontMeta =
    FONT_OPTIONS.find((f) => f.id === config.font.family) ?? FONT_OPTIONS[0];
  const spring = computeSpringMetrics(
    config.motion.stiffness,
    config.motion.damping,
    config.motion.speedScale
  );

  const homeExt = assets?.homeWallpaperBytes
    ? assets.homeWallpaperExt ?? 'jpg'
    : 'svg';
  const lockExt = assets?.lockWallpaperBytes
    ? assets.lockWallpaperExt ?? 'jpg'
    : 'svg';

  const homeWallpaperFile: ModuleFile = assets?.homeWallpaperBytes
    ? {
        path: `assets/wallpapers/home.${homeExt}`,
        language: 'binary',
        summary: `Home screen wallpaper binary (${homeExt.toUpperCase()})`,
        content: `[Binary image payload: ${assets.homeWallpaperBytes.byteLength} bytes]`,
        binaryBytes: assets.homeWallpaperBytes,
      }
    : {
        path: 'assets/wallpapers/home.svg',
        language: 'svg',
        summary: 'Synthesized Home screen vector wallpaper asset',
        content: generateWallpaperSvgAsset(config.wallpaperId, config),
      };

  const lockWallpaperFile: ModuleFile = assets?.lockWallpaperBytes
    ? {
        path: `assets/wallpapers/lock.${lockExt}`,
        language: 'binary',
        summary: `Lock screen wallpaper binary (${lockExt.toUpperCase()})`,
        content: `[Binary image payload: ${assets.lockWallpaperBytes.byteLength} bytes]`,
        binaryBytes: assets.lockWallpaperBytes,
      }
    : {
        path: 'assets/wallpapers/lock.svg',
        language: 'svg',
        summary: 'Synthesized Lock screen vector wallpaper asset',
        content: generateWallpaperSvgAsset(config.lockWallpaperId, config),
      };

  const iconPackConfig = JSON.stringify(
    {
      packStyle: config.surface.packStyle,
      maskShape: config.surface.maskShape,
      squircleCurvature: config.surface.squircleCurvature,
      iconCount: STANDARD_ICON_SPECS.length,
      icons: STANDARD_ICON_SPECS.map((s) => ({
        id: s.id,
        label: s.label,
        asset: `assets/icons/${s.id}.svg`,
      })),
    },
    null,
    2
  );

  const iconSvgFiles: ModuleFile[] = STANDARD_ICON_SPECS.map((spec) => ({
    path: `assets/icons/${spec.id}.svg`,
    language: 'svg',
    summary: `Vector icon asset for ${spec.label}`,
    content: generateIconSvgAsset(spec, config),
  }));

  const safeCustomFont =
    assets?.customFontBytes && assets.customFontFilename
      ? `assets/fonts/${sanitizeArchiveFilename(assets.customFontFilename)}`
      : null;

  const fontDescriptorJson = JSON.stringify(
    {
      familyId: fontMeta.id,
      displayName: fontMeta.label,
      category: fontMeta.category,
      androidFallbackFamily: fontMeta.androidAlias,
      bundledBinaryIncluded: Boolean(safeCustomFont),
      bundledFontPath: safeCustomFont,
      licenseNote: safeCustomFont
        ? 'User-supplied local binary validated via magic header.'
        : 'Uses Android system fallback or companion font catalog resolution (no unbundled proprietary TTF referenced).',
    },
    null,
    2
  );

  const launcherJson = JSON.stringify(
    {
      gridColumns: config.surface.gridColumns,
      iconSizePx: config.surface.iconSizePx,
      maskShape: config.surface.maskShape,
      squircleCurvature: config.surface.squircleCurvature,
      dockMagnification: config.surface.dockMagnification,
      showIconLabels: config.surface.showIconLabels,
      supportedFormFactors: ['phone', 'tablet', 'desktop'],
    },
    null,
    2
  );

  const surfaceJson = JSON.stringify(
    {
      appearance: config.appearance,
      glassPreset: config.surface.glassPreset,
      glassBlurPx: config.surface.glassBlurPx,
      glassOpacity: config.surface.glassOpacity,
      glassSaturationPercent: config.surface.glassSaturationPercent,
      specularBorderOpacity: config.surface.specularBorderOpacity,
      reducedTransparency: config.surface.reducedTransparency,
      accentTintHex: config.surface.accentTintHex,
      customGradient: config.customGradient,
    },
    null,
    2
  );

  const typographyJson = JSON.stringify(
    {
      fontFamily: config.font.family,
      displayWeight: config.font.displayWeight,
      bodyWeight: config.font.bodyWeight,
      scale: config.font.scale,
      letterSpacingEm: config.font.letterSpacingEm,
      tabularNumerals: config.font.tabularNumerals,
      lockClockStyle: config.font.lockClockStyle,
    },
    null,
    2
  );

  const animationsJson = JSON.stringify(
    {
      stiffness: config.motion.stiffness,
      damping: config.motion.damping,
      speedScale: config.motion.speedScale,
      reducedMotion: config.motion.reducedMotion,
      dynamicIslandMorph: config.motion.dynamicIslandMorph,
      predictiveBackCurve: config.motion.predictiveBackCurve,
      windowScaleHook: config.motion.windowScaleHook,
      computedMetrics: spring,
    },
    null,
    2
  );

  const compatibilityJson = JSON.stringify(
    {
      verificationTier: 'declared',
      isDeviceScan: false,
      declaredOemProfile: config.root.targetOem,
      manufacturer: config.root.declaredManufacturer,
      model: config.root.declaredModel,
      minimumAndroidApi: config.root.androidApiLevel,
      firmwareFingerprint: config.root.firmwareFingerprint,
      deviceTestedBuilds: [],
    },
    null,
    2
  );

  const systemSpecJson = JSON.stringify(
    {
      operatingMode: 'standard',
      requiresRoot: false,
      modifiesSystemPartition: false,
      modifiesLockScreenSecurity: false,
      note: 'Standard Theme Package applies exclusively within Lamina Android launcher and wallpaper APIs.',
    },
    null,
    2
  );

  const resourceFiles: ModuleFile[] = [
    {
      path: 'config/launcher.json',
      language: 'json',
      summary: 'Launcher grid, dock, icon mask, and multi-device rules',
      content: launcherJson,
    },
    {
      path: 'config/surface.json',
      language: 'json',
      summary: 'Glassmorphism blur, opacity, refraction, and color tokens',
      content: surfaceJson,
    },
    {
      path: 'config/typography.json',
      language: 'json',
      summary: 'Typography scale, tracking, weights, and lock clock style',
      content: typographyJson,
    },
    {
      path: 'config/animations.json',
      language: 'json',
      summary: 'Spring physics curve & Android PathInterpolator specification',
      content: animationsJson,
    },
    {
      path: 'config/compatibility.json',
      language: 'json',
      summary: 'Declared Android API, manufacturer, and verification tier metadata',
      content: compatibilityJson,
    },
    {
      path: 'config/system_spec.json',
      language: 'json',
      summary: 'Standard Mode capability & boundary specification',
      content: systemSpecJson,
    },
    homeWallpaperFile,
    lockWallpaperFile,
    {
      path: 'assets/icons/pack.json',
      language: 'json',
      summary: 'Icon pack configuration and vector asset index',
      content: iconPackConfig,
    },
    ...iconSvgFiles,
    {
      path: 'assets/fonts/font_descriptor.json',
      language: 'json',
      summary: 'Font family descriptor & asset inclusion status',
      content: fontDescriptorJson,
    },
  ];

  if (safeCustomFont && assets?.customFontBytes) {
    resourceFiles.push({
      path: safeCustomFont,
      language: 'binary',
      summary: `Validated custom font binary (${assets.customFontFilename})`,
      content: `[Binary font payload: ${assets.customFontBytes.byteLength} bytes]`,
      binaryBytes: assets.customFontBytes,
    });
  }

  const manifestFile: ModuleFile = {
    path: 'manifest.json',
    language: 'json',
    summary: `Versioned Standard Theme Package manifest (schema v${THEME_PACKAGE_SCHEMA_VERSION})`,
    content: generateThemeManifestJson(config, assets, integrityHashes),
  };

  return [manifestFile, ...resourceFiles];
}

export async function computeFileSha256Hex(bytes: Uint8Array): Promise<string> {
  const buffer = new ArrayBuffer(bytes.byteLength);
  new Uint8Array(buffer).set(bytes);
  const digest = await globalThis.crypto.subtle.digest('SHA-256', buffer);
  return Array.from(new Uint8Array(digest))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
}

export async function buildStandardThemePackageWithHashes(
  config: ThemeConfig,
  assets?: PackageExportAssets
): Promise<ModuleFile[]> {
  const initialFiles = generateStandardThemePackageFiles(config, assets);
  const encoder = new TextEncoder();
  const hashes: Record<string, string> = {};

  for (const file of initialFiles) {
    if (file.path === 'manifest.json') continue;
    const rawBytes = file.binaryBytes ?? encoder.encode(file.content);
    hashes[file.path] = await computeFileSha256Hex(rawBytes);
  }

  return generateStandardThemePackageFiles(config, assets, hashes);
}

/**
 * Generates an explicit Root Development Scaffold (NOT an installable production module).
 * Never emits SELinux-disabling commands, verified-boot bypasses, or incomplete RRO auto-enable calls.
 */
export function generateRootDevScaffoldFiles(
  config: ThemeConfig,
  assets?: PackageExportAssets
): ModuleFile[] {
  const fontMeta =
    FONT_OPTIONS.find((f) => f.id === config.font.family) ?? FONT_OPTIONS[0];
  const spring = computeSpringMetrics(
    config.motion.stiffness,
    config.motion.damping,
    config.motion.speedScale
  );
  const slug =
    config.name
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, '_')
      .replace(/^_|_$/g, '') || 'lamina_custom';

  const hasCustomFont = Boolean(assets?.customFontBytes && assets.customFontFilename);
  const missingArtifacts = [
    'overlay/build/lamina-framework-rro.apk (requires Android SDK aapt2 compile & APK signing)',
    'overlay/build/lamina-systemui-rro.apk (device-specific resource ID validation required)',
    ...(!hasCustomFont
      ? [
          `system/fonts/${fontMeta.ttfFilename} (no local TTF/OTF binary imported in studio)`,
        ]
      : []),
  ];

  const readmeMd = `# Lamina Root Development Scaffold (Not Ready for Device Flashing)

Profile: ${config.name}
Backend Target: ${config.root.backend.toUpperCase()}
Declared Profile: ${config.root.declaredManufacturer} (${config.root.targetOem}) · API ${config.root.androidApiLevel}+

## Important Status Notice
This archive is a **development scaffold** authored in Lamina Studio.
It is **NOT** a complete, installable Magisk, KernelSU, or APatch module.

## Missing Build Artifacts Before Installation
${missingArtifacts.map((a) => `- ${a}`).join('\n')}

## Security Boundaries Enforced
- SELinux remains in enforcing mode (no policy patching).
- Android Verified Boot (AVB) and OEM theme signature checks are never weakened.
- Lock-screen PIN, pattern, password, and biometric authentication are untouched.
- Incomplete RRO APKs are not enabled automatically.
`;

  const scaffoldManifestJson = JSON.stringify(
    {
      schemaVersion: THEME_PACKAGE_SCHEMA_VERSION,
      packageType: 'root-development-scaffold',
      installableReady: false,
      id: `org.lamina.scaffold.${slug}`,
      name: config.name,
      targetBackend: config.root.backend,
      compatibility: {
        verificationTier: 'simulated',
        isHardwareScan: false,
        declaredOemProfile: config.root.targetOem,
        manufacturer: config.root.declaredManufacturer,
        model: config.root.declaredModel,
        minimumAndroidApi: config.root.androidApiLevel,
        firmwareFingerprint: config.root.firmwareFingerprint,
      },
      missingArtifacts,
      requestedHooks: config.root.enabledHooks,
    },
    null,
    2
  );

  const moduleProp = `id=lamina_scaffold_${slug}
name=Lamina Dev Scaffold (${config.name}) [NOT FLASHABLE]
version=v0.1.0-scaffold
versionCode=10
author=${config.author}
description=Development scaffold only — requires compiled AAPT2 RRO APKs and font binaries before installation.
`;

  const verifyScaffoldSh = `#!/system/bin/sh
# Lamina Read-Only Scaffold Preflight Check
# Does NOT modify SELinux, AVB, or enable uncompiled RRO overlays.

echo "Lamina Root Development Scaffold (${config.name})"
echo "Status: Incomplete scaffold — verify build artifacts before packaging."
API=$(getprop ro.build.version.sdk 2>/dev/null || echo "0")
echo "Detected Android SDK: $API (Declared minimum: ${config.root.androidApiLevel})"
`;

  const fontsXml = `<?xml version="1.0" encoding="utf-8"?>
<!-- Development font mapping template (requires binary font file at /system/fonts/) -->
<familyset version="23">
  <family name="${fontMeta.androidAlias}">
    <font weight="${config.font.bodyWeight}" style="normal">${
    hasCustomFont && assets?.customFontFilename
      ? assets.customFontFilename
      : fontMeta.ttfFilename
  }</font>
    <font weight="${config.font.displayWeight}" style="normal">${
    hasCustomFont && assets?.customFontFilename
      ? assets.customFontFilename
      : fontMeta.ttfFilename
  }</font>
  </family>
</familyset>
`;

  const androidManifestXml = `<?xml version="1.0" encoding="utf-8"?>
<!-- Uncompiled RRO source manifest: compile with Android SDK aapt2 and sign before use -->
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="org.lamina.overlay.framework"
    android:versionCode="100"
    android:versionName="1.0.0">

    <overlay
        android:targetPackage="android"
        android:isStatic="false"
        android:priority="900" />
</manifest>
`;

  const laminaThemeXml = `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- Squircle & glass surface resource spec -->
    <dimen name="config_dialogCornerRadius">${config.surface.squircleCurvature}dp</dimen>
    <dimen name="lamina_window_blur_radius">${config.surface.reducedTransparency ? 0 : config.surface.glassBlurPx}px</dimen>
    <item name="lamina_surface_alpha" format="float" type="dimen">${config.surface.glassOpacity}</item>
    <color name="accent_device_default_light">${config.surface.accentTintHex}</color>
    <color name="accent_device_default_dark">${config.surface.accentTintHex}</color>

    <!-- Spring timing parameters (${spring.estimatedDurationMs}ms, zeta=${spring.dampingRatio}) -->
    <integer name="config_shortAnimTime">${Math.round(spring.estimatedDurationMs * 0.55)}</integer>
    <integer name="config_mediumAnimTime">${spring.estimatedDurationMs}</integer>
    <integer name="config_longAnimTime">${Math.round(spring.estimatedDurationMs * 1.35)}</integer>
</resources>
`;

  return [
    {
      path: 'README_SCAFFOLD.md',
      language: 'markdown',
      summary: 'Development scaffold status, missing artifacts & build requirements',
      content: readmeMd,
    },
    {
      path: 'scaffold_manifest.json',
      language: 'json',
      summary: 'Scaffold metadata, declared compatibility & missing binary list',
      content: scaffoldManifestJson,
    },
    {
      path: 'module.prop',
      language: 'properties',
      summary: 'Scaffold descriptor (marked non-flashable until compiled)',
      content: moduleProp,
    },
    {
      path: 'scripts/verify_scaffold.sh',
      language: 'bash',
      summary: 'Read-only API check script (no RRO enable or SELinux changes)',
      content: verifyScaffoldSh,
    },
    {
      path: 'system/etc/fonts.xml',
      language: 'xml',
      summary: 'Systemless font mapping template (requires binary TTF/OTF)',
      content: fontsXml,
    },
    {
      path: 'overlay/AndroidManifest.xml',
      language: 'xml',
      summary: 'Uncompiled RRO source manifest for Android SDK aapt2',
      content: androidManifestXml,
    },
    {
      path: 'overlay/res/values/lamina_theme.xml',
      language: 'xml',
      summary: 'Overlay resource values (corners, blur, accent, timings)',
      content: laminaThemeXml,
    },
  ];
}

export function generateMagiskModuleFiles(config: ThemeConfig): ModuleFile[] {
  return generateRootDevScaffoldFiles(config);
}

function crc32(bytes: Uint8Array): number {
  let crc = 0xffffffff;
  for (let i = 0; i < bytes.length; i++) {
    crc ^= bytes[i];
    for (let j = 0; j < 8; j++) {
      const mask = -(crc & 1);
      crc = (crc >>> 1) ^ (0xedb88320 & mask);
    }
  }
  return (crc ^ 0xffffffff) >>> 0;
}

export function buildZipBytes(files: ModuleFile[]): Uint8Array {
  const encoder = new TextEncoder();
  const localChunks: Uint8Array[] = [];
  const centralChunks: Uint8Array[] = [];
  let offset = 0;

  for (const file of files) {
    const nameBytes = encoder.encode(file.path);
    const dataBytes = file.binaryBytes ?? encoder.encode(file.content);
    const crc = crc32(dataBytes);

    const localHeader = new Uint8Array(30 + nameBytes.length);
    const lv = new DataView(localHeader.buffer);
    lv.setUint32(0, 0x04034b50, true);
    lv.setUint16(4, 20, true);
    lv.setUint16(6, 0x0800, true);
    lv.setUint16(8, 0, true);
    lv.setUint16(10, 0, true);
    lv.setUint16(12, 0, true);
    lv.setUint32(14, crc, true);
    lv.setUint32(18, dataBytes.length, true);
    lv.setUint32(22, dataBytes.length, true);
    lv.setUint16(26, nameBytes.length, true);
    lv.setUint16(28, 0, true);
    localHeader.set(nameBytes, 30);

    localChunks.push(localHeader, dataBytes);

    const centralHeader = new Uint8Array(46 + nameBytes.length);
    const cv = new DataView(centralHeader.buffer);
    cv.setUint32(0, 0x02014b50, true);
    cv.setUint16(4, 20, true);
    cv.setUint16(6, 20, true);
    cv.setUint16(8, 0x0800, true);
    cv.setUint16(10, 0, true);
    cv.setUint16(12, 0, true);
    cv.setUint16(14, 0, true);
    cv.setUint32(16, crc, true);
    cv.setUint32(20, dataBytes.length, true);
    cv.setUint32(24, dataBytes.length, true);
    cv.setUint16(28, nameBytes.length, true);
    cv.setUint16(30, 0, true);
    cv.setUint16(32, 0, true);
    cv.setUint16(34, 0, true);
    cv.setUint16(36, 0, true);
    cv.setUint32(38, 0, true);
    cv.setUint32(42, offset, true);
    centralHeader.set(nameBytes, 46);

    centralChunks.push(centralHeader);
    offset += localHeader.length + dataBytes.length;
  }

  const centralSize = centralChunks.reduce((acc, c) => acc + c.length, 0);
  const endRecord = new Uint8Array(22);
  const ev = new DataView(endRecord.buffer);
  ev.setUint32(0, 0x06054b50, true);
  ev.setUint16(4, 0, true);
  ev.setUint16(6, 0, true);
  ev.setUint16(8, files.length, true);
  ev.setUint16(10, files.length, true);
  ev.setUint32(12, centralSize, true);
  ev.setUint32(16, offset, true);
  ev.setUint16(20, 0, true);

  const totalSize = offset + centralSize + endRecord.length;
  const output = new Uint8Array(totalSize);
  let cursor = 0;

  for (const chunk of localChunks) {
    output.set(chunk, cursor);
    cursor += chunk.length;
  }
  for (const chunk of centralChunks) {
    output.set(chunk, cursor);
    cursor += chunk.length;
  }
  output.set(endRecord, cursor);
  return output;
}

export interface ParsedZipEntry {
  path: string;
  bytes: Uint8Array;
}

/**
 * Parses uncompressed (STORE method 0) PKZIP archives created by Lamina Studio,
 * verifying local file signatures, sizes, and CRC-32 checksums.
 */
export function parseZipBytes(archiveBytes: Uint8Array): ParsedZipEntry[] {
  if (archiveBytes.length < 22) {
    throw new Error('Archive is truncated or not a valid ZIP file.');
  }
  const decoder = new TextDecoder();
  const entries: ParsedZipEntry[] = [];
  let cursor = 0;

  while (cursor + 30 <= archiveBytes.length) {
    const view = new DataView(
      archiveBytes.buffer,
      archiveBytes.byteOffset + cursor,
      archiveBytes.byteLength - cursor
    );
    const sig = view.getUint32(0, true);
    if (sig === 0x02014b50 || sig === 0x06054b50) {
      break;
    }
    if (sig !== 0x04034b50) {
      throw new Error(`Invalid ZIP entry signature at offset ${cursor}.`);
    }

    const method = view.getUint16(8, true);
    if (method !== 0) {
      throw new Error(
        `Unsupported ZIP compression method (${method}); Lamina packages use uncompressed STORE entries.`
      );
    }

    const expectedCrc = view.getUint32(14, true);
    const compSize = view.getUint32(18, true);
    const nameLen = view.getUint16(26, true);
    const extraLen = view.getUint16(28, true);

    const dataStart = cursor + 30 + nameLen + extraLen;
    const dataEnd = dataStart + compSize;
    if (dataEnd > archiveBytes.length) {
      throw new Error('ZIP entry data extends beyond archive boundary.');
    }

    const nameBytes = archiveBytes.subarray(cursor + 30, cursor + 30 + nameLen);
    const entryPath = decoder.decode(nameBytes);
    const payload = archiveBytes.slice(dataStart, dataEnd);

    if (crc32(payload) !== expectedCrc) {
      throw new Error(`CRC-32 integrity check failed for entry "${entryPath}".`);
    }

    entries.push({ path: entryPath, bytes: payload });
    cursor = dataEnd;
  }

  if (entries.length === 0) {
    throw new Error('ZIP archive contains no readable entries.');
  }
  return entries;
}

