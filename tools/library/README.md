# Lamina open-license library

Downloads openly licensed fonts and wallpapers, optimizes them, and generates the catalog the app reads.

## Run

```powershell
npm install
npm run library:smoke   # quick test: 4 fonts, 8 wallpapers, 3 themes
npm run library:fetch   # full: 80 fonts, 150 wallpapers, 30 themes
npm run lint
npm test
npm run dev
```

Needs Node 20 or newer and internet access. The full run downloads several hundred megabytes of
source images and keeps about 100 MB. It can take 30 to 60 minutes. You can re-run it any time.

Options: `--fonts N`, `--wallpapers N`, `--themes N`, `--only fonts` or `--only wallpapers`.

## Bundle the themes into the apps

```powershell
npm run library:packages
```

This builds 30 ready Standard Theme Packages and writes them next to each app:

| App | Folder | Wallpaper |
| --- | --- | --- |
| Android | `lamina-android/app/src/main/assets/library/` | portrait 1080x2400 |
| Windows | `lamina-desktop/src/main/resources/library/` | widescreen 1920x1080 |

Each ZIP carries its real wallpaper and font. Both apps install the packages on first launch
(through their normal validated import) and install new ones when the library changes. The
Windows build checks every package in `DesktopBundledLibraryTest`.

## What it produces

| Path | Contents |
| --- | --- |
| `public/library/fonts/<family>/` | TTF/OTF plus the family's `OFL.txt` |
| `public/library/fonts/fonts.css` | `@font-face` rules loaded by Studio |
| `public/library/wallpapers/` | Portrait 1080x2400 JPEGs (phone) |
| `public/library/wide/` | Landscape 1920x1080 JPEGs (desktop) |
| `public/library/thumbs/` | 360x780 previews |
| `public/library/NOTICES.md` | Credit and license for every asset |
| `public/library/manifest.json` | Full machine-readable manifest |
| `src/data/libraryCatalog.generated.ts` | Typed catalog the app imports |

## License rules (enforced in code)

- **Fonts:** only families whose `METADATA.pb` says `license: "OFL"`, and only if `OFL.txt` exists.
- **Wallpapers:** Met `isPublicDomain` (search via `/v1.1/search`, since `/v1/search` was retired on
  2026-10-01), Art Institute of Chicago `is_public_domain`, Cleveland `share_license_status == CC0`,
  SMK Denmark `public_domain` (Public Domain Mark 1.0), and NASA items that do not credit third parties.
- Portraits, nudity, religious iconography and violent subjects are filtered out.
- Unsplash, Pexels and Pixabay are deliberately not used; their terms do not allow bundling photos
  into a library product.

## Notes

- Keep `public/library/NOTICES.md` and each font's `OFL.txt` when you ship.
- Consider Git LFS for `public/library/` if the repo gets heavy.
- Fonts with variable axes are bundled at their default weight (Regular).
