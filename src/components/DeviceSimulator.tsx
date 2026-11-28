import React, { useState } from 'react';
import {
  Bell,
  Bluetooth,
  Calendar,
  Camera,
  Check,
  Clock,
  Compass,
  FileText,
  Folder,
  Lock,
  Mail,
  MapPin,
  MessageSquare,
  Monitor,
  Music,
  Play,
  Settings,
  Smartphone,
  Sun,
  Tablet,
  Volume2,
  Wifi,
} from 'lucide-react';
import {
  computeSpringMetrics,
  computeSquircleBorderRadius,
  DeviceFormFactor,
  DeviceScreenMode,
  FONT_OPTIONS,
  IconMaskShape,
  ThemeConfig,
  WALLPAPERS,
} from '../engine/themeEngine';

interface DeviceSimulatorProps {
  config: ThemeConfig;
  formFactor: DeviceFormFactor;
  onFormFactorChange: (factor: DeviceFormFactor) => void;
  screenMode: DeviceScreenMode;
  onScreenModeChange: (mode: DeviceScreenMode) => void;
  motionTriggerCount: number;
  onTriggerMotion: () => void;
}

interface AppIconDef {
  id: string;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  bgLight: string;
  bgDark: string;
  fgClass: string;
}

const SIM_APPS: AppIconDef[] = [
  { id: 'messages', label: 'Messages', icon: MessageSquare, bgLight: '#34C759', bgDark: '#28A745', fgClass: 'text-white' },
  { id: 'safari', label: 'Safari', icon: Compass, bgLight: '#007AFF', bgDark: '#0A84FF', fgClass: 'text-white' },
  { id: 'mail', label: 'Mail', icon: Mail, bgLight: '#2563EB', bgDark: '#3B82F6', fgClass: 'text-white' },
  { id: 'camera', label: 'Camera', icon: Camera, bgLight: '#475569', bgDark: '#334155', fgClass: 'text-white' },
  { id: 'calendar', label: 'Calendar', icon: Calendar, bgLight: '#FFFFFF', bgDark: '#1E293B', fgClass: 'text-rose-600' },
  { id: 'notes', label: 'Notes', icon: FileText, bgLight: '#F59E0B', bgDark: '#D97706', fgClass: 'text-white' },
  { id: 'maps', label: 'Maps', icon: MapPin, bgLight: '#10B981', bgDark: '#059669', fgClass: 'text-white' },
  { id: 'clock', label: 'Clock', icon: Clock, bgLight: '#1E293B', bgDark: '#0F172A', fgClass: 'text-white' },
  { id: 'music', label: 'Music', icon: Music, bgLight: '#F43F5E', bgDark: '#E11D48', fgClass: 'text-white' },
  { id: 'files', label: 'Files', icon: Folder, bgLight: '#38BDF8', bgDark: '#0284C7', fgClass: 'text-white' },
  { id: 'weather', label: 'Weather', icon: Sun, bgLight: '#0EA5E9', bgDark: '#0369A1', fgClass: 'text-amber-200' },
  { id: 'settings', label: 'Settings', icon: Settings, bgLight: '#64748B', bgDark: '#475569', fgClass: 'text-white' },
  { id: 'photos', label: 'Photos', icon: Compass, bgLight: '#EC4899', bgDark: '#DB2777', fgClass: 'text-white' },
  { id: 'reminders', label: 'Tasks', icon: Check, bgLight: '#F97316', bgDark: '#EA580C', fgClass: 'text-white' },
  { id: 'vault', label: 'Security', icon: Lock, bgLight: '#0F172A', bgDark: '#1E293B', fgClass: 'text-emerald-400' },
];

function getMaskBorderRadius(
  shape: IconMaskShape,
  sizePx: number,
  curvature: number
): string {
  if (shape === 'circle') return '9999px';
  if (shape === 'teardrop') return '50% 50% 50% 18%';
  if (shape === 'soft-hex') return '38% 38% 38% 38% / 28% 28% 28% 28%';
  if (shape === 'rounded') return `${computeSquircleBorderRadius(sizePx, Math.min(20, curvature))}px`;
  return `${computeSquircleBorderRadius(sizePx, curvature)}px`;
}

