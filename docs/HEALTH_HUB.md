# Health Hub rollout and rollback

Health Hub 0.8.0 adds an opt-in, versioned extension to the existing health snapshot API.
Meals continue to use the existing account food diary, independently of Samsung Health.

## Behaviour

- Settings → Health Connect → Health hub enables daily history uploads. Default: off.
- Choose health hub permissions separately. Unavailable or denied types remain null.
- Health shows a local metric selector, graph and daily values for 7, 14 or 30 days.
- The upload covers 29 completed phone calendar days plus the current, partial day.
- Cumulative activity and sleep use Health Connect aggregation and source priorities.
- Instant measurements use the last measurement of each local calendar day; no carry-forward.
- Heart rate includes daily average, minimum and maximum.
- Additional types: hydration, body fat, lean body mass, oxygen saturation, respiratory rate and HRV RMSSD.
- Sleep is total session duration, split by calendar day. It is not time asleep or stage analysis.
- Source packages describe all contributors to the day, not provenance of an individual metric.
- Capture time is when readings were fetched, not the time of every underlying measurement.
- Read failures remain null with metric-specific errors. Cancellation is propagated.
- The full rolling window is re-read so late writes, corrections and deletions replace daily values.
- This does not request unrestricted historical access, import nutrition from Health Connect,
  add sleep stages, or claim to support every possible Health Connect record type.

## Server contract

`POST /api/v1/ingest/health-snapshot` retains existing fields. When enabled it adds
`healthHub: {version: 1, capturedAt, permissions, days: [{date, metrics, sources, errors}]}`.
Disabling Health Hub omits the extension entirely on subsequent snapshot builds.
The existing server stores the raw JSON; the new server validates this extension too.

`GET /api/v1/health/hub?deviceId=...&days=7|14|30` requires the existing authenticated
data identity. It selects that user's device and returns the newest captured daily
row for each date, never a sum of uploads. An explicit null supersedes an old value.
The query checks at most 512 hub snapshots and discloses when capped. Legacy syncs
do not erase earlier hub history. No database schema migration is introduced.

The dashboard adds a daily history panel while preserving existing meals and goals.
It handles old server responses, missing data, missing permissions and capture dates.

## Recovery

1. For immediate behavioural rollback, turn off Health hub in Android Settings.
   The original snapshot and food diary paths continue. Granted permissions and
   previously uploaded server history are retained; disable is not deletion.
2. Local source checkpoint: `.rollback/20261220-141049/source-before.zip` with
   a SHA-256 manifest. It includes pre-existing uncommitted source changes.
   Use `python scripts/rollback_health_hub.py` to preview only this task's changes;
   `--apply` restores them. It refuses to overwrite files changed after preparation.
3. Server worktree: `/home/uriel/Projects/health-dashboard-hub-20261220`, branch
   `feature/health-hub-20261220`. The active project remains at
   `/home/uriel/Projects/health-dashboard`. Its source backup is
   `/home/uriel/Projects/health-dashboard-hub-20261220-before.tgz`.
4. Test images are named `health-hub-api-dev:20261220` and
   `health-hub-web-dev:20261220`; they do not replace active Compose images.
   Before any production rollout, record/tag the active image IDs, then deploy only
   API and frontend. Re-select those recorded images to roll back. No database
   restore should be needed because this implementation adds no schema migration.

## Verification

Android: `./gradlew.bat assembleDebug testDebugUnitTest`.
Server: `python -m unittest discover -s tests -p test_health_hub.py -v`.
Frontend: `npm run build`.

New API tests cover authentication, account/device isolation, old payloads,
validation, raw JSON retention, duplicate uploads, zero, null and corrections.
Android tests cover last measurement selection, correction ordering, phone dates,
zero and absent/deleted measurements. Real device/provider readings and background
execution still require device verification with the user's chosen permissions.

Full backend test discovery has three pre-existing failures from missing
`push_installations` tables in synthetic nutrition/food-bridge fixtures. The same
three failures reproduce on the original source (37 tests) and new source (42 tests).
The frontend build also reports pre-existing dependency audit findings; dependencies
were not upgraded in this feature.

Initial preparation did not publish or install anything. Deployment state and rollback commands are recorded in the private server rollout checkpoint; Android 0.8.0 is published only on the development channel.
