# Contributing to SwiftHome

Thanks for your interest in improving SwiftHome! This guide explains how to propose changes.

## Ground rules

1. **Performance is a feature.** Every change must keep the home screen fast on a 2 GB RAM TV. If a change adds memory, startup time or background work, explain why it is worth it in the PR.
2. **Privacy by default.** No network calls, analytics, or third-party SDKs that collect data.
3. **D-pad first.** Everything must be fully usable with a TV remote (up/down/left/right/OK/back).
4. **Small, focused PRs** are reviewed faster than large ones.

## Getting started

```bash
git clone https://github.com/DoshC/SwiftHome.git
cd SwiftHome
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Requirements: JDK 17 and Android SDK platform 36.

## Workflow

1. Open or pick an issue and comment that you are working on it.
2. Create a branch: `feat/short-description`, `fix/short-description` or `docs/...`.
3. Commit using [Conventional Commits](https://www.conventionalcommits.org/):
   `feat: add custom rows`, `fix: focus lost after returning home`.
4. Make sure `./gradlew lint assembleRelease` passes.
5. Open a pull request using the template and include screenshots for UI changes.

## Code style

- Kotlin official code style (`kotlin.code.style=official`), 4-space indentation.
- Prefer plain Android framework APIs over new dependencies. New libraries need a justification (size, RAM, why the framework is not enough).
- Never do disk or package-manager work on the main thread.
- User-facing strings go in `res/values/strings.xml` **and** `res/values-es/strings.xml`.

## Reporting bugs

Use the **Bug report** issue template and include your TV model, Android version and, if possible, `adb logcat` output.

## License

By contributing, you agree that your contributions are licensed under the [GPL-3.0](LICENSE).
