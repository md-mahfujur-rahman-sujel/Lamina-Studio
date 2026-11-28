# Android Transformation Platform
## Product Master Brief, Feature Plan, Technical Architecture, Roadmap, and Google AI Studio Build Instructions

**Document type:** Project master brief and implementation prompt  
**Version:** 1.0  
**Prepared:** 25 November 2026  
**Primary platform:** Android smartphones  
**Future platforms:** Android tablets, Windows, and Linux desktops

---

## How to use this document

This document is both the product specification and the working instruction pack for building the project.

1. Read Sections 1-10 to understand the product, its boundaries, features, architecture, and roadmap.
2. Follow Section 11 to start the project in Google AI Studio.
3. Copy the complete prompt in Section 12 into Google AI Studio Build mode.
4. Build in phases. Do not ask the coding agent to implement every advanced system modification in one step.
5. Use the follow-up prompts in Section 13 to continue development, test changes, and prevent the project from becoming a collection of non-functional mock screens.

**Recommended starting choice:** In Google AI Studio Build mode, select the native Android app option if it is available in your interface. The intended native stack is Kotlin and Jetpack Compose. If native Android generation is not available in your current session, create a clearly labelled design prototype only; do not mistake a web app for an Android app with system privileges.

---

# 1. Executive summary

## 1.1 Product concept

The Android Transformation Platform is an advanced Android customization application designed to transform the appearance and user experience of Android devices through a cohesive visual system inspired by the design qualities of Apple iOS and macOS.

The product should go significantly beyond a conventional launcher, wallpaper app, or icon pack. It should combine:

- A central theme engine that manages complete visual profiles.
- An optional iOS-inspired launcher and home-screen experience.
- Custom icons, icon packs, wallpapers, fonts, widgets, and visual assets.
- Customizable app-level and launcher-level motion and transitions.
- iOS-inspired control-center, notification, and lock-screen companion interfaces where Android permissions and APIs allow them.
- An advanced, optional root integration layer for compatible system-level customization.
- Device, Android-version, OEM, and root-environment compatibility checks.
- Backups, rollback, diagnostics, and safe restoration.
- A future theme marketplace and shared theme ecosystem.

The long-term ambition is to establish a shared visual customization ecosystem that can expand from Android phones to tablets and desktop platforms.

## 1.2 Product positioning

**Category:** Advanced Android Customization Platform  
**Core differentiator:** A compatibility-aware transformation engine that unifies standard Android personalization and optional root-powered modifications.  
**Design direction:** Original product identity informed by iOS and macOS aesthetics.  
**Primary user:** Android users who want a polished, deeply customizable, Apple-inspired experience.  
**Secondary user:** Advanced users with rooted devices who want supported system-level visual modifications.

This product is not an operating-system replacement, an exploit, or a tool that can universally defeat manufacturer restrictions. It is a modular customization platform that uses supported Android capabilities and explicitly authorized root access where appropriate.

## 1.3 Product principles

1. **Visual quality first:** Every screen, theme, icon, animation, and component should feel cohesive and carefully designed.
2. **Modular customization:** Users can apply a complete theme or individual components independently.
3. **Compatibility before application:** The app checks whether an operation is supported before offering to apply it.
4. **Root is optional:** The standard experience remains useful without root.
5. **Safety is part of the product:** Preserve originals, validate packages, explain permissions, and provide recovery paths.
6. **Honest capability reporting:** Never display a feature as working when it is only a visual mockup or unavailable on the current device.
7. **Extensible architecture:** Keep the theme engine, launcher, compatibility engine, and root engine separate.
8. **Original identity:** Use Apple's design language as inspiration, not Apple's protected branding, assets, or exact proprietary interface artwork.

---

# 2. Technical reality and platform boundaries

## 2.1 No universal bypass exists

Android devices differ in Android release, system framework, OEM interface, security patch, bootloader state, verified-boot configuration, SELinux policy, system resource structure, and root environment.

Root access does not automatically make every feature possible. A modification that works on one device may fail or behave differently on another. Some OEM restrictions cannot be overcome safely or reliably. Some features are intentionally restricted by Android for security and privacy reasons.

The product must therefore use a **capability-based architecture**, not a promise that every device can be completely customized.

## 2.2 Two operating modes

### Standard mode - no root required

Designed for ordinary Android devices. It can provide features such as:

- An optional custom launcher and home-screen experience.
- Launcher-visible icon replacement where the launcher supports it.
- Wallpapers and live wallpapers.
- Widgets and custom widget layouts.
- Theme profiles and visual presets inside the app and launcher.
- App-level visual effects and transitions.
- A custom control-center-style companion interface, subject to permissions and platform limits.
- Device capability information and customization guidance.

Standard mode must clearly explain that a launcher icon change does not change an icon embedded inside another app or Android's System UI.

### Advanced mode - authorized root access

Designed for compatible devices whose owners have already configured a supported root environment and explicitly grant the app permission.

Possible capabilities, subject to per-device validation:

- Resource overlay management, including RRO where applicable.
- Supported system font/resource modifications.
- Supported boot-animation customization.
- Selected system visual-resource modifications.
- Supported framework animation settings or modifications.
- Device-specific adapters and modules.
- Backup, disable, removal, and rollback of supported modifications.

The app must not silently obtain root, exploit vulnerabilities, bypass authentication, disable security controls, or execute downloaded scripts without validation and user approval.

## 2.3 Important distinctions

- A custom control-center-style screen is not automatically a replacement for Android's real Quick Settings panel.
- A custom notification display is not automatically a replacement for the system notification shade.
- A launcher icon pack does not replace all icons inside system apps or third-party applications.
- A launcher animation does not change every Android framework animation.
- A custom lock-screen interface must not replace or weaken secure device authentication.
- A font preview in the app does not prove that the system font has been changed.
- A root permission grant does not prove that a particular system modification is compatible.

Every feature must distinguish between **implemented**, **partially supported**, **requires permission**, **requires root**, **device-specific**, **planned**, and **unavailable**.

---

# 3. Product feature architecture

The product is organized into twelve major modules. Priorities:

- **P0:** Essential foundation or initial release requirement.
- **P1:** Important early enhancement.
- **P2:** Advanced enhancement after the foundation is stable.
- **P3:** Long-term or ecosystem feature.

## Module 1 - Theme Engine

**Purpose:** The central system for creating, previewing, applying, saving, importing, and restoring visual configurations.

| Feature | Description | Priority |
|---|---|---:|
| Theme library | Browse installed and available themes | P0 |
| Theme preview | Preview before applying | P0 |
| Component-based application | Apply icons, fonts, wallpapers, widgets, and other supported components separately | P0 |
| One-tap theme application | Apply all compatible components in a theme | P0 |
| Theme profiles | Save multiple visual configurations | P0 |
| Theme switching | Switch between saved profiles | P0 |
| Theme backup | Export theme settings and included assets | P1 |
| Theme restoration | Restore a prior profile or original configuration | P0 |
| Custom theme builder | Assemble a theme from individual components | P1 |
| Theme import/export | Share theme packages | P1 |
| Theme scheduling | Switch profiles by schedule or supported conditions | P2 |
| Theme update manager | Detect updates to installed packages | P2 |

