# Changelog

All notable changes to this project are documented here.
The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project follows [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [0.2.0-beta] - 2026-12-13

First public beta. The Premium template is the most complete; the other templates still need work.

### Added
- Premium "cinema" home: full-screen backdrop for the focused app or title, one shelf at a time
  (apps / "Popular on your apps"), synopsis and "Press OK to watch on ..." for titles.
- Side panel (Search, Home, All apps in-panel list, Style, TV settings, favorites); hold LEFT for
  2 s to open it over any app.
- Landscape intro when the TV turns on and an Android screensaver ("SwiftHome Landscapes") with
  free Wikimedia Commons photos, clock, date and weather (Open-Meteo).
- "Popular on your apps" from TMDB, filtered to the streaming apps installed on the TV (optional,
  needs your own TMDB key).
- YouTube tile showing the newest uploads of your subscriptions (optional, Google sign-in).
- HOME key and boot handling through an accessibility service, so SwiftHome replaces the Google TV
  home screen.
- "Clean up TV": disable/restore preinstalled extras on any brand using the community-reviewed
  Universal Android Debloater list ("Recommended" only, GPL-3.0) plus verified TCL entries, with TV
  safety rules. Works offline through the TV's own network debugging.
- Project website and privacy policy: https://doshc.github.io/SwiftHome/

### Known issues
- Minimal, Classic, Modern and Gamer templates are unfinished (no panel, basic layouts).
- TMDB and YouTube keys can only be set with adb for now (no in-app settings screen yet).
- RAM use of the Premium home is ~110-140 MB; optimisation pending.

## [0.1.0] - 2026-12-13

### Added
- Project setup: Gradle (Kotlin DSL + version catalog), GPL-3.0 license, CI build.
- Home screen with a horizontal app row (TV banners, launcher icons as fallback).
- Search bar that opens the system assistant / global search.
- English and Spanish translations.
- Five home screen templates (Minimal, Classic, Modern, Premium, Gamer) with a
  first-run picker; switch any time with the MENU key or a long-press on search.
- Clock in the header (size depends on the template).

### Changed
- Toolchain: Android Gradle Plugin 9.5.3 (built-in Kotlin), Gradle 9.9.3,
  Kotlin 2.5.0, compile/target SDK 36, RecyclerView 1.4.0.
- Dependabot now groups minor/patch updates and skips major versions.
