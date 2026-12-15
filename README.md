<div align="center">

<img src="docs/assets/logo.svg" width="112" alt="SwiftHome logo" />

# SwiftHome

**A fast, lightweight, privacy-first launcher for Android TV & Google TV.**

[![Build](https://github.com/DoshC/SwiftHome/actions/workflows/build.yml/badge.svg)](https://github.com/DoshC/SwiftHome/actions/workflows/build.yml)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-4F8CFF.svg)](LICENSE)
![Platform](https://img.shields.io/badge/platform-Android%20TV%20%7C%20Google%20TV-0B0D12)
![Min SDK](https://img.shields.io/badge/minSdk-23-8A90A0)
![Status](https://img.shields.io/badge/status-early%20development-orange)

English · [Español](README.es.md)

</div>

---

SwiftHome replaces your TV's home screen with one that opens instantly, stays out of the way and runs smoothly even on budget TVs with **2 GB of RAM**. No ads, no accounts, no tracking — everything stays on your device.

> [!NOTE]
> SwiftHome is in **early development**. Expect missing features and breaking changes until `1.0`.

## ✨ Features

| | Feature | Status |
|---|---|:---:|
| ⚡ | Native Kotlin, no heavy UI frameworks — tiny memory footprint | ✅ |
| 🔎 | Search bar above your apps (system search / assistant) | ✅ |
| 📺 | TV banners and icons for every installed app | ✅ |
| 🎨 | 5 templates: Your way, Classic, Modern, Premium, Gamer (MENU key to switch) | ✅ |
| 🖌️ | New look for Classic (light waves), Modern (frosted glass) and Gamer (neon) — **first version, still being tuned on real TVs** | 🚧 |
| 🧲 | Move apps anywhere: long-press and arrange with the remote | 🚧 |
| 🗂️ | Custom rows (e.g. *Streaming*, *Sports*, *Games*) | 🚧 |
| 🎬 | Poster rows from your apps' recommendations & *Continue watching* | 🗓️ |
| 🧠 | *For you now*: on-device suggestions based on when you use each app | 🗓️ |
| 🎨 | Themes, icon size, wallpaper and clock — all from the TV | 🗓️ |
| 🪶 | Lite mode for low-end devices (no blur, no animated backgrounds) | 🗓️ |
| 🌐 | English & Spanish | ✅ |

✅ available · 🚧 in progress · 🗓️ planned

## 🚀 Performance first

Performance is the project's #1 rule, not an afterthought:

- **Target:** < 70 MB RAM on the home screen, cold start < 500 ms on a 2 GB device.
- Plain Android Views + `RecyclerView` — no AppCompat, Compose or Leanback runtime.
- Focus animations run on the GPU (scale/alpha only, no layout passes).
- Nothing runs in the background while you are inside another app.
- Every release is measured on real low-end hardware. See [docs/PERFORMANCE.md](docs/PERFORMANCE.md).

## 🔒 Privacy

- No internet permission. No analytics. No accounts.
- Usage-based suggestions (when added) are computed and stored **only on your TV**, can be turned off, and can be wiped with one button.

## 📦 Installation

1. Download the latest `SwiftHome-x.y.z.apk` from [Releases](https://github.com/DoshC/SwiftHome/releases).
2. Install it on your TV (e.g. with *Downloader*, a USB drive or `adb install SwiftHome.apk`).
3. Press **Home** and choose **SwiftHome** as the default home app.

> [!TIP]
> On Google TV, the system may keep its own launcher as default. See [docs/SETUP.md](docs/SETUP.md) for setting SwiftHome as the home app.

## 🛠️ Building from source

Requirements: **JDK 17** and the **Android SDK** (platform 36).

```bash
git clone https://github.com/DoshC/SwiftHome.git
cd SwiftHome
./gradlew assembleDebug          # APK in app/build/outputs/apk/debug/
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 🗺️ Roadmap

- [x] Project setup, CI, app row, search bar
- [ ] **Free layout on an invisible grid**: place apps on any cell, leave gaps, snap-to-grid edit mode, 1x1 / 2x1 / 2x2 tile sizes, auto-shift on collision, reset & export/import layout
- [ ] Custom rows
- [ ] Categories shown as a row **or** a grid, reorder apps inside each category
- [ ] App menu: app info, uninstall, force stop, hide
- [ ] Own wallpaper handling (works on TVs without `WallpaperManager`)
- [ ] Clock, optional navigation sounds, quick access to Android Settings
- [ ] Support for sideloaded (non-TV) apps
- [ ] Built-in Home button override for Google TV (optional accessibility service)
- [ ] Settings screen (theme, icon size, hidden apps)
- [ ] Recommendation & *Continue watching* rows
- [ ] On-device *For you now* suggestions
- [ ] Lite mode, first public release, F-Droid submission

## 🤝 Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) and our [Code of Conduct](CODE_OF_CONDUCT.md) before opening a pull request.

## 📄 License

SwiftHome is free software licensed under the [GNU General Public License v3.0](LICENSE).
You can use, study, share and modify it; derivative works must stay open source under the same license.

<div align="center"><sub>Made with care for every TV, not just the expensive ones.</sub></div>