A theme is a package of metadata, assets, layout data, compatibility rules, and optionally separately verified modification packages. It is not merely a wallpaper or launcher configuration.

**Illustrative example - Cupertino Midnight:**

- Dark wallpaper set.
- Consistent icon pack.
- Typography profile.
- Launcher layout and dock settings.
- Widget styles.
- Supported animation preset.
- Optional compatible overlays or root modules.

The theme engine applies only components that pass compatibility checks. Unsupported components should be skipped with a clear explanation, not silently ignored.

## Module 2 - Launcher and Home Screen

**Purpose:** Deliver the first major part of the iOS-inspired experience without requiring root.

| Feature | Description | Priority |
|---|---|---:|
| Optional custom launcher | Separate launcher activity that users can choose as their Home app | P0 |
| iOS-inspired home screen | Clean grid-based app layout | P0 |
| App grid | Adjustable rows, columns, spacing, and icon sizes | P0 |
| Dock | Floating bottom app dock | P0 |
| Dock blur/translucency | Supported visual treatment | P1 |
| App library | Searchable and categorized app drawer | P0 |
| App folders | Configurable folder appearance and layout | P0 |
| Launcher icon packs | Replace launcher-visible app icons | P0 |
| Icon shape and size | Adjustable icon geometry and dimensions | P1 |
| Icon labels | Configure labels, typography, and visibility | P1 |
| Widgets | Clock, calendar, weather, battery, and other widgets | P0 |
| Widget customization | Configure supported widget dimensions and appearance | P1 |
| Gestures | Configurable launcher gestures | P1 |
| App search | Fast app and content search | P1 |
| Page transitions | Launcher page motion presets | P1 |
| Parallax/depth effects | Supported wallpaper motion | P2 |

The launcher is a distinct component. The main customization app must not assume that it is already the default Home app. Provide a clear setup flow for users who choose to enable the launcher.

## Module 3 - System UI Transformation

**Purpose:** Offer a coherent system-wide visual experience where Android and OEM restrictions permit it.

| Feature | Description | Method / limitation |
|---|---|---|
| Status bar appearance | Supported colors and appearance options | OEM/API/root dependent |
| Status bar icons | Compatible icon/resource changes | Overlay/root/device dependent |
| Navigation bar | Appearance and supported controls | Android/OEM dependent |
| Quick Settings companion | iOS-inspired control-panel interface | Custom interface; not automatically system replacement |
| Notification presentation | Custom companion or supported notification presentation | Notification access and platform limits |
| Recent-apps appearance | Launcher or visual companion concepts | Deep system replacement generally restricted |
| Volume panel | Custom visual companion where supported | System controls remain protected |
| Brightness controls | Use supported brightness APIs and permissions | API and permission dependent |
| Power menu appearance | Explore only supported device-specific options | OEM/root dependent |
| System dialogs | Supported resource/theme appearance | Overlay/root/API dependent |

Do not claim that drawing a visually similar panel replaces the actual System UI component. Explain the exact capability delivered on each device.

## Module 4 - Font and Typography Engine

**Purpose:** Provide controlled font discovery, preview, installation, and restoration.

| Feature | Description | Priority |
|---|---|---:|
| Font library | Browse available fonts | P0 |
| Font preview | Preview text before applying | P0 |
| TTF/OTF import | Import user-provided font files | P0 |
| Font profiles | Save font combinations and settings | P1 |
| System font replacement | Supported system resource/font changes | P1 |
| Font weight options | Configure supported weights | P1 |
| Component typography | Configure fonts in app/launcher components | P1 |
| Font restoration | Restore original font resources/configuration | P0 |
| Font validation | Check file format, metadata, and basic integrity | P0 |

A font preview inside the app is not proof of system-wide application. System-level font changes require device-specific verification and backup.

## Module 5 - Icon and Asset Engine

**Purpose:** Manage icons and shared visual assets beyond a simple icon-pack browser.

| Feature | Description | Priority |
|---|---|---:|
| Icon packs | Install and manage launcher icon packs | P0 |
| Individual icon mapping | Assign icons to individual apps | P0 |
| Automatic app matching | Match installed packages to icon metadata | P0 |
| Missing icon report | Identify apps without mapped icons | P1 |
| Adaptive icon support | Handle Android adaptive icon formats | P1 |
| Icon masking | Apply consistent launcher icon shapes | P1 |
| Folder icons | Customize launcher folder visuals | P1 |
| Notification icon modification | Only where system support permits | P2 |
| System resource icons | Supported resource changes only | P2 |
| Asset library | Organize reusable images, icons, fonts, and sounds | P1 |
| Boot visual assets | Manage supported boot animation/logo packages | P2 |

Distinguish launcher icons, app-internal icons, notification icons, and System UI icons. They are separate modification targets.

## Module 6 - Animation and Motion Engine

**Purpose:** Make motion quality a major product differentiator.

### Animation categories

- App opening and closing transitions.
- App switching and recents transitions where supported.
- Home-screen page scrolling.
- Folder opening and closing.
- Dock interaction and magnification simulation.
- Notification presentation in custom companion interfaces.
- Lock-screen clock/widget transitions where supported.
- Control-center expansion and collapse.
- Charging visualizations.
- Boot animations where compatible.

### Advanced controls

- Duration and speed.
- Easing/transition curve presets.
- Spring intensity.
- Scale, fade, and translation amounts.
- Blur intensity where supported.
- Motion sensitivity.
- Reduced-motion profile.
- Battery/performance mode.

Maintain two distinct implementation categories:

1. **App and launcher animations:** Implemented within the app or launcher.
2. **Android framework/system animations:** Device-specific settings, overlays, or root modifications where verified.

Do not label category 1 as system-wide animation replacement.

## Module 7 - Lock Screen and Always-On Display

| Feature | Description | Priority |
|---|---|---:|
| Lock-screen companion/appearance | Custom presentation where permitted | P1 |
| Clock styles | Multiple visual clock layouts | P1 |
| Clock typography | Font, weight, and spacing | P1 |
| Lock-screen widgets | Information widgets where supported | P1 |
| Lock-screen wallpaper | Separate wallpaper configuration | P0 |
| Notification appearance | Supported display options | P1 |
| Always-on display | OEM-supported customization | P2 |
| Charging animation | Custom charging visuals where permitted | P2 |
| Fingerprint visuals | Only supported OEM integration | P3 |
| Depth and blur effects | Supported visual effects | P2 |

The app must never bypass, replace, or weaken Android's secure PIN, pattern, password, or biometric authentication.

## Module 8 - Control Center and Quick Settings Companion

**Purpose:** Provide an iOS-inspired, customizable control surface.

### Candidate controls

- Wi-Fi and Bluetooth shortcuts.
- Airplane mode shortcut.
- Flashlight.
- Brightness control.
- Volume control.
- Screen rotation shortcut.
- Dark mode shortcut.
- Battery saver shortcut.
- Screen recording shortcut.
- Do Not Disturb shortcut.
- App shortcuts.

### Visual and layout customization

