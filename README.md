# Lamina Studio

Lamina Studio is the existing React, TypeScript, and Vite theme authoring app in the Lamina ecosystem. It exports Standard Theme Package v2 archives for Lamina Android. The workspace also contains the native Android app and a separate Spring Boot marketplace backend.

## Download

| Platform | Download | File to choose |
|---|---|---|
| Android | [**Download APK**](https://github.com/md-mahfujur-rahman-sujel/Lamina-Studio/releases/latest/download/app-debug.apk) | `app-debug.apk` |
| Windows | [**Download installer**](https://github.com/md-mahfujur-rahman-sujel/Lamina-Studio/releases/latest/download/Lamina-Desktop.msi) | `Lamina-Desktop.msi` |

These links always point to the newest published release. If a link shows a 404 error, that release has not been published yet; you can browse every version on the [Releases page](https://github.com/md-mahfujur-rahman-sujel/Lamina-Studio/releases).

Both apps include a built-in library of 30 ready-made themes, installed on first launch. Each theme uses open-licensed artwork (CC0, public domain) and an open-licensed font (SIL OFL); credits are in [`public/library/NOTICES.md`](public/library/NOTICES.md).

These are test builds. The APK is a debug build, and physical-device testing and release signing are not complete. The Windows installer has not been manually installed and tested. See [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md) for details.

## Projects

- `src/` and `server.ts` — Lamina Studio and its local marketplace development API.
- `lamina-android/` — Kotlin and Jetpack Compose Android app. Modules are listed in `lamina-android/settings.gradle.kts`.
- `lamina-backend/` — separate Kotlin Spring Boot marketplace service backed by PostgreSQL.
- `lamina-desktop/` — separate Kotlin/JVM + Compose Desktop client. It imports/exports v2 theme packages and applies recoverable wallpaper changes on Windows, Linux GNOME, and one-screen KDE Plasma static-image setups; see its README for platform limits.

## Lamina Studio

Requirements: Node.js 20.19+ or 22.12+ (Vite 8 requirement).

```powershell
npm ci
npm run dev
```

Available checks:

```powershell
npm test
npm run lint
npm run build
```

### Open-license library

Studio's **Free Library** tab offers 80 fonts, 150 wallpapers and 30 themes. To rebuild it and the theme packages that ship inside the Android and Windows apps, see [`tools/library/README.md`](tools/library/README.md):

```powershell
npm run library:fetch
npm run library:packages
```

## Lamina Android

Requirements: JDK 17 and Android SDK Platform 35. Set `ANDROID_HOME` to the SDK directory, then run from `lamina-android/`:

```powershell
.\gradlew.bat test
.\gradlew.bat assembleDebug
```

The build creates `app/build/outputs/apk/debug/app-debug.apk`. Emulator or physical-device testing is separate from JVM tests and APK assembly.

## Lamina Desktop

From `lamina-desktop/`, use JDK 17:

```powershell
./gradlew test
./gradlew packageMsi
```

The Linux `.deb` package must be built on Linux with `./gradlew packageDeb`. Platform integration limits and manual verification status are recorded in `lamina-desktop/README.md`.

## Marketplace backend

Requirements: JDK 21 and Docker Compose with PostgreSQL. Start PostgreSQL from `lamina-backend/`, set a unique `LAMINA_JWT_SECRET` of at least 32 bytes and run:

```powershell
docker compose up -d
$env:LAMINA_JWT_SECRET = '<unique secret of at least 32 bytes>'
.\gradlew.bat test
.\gradlew.bat bootRun
```

Studio can use the Spring API by setting `VITE_MARKETPLACE_API_BASE_URL` to its origin (for example `http://localhost:8080`). Leave it blank to keep using Studio's existing same-origin API. Configure Spring's `lamina.web.allowed-origins` allowlist for separate origins. Studio publisher keys are generated in the browser and stored as non-exportable `CryptoKey` entries in IndexedDB; they do not sync to another browser profile. Studio supports account, publish, catalog, download, listing and key routes, signed compatibility evidence submissions, password recovery UI, and admin review queues for package scans, root packages, compatibility evidence, and abuse reports. Package publication requires a clean ClamAV scan; backend API limits use Redis and archive storage can use MinIO. Android marketplace browsing/downloading is implemented against a configurable API URL in the Android UI. Production deployment and actual device tests remain unfinished; the desktop MSI has not been manually installed and Linux GNOME/KDE behavior has not been validated on those desktops.

See [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md) for the phase-by-phase implementation and outstanding verification audit.

## Theme package compatibility

Studio exports Standard Theme Package schemaVersion 2. Android continues to accept v2 packages. Root-capable declarative packages use a separately versioned format and must not execute scripts supplied by theme authors. SHA-256 hashes establish file integrity, not publisher identity.

## Device-only verification

Launcher selection, AppWidget binding, wallpaper application, OEM-specific behavior, and authorized root modifications require appropriate Android devices and user-mediated system flows. Builds and JVM tests do not prove those operations succeeded on a device.