export const DeviceSimulator: React.FC<DeviceSimulatorProps> = ({
  config,
  formFactor,
  onFormFactorChange,
  screenMode,
  onScreenModeChange,
  motionTriggerCount,
  onTriggerMotion,
}) => {
  const [openedApp, setOpenedApp] = useState<string | null>(null);
  const [islandExpanded, setIslandExpanded] = useState(false);
  const [wifiEnabled, setWifiEnabled] = useState(true);
  const [btEnabled, setBtEnabled] = useState(true);
  const [brightness, setBrightness] = useState(74);
  const [volume, setVolume] = useState(58);
  const [brokenImgUrls, setBrokenImgUrls] = useState<Record<string, boolean>>({});

  const activeWallpaperId =
    screenMode === 'lock-screen' && formFactor === 'phone'
      ? config.lockWallpaperId
      : config.wallpaperId;

  const wallpaper =
    WALLPAPERS.find((w) => w.id === activeWallpaperId) ?? WALLPAPERS[0];
  const fontMeta =
    FONT_OPTIONS.find((f) => f.id === config.font.family) ?? FONT_OPTIONS[0];
  const spring = computeSpringMetrics(
    config.motion.stiffness,
    config.motion.damping,
    config.motion.speedScale
  );

  const isDark = config.appearance === 'dark';
  const effectiveBlur = config.surface.reducedTransparency
    ? 0
    : config.surface.glassBlurPx;
  const effectiveOpacity = config.surface.reducedTransparency
    ? Math.max(0.92, config.surface.glassOpacity)
    : config.surface.glassOpacity;
  const glassBg = isDark
    ? `rgba(18, 22, 30, ${effectiveOpacity})`
    : `rgba(255, 255, 255, ${effectiveOpacity})`;
  const glassBorder = isDark
    ? `rgba(255, 255, 255, ${Math.min(0.45, config.surface.specularBorderOpacity * 0.45)})`
    : `rgba(255, 255, 255, ${Math.min(0.95, config.surface.specularBorderOpacity)})`;
  const glassBackdrop = `blur(${effectiveBlur}px) saturate(${config.surface.glassSaturationPercent}%)`;

  const textPrimary = isDark ? 'text-white' : 'text-slate-900';
  const textMuted = isDark ? 'text-slate-200' : 'text-slate-800';

  const effectiveDuration = config.motion.reducedMotion
    ? 90
    : spring.estimatedDurationMs;

  const transitionStyle: React.CSSProperties = {
    transitionProperty: 'transform, opacity, border-radius',
    transitionDuration: `${effectiveDuration}ms`,
    transitionTimingFunction: config.motion.reducedMotion
      ? 'ease-out'
      : spring.cssCubicBezier,
  };

  const simFontStyle: React.CSSProperties = {
    fontFamily: config.font.customFontName
      ? `"${config.font.customFontName}", ${fontMeta.cssFamily}`
      : fontMeta.cssFamily,
    letterSpacing: `${config.font.letterSpacingEm}em`,
    fontVariantNumeric: config.font.tabularNumerals ? 'tabular-nums' : 'normal',
  };

  const renderWallpaperBackdrop = () => {
    if (config.customGradient.enabled) {
      const { stop1, stop2, stop3, angleDeg } = config.customGradient;
      return (
        <div
          className="w-full h-full"
          style={{
            background: `linear-gradient(${angleDeg}deg, ${stop1} 0%, ${stop2} 52%, ${stop3} 100%)`,
          }}
        />
      );
    }

    if (config.importedWallpaperUrl && !brokenImgUrls[config.importedWallpaperUrl]) {
      return (
        <img
          src={config.importedWallpaperUrl}
          alt={config.importedWallpaperName || 'Imported wallpaper'}
          referrerPolicy="no-referrer"
          onError={() =>
            setBrokenImgUrls((prev) => ({
              ...prev,
              [config.importedWallpaperUrl!]: true,
            }))
          }
          className="w-full h-full object-cover"
        />
      );
    }

    if (
      wallpaper.kind === 'image' &&
      wallpaper.url &&
      !brokenImgUrls[wallpaper.url]
    ) {
      return (
        <img
          src={wallpaper.url}
          alt={wallpaper.name}
          referrerPolicy="no-referrer"
          onError={() =>
            setBrokenImgUrls((prev) => ({ ...prev, [wallpaper.url!]: true }))
          }
          className="w-full h-full object-cover"
        />
      );
    }

    return (
      <div
        className="w-full h-full"
        style={{ background: wallpaper.cssBackground }}
      />
    );
  };

  const getIconTileStyle = (
    app: AppIconDef,
    sizePx: number
  ): React.CSSProperties => {
    const borderRadius = getMaskBorderRadius(
      config.surface.maskShape,
      sizePx,
      config.surface.squircleCurvature
    );
    let background = isDark ? app.bgDark : app.bgLight;
    let border = 'none';
    let boxShadow = '0 4px 12px rgba(0,0,0,0.16), inset 0 1px 0 rgba(255,255,255,0.25)';

    switch (config.surface.packStyle) {
      case 'monochrome-tint':
        background = isDark
          ? 'rgba(30, 41, 59, 0.88)'
          : 'rgba(241, 245, 249, 0.92)';
        break;
      case 'liquid-frosted':
        background = isDark
          ? 'rgba(30, 41, 59, 0.42)'
          : 'rgba(255, 255, 255, 0.48)';
        border = `1px solid ${glassBorder}`;
        boxShadow =
          '0 8px 20px rgba(0,0,0,0.18), inset 0 1px 1px rgba(255,255,255,0.45)';
        break;
      case 'sonoma-depth':
        boxShadow =
          '0 10px 22px rgba(0,0,0,0.32), inset 0 1px 0 rgba(255,255,255,0.38)';
        break;
      case 'classic-aqua':
        background = `linear-gradient(180deg, ${app.bgLight} 0%, ${app.bgDark} 100%)`;
        break;
      case 'obsidian-minimal':
        background = 'linear-gradient(160deg, #18181b 0%, #09090b 100%)';
        border = '1px solid rgba(255,255,255,0.12)';
        break;
      case 'paper-daylight':
        background = '#fafaf9';
        border = '1px solid rgba(15,23,42,0.1)';
        boxShadow = '0 2px 6px rgba(15,23,42,0.08)';
        break;
      case 'brushed-titanium':
        background = 'linear-gradient(145deg, #475569 0%, #1e293b 100%)';
        border = '1px solid rgba(226,232,240,0.25)';
        break;
      case 'cupertino-glass':
      default:
        background = isDark
          ? `linear-gradient(145deg, ${app.bgDark}, rgba(15,23,42,0.85))`
          : `linear-gradient(145deg, ${app.bgLight}, rgba(255,255,255,0.2))`;
        break;
    }

    return {
      width: `${sizePx}px`,
      height: `${sizePx}px`,
      borderRadius,
      background,
      border,
      boxShadow,
      backdropFilter:
        config.surface.packStyle === 'liquid-frosted'
          ? `blur(${Math.min(18, effectiveBlur)}px)`
          : undefined,
      ...transitionStyle,
    };
  };

  const getIconGlyphColor = (app: AppIconDef): string | undefined => {
    if (
      config.surface.packStyle === 'monochrome-tint' ||
      config.surface.packStyle === 'obsidian-minimal' ||
      config.surface.packStyle === 'liquid-frosted'
    ) {
      return config.surface.packStyle === 'liquid-frosted' && isDark
        ? '#ffffff'
        : config.surface.accentTintHex;
    }
    if (config.surface.packStyle === 'paper-daylight') {
      return '#0f172a';
    }
    if (config.surface.packStyle === 'brushed-titanium') {
      return '#f8fafc';
    }
    return undefined;
  };

  const renderIconGlyph = (app: AppIconDef, sizeClass: string) => {
    const IconComp = app.icon;
    const customColor = getIconGlyphColor(app);
    return (
      <IconComp
        className={`${sizeClass} ${customColor ? '' : app.fgClass}`}
      />
    );
  };

  const activeAppObj = SIM_APPS.find((a) => a.id === openedApp);

  const renderLockClock = () => {
    const styleType = config.font.lockClockStyle;
    if (styleType === 'compact-inline') {
      return (
        <div className="flex flex-col items-center text-white text-center drop-shadow-md">
          <div className="px-3 py-1 rounded-full bg-black/25 backdrop-blur-md text-[11px] font-medium mb-2 flex items-center gap-1.5">
            <Lock className="w-3 h-3" />
            <span>Wed, Nov 25</span>
          </div>
          <div
            className="text-5xl leading-none tracking-tight tabular-nums"
            style={{ fontWeight: config.font.displayWeight }}
          >
            9:41
          </div>
        </div>
      );
    }

    if (styleType === 'dual-tone') {
      return (
        <div className="flex flex-col items-center text-center drop-shadow-md">
          <Lock className="w-4 h-4 mb-2 text-white/85" />
          <div className="text-xs font-medium text-white/90">
            Wednesday, Nov 25
          </div>
          <div
            className="text-6xl leading-none mt-1 tracking-tight tabular-nums"
            style={{ fontWeight: config.font.displayWeight }}
          >
            <span className="text-white">9</span>
            <span style={{ color: config.surface.accentTintHex }}>:41</span>
          </div>
        </div>
      );
    }

    if (styleType === 'editorial-serif') {
      return (
        <div className="flex flex-col items-center text-white text-center drop-shadow-md">
          <div className="text-xs tracking-wide opacity-90 mb-1">
            Wednesday · November 25
          </div>
          <div
            className="text-6xl leading-none tabular-nums"
            style={{
              fontFamily: '"Lora", "Playfair Display", Georgia, serif',
              fontWeight: config.font.displayWeight,
            }}
          >
            09:41
          </div>
        </div>
      );
    }

    return (
      <div className="flex flex-col items-center text-white text-center drop-shadow-md">
        <Lock className="w-4 h-4 mb-2 opacity-85" />
        <div className="text-xs font-medium opacity-90">Wednesday, Nov 25</div>
        <div
          className="text-6xl leading-none mt-1 tracking-tight tabular-nums"
          style={{ fontWeight: config.font.displayWeight }}
        >
          9:41
        </div>
      </div>
    );
  };

  const renderPhoneFrame = () => {
    const iconSize = Math.min(
      config.surface.gridColumns === 5 ? 42 : 48,
      config.surface.iconSizePx
    );
    const homeCount = config.surface.gridColumns === 5 ? 15 : 12;
    const homeApps = SIM_APPS.slice(0, homeCount);
    const dockApps = [SIM_APPS[0], SIM_APPS[1], SIM_APPS[2], SIM_APPS[11]];
    const isAnimPulse = motionTriggerCount > 0;

    return (
      <div
        data-testid="device-frame-phone"
        className="relative mx-auto w-[296px] sm:w-[312px] h-[610px] sm:h-[630px] rounded-[46px] bg-slate-900 p-[10px] shadow-2xl border border-slate-700/80 select-none"
        style={simFontStyle}
      >
        <div className="relative w-full h-full rounded-[38px] overflow-hidden bg-slate-950 flex flex-col justify-between">
          {/* Wallpaper Layer */}
          <div className="absolute inset-0">
            {renderWallpaperBackdrop()}
            <div
              className={`absolute inset-0 ${
                isDark
                  ? 'bg-gradient-to-b from-black/35 via-black/15 to-black/35'
                  : 'bg-gradient-to-b from-slate-900/35 via-slate-900/10 to-slate-900/30'
              }`}
            />
          </div>

          {/* Status Bar + Dynamic Island */}
          <div className="relative z-20 flex items-center justify-between px-6 pt-3.5 text-[11px] font-semibold text-white drop-shadow-sm">
            <span className="tabular-nums">9:41</span>
            <button
              type="button"
              onClick={() => setIslandExpanded((prev) => !prev)}
              aria-label="Toggle Dynamic Island"
              style={{
                ...transitionStyle,
                transform:
                  (islandExpanded ||
                    (isAnimPulse && motionTriggerCount % 2 === 1)) &&
                  config.motion.dynamicIslandMorph
                    ? 'scale(1.12, 1.35)'
                    : 'scale(1, 1)',
              }}
              className="flex items-center justify-center gap-2 bg-black text-white rounded-full px-3.5 py-1.5 min-w-[84px] cursor-pointer focus-visible:outline-2 focus-visible:outline-white"
            >
              <span className="w-2 h-2 rounded-full bg-slate-700" />
              {islandExpanded && (
                <span className="text-[10px] font-medium whitespace-nowrap">
                  Playing · 2:14
                </span>
              )}
            </button>
            <div className="flex items-center gap-1.5">
              <Wifi className="w-3.5 h-3.5" />
              <span className="tabular-nums text-[10px]">89%</span>
            </div>
          </div>

          {/* Screen Content */}
          {screenMode === 'lock-screen' && (
            <div className="relative z-10 flex-1 flex flex-col items-center justify-between px-5 pt-8 pb-6">
              {renderLockClock()}

              <div className="w-full space-y-2.5">
                <div
                  className={`rounded-2xl p-3 border ${textPrimary}`}
                  style={{
                    backgroundColor: glassBg,
                    borderColor: glassBorder,
                    backdropFilter: glassBackdrop,
                    ...transitionStyle,
                  }}
                >
                  <div className="flex items-center justify-between text-[11px]">
                    <span className="font-semibold flex items-center gap-1.5">
                      <Bell className="w-3 h-3" /> Lamina Companion
                    </span>
                    <span className={`tabular-nums ${textMuted}`}>now</span>
                  </div>
                  <p className={`text-[11px] mt-1 ${textMuted}`}>
                    {config.root.operatingMode === 'root'
                      ? 'Root RRO profile staged. Lock authentication remains OS-protected.'
                      : 'Standard Mode launcher & lock wallpaper preview active.'}
                  </p>
                </div>

                <div className="flex justify-center pt-2">
                  <div className="w-28 h-1 rounded-full bg-white/75" />
                </div>
              </div>
            </div>
          )}

          {screenMode === 'control-center' && (
            <div className="relative z-10 flex-1 flex flex-col justify-between px-4 pt-6 pb-5">
              <div className="grid grid-cols-2 gap-3">
                <div
                  className="rounded-3xl p-3 border grid grid-cols-2 gap-2"
                  style={{
                    backgroundColor: glassBg,
                    borderColor: glassBorder,
                    backdropFilter: glassBackdrop,
                    ...transitionStyle,
                  }}
                >
                  <button
                    type="button"
                    onClick={() => setWifiEnabled((v) => !v)}
                    aria-label="Toggle Wi-Fi in simulator"
                    className={`h-11 rounded-full flex items-center justify-center transition-colors cursor-pointer ${
                      wifiEnabled
                        ? 'text-white'
                        : isDark
                        ? 'bg-slate-800 text-slate-300'
                        : 'bg-slate-200 text-slate-700'
                    }`}
                    style={
                      wifiEnabled
                        ? { backgroundColor: config.surface.accentTintHex }
                        : undefined
                    }
                  >
                    <Wifi className="w-4 h-4" />
                  </button>
                  <button
                    type="button"
                    onClick={() => setBtEnabled((v) => !v)}
                    aria-label="Toggle Bluetooth in simulator"
                    className={`h-11 rounded-full flex items-center justify-center transition-colors cursor-pointer ${
                      btEnabled
                        ? 'text-white'
                        : isDark
                        ? 'bg-slate-800 text-slate-300'
                        : 'bg-slate-200 text-slate-700'
                    }`}
                    style={
                      btEnabled
                        ? { backgroundColor: config.surface.accentTintHex }
                        : undefined
                    }
                  >
                    <Bluetooth className="w-4 h-4" />
                  </button>
                  <div
                    className="col-span-2 text-[11px] font-medium px-1 pt-0.5 truncate text-center"
                    style={{ color: isDark ? '#e2e8f0' : '#334155' }}
                  >
                    {wifiEnabled ? 'Studio-5G' : 'Disconnected'}
                  </div>
                </div>

                <div
                  className={`rounded-3xl p-3 border flex flex-col justify-between ${textPrimary}`}
                  style={{
                    backgroundColor: glassBg,
                    borderColor: glassBorder,
                    backdropFilter: glassBackdrop,
                    ...transitionStyle,
                  }}
                >
                  <div className="flex items-center justify-between">
                    <Music className="w-4 h-4 opacity-80" />
                    <span className={`text-[10px] ${textMuted}`}>Lossless</span>
                  </div>
                  <div>
                    <div className="text-xs font-semibold truncate">
                      Ambient Glass
                    </div>
                    <div className={`text-[10px] truncate ${textMuted}`}>
                      Companion Player
                    </div>
                  </div>
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3 my-auto py-4">
                <div
                  className="rounded-3xl p-3 border flex flex-col items-center justify-between h-36"
                  style={{
                    backgroundColor: glassBg,
                    borderColor: glassBorder,
                    backdropFilter: glassBackdrop,
                  }}
                >
                  <Sun className={`w-4 h-4 ${textPrimary}`} />
                  <input
                    type="range"
                    min={15}
                    max={100}
                    value={brightness}
                    onChange={(e) => setBrightness(Number(e.target.value))}
                    aria-label="Simulated screen brightness"
                    className="w-24 accent-[#007AFF] cursor-pointer"
                  />
                  <span className={`text-[11px] tabular-nums ${textMuted}`}>
                    {brightness}%
                  </span>
                </div>
                <div
                  className="rounded-3xl p-3 border flex flex-col items-center justify-between h-36"
                  style={{
                    backgroundColor: glassBg,
                    borderColor: glassBorder,
                    backdropFilter: glassBackdrop,
                  }}
                >
                  <Volume2 className={`w-4 h-4 ${textPrimary}`} />
                  <input
                    type="range"
                    min={0}
                    max={100}
                    value={volume}
                    onChange={(e) => setVolume(Number(e.target.value))}
                    aria-label="Simulated media volume"
                    className="w-24 accent-[#007AFF] cursor-pointer"
                  />
                  <span className={`text-[11px] tabular-nums ${textMuted}`}>
                    {volume}%
                  </span>
                </div>
              </div>

              <div className="flex justify-center">
                <button
                  type="button"
                  onClick={() => onScreenModeChange('home')}
                  className="text-[11px] font-medium text-white/90 bg-black/35 px-4 py-1.5 rounded-full backdrop-blur-md cursor-pointer"
                >
                  Return to Home
                </button>
              </div>
            </div>
          )}

          {screenMode === 'home' && (
            <div className="relative z-10 flex-1 flex flex-col justify-between px-4 pt-5 pb-4">
              <div
                className={`grid gap-x-2.5 gap-y-3.5 pt-2 ${
                  config.surface.gridColumns === 5
                    ? 'grid-cols-5'
                    : 'grid-cols-4'
                }`}
              >
                {homeApps.map((app) => (
                  <button
                    key={app.id}
                    type="button"
                    onClick={() => setOpenedApp(app.id)}
                    className="group flex flex-col items-center gap-1 focus-visible:outline-2 focus-visible:outline-white cursor-pointer"
                  >
                    <div
                      className={`flex items-center justify-center ${
                        config.surface.dockMagnification
                          ? 'group-hover:scale-110'
                          : ''
                      }`}
                      style={{
                        ...getIconTileStyle(app, iconSize),
                        color: getIconGlyphColor(app),
                      }}
                    >
                      {renderIconGlyph(app, 'w-5 h-5')}
                    </div>
                    {config.surface.showIconLabels && (
                      <span
                        className="text-[10px] text-white font-medium truncate max-w-[56px]"
                        style={{
                          fontSize: `${Math.round(10 * config.font.scale)}px`,
                          textShadow: '0 1px 3px rgba(0, 0, 0, 0.72)',
                        }}
                      >
                        {app.label}
                      </span>
                    )}
                  </button>
                ))}
              </div>

              {/* Frosted Glass Dock */}
              <div
                className="rounded-[26px] p-2.5 border flex items-center justify-around"
                style={{
                  backgroundColor: glassBg,
                  borderColor: glassBorder,
                  backdropFilter: glassBackdrop,
                  ...transitionStyle,
                }}
              >
                {dockApps.map((app) => (
                  <button
                    key={`dock-${app.id}`}
                    type="button"
                    onClick={() => setOpenedApp(app.id)}
                    aria-label={`Open ${app.label}`}
                    className="group flex items-center justify-center cursor-pointer"
                  >
                    <div
                      className={`flex items-center justify-center ${
                        config.surface.dockMagnification
                          ? 'group-hover:-translate-y-1 group-hover:scale-110'
                          : ''
                      }`}
                      style={{
                        ...getIconTileStyle(app, 44),
                        color: getIconGlyphColor(app),
                      }}
                    >
                      {renderIconGlyph(app, 'w-5 h-5')}
                    </div>
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Simulated App Launch Sheet */}
          {activeAppObj && (
            <div
              className={`absolute inset-0 z-30 flex flex-col justify-between p-5 ${
                isDark
                  ? 'bg-slate-900/95 text-white'
                  : 'bg-white/95 text-slate-900'
              }`}
              style={{
                backdropFilter: glassBackdrop,
                ...transitionStyle,
              }}
            >
              <div className="pt-6 flex items-center justify-between border-b border-slate-500/15 pb-3">
                <span
                  className="text-base"
                  style={{ fontWeight: config.font.displayWeight }}
                >
                  {activeAppObj.label}
                </span>
                <button
                  type="button"
                  onClick={() => setOpenedApp(null)}
                  className="text-xs font-medium px-3 py-1 rounded-full cursor-pointer"
                  style={{
                    backgroundColor: config.surface.accentTintHex,
                    color: '#ffffff',
                  }}
                >
                  Close
                </button>
              </div>
              <div className="my-auto space-y-3">
                <div className="text-sm font-medium">
                  {config.root.operatingMode === 'root'
                    ? 'Authorized Root Profile Preview'
                    : 'Standard Launcher Preview'}
                </div>
                <p className={`text-xs leading-relaxed ${textMuted}`}>
                  Rendered with {fontMeta.label} at {config.font.scale.toFixed(2)}
                  x scale and {effectiveDuration}ms settling transition.
                </p>
              </div>
              <div className="flex justify-center pb-1">
                <button
                  type="button"
                  onClick={() => setOpenedApp(null)}
                  aria-label="Swipe up home indicator"
                  className="w-28 h-1.5 rounded-full bg-slate-400/70 cursor-pointer"
                />
              </div>
            </div>
          )}
        </div>
      </div>
    );
  };

  const renderTabletFrame = () => {
    const tabletDock = SIM_APPS.slice(0, 7);
    return (
      <div
        data-testid="device-frame-tablet"
        className="relative mx-auto w-full max-w-[660px] h-[440px] rounded-[28px] bg-slate-900 p-[12px] shadow-2xl border border-slate-700/80 select-none"
        style={simFontStyle}
      >
        <div className="relative w-full h-full rounded-[18px] overflow-hidden bg-slate-950 flex flex-col justify-between">
          <div className="absolute inset-0">{renderWallpaperBackdrop()}</div>
          <div className="relative z-10 flex items-center justify-between px-5 py-2 text-[11px] font-medium text-white bg-black/20 backdrop-blur-sm">
            <span className="tabular-nums">9:41 AM · Wed Nov 25</span>
            <div className="flex items-center gap-3">
              <Wifi className="w-3.5 h-3.5" />
              <span className="tabular-nums">94%</span>
            </div>
          </div>

          <div className="relative z-10 flex-1 grid grid-cols-12 gap-3 p-4 overflow-hidden">
            <div
              className={`col-span-5 rounded-2xl border p-4 flex flex-col justify-between ${textPrimary}`}
              style={{
                backgroundColor: glassBg,
                borderColor: glassBorder,
                backdropFilter: glassBackdrop,
                ...transitionStyle,
              }}
            >
              <div>
                <div className="flex items-center justify-between mb-3">
                  <span
                    className="text-sm"
                    style={{ fontWeight: config.font.displayWeight }}
                  >
                    Notes
                  </span>
                  <span className={`text-[11px] ${textMuted}`}>Local Sync</span>
                </div>
                <div className="space-y-2 text-xs">
                  <div className="font-medium">Tablet Layout Spec</div>
                  <p className={`text-[11px] leading-relaxed ${textMuted}`}>
                    Shared theme manifest tokens adapt cleanly to split-screen
                    tablet dimensions without modifying protected OS controls.
                  </p>
                </div>
              </div>
              <div className={`text-[11px] tabular-nums ${textMuted}`}>
                Updated 9:41 AM
              </div>
            </div>

            <div
              className={`col-span-7 rounded-2xl border p-4 flex flex-col justify-between ${textPrimary}`}
              style={{
                backgroundColor: glassBg,
                borderColor: glassBorder,
                backdropFilter: glassBackdrop,
                ...transitionStyle,
              }}
            >
              <div className="flex items-center justify-between border-b border-slate-500/15 pb-2.5">
                <span
                  className="text-sm"
                  style={{ fontWeight: config.font.displayWeight }}
                >
                  System Appearance
                </span>
                <span
                  className="text-[11px] font-medium"
                  style={{ color: config.surface.accentTintHex }}
                >
                  {config.appearance === 'dark' ? 'Dark Mode' : 'Light Mode'}
                </span>
              </div>

              <div className="grid grid-cols-3 gap-2.5 my-auto">
                {SIM_APPS.slice(0, 6).map((app) => (
                  <div
                    key={`tab-${app.id}`}
                    className="flex items-center gap-2 p-2 rounded-xl bg-slate-500/10"
                  >
                    <div
                      className="flex items-center justify-center shrink-0"
                      style={{
                        ...getIconTileStyle(app, 28),
                        color: getIconGlyphColor(app),
                      }}
                    >
                      {renderIconGlyph(app, 'w-3.5 h-3.5')}
                    </div>
                    <span className="text-[11px] font-medium truncate">
                      {app.label}
                    </span>
                  </div>
                ))}
              </div>

              <div className={`text-[11px] ${textMuted}`}>
                Blur {effectiveBlur}px · Saturation{' '}
                {config.surface.glassSaturationPercent}%
              </div>
            </div>
          </div>

          <div className="relative z-10 flex justify-center pb-3">
            <div
              className="rounded-2xl px-3 py-2 border flex items-center gap-3"
              style={{
                backgroundColor: glassBg,
                borderColor: glassBorder,
                backdropFilter: glassBackdrop,
              }}
            >
              {tabletDock.map((app) => (
                <div
                  key={`tdock-${app.id}`}
                  className={`flex items-center justify-center ${
                    config.surface.dockMagnification
                      ? 'hover:-translate-y-1.5 hover:scale-110'
                      : ''
                  }`}
                  style={{
                    ...getIconTileStyle(app, 38),
                    color: getIconGlyphColor(app),
                  }}
                >
                  {renderIconGlyph(app, 'w-4 h-4')}
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>
    );
  };

  const renderDesktopFrame = () => {
    const desktopDock = SIM_APPS.slice(0, 8);
    return (
      <div
        data-testid="device-frame-desktop"
        className="relative mx-auto w-full max-w-[700px] h-[440px] rounded-2xl bg-slate-900 p-2 shadow-2xl border border-slate-700/80 select-none"
        style={simFontStyle}
      >
        <div className="relative w-full h-full rounded-xl overflow-hidden bg-slate-950 flex flex-col justify-between">
          <div className="absolute inset-0">{renderWallpaperBackdrop()}</div>

          <div
            className={`relative z-20 flex items-center justify-between px-4 py-1 text-[11px] border-b ${textPrimary}`}
            style={{
              backgroundColor: glassBg,
              borderColor: glassBorder,
              backdropFilter: glassBackdrop,
            }}
          >
            <div className="flex items-center gap-4">
              <span className="font-bold">Workspace</span>
              <span className="opacity-85">File</span>
              <span className="opacity-85">Edit</span>
              <span className="opacity-85">View</span>
              <span className="opacity-85">Window</span>
            </div>
            <div className="flex items-center gap-3 tabular-nums">
              <Wifi className="w-3 h-3" />
              <span>Wed 9:41 AM</span>
            </div>
          </div>

          <div className="relative z-10 flex-1 p-5 flex items-center justify-center gap-4">
            <div
              className={`w-[58%] h-[270px] rounded-xl border shadow-xl overflow-hidden flex ${textPrimary}`}
              style={{
                backgroundColor: glassBg,
                borderColor: glassBorder,
                backdropFilter: glassBackdrop,
                transform:
                  motionTriggerCount % 2 === 1
                    ? 'translateY(-3px)'
                    : 'translateY(0)',
                ...transitionStyle,
              }}
            >
              <div className="w-32 border-r border-slate-500/15 p-3 space-y-2 text-[11px]">
                <div className="flex items-center gap-1.5 mb-3">
                  <span className="w-2.5 h-2.5 rounded-full bg-[#FF5F57]" />
                  <span className="w-2.5 h-2.5 rounded-full bg-[#FEBC2E]" />
                  <span className="w-2.5 h-2.5 rounded-full bg-[#28C840]" />
                </div>
                <div className={`text-[10px] font-semibold ${textMuted}`}>
                  Theme Package
                </div>
                <div className="font-medium flex items-center gap-1.5">
                  <Folder className="w-3 h-3" /> manifest.json
                </div>
                <div className={`flex items-center gap-1.5 ${textMuted}`}>
                  <Folder className="w-3 h-3" /> assets/fonts
                </div>
                <div className={`flex items-center gap-1.5 ${textMuted}`}>
                  <Folder className="w-3 h-3" /> assets/icons
                </div>
              </div>

              <div className="flex-1 min-w-0 p-3.5 flex flex-col justify-between">
                <div>
                  <div
                    className="text-xs mb-2.5"
                    style={{ fontWeight: config.font.displayWeight }}
                  >
                    Desktop Theme Companion
                  </div>
                  <div className="space-y-2 text-[11px]">
                    <div className="flex items-center justify-between gap-2 py-1 border-b border-slate-500/10">
                      <span className="truncate">{fontMeta.ttfFilename}</span>
                      <span
                        className={`tabular-nums whitespace-nowrap shrink-0 ${textMuted}`}
                      >
                        Validated
                      </span>
                    </div>
                    <div className="flex items-center justify-between gap-2 py-1 border-b border-slate-500/10">
                      <span className="truncate">{config.surface.packStyle}</span>
                      <span
                        className={`tabular-nums whitespace-nowrap shrink-0 ${textMuted}`}
                      >
                        {config.surface.maskShape}
                      </span>
                    </div>
                    <div className="flex items-center justify-between gap-2 py-1">
                      <span className="truncate">spring-curve</span>
                      <span
                        className={`tabular-nums whitespace-nowrap shrink-0 ${textMuted}`}
                      >
                        {effectiveDuration}ms
                      </span>
                    </div>
                  </div>
                </div>
                <div className={`text-[10px] ${textMuted}`}>
                  Mode: {config.root.operatingMode === 'root' ? 'Authorized Root' : 'Standard'}
                </div>
              </div>
            </div>

            <div
              className={`w-[36%] h-[230px] rounded-xl border shadow-xl p-3.5 flex flex-col justify-between ${textPrimary}`}
              style={{
                backgroundColor: glassBg,
                borderColor: glassBorder,
                backdropFilter: glassBackdrop,
                ...transitionStyle,
              }}
            >
              <div>
                <div className="flex items-center gap-1.5 mb-3">
                  <span className="w-2.5 h-2.5 rounded-full bg-[#FF5F57]" />
                  <span className="w-2.5 h-2.5 rounded-full bg-[#FEBC2E]" />
                  <span className="w-2.5 h-2.5 rounded-full bg-[#28C840]" />
                </div>
                <div
                  className="text-xs mb-1"
                  style={{ fontWeight: config.font.displayWeight }}
                >
                  Desktop Expansion
                </div>
                <p className={`text-[11px] leading-relaxed ${textMuted}`}>
                  Shared visual tokens previewed for desktop companions. Android
                  system modules stay isolated from desktop environments.
                </p>
              </div>
              <div className="flex items-center gap-2 text-[11px] font-medium">
                <Check className="w-3.5 h-3.5 text-emerald-500" />
                <span>Tokens Portable</span>
              </div>
            </div>
          </div>

          <div className="relative z-20 flex justify-center pb-2.5">
            <div
              className="rounded-2xl px-3 py-1.5 border flex items-center gap-2.5"
              style={{
                backgroundColor: glassBg,
                borderColor: glassBorder,
                backdropFilter: glassBackdrop,
              }}
            >
              {desktopDock.map((app, index) => (
                <div
                  key={`ddock-${app.id}`}
                  className="flex flex-col items-center gap-0.5"
                >
                  <div
                    className={`flex items-center justify-center ${
                      config.surface.dockMagnification
                        ? 'hover:-translate-y-1.5 hover:scale-125'
                        : ''
                    }`}
                    style={{
                      ...getIconTileStyle(app, 32),
                      color: getIconGlyphColor(app),
                    }}
                  >
                    {renderIconGlyph(app, 'w-4 h-4')}
                  </div>
                  <span
                    className={`w-1 h-1 rounded-full ${
                      index < 3
                        ? isDark
                          ? 'bg-white/80'
                          : 'bg-slate-700/80'
                        : 'bg-transparent'
                    }`}
                  />
                </div>
              ))}
            </div>
          </div>
        </div>
      </div>
    );
  };

  return (
    <div className="flex flex-col h-full">
      <div className="flex flex-wrap items-center justify-between gap-3 pb-4 border-b border-slate-200">
        <div
          className="inline-flex items-center gap-1 p-1 bg-slate-100 rounded-lg"
          role="group"
          aria-label="Target device form factor"
        >
          <button
            type="button"
            onClick={() => onFormFactorChange('phone')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
              formFactor === 'phone'
                ? 'bg-white text-slate-900 shadow-sm'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <Smartphone className="w-3.5 h-3.5" />
            Phone
          </button>
          <button
            type="button"
            onClick={() => onFormFactorChange('tablet')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
              formFactor === 'tablet'
                ? 'bg-white text-slate-900 shadow-sm'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <Tablet className="w-3.5 h-3.5" />
            Tablet
          </button>
          <button
            type="button"
            onClick={() => onFormFactorChange('desktop')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
              formFactor === 'desktop'
                ? 'bg-white text-slate-900 shadow-sm'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <Monitor className="w-3.5 h-3.5" />
            Desktop
          </button>
        </div>

        <div className="flex items-center gap-2">
          {formFactor === 'phone' && (
            <div
              className="inline-flex items-center gap-1 p-1 bg-slate-100 rounded-lg"
              role="group"
              aria-label="Phone screen mode"
            >
              {(
                [
                  { id: 'home', label: 'Home' },
                  { id: 'control-center', label: 'Control Center' },
                  { id: 'lock-screen', label: 'Lock Screen' },
                ] as const
              ).map((m) => (
                <button
                  key={m.id}
                  type="button"
                  onClick={() => onScreenModeChange(m.id)}
                  className={`px-2.5 py-1.5 text-xs font-medium rounded-md transition-colors whitespace-nowrap shrink-0 cursor-pointer ${
                    screenMode === m.id
                      ? 'bg-white text-slate-900 shadow-sm'
                      : 'text-slate-600 hover:text-slate-900'
                  }`}
                >
                  {m.label}
                </button>
              ))}
            </div>
          )}

          <button
            type="button"
            onClick={onTriggerMotion}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium text-slate-700 bg-white border border-slate-200 rounded-lg hover:bg-slate-50 transition-colors whitespace-nowrap shrink-0 cursor-pointer"
          >
            <Play className="w-3.5 h-3.5 text-[#007AFF]" />
            Test Spring
          </button>
        </div>
      </div>

      <div className="flex-1 flex flex-col items-center justify-center py-6 px-2 min-h-[480px]">
        {formFactor === 'phone' && renderPhoneFrame()}
        {formFactor === 'tablet' && renderTabletFrame()}
        {formFactor === 'desktop' && renderDesktopFrame()}

        <div className="mt-5 flex flex-wrap items-center justify-center gap-2 text-xs text-slate-500 text-center">
          <span className="font-medium text-slate-700">
            Simulated Preview (Not Live Android OS)
          </span>
          <span aria-hidden="true">·</span>
          <span>{config.name}</span>
          <span aria-hidden="true">·</span>
          <span>
            {config.root.operatingMode === 'root'
              ? 'Root Dev Mode'
              : 'Standard Package'}
          </span>
          <span aria-hidden="true">·</span>
          <span>{fontMeta.label}</span>
          <span aria-hidden="true">·</span>
          <span className="tabular-nums">Blur {effectiveBlur}px</span>
          <span aria-hidden="true">·</span>
          <span className="tabular-nums">Spring {effectiveDuration}ms</span>
        </div>
      </div>
    </div>
  );
};