- Tile layout and grouping.
- Tile size and spacing.
- Custom colors and opacity.
- Translucent background.
- Gesture activation.
- Panel position and dimensions.
- Custom shortcuts.

Some toggles require protected permissions, user confirmation, privileged APIs, or OEM support. Do not simulate a successful toggle when the OS denies the operation.

## Module 9 - Wallpaper and Visual Effects Engine

| Feature | Description | Priority |
|---|---|---:|
| Static wallpaper library | High-resolution backgrounds | P0 |
| Live wallpapers | Animated backgrounds | P1 |
| Dynamic wallpapers | Time/condition-based variants | P2 |
| Depth effects | Supported parallax/depth effects | P2 |
| Gradient generator | Create custom gradients | P1 |
| Blur controls | Supported surface/background blur | P1 |
| Color extraction | Derive matching theme colors | P1 |
| Scheduled wallpaper changes | Rotate wallpapers on schedule | P1 |
| Separate home/lock wallpapers | Independent wallpaper assignment | P0 |
| User image import | Use local images | P0 |

## Module 10 - Root and System Modification Engine

**Purpose:** Safely manage optional, explicitly authorized, device-compatible system modifications.

### Candidate capabilities

| Feature | Description | Priority |
|---|---|---:|
| Root detection | Detect whether a supported root interface is available | P0 |
| Root manager identification | Identify supported manager/environment where possible | P1 |
| Explicit permission flow | Request authorization for a specific operation | P0 |
| Device compatibility scan | Check build, version, and target support | P0 |
| RRO/overlay management | Manage compatible resource overlays | P1 |
| Font modifications | Apply supported system font changes | P1 |
| System visual resources | Modify supported resources | P1 |
| Boot animation | Install compatible boot animation package | P2 |
| Framework animation settings | Change only verified supported settings | P2 |
| OEM adapters | Device-specific modification implementations | P2 |
| Modification rollback | Restore previous state | P0 |
| Module management | Enable, disable, and remove supported modules | P1 |
| Operation logs | Record commands, results, errors, and timestamps | P1 |

### Root environment strategy

Investigate compatibility with these ecosystems independently:

- Magisk.
- KernelSU.
- APatch.

Do not assume identical APIs, module formats, permissions, or behavior. Use a separate adapter interface for each supported root environment. Start with detection and a harmless permission/identity check; do not begin with system writes.

### Safety requirements

- Root access is opt-in and never silently acquired.
- No exploit-based rooting or vulnerability abuse.
- No disabling verified boot, SELinux, or other security controls as a shortcut.
- Never run arbitrary downloaded theme scripts.
- Verify package signatures, hashes, source, compatibility, and permissions.
- Back up the relevant original resources before modification.
- Apply only allowlisted, understood operations.
- Require a clear confirmation explaining the effect and risk.
- Log operations and results.
- Provide disable/remove/rollback instructions.
- If compatibility is unknown, block the modification or mark it unavailable.

## Module 11 - Device Compatibility and OEM Adapter System

**Purpose:** Establish device-specific capability detection and a reliable compatibility layer.

### Initial ecosystems to investigate

- Google Pixel / AOSP-oriented Android.
- Samsung One UI.
- Xiaomi HyperOS.
- OnePlus OxygenOS.
- Oppo ColorOS.
- Vivo Funtouch OS.
- Realme UI.
- Motorola Android variants.
- Other Android implementations.

### Compatibility report

Display:

- Manufacturer and device model.
- Android version and API level.
- Build fingerprint/build identifier where appropriate.
- Security patch date where available.
- Root availability and detected root interface.
- Feature-by-feature support status.
- Required permissions or user actions.
- Known limitations and rollback readiness.

Use these statuses:

- Supported and tested.
- Supported but not tested on this exact build.
- Partial support.
- Requires permission.
- Requires root.
- Device-specific.
- Unknown - not verified.
- Unsupported.

Never infer support merely because a device is rooted. The compatibility engine must evaluate each modification independently.

## Module 12 - Theme Marketplace and Ecosystem

**Purpose:** Turn the application into a theme platform rather than a standalone utility.

| Feature | Description | Priority |
|---|---|---:|
| Theme marketplace | Browse downloadable themes | P3 |
| Categories | iOS-inspired, macOS-inspired, minimal, dark, etc. | P3 |
| Ratings and reviews | User feedback | P3 |
| Creator profiles | Theme designer pages | P3 |
| Free themes | Community packages | P3 |
| Premium themes | Optional paid packages | P3 |
| Theme updates | Notify about package updates | P3 |
| Creator uploads | Submit theme packages | P3 |
| Compatibility tags | Declare device/build support | P3 |
| Theme verification | Validate assets and modifications | P3 |
| Collections | Curated theme collections | P3 |
| Community sharing | Share visual configurations | P3 |

Marketplace downloads must pass package validation and compatibility checks. Premium or community distribution must not bypass security review.

---

# 4. Supporting application features

These capabilities support the main modules and should be added as the product matures.

| Feature | Purpose |
|---|---|
| Global search | Find themes, settings, assets, and installed components |
| Favorites | Save preferred themes and components |
| Recently applied | Track recent profile changes |
| Theme comparison | Compare two theme configurations |
| Automatic backup | Preserve important configurations |
| Restore Center | Recover prior configurations or supported original resources |
| Update manager | Update the app, themes, and supported modules |
| Storage manager | Review and remove downloaded assets |
| Permission manager | Explain requested permissions and their use |
| Diagnostics | Identify errors and failed operations |
| Offline mode | Use downloaded themes without network access |
| Multi-profile support | Maintain separate appearance profiles |
| Accessibility | Contrast, scaling, labels, and reduced motion |
| Battery/performance profiles | Limit expensive effects on lower-powered devices |
| Change history | Review and reverse supported changes |

---

# 5. Application navigation and screen map

## 5.1 Primary navigation

Use a compact, elegant navigation system. Recommended primary sections:

1. **Home:** Device summary, active theme, quick actions, and recent changes.
2. **Explore:** Featured themes, categories, collections, and search.
3. **Themes:** Installed themes, saved profiles, imports, and theme builder.
4. **Customize:** Icons, fonts, wallpapers, widgets, launcher, and animations.
5. **System:** Device compatibility, System UI options, and Root Studio.
6. **Settings:** Appearance, permissions, storage, backup, diagnostics, and about.

On smaller devices, adapt the navigation to bottom navigation or a compact navigation rail. Avoid crowding the screen with too many permanent tabs.

## 5.2 Required screens

| Screen | Main content and purpose |
|---|---|
| Welcome / onboarding | Product introduction, scope, safety, and setup choices |
| Home dashboard | Current theme, device summary, quick actions, recent activity |
| Theme explorer | Featured, popular, categorized, and searchable themes |
| Theme details | Preview, included components, compatibility, apply, favorite |
| Theme builder | Combine individual components into a custom theme |
| Customization studio | Central access to all customization tools |
| Launcher studio | Layout, dock, grid, folders, gestures, widgets |
| Icon studio | Icon packs, individual mapping, missing icons |
| Typography studio | Font library, preview, import, supported application |
| Wallpaper studio | Wallpaper library, preview, home/lock assignment |
| Widget studio | Widget catalog and supported configuration |
| Animation studio | Motion presets and granular supported controls |
| System studio | System UI companion features and supported overlays |
| Control center studio | Panel preview, layout, shortcuts, permission status |
| Lock-screen studio | Supported appearance settings and preview |
| Root studio | Root status, permission, adapters, modifications, logs |
| Device compatibility | Device information and feature-by-feature support |
| Backup and restore | Saved backups, restoration, change history |
| Diagnostics | Errors, support reports, and safe troubleshooting |
| Settings | Preferences, privacy, permissions, storage, updates, about |

