# Changelog

All notable changes to this project are documented here.
The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and the project follows [Semantic Versioning](https://semver.org/).

## [Unreleased]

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
