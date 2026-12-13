# Architecture

SwiftHome is a single-module Android app designed around one constraint: **run smoothly on a 2 GB RAM TV**.

## Layout

```
app/src/main/java/dev/swifthome/launcher/
├── MainActivity.kt    # Home screen: search bar + app rows, handles Home/Back
├── AppRepository.kt   # Queries installed launchable apps (TV banners first)
├── AppAdapter.kt      # RecyclerView adapter, GPU focus animation
├── AppEntry.kt        # Immutable model for a launchable app
├── Template.kt        # The 5 home screen presets (colors, layout, tile size)
├── TemplateStore.kt   # Persists the selected template (SharedPreferences)
├── TemplatePickerActivity.kt  # First-run / MENU template chooser
└── Styles.kt          # Builds template-colored drawables in code
```

## Principles

| Decision | Why |
|---|---|
| `android.app.Activity` instead of AppCompat | Saves several MB of RAM and startup time; TV needs no backports. |
| Views + `RecyclerView` instead of Compose / Leanback | Lowest memory footprint and predictable focus handling. |
| Package queries on a background executor | The main thread never touches `PackageManager`. |
| No `INTERNET` permission | Privacy guarantee enforced by the OS, not by promise. |

## Planned modules

- **Layout store** – persists custom rows and icon positions (small JSON/DataStore file).
- **Recommendations** – reads `TvContract` preview / *Watch Next* programs published by apps.
- **Usage insights** – on-device `UsageStatsManager` aggregation for *For you now*.
- **Settings** – theme, icon size, hidden apps, lite mode.