## 5.3 Home dashboard content

The home dashboard should answer five questions immediately:

- What theme is currently active?
- What device is this app running on?
- Which capabilities are available?
- What can the user customize next?
- Can the user safely restore a previous configuration?

Recommended dashboard sections:

- Device card.
- Active theme card with large preview.
- Quick actions for icons, fonts, wallpapers, and animations.
- Compatibility summary.
- Root status card, if relevant.
- Recently applied themes.
- Backup/restore shortcut.

Do not show a fake percentage such as "100% system compatibility." Show real capability statuses.

---

# 6. Design system and visual direction

## 6.1 Visual identity

The app should feel like a premium design tool with an Apple-inspired visual language, while retaining an original identity.

Use:

- Spacious layouts and carefully controlled spacing.
- Strong typography hierarchy.
- Rounded but restrained surfaces.
- Subtle translucency and layered surfaces where performance permits.
- Refined light and dark appearances.
- Consistent icon geometry.
- Calm, purposeful motion.
- Clear empty, loading, error, unavailable, and success states.
- High-quality previews and realistic sample content.

Avoid:

- Generic utility-app appearance.
- Excessive gradients and glow effects.
- Unnecessary glassmorphism on every surface.
- Inconsistent corner radii and icon styles.
- Overloaded dashboards.
- Fake toggles that appear to control the OS.
- Exact copying of Apple branding, logos, proprietary assets, or protected interface artwork.

## 6.2 Design tokens

Create a centralized design system rather than styling each screen independently.

Define tokens for:

- Primary, secondary, background, surface, elevated surface, border, and semantic colors.
- Light and dark palettes.
- Typography scale, weights, and line heights.
- Spacing scale.
- Corner radii.
- Elevation/shadows.
- Icon sizes.
- Button sizes and states.
- Motion durations and easing presets.
- Accessibility contrast and text scaling.

## 6.3 Theme previews

A theme card should show:

- Theme name and creator/source.
- Large representative preview.
- Short description.
- Number/types of included components.
- Compatibility status.
- Favorite action.

A theme details page should show each component separately. Users must be able to see what will change before applying it.

---

# 7. Technical architecture

## 7.1 Recommended native stack

| Layer | Recommended technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose |
| Architecture | Modular Clean Architecture + MVVM |
| Dependency injection | Hilt |
| Local database | Room |
| Settings/preferences | DataStore |
| Background work | WorkManager |
| Async operations | Kotlin Coroutines and Flow |
| Theme format | Versioned JSON manifest plus packaged assets |
| System resource overlays | RRO where applicable and supported |
| Root integration | Adapter interfaces for supported root environments |
| Networking | Retrofit/OkHttp or suitable maintained client |
| Future backend | Spring Boot or another maintainable API stack |
| Future database | PostgreSQL |
| Future asset storage | Object storage/CDN |
| Source control | Git and GitHub |

Do not add a backend, login, marketplace, analytics, or Gemini API requirement to the initial app unless there is a clear product need. Begin local-first.

## 7.2 Suggested module boundaries

A possible modular structure:

```text
app/
core/
  core-ui/
  core-designsystem/
  core-model/
  core-data/
  core-database/
  core-permissions/
  core-deviceinfo/
features/
  home/
  onboarding/
  explorer/
  themes/
  customization/
  launcher/
  icons/
  typography/
  wallpapers/
  widgets/
  animations/
  systemstudio/
  rootstudio/
  compatibility/
  backuprestore/
  diagnostics/
  settings/
data/
  theme-repository/
  device-repository/
  compatibility-rules/
platform/
  android-api/
  overlays/
  root-bridge/
  oem-adapters/
```

The AI coding agent may start with fewer Gradle modules if a full multi-module setup is too large for the first build. However, package boundaries and interfaces should still keep these responsibilities separate. Refactor into Gradle modules only when the app compiles and the boundaries are understood.

## 7.3 Core architecture components

### Theme Manager

- Reads and validates theme manifests.
- Stores theme metadata and component references.
- Resolves component compatibility.
- Creates an application plan before changes are made.
- Tracks applied components and application results.
- Supports rollback through saved state.

### Device Compatibility Engine

- Collects device and OS information available through public APIs.
- Identifies manufacturer, model, Android release, API level, and build data.
- Evaluates each feature against explicit compatibility rules.
- Returns a support status, explanation, and required permissions.
- Never treats unknown as supported.

### Root Bridge

- Provides an abstract interface to supported root environments.
- Performs only harmless detection and authorized checks at first.
- Requests permission per operation where supported.
- Uses allowlisted operations and well-defined arguments.
- Captures output, exit status, and logs.
- Does not accept arbitrary code from theme packages.

### Backup and Recovery Engine

- Stores original configuration before a supported modification.
- Records package version, device build, operation, and timestamp.
- Verifies backup integrity.
- Offers rollback only when it can verify the target state.
- Gives clear manual recovery instructions where automatic recovery is not possible.

### Theme Repository

- Provides a local repository initially.
- Supports importing local theme packages.
- Can later be extended to a remote catalogue/marketplace.

## 7.4 Theme package layout

Example package structure:

```text
Cupertino-Midnight/
  manifest.json
  assets/
    wallpapers/
    icons/
    fonts/
    sounds/
    previews/
  launcher/
    layout.json
    widgets.json
  system/
    overlays/
    animations/
  root/
    modules/
  compatibility/
    devices.json
```

The presence of a `root/` directory does not authorize automatic execution. Root modifications must be separately signed, verified, reviewed, compatible, and explicitly approved by the user.

## 7.5 Example theme manifest

The following is illustrative and should be validated against a versioned schema before implementation:

```json
{
  "schemaVersion": 1,
  "id": "com.example.cupertino.midnight",
  "name": "Cupertino Midnight",
  "version": "1.0.0",
  "description": "A dark Apple-inspired visual theme.",
  "author": "Example Creator",
  "components": {
    "wallpapers": ["assets/wallpapers/home.webp"],
    "iconPack": "assets/icons/",
    "fonts": ["assets/fonts/Example-Regular.ttf"],
    "launcher": "launcher/layout.json",
    "widgets": "launcher/widgets.json",
    "animations": "system/animations/"
  },
  "requirements": {
    "rootRequired": false,
    "minimumAndroidApi": 26
  },
  "compatibility": {
    "manufacturers": ["generic"],
    "verifiedBuilds": []
  }
}
```

Never trust compatibility declarations supplied by a package without checking them against local compatibility rules and package validation.

---

