import { LIBRARY_THEME_RECIPES } from '../data/libraryCatalog.generated.ts';
import {
  DEFAULT_THEME_CONFIG,
  GLASS_PRESETS,
  ICON_MASK_SHAPES,
  type SavedPreset,
  type ThemeConfig,
} from './themeEngine.ts';

/**
 * Ready-made themes built from the bundled open-license library.
 * Ids start with "preset-" so saved-preset storage treats them as built-in.
 */
export const LIBRARY_PRESETS: SavedPreset[] = LIBRARY_THEME_RECIPES.map((r) => {
  const glass =
    GLASS_PRESETS.find((g) => g.id === r.glassPreset) ?? GLASS_PRESETS[0];
  const mask = ICON_MASK_SHAPES.find((m) => m.id === r.maskShape);

  const config: ThemeConfig = {
    ...DEFAULT_THEME_CONFIG,
    id: r.id,
    name: r.name,
    category: r.category,
    author: r.author,
    description: r.description,
    appearance: r.appearance,
    wallpaperId: r.wallpaperId,
    lockWallpaperId: r.wallpaperId,
    customGradient: { ...DEFAULT_THEME_CONFIG.customGradient },
    font: {
      ...DEFAULT_THEME_CONFIG.font,
      family: r.fontId,
      displayWeight: 600,
      lockClockStyle: r.lockClockStyle,
    },
    surface: {
      ...DEFAULT_THEME_CONFIG.surface,
      packStyle: r.packStyle,
      maskShape: r.maskShape,
      squircleCurvature:
        mask?.defaultCurvature ?? DEFAULT_THEME_CONFIG.surface.squircleCurvature,
      glassPreset: r.glassPreset,
      glassBlurPx: glass.blurPx,
      glassOpacity: glass.opacity,
      glassSaturationPercent: glass.saturation,
      specularBorderOpacity: glass.specular,
      accentTintHex: r.accentHex,
    },
    motion: { ...DEFAULT_THEME_CONFIG.motion },
    root: {
      ...DEFAULT_THEME_CONFIG.root,
      enabledHooks: [...DEFAULT_THEME_CONFIG.root.enabledHooks],
    },
  };

  return {
    id: `preset-${r.id}`,
    name: r.name,
    category: r.category,
    updatedAt: r.updatedAt,
    targetDevices: ['phone', 'tablet', 'desktop'],
    isBuiltIn: true,
    config,
  };
});
