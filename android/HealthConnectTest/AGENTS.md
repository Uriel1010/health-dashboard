# Repository Instructions

## Next Android development release (user instruction, 2026-12-29)

Leave published development 0.8.1 (code 18) untouched. When the user next requests Android feature or release work, exclude the Clock & Nutrition widget and its 0.8.1 additions. Use 0.8.0 (Uriel1010/health-dashboard, commit e284f52) as the feature baseline. Preserve existing custom nutrition rings, other widgets and any unrelated later work. Use versionCode 19 or higher and check for newer releases first. This note does not authorize a build or publication.

This repository contains a native Android app built with Kotlin and Jetpack Compose.

## Project Direction

- Use Kotlin only for app code.
- Use Jetpack Compose for UI.
- Prefer a simple MVVM structure as the app grows.
- Keep changes small, focused, and easy to review.
- Do not add heavy dependencies unless they are necessary.
- Health Connect integration will be added step by step.
- Minimum SDK should remain 28 or higher.
- The first MVP is reading today's step count from Health Connect.

## Build And Verification

- On Windows PowerShell, run:

```powershell
.\gradlew.bat assembleDebug
```

- Always run the build after code changes.