# 8. Security, privacy, and reliability requirements

## 8.1 Security

- Request the minimum Android permissions needed for a feature.
- Explain why each sensitive permission is required.
- Use explicit user consent for notification access, accessibility, overlay, and root capabilities where relevant.
- Never collect passwords, PINs, patterns, biometric data, or authentication secrets.
- Never bypass secure lock-screen authentication.
- Do not disable Android security controls as a general compatibility workaround.
- Do not silently install packages or system modifications.
- Do not execute arbitrary shell scripts received from the network.
- Validate imported files and theme packages.
- Keep API keys and server secrets out of client-side source code.

## 8.2 Privacy

- Prefer local storage for theme settings and personal configurations.
- Do not upload installed-app inventories or detailed device fingerprints unless essential and explicitly disclosed.
- Avoid analytics in the initial MVP.
- Provide a way to delete locally stored themes, logs, and backups.
- Clearly state what diagnostic information is collected if a user exports a support report.

## 8.3 Reliability

- Preserve the original configuration before system modifications.
- Use staged operations and verify each operation's result.
- Make operations idempotent where practical.
- Handle interruption, reboot, low storage, and permission denial.
- Keep logs that help the user diagnose failures.
- Provide recovery instructions before an advanced operation begins.
- Never state an operation succeeded until the operation has actually been verified.

---

# 9. Development roadmap

Build in phases. Each phase should compile, be tested, and have a clear acceptance condition before the next phase begins.

## Phase 1 - Project foundation

**Goal:** Create a stable native Android application shell.

Tasks:

- Create Kotlin and Jetpack Compose project.
- Establish package naming and project structure.
- Create theme tokens and light/dark design system.
- Build navigation shell.
- Create onboarding and home dashboard.
- Add device information display using actual public Android APIs.
- Create local theme data models and sample theme catalogue.
- Add local persistence.
- Add loading, empty, error, and unavailable states.

Acceptance criteria:

- App builds and runs.
- Navigation works.
- Theme cards display realistic sample data.
- Theme details open.
- Light/dark theme switching works.
- Sample theme selection persists locally.
- No fake root or system modification success is shown.

## Phase 2 - Theme system and visual customization

Tasks:

- Theme manifest parsing and schema validation.
- Theme preview and details.
- Favorites and search/filtering.
- Theme profile persistence.
- Wallpaper import and assignment where supported.
- Font import and in-app preview.
- Icon pack browsing and launcher mapping model.
- Theme backup/export for local configuration.

Acceptance criteria:

- Invalid manifests are rejected with useful errors.
- Theme components can be previewed separately.
- Local settings survive app restart.
- A theme can be applied to the app's own visual configuration and any implemented launcher component.

## Phase 3 - Launcher

Tasks:

- Implement a separate launcher activity.
- Register the appropriate Home intent so the user can choose it.
- Build app grid, dock, folders, app drawer, search, and supported widgets.
- Add icon mapping and launcher layout persistence.
- Add gesture and transition settings.

Acceptance criteria:

- Launcher can be selected as the Home app by the user.
- Returning to the original launcher remains possible.
- Launcher settings persist.
- App icons and layouts behave reliably across orientation and screen sizes.

## Phase 4 - Motion and companion interfaces

Tasks:

- Add app/launcher animation presets.
- Add motion controls and reduced-motion support.
- Build control-center-style companion interface.
- Add only those controls that can be connected to supported APIs.
- Build notification presentation only with appropriate permission and clear disclosure.
- Add supported lock-screen companion features without interfering with authentication.

Acceptance criteria:

- Every interactive control either performs its stated action or clearly reports why it is unavailable.
- Reduced-motion settings are respected.
- Performance is acceptable on representative lower- and mid-range devices.

## Phase 5 - Root integration foundation

Tasks:

- Add root detection abstraction.
- Add supported root-environment adapters.
- Implement harmless detection and authorization checks first.
- Add operation allowlist and result logging.
- Define signed modification package metadata.
- Build backup and recovery abstractions.
- Do not add broad system writes until device-specific tests exist.

Acceptance criteria:

- Root status is accurately reported.
- Denied permission is handled safely.
- No modification runs without explicit authorization.
- Unknown compatibility blocks the operation.
- The app records operation results accurately.

## Phase 6 - First supported system modifications and OEM adapters

Tasks:

- Select one test device/build for initial support.
- Investigate supported RRO/overlay flows.
- Implement one low-risk, reversible modification at a time.
- Add device/build-specific compatibility rules.
- Add original-resource backups and restoration tests.
- Expand to additional OEM adapters only after repeatable testing.

Acceptance criteria:

- Each advertised modification is tested on declared device/build combinations.
- Rollback is tested, not merely described.
- Unsupported builds are blocked.
- Android OTA updates trigger a revalidation warning.

## Phase 7 - Theme ecosystem

Tasks:

- Remote theme catalogue.
- Creator profiles and uploads.
- Compatibility metadata and verification pipeline.
- Theme updates and reporting.
- Optional authentication and marketplace services.
- Optional premium themes after legal, security, and policy review.

Acceptance criteria:

- Downloaded packages are validated before use.
- Signed packages have verifiable authorship/integrity.
- Compatibility is visible before installation.
- Root modification packages receive separate review and consent.

## Phase 8 - Platform expansion

Tasks:

- Android tablet layouts and large-screen UX.
- Define shared theme metadata and asset formats.
- Windows customization companion/client.
- Linux desktop environment integrations.
- Platform-specific components and compatibility adapters.

Acceptance criteria:

- Shared theme identity and metadata can be reused.
- Platform-specific components are separated.
- No assumption is made that Android system modifications transfer to desktop operating systems.

---

# 10. MVP scope and feature priorities

The first release must be useful, polished, and honest. Do not attempt all 12 modules at full system level in the first build.

## 10.1 Recommended MVP

### Must work in the first product foundation

- Native Android app shell in Kotlin/Compose.
- Onboarding and main navigation.
- Device information screen.
- Theme explorer with sample themes.
- Theme detail and preview.
- Search and filters.
- Favorites.
- Local theme profile storage.
- Theme component catalogue.
- Light and dark modes.
- Customization dashboard.
- Font file import and preview (without claiming system-wide application unless implemented).
- Wallpaper import and preview.
- Backup/export of local settings.
- Compatibility screen with honest `Unknown` status where no verified rule exists.
- Root Studio dashboard with accurate root detection status or `Not implemented` status.

### Early enhancement after the foundation

- Optional custom launcher.
- Launcher icon packs and individual icon mapping.
- Launcher widgets and dock.
- App/launcher animation presets.
- Root adapter interfaces.
- Harmless root detection and permission flow.
- Device-specific compatibility rules.

### Later advanced capabilities

- RRO and overlays.
- Supported system font/resource changes.
- Boot animation modifications.
- Framework-level animation modifications.
- OEM-specific modules.
- Marketplace and premium theme distribution.
- Tablet and desktop clients.

## 10.2 Definition of first-release success

The first major release is successful when:

