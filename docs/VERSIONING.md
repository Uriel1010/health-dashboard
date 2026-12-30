# Branches and recovery

Use this repository for the API, dashboard, mobile web app and Android companion.

| Ref | Purpose |
| --- | --- |
| `main` | Stable, tested source for deployment |
| `develop` | Integration branch for the next changes |
| `feature/<name>` | One change branched from develop |
| `stack-YYYY.MM.DD.N` | Source checkpoint across all components |
| `webapp-vX.Y.Z` | Mobile web app source |
| `dashboard-vX.Y.Z` | Dashboard release |
| `android-production-vX.Y.Z` | Production Android distribution |
| `android-vX.Y.Z` | Android development distribution |

Merge features into develop. Run the [project checks](../README.md#development-and-checks)
before promoting develop to main. Tag the tested commit with a fresh annotated tag.
Keep published tags immutable. A stack tag does not publish an Android build.

## Consolidation on 2026-12-30

* `stack-2026.12.30.1` includes Health Hub, the food bridge, server authentication
  updates and the first mobile web version, `webapp-v0.1.0`.
* Android source follows `android-v0.8.0`, including meal editing and custom rings.
  The separate clock experiment remains at `android-v0.8.1` and `feature/dev-clock-081`.
  The next Android build must use a free code of at least 19. Check published releases first.
* The production Android download remains `android-production-v0.7.0`.

## Restore a source checkpoint

Use a new directory so the running installation and local changes remain intact.

```sh
git clone --branch stack-2026.12.30.1 https://github.com/Uriel1010/health-dashboard.git health-restore
cd health-restore
git switch -c recovery/stack-2026-12-30
```

Restore private settings, Compose overrides, FCM credentials, VAPID keys and
database backups separately. Check [database recovery](BACKUP_RESTORE.md),
[Android notifications](MEAL_PUSH.md) and [mobile web deployment](WEBAPP.md).
Test against an isolated database before redirecting traffic. Check the dashboard,
the mobile login page, its JS and CSS files, the service worker and authentication.
The production proxy and CDN may use different asset paths from a clean build.
