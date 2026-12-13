# Performance

## Budgets

| Metric | Budget | How to measure |
|---|---|---|
| Home screen memory (PSS) | < 70 MB | `adb shell dumpsys meminfo dev.swifthome.launcher` |
| Cold start | < 500 ms | `adb shell am start -W -n dev.swifthome.launcher/.MainActivity` |
| Focus navigation | 60 fps, no dropped frames | `adb shell dumpsys gfxinfo dev.swifthome.launcher` |
| Background CPU | 0 when another app is in front | `adb shell top -n 1 \| grep swifthome` |

## Reference device

All releases are validated on a budget Google TV (Android 12, Amlogic SoC, **2 GB RAM**, 1080p UI).
If it is smooth there, it will be smooth anywhere.

## Rules of thumb

- No work on the main thread beyond binding views.
- Scale icons/posters to their on-screen size before caching them.
- Animate only `scaleX/scaleY/alpha/translation` (GPU properties).
- Release caches in `onTrimMemory()`.