- The app installs and runs on the target Android test device.
- The interface is polished, responsive, and consistent.
- Device information is retrieved from actual APIs.
- Theme browsing, preview, selection, favorites, and local persistence work.
- Theme packages are validated.
- The launcher, if included, is a separate selectable Home app.
- Unsupported features are clearly labelled.
- Root functionality is not falsely simulated.
- Backups and restoration work for the data the app actually manages.
- The app can recover from ordinary errors and permission denial.

---

# 11. Google AI Studio instructions

## 11.1 Start the project

1. Open Google AI Studio.
2. Switch to **Build mode**.
3. Start a new project.
4. If the platform picker offers **Android / Native Android**, choose it.
5. Use **Kotlin + Jetpack Compose** as the target stack.
6. Paste the master prompt in Section 12.
7. Let the agent create the initial project and inspect the generated code and preview.
8. Ask for one phase at a time. Do not ask it to implement all root modifications in the initial generation.

Google's current Build documentation describes both web apps and native Android apps. Web apps use a web frontend (React by default) and can have a server-side runtime; native Android app generation is described as Kotlin and Jetpack Compose. Select the native Android route for this product when available.

## 11.2 If native Android is not available in the current session

- You may generate a visual web prototype for design exploration only.
- Clearly label it as a prototype.
- Do not build root or Android system modification behavior in a web app.
- Preserve the product brief, theme data model, design system, and screen map.
- Move the implementation into a native Kotlin/Compose project before relying on Android platform APIs.

## 11.3 Development workflow

After the first generation:

1. Inspect the Code view and identify the app entry point, navigation, dependencies, and generated package structure.
2. Run the generated project and resolve build errors before adding more modules.
3. Ask the agent to summarize which screens and features are genuinely implemented and which are placeholders.
4. Implement one feature group at a time.
5. Rebuild and test after every meaningful change.
6. Keep a GitHub repository or regular source-code backups.
7. Export/download the project and open it in Android Studio when local debugging, Gradle configuration, device APIs, ADB, or advanced Android work is needed.
8. Test on an emulator and at least one physical Android device before declaring device compatibility.

## 11.4 Rules for working with the coding agent

- Ask it to inspect the existing project before changing files.
- Ask for targeted changes, not unnecessary rewrites.
- Require a concise summary of modified files and behavior.
- Require build/test results where the environment supports them.
- Do not accept placeholder buttons that claim to have changed the operating system.
- Do not accept hardcoded device support claims.
- Keep sample data labelled as sample data.
- Keep system modification interfaces separated from UI code.
- Preserve existing working behavior when adding features.
- If a feature needs a permission or privileged API, implement the real permission flow or mark it unavailable.

---

# 12. Master prompt for Google AI Studio

**Copy everything inside the prompt block and paste it into Google AI Studio Build mode. Select the native Android app option if available.**

