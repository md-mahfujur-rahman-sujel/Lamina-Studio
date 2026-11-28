# Lamina Desktop

Lamina Desktop is a separate Kotlin/JVM + Compose Desktop client for Windows and Linux. It imports and exports Lamina Standard Theme Package v2 archives, keeps a local theme library and appearance profiles, previews hash-verified accent, typography, glass, and icon-pack metadata, and applies a supported wallpaper through the host operating system's user-level APIs. Activating a saved profile or its daily schedule applies the wallpaper only after verifying the installed asset hash; other package components are not applied.

## Current platform support

- **Windows:** wallpaper capture, backup, apply, and restore through `SystemParametersInfoW`.
- **Windows wallpaper scheduling:** packaged installs register a per-user daily Task Scheduler task that launches Lamina in a no-window profile-application mode. The task runs only in the signed-in user's session; its result is recorded locally. Development runs fall back to in-process scheduling.
- **Linux GNOME:** wallpaper capture, backup, apply, and restore through `gsettings`.
- **Linux GNOME appearance:** profile activation can set the supported `org.gnome.desktop.interface color-scheme` preference to light or dark after checking the schema is writable and verifying the returned value. The prior value can be restored. This affects only applications that honor the GNOME preference; it does not install a Shell theme or replace icons/widgets.
- **Linux wallpaper scheduling:** when a packaged launcher and an active systemd user manager are available, Lamina installs user-scoped `.service` and `.timer` units under `~/.config/systemd/user`, enables a persistent daily timer, and removes those units when a schedule is cleared. No root access or system-wide unit is used. Without systemd user support, scheduling falls back to the in-app scheduler.
- **Linux KDE Plasma:** wallpaper capture, backup, apply, and restore through the Plasma scripting D-Bus API for one static-image desktop on the current activity. The adapter refuses other wallpaper plugins and multiple desktop containments; it requires `qdbus6` or `qdbus`.
- **Wallpaper scheduling:** daily profile wallpaper schedules use the computer's local time and persist across Lamina restarts. Packaged Windows installs use Task Scheduler; packaged Linux installs may use a persistent systemd user timer; development and unsupported environments apply schedules while Lamina Desktop is open. Opening Lamina after today's scheduled time applies that schedule if it has not already run. No cron task is installed.
- **Favorite wallpapers:** users can upload JPEG, PNG, or WebP images (up to 25 MB, 100 favorites) from the main window. Lamina keeps a private copy under its data directory (`favorite-wallpapers/`), validates the file type from its contents, rejects duplicates by SHA-256, and stores a small preview for PNG/JPEG. Applying a favorite re-verifies its SHA-256 and then uses the same backup-and-restore path as theme wallpapers on Windows, GNOME, and KDE. WebP is accepted and header-checked only (the Java runtime cannot decode it, so there is no preview), and whether the operating system accepts a WebP wallpaper depends on its version; failures are reported and the previous wallpaper is restored.
- Other desktop themes, icons, widgets, taskbars, and system UI are not modified. The client applies only wallpaper files with supported raster formats and keeps the rest of the theme package available in its local library.

Package import validates v2 metadata, path traversal, entry count, expanded size, executable payload extensions, SVG active/external content, component references, and SHA-256 hashes before atomic installation. Export rechecks Standard Theme Package v2 identity, component references, and asset hashes, and refuses modified, missing, unlisted, or symlinked files. Wallpaper apply stores a prior-image backup and attempts automatic restore if the OS reports a failed apply. GNOME command calls have bounded execution and output. No package script is executed.

## Build and tests

Use JDK 17 and run from this directory:

```powershell
./gradlew test
./gradlew packageMsi
```

On a Linux build host, run `./gradlew packageDeb`. Linux packaging and wallpaper behavior still require validation on actual GNOME and KDE desktops. The KDE scripting adapter uses Plasma's documented `desktopsForActivity`, containment configuration, and `evaluateScript` interfaces; the current Windows environment cannot verify Plasma runtime behavior.

The Windows MSI was built in the current workspace. The application has not yet been installed and manually exercised on Windows or Linux.