```text
PROJECT NAME: Android Transformation Platform

ROLE
Act as a senior Android product architect, Kotlin engineer, Jetpack Compose specialist, interaction designer, and security-conscious Android platform developer. Build a high-quality native Android application foundation based on the product brief below. Do not reduce the product to a simple launcher, wallpaper app, or icon pack.

IMPORTANT PLATFORM INSTRUCTION
Target a native Android application using Kotlin and Jetpack Compose. If the current Build session supports native Android generation, use that target. Do not create a web app unless native Android generation is unavailable, and if a web prototype is created, clearly identify it as a prototype rather than a native Android system customization app.

PRODUCT VISION
Build an advanced Android customization platform that transforms the appearance and user experience of Android devices using an original, premium visual design inspired by Apple iOS and macOS.

The platform combines a central theme engine, optional custom launcher, icons, fonts, wallpapers, widgets, animations, system customization companions, device compatibility detection, and an optional advanced root-powered modification layer for supported devices.

The long-term plan is to extend the theme ecosystem to Android tablets, Windows, and Linux desktops. Do not implement those desktop clients in the initial Android build, but keep the theme model and architecture extensible.

PRODUCT POSITIONING
This is a modular Android customization platform, not merely a launcher. The standard experience must be useful without root. Advanced system modifications must be optional, explicitly authorized, device-specific, and reversible where technically possible.

CRITICAL TECHNICAL REALITY
Do not claim that the app can bypass every Android or OEM restriction. Android capabilities vary by device, manufacturer, operating-system version, build, security patch, bootloader state, and root environment. Root does not guarantee universal modification access.

Clearly distinguish:
- Features implemented inside this app.
- Features implemented inside an optional launcher.
- Features requiring Android permissions or user action.
- Features requiring root.
- Features requiring an OEM-specific adapter.
- Features that are planned, partially supported, unknown, or unavailable.

Never fake successful system modifications. Never silently obtain root. Never bypass secure authentication. Never exploit vulnerabilities or disable Android security controls as a shortcut. Never execute arbitrary scripts from downloaded themes. Do not weaken lock-screen security.

DESIGN DIRECTION
Create a premium, restrained, modern interface inspired by the design qualities of iOS and macOS, with an original product identity.

Use:
- High-quality typography and hierarchy.
- Spacious, balanced layouts.
- Carefully designed rounded surfaces.
- Subtle translucency and layered surfaces where appropriate.
- Polished light and dark themes.
- Consistent iconography and spacing.
- Refined motion and clear feedback.
- Accessible contrast and text scaling.

Avoid:
- Generic Android utility templates.
- Excessive gradients, glows, or glass effects.
- Overcrowded dashboards.
- Randomly inconsistent corner radii or icons.
- Apple's logos, trademarks, proprietary artwork, or exact copied interface assets.

Create centralized design tokens for colors, typography, spacing, corner radii, surfaces, elevation, icon sizes, and animation presets.

PRIMARY NAVIGATION
Create these main destinations:
1. Home
2. Explore
3. Themes
4. Customize
5. System
6. Settings

Adapt navigation to phone screen sizes. Use a clean bottom navigation or an appropriate compact navigation pattern. Support larger screens with responsive layouts where practical.

REQUIRED SCREENS

1. WELCOME / ONBOARDING
- Explain what the product does.
- Explain standard versus advanced/root customization.
- Explain that availability depends on device compatibility.
- Do not pressure the user to root their device.

2. HOME DASHBOARD
- Current active theme and large preview.
- Device manufacturer/model and Android version using real available APIs.
- Quick actions for themes, icons, fonts, wallpapers, and animations.
- Compatibility summary.
- Root status only when it can be detected accurately.
- Recently applied themes and backup/restore shortcut.

3. THEME EXPLORER
- Featured themes, categories, search, and filters.
- Include iOS-inspired, macOS-inspired, minimal, dark, and other visual categories.
- Use realistic sample theme data and label it as sample content.

4. THEME DETAILS
- Large preview.
- Theme description and author/source.
- List of included components.
- Feature-by-feature compatibility information.
- Apply, favorite, and preview actions.
- Explain which components are unavailable on the current device.

5. THEME BUILDER / THEME MANAGER
- Create a profile from individual components.
- Save and switch profiles.
- Import/export local theme configuration where implemented.
- Validate theme manifest data.

6. CUSTOMIZATION STUDIO
- Launcher.
- Icons.
- Typography.
- Wallpapers.
- Widgets.
- Animations.

7. ICON STUDIO
- Browse icon packs.
- Show individual icon mappings.
- Show missing app mappings.
- Distinguish launcher icons from icons embedded inside apps or Android System UI.

8. TYPOGRAPHY STUDIO
- Browse and preview fonts.
- Import TTF/OTF files.
- Validate imported files.
- Clearly distinguish in-app/launcher font configuration from actual system font replacement.
- Do not claim the system font changed unless a compatible implementation completed and was verified.

9. WALLPAPER STUDIO
- Static and live wallpaper catalogue structure.
- Local image import.
- Preview.
- Separate home and lock-screen assignments where supported.

10. ANIMATION STUDIO
- App/launcher transition presets.
- Duration, speed, easing, spring, scale, and fade settings where implemented.
- Reduced-motion and battery-friendly options.
- Clearly separate app/launcher animations from Android framework animations.

11. SYSTEM STUDIO
- Status/navigation bar appearance options where supported.
- Control-center-style companion interface.
- Notification appearance options where permitted.
- Lock-screen companion features that do not interfere with secure authentication.
- Label device-specific or unavailable functions honestly.

12. ROOT STUDIO
- Root availability status.
- Supported root environment detection where possible.
- Permission status.
- Supported modification catalogue.
- Compatibility checks.
- Modification history and logs.
- Backup and rollback status.
- Do not show a fake successful root state.
- If root integration is not yet implemented, clearly mark the section as a planned/diagnostic foundation and do not simulate system changes.

13. DEVICE COMPATIBILITY
- Manufacturer, model, Android version/API level, and relevant build information from actual APIs.
- Feature-by-feature support states: Supported and tested, Partial, Requires permission, Requires root, Device-specific, Unknown, or Unsupported.
- Never assume a feature is supported merely because root is present.

14. BACKUP AND RESTORE
- Back up the data this app actually manages.
- Show backup date, device/build association where appropriate, and restore availability.
- Never claim to back up system resources that the app has not actually captured.

15. SETTINGS
- Appearance and theme preferences.
- Permissions and privacy explanations.
- Storage management.
- Backup and recovery.
- Diagnostics.
- About and version information.

FEATURE MODULES TO PRESERVE IN THE ARCHITECTURE
A. Theme Engine: library, preview, component-based application, profiles, switching, backup, import/export, custom theme builder, scheduling later.
B. Launcher: home grid, dock, app library, folders, icons, widgets, search, gestures, page transitions.
C. System UI: status/navigation appearance, Quick Settings companion, notification presentation, volume/brightness companion controls, system resource styling where supported.
D. Typography: font library, previews, TTF/OTF import, profiles, supported system font integration, restoration.
E. Icon and Asset Engine: icon packs, individual mapping, automatic matching, missing icons, adaptive icons, folder icons, asset library.
F. Animation Engine: app/launcher motion, transitions, gestures, reduced motion, performance profiles, optional verified system animation support.
G. Lock Screen/AOD: supported clock, wallpaper, widget, notification, charging, and OEM-specific options without replacing secure authentication.
H. Control Center: custom layout, tiles, brightness/volume controls, shortcuts, permissions, and honest platform capability reporting.
I. Wallpaper Engine: static/live/dynamic wallpapers, gradients, color extraction, blur/depth/parallax where supported, scheduling.
J. Root/System Engine: detection, explicit authorization, root adapters, RRO/overlay management, supported fonts/resources/boot animations, logs, backups, rollback.
K. Compatibility Engine: device/build/OEM checks and feature-by-feature capability rules.
L. Marketplace: future remote theme catalogue, creators, ratings, uploads, verification, compatibility tags, and optional premium themes.

SUPPORTING FEATURES
Global search, favorites, recently applied, theme comparison, automatic backup, restore center, update manager, storage manager, permission explanations, diagnostics, offline theme use, multiple profiles, accessibility options, reduced motion, and battery/performance profiles.

TECHNICAL ARCHITECTURE
Use:
- Kotlin.
- Jetpack Compose.
- Modular Clean Architecture with MVVM.
- Hilt for dependency injection if appropriate.
- Room for structured local data.
- DataStore for settings/preferences.
- Kotlin Coroutines and Flow.
- WorkManager for suitable background tasks.
- Versioned JSON theme manifests with packaged assets.

Keep responsibilities separate:
- App/UI/navigation.
- Theme manager and theme repository.
- Device information and compatibility engine.
- Launcher module/activity.
- Root bridge and root-environment adapters.
- Overlay/system modification layer.
- Backup/recovery engine.
- Diagnostics and settings.

Do not add a remote backend, marketplace, user authentication, analytics, or paid features to the first build unless required. Start local-first and make the data model extensible.

THEME PACKAGE MODEL
A theme may contain:
- manifest.json
- assets/wallpapers/
- assets/icons/
- assets/fonts/
- assets/sounds/
- assets/previews/
- launcher/layout.json
- launcher/widgets.json
- system/overlays/
- system/animations/
- root/modules/
- compatibility/devices.json

The presence of a root module does not authorize executing it. Root modification packages require independent validation, signing/integrity checks, compatibility validation, review, and explicit user approval. Never execute arbitrary code embedded in a downloaded theme.

ROOT INTEGRATION SAFETY
Investigate Magisk, KernelSU, and APatch independently through adapter interfaces. Do not assume identical capabilities. Begin with harmless detection and explicit permission checks. Use allowlisted operations only. Capture output and exit codes. Block unknown compatibility. Preserve originals before supported changes. Provide rollback and logs. Do not use exploits or disable security protections.

MVP IMPLEMENTATION ORDER
Build in this order:
1. Native project foundation, design system, navigation, onboarding, dashboard.
2. Real device information and honest compatibility status model.
3. Local theme catalogue, details, preview, search, favorites, and local profile persistence.
4. Theme manifest validation and component model.
5. Wallpaper import/preview and font import/preview.
6. Backup/export of the data the app actually manages.
7. Optional launcher as a separate Home activity, only after the app foundation works.
8. App/launcher animations and companion interfaces.
9. Root detection/adapter interfaces and harmless permission checks.
10. Device-specific reversible system modifications only after verified testing.

QUALITY REQUIREMENTS
- The project must compile and run.
- Navigation and implemented interactions must work.
- No dead buttons that pretend to change Android settings.
- No fake root permissions or fake device compatibility.
- No hardcoded claims that all OEMs are supported.
- Use sample data only where clearly labelled.
- Persist user settings locally.
- Add loading, empty, error, permission-denied, unsupported, and success states.
- Validate all imported theme data and assets.
- Use accessible labels and support text scaling.
- Preserve existing working behavior when modifying the project.

FIRST DELIVERABLE
For the first generation, focus on a stable, polished native Android foundation rather than attempting every advanced capability. Generate:
- A working Kotlin/Jetpack Compose project.
- A complete navigation shell.
- A premium light/dark design system.
- Onboarding.
- Home dashboard.
- Theme explorer with sample data.
- Theme detail and preview.
- Customization hub.
- Device compatibility screen with real device information where possible and Unknown statuses for unverified capabilities.
- Root Studio screen that honestly reports whether detection is implemented and does not fake modifications.
- Settings.
- Local persistence for theme selection, favorites, and preferences.

After generating, inspect the build, run it, and report:
1. The project structure and important files.
2. Which screens and features are genuinely working.
3. Which features are UI-only or planned.
4. Any build errors or limitations.
5. The best next implementation step.

Do not silently remove any part of the long-term product vision. Preserve the modular architecture so that later phases can add launcher functionality, deeper system customization, root integration, device adapters, marketplace capabilities, and tablet/desktop expansion.
```

---

# 13. Follow-up prompts for iterative development

Do not paste every follow-up prompt at once. Use the relevant one only after the previous phase builds and works.

## Prompt A - Audit the first generated project

```text
Inspect the entire current project before making changes. Do not rewrite the project yet.

Report:
1. Current project structure and app entry point.
2. Navigation structure and implemented screens.
3. Data models and local persistence.
4. Which interactions actually work.
5. Which features are only visual placeholders.
6. Build status and any errors.
7. Architecture or code-quality issues that should be fixed before further development.

Do not claim any Android system customization or root feature is implemented unless the code actually performs and verifies it. Recommend the smallest safe next step.
```

## Prompt B - Complete the theme engine

```text
Implement the theme engine on top of the existing project. Preserve the current design system and working behavior.

Add a versioned theme manifest model, validation, local sample theme repository, theme explorer, search/filtering, detail screen, component list, preview, favorites, theme selection, and persistent local profiles.

Each theme component must have a support state. Applying a theme must produce a clear application plan and report which components were applied, skipped, or unavailable. Do not pretend to apply Android system resources that are not implemented.

Add tests for manifest validation, repository behavior, and theme selection. Build and report the changed files and test results.
```

## Prompt C - Build the design system and polish the UI

```text
Review the existing app visually and technically. Refine it into a coherent premium iOS/macOS-inspired Android product with an original identity.

Centralize color, typography, spacing, surface, shape, icon, and motion tokens. Improve hierarchy, alignment, spacing, card consistency, empty states, loading states, error states, and accessibility. Support light and dark modes.

Do not add unnecessary gradients or decorative glass effects. Do not change working business logic. Build the app and summarize the visual changes and files modified.
```

## Prompt D - Add launcher as a separate Android component

```text
Design and implement the optional launcher as a distinct Android component, separate from the main customization app.

Before coding, inspect the current app architecture and propose the smallest safe implementation plan. The launcher should only become the default Home app if the user explicitly selects it through Android's supported launcher/default-app flow.

Implement the app grid, dock, folders, app drawer, search, icon mapping model, layout persistence, and responsive phone layout. Provide a clear way to return to the user's previous launcher. Do not claim to replace Android System UI.

Build and test the launcher independently from the main app. Report any platform limitations.
```

## Prompt E - Implement root detection foundation only

```text
Implement only a safe root detection and compatibility foundation. Do not perform system modifications in this task.

Create adapter interfaces for Magisk, KernelSU, and APatch, but do not assume they share the same behavior. First inspect available APIs and document what can be reliably detected. Add explicit permission/authorization handling, operation status models, logging, and clear states for unavailable or unknown environments.

Do not run arbitrary shell commands, scripts, exploits, or security-disabling operations. Do not attempt to modify system partitions or resources. If an operation cannot be verified, report it as unknown or unsupported.

Add tests for detection states and permission-denied behavior. Build and summarize the implementation.
```

## Prompt F - Compatibility and safety audit

```text
Audit the current project for Android compatibility, permission handling, privacy, root safety, and misleading UI states.

Look for:
- Fake success states.
- Hardcoded support claims.
- Incorrect assumptions about root.
- Unnecessary permissions.
- Unsafe shell or file operations.
- Unvalidated theme imports.
- Missing backup or rollback warnings.
- Any UI that implies a custom panel replaces Android System UI when it does not.
- Lock-screen or notification behavior that could weaken security.

Fix issues that can safely be fixed without removing working features. Report unresolved risks and the exact files changed.
```

## Prompt G - Prepare the project for local Android Studio development

```text
Prepare the existing native Android project for development in Android Studio outside this environment.

Check Gradle configuration, Kotlin and Android Gradle Plugin compatibility, package naming, manifest declarations, permissions, resources, and build instructions. Remove unused dependencies and placeholder code where safe. Do not change versions without explaining why.

Provide exact steps to export/download the project, open it in Android Studio, sync Gradle, run on an emulator, and install on a physical test device. Ensure no API keys or secrets are hardcoded.
```

---

# 14. Testing strategy

## 14.1 Test levels

- **Unit tests:** Theme manifest validation, compatibility rules, repositories, settings, and state reducers/view models.
- **UI tests:** Navigation, theme selection, favorites, search, empty/error states, and accessibility labels.
- **Integration tests:** Local persistence, file import, backup/export, and supported permission flows.
- **Device tests:** Launcher behavior, font/wallpaper behavior, overlays, and root modifications on exact declared device/build combinations.
- **Recovery tests:** Confirm a supported modification can be rolled back after normal failure scenarios.

## 14.2 Device coverage

Start with one primary test phone and one emulator. Expand only after repeatable results. For every feature that modifies system resources, record:

- Manufacturer and model.
- Android version/API level.
- Build identifier.
- Security patch level.
- Root environment and version, if applicable.
- Modification package/version.
- Test result.
- Recovery/rollback result.

A test on one Samsung or Xiaomi build does not prove support for every device from that manufacturer.

## 14.3 Release gates

Do not release a feature as supported until:

- Its actual behavior is implemented.
- Its platform and device requirements are documented.
- Permission denial and failure states are handled.
- It has been tested on the declared configuration.
- Backup and recovery have been verified where relevant.
- The interface reports its limitations accurately.

---

# 15. Final product definition

**Product:** Android Transformation Platform  
**Primary category:** Advanced Android customization  
**Primary platform:** Android smartphones  
**Secondary platform:** Android tablets  
**Future platforms:** Windows and Linux desktops  
**Design philosophy:** Original, premium, iOS/macOS-inspired aesthetics  
**Core technology:** Kotlin, Jetpack Compose, modular Android architecture  
**Core differentiator:** A unified, compatibility-aware theme engine with optional, explicitly authorized root-powered system customization  
**Long-term ambition:** A cross-platform visual customization ecosystem

The key architectural decision is to keep the theme engine, optional launcher, device compatibility engine, and root modification engine independent. This avoids turning the app into a fragile collection of unrelated tricks and makes future device and platform support more manageable.

The product should not quietly shrink into a simple launcher. At the same time, it should not promise impossible universal system access. Its strength should come from delivering the deepest customization that can be supported safely and honestly on each device.

---

# 16. Reference

Google AI Studio documentation: **Build apps in Google AI Studio**  
https://ai.google.dev/gemini-api/docs/aistudio-build-mode

The current documentation describes Build mode for both web applications and native Android applications. It describes native Android generation using Kotlin and Jetpack Compose, with code inspection, iterative development, export/development options, and other workflow capabilities. Availability and interface details may vary by account or session, so follow the platform options shown in your own AI Studio interface.
