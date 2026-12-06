# FitTrack

A private workout tracker. All data stays on the device: no account, no
server, no analytics. Two apps kept in step, feature for feature.

Keep this file current: when a rule, build step, shared component or open
item below changes, update it in the same commit. It is a reference, not a
history; git holds the history.

## Layout

| Path | What |
|---|---|
| `app/` | Android phone app. Kotlin, Jetpack Compose, Room. Package `com.fittrack.app`. |
| `wear/` | Wear OS companion, a separate APK installed on the watch. |
| `ios/FitTrack/FitTrack/` | iOS app. SwiftUI, SwiftData. Bundle id `com.srini.fittrack`. |
| `ios/FitTrack/FitTrackWidgets/` | iOS widget extension (App Group `group.com.srini.fittrack`). |
| `ios/FitTrack/FitTrackWatch/` | watchOS app, embedded in the iOS app. |
| `ios/FitTrack/Shared/` | Swift shared by app, widget and watch (`WatchProtocol`, `WidgetSnapshot`). |
| `docs/ux-review/` | UX and modernize reviews. The three `*screenshots/` folders are left out of git on purpose. |
| `IOS_TODO.md` | Old iOS catch-up list, last updated 2026-10-25. Check against the code before trusting it. |

Single branch, also the default: `claude/android-workout-tracker-Vd8Eq`.
`core.fileMode` is false because cloud sync flips permissions; leave it.

## Standing rules

- **Commit and push only when asked** ("commit and push"). Nothing else counts.
- **Install on a phone only when asked.** On the Android phone always
  `adb install -r -t`. Never uninstall and never clear data: the phone holds
  real workout history.
- **Every Room schema change needs a real migration.** There is no
  destructive fallback. `DatabaseBackup` copies the database before an
  upgrade. Test the upgrade on the emulator before it reaches the phone.
- **No third-party hosted services.** Cloud sync (Supabase) was built and
  removed at the owner's request. Prefer on-device storage and file
  export/import; ask before proposing anything hosted.
- **Both platforms together.** A feature or design change lands on Android
  and iOS in the same piece of work unless told otherwise. Write one short
  spec first, build both to it, then list any differences in the report.
- **Report what was actually seen.** Say which screens were checked on an
  emulator or simulator and which were only compiled. Haptics cannot be
  felt on either.

## Android

- Toolchain: AGP 8.13.2, Kotlin 2.1.0, KSP, Gradle 9.0.0, Java 17
  (`/opt/homebrew/opt/openjdk@17`). compileSdk and targetSdk 35, minSdk 26.
  Compose BOM 2024.12.01, Navigation 2.8.5, Room 2.6.1, Glance widgets,
  Health Connect, Play Billing, Play Services Wearable. Wiring is by hand
  in `di/AppModule.kt` (no Hilt).
- **The repo is under OneDrive, so Gradle's project cache must live
  elsewhere**, or builds fail with lock and timeout errors:

  ```bash
  ./gradlew :app:assembleDebug :app:testDebugUnitTest --project-cache-dir <folder outside OneDrive> -q
  ```

  If a build fails with a transform or lock error from a stale daemon, add
  `--no-daemon` or run `./gradlew --stop`.
- Unit tests: `app/src/test` (CSV import parser, watch protocol, backup
  file format, routine text).
- Database: `data/db/FitTrackDatabase.kt`, version 12, migrations 3→4 to
  11→12 in that file, exported schemas in `app/schemas/`.
- Routes: `ui/navigation/Screen.kt`; graph and transitions in `NavGraph.kt`.
- Pro features: `billing/ProManager.kt` and `FeatureGate.kt`. Debug builds
  can toggle Pro at the bottom of the Upgrade screen.
- Emulator: AVD `fittrack_api35`. Find `adb` and `emulator` under
  `~/Library/Android/sdk`. Other sessions on this Mac share the running
  emulator, so always pass `-s emulator-5554` and check which app is in
  front before sending input. Do not delete, recreate or add AVDs without
  asking. Launch with `am start -n com.fittrack.app/.MainActivity`.
- Phone: pick its serial from `adb devices`; never run a command without
  `-s` while both phone and emulator are attached.

## iOS

- Deployment target iOS 17.0, watchOS 10.0. One scheme, `FitTrack`, three
  targets (app, widgets, watch).
- **The Xcode project lists files one by one.** A new Swift file needs four
  entries in `project.pbxproj`: build file, file reference, group child,
  Sources phase.
- Never build inside the OneDrive folder. Copy `ios/FitTrack` to a scratch
  folder and point `-derivedDataPath` there; delete it afterwards.
- Simulator build: only an iOS runtime is installed (no watchOS), so in the
  scratch copy remove the `Embed Watch Content` build phase entry and the
  FitTrackWatch target dependency from the app target, then build the
  scheme for the simulator with `CODE_SIGNING_ALLOWED=NO`.
- Compile check of all three targets without a runtime: in the scratch
  copy remove `Assets.xcassets` from the app's Resources phase, then
  `xcodebuild -target FitTrack -configuration Debug CODE_SIGNING_ALLOWED=NO build`
  (no `-sdk`; the watch target needs its own).
- Device build: `-destination 'generic/platform=iOS'`, then
  `xcrun devicectl device install app`. The phone must be unlocked; the
  install fails with "device is locked" or "developer disk image could not
  be mounted" until it is, so retry for a minute or two.
- **The full signed build (app + widget + watch) has never succeeded.** It
  needs three things: the owner accepting the updated Apple Program License
  Agreement (Xcode cannot create the App Group profile until then), the
  watchOS platform matching Xcode's SDK, and `-allowProvisioningUpdates`.
- Until then, an **app-only device build** works with the existing
  `com.srini.fittrack` profile (HealthKit, no App Group). In the scratch
  copy: remove `Embed Watch Content`, `Embed Foundation Extensions` and
  both target dependencies from the app target, delete the
  `com.apple.security.application-groups` key from
  `FitTrack/FitTrack.entitlements`, and build without
  `-allowProvisioningUpdates`. The app runs normally; there is just no
  widget or watch app.
- Any iOS build, device included, needs the iOS simulator platform
  (`xcodebuild -downloadPlatform iOS`). Two sessions downloading it at once
  collide and the platform disappears; check for another
  `xcodebuild -downloadPlatform` process first, and chain download, build
  and install in one command so the build starts the moment it lands.
- The app sets its own theme (default dark) whatever the system says:
  `xcrun simctl spawn <udid> defaults write com.srini.fittrack theme_mode light|dark|system`,
  then relaunch. `fittrack://start`, `resume` and `log` open the workout
  screens.

## Backup, restore and own routines

Both free, both platforms, no schema change.

- **Backup file**: `FitTrack-backup-YYYY-MM-DD.fittrackbackup`, JSON with a
  header (`format`, `formatVersion` 1, `platform`, `schemaVersion`,
  `createdAt`, `counts`), whitelisted `settings`, and the whole database as
  base64. Android: `data/backup/` (`BackupFile`, `BackupManager`,
  `PendingRestore`). iOS: `Services/BackupFile.swift`,
  `Views/Settings/BackupViews.swift`.
- A backup restores only on the platform that made it (the databases
  differ); CSV is the way across. Progress photo files are not in a backup;
  photo rows without a file are dropped after a restore. Pro status and the
  open workout draft never travel.
- **Restore is staged, then applied at the next start before the database
  opens**: the current database is copied aside first (same backups folder
  as upgrades, last 5 kept) and put back if the restored one will not open.
  Android relaunches itself; iOS shows "Restore ready" and has to be closed
  and opened again. Both rows are disabled while a workout is in progress.
- **A new user preference must be added to the settings whitelist** on both
  platforms (`PendingRestore.SETTINGS_WHITELIST`, `BackupFile.settingKeys`)
  or a restore silently leaves it out. Never whitelist entitlement flags.
- iOS: `FitStore.schemaVersion` (in `FitTrackApp.swift`, now 3) is written
  into backups and checked on restore. **Bump it whenever a SwiftData model
  changes.** The store is pinned to Application Support
  (`groupContainer: .none`) so signing with the App Group later does not
  open an empty store.
- **Own routines**: built-in routines (`isPreBuilt`) are read-only and can
  only be duplicated ("<name> copy"); the user's own can be edited,
  duplicated and deleted (delete also removes them from My Plan). Android
  re-seeds built-ins by name at launch and compares against built-in rows
  only. Editor: `ui/routines/RoutineEditorScreen.kt`,
  `Views/Routines/RoutineEditorView.swift` (logic in
  `Services/RoutineBuilder.swift`, `domain/RoutineFromWorkout.kt`).
  "Save as routine" is on the post-workout summary (only when the workout
  was not started from a routine) and on past workouts, with "Repeat".
- iOS traps met here: a second `.fileImporter` inside a view that already
  has one never opens (use a document picker sheet); presentation modifiers
  on a `Group` of Form rows do not show (attach each to one row); pushing
  the workout screen from the history screen's own `navigationDestination`
  hangs the app, so Repeat goes through `DeepLinkRouter.repeatWorkout`.

## This Mac

- Disk space is usually short (often under 10 GB free). Check `df -h /`
  before a build or a download and delete build folders when done. The iOS
  simulator runtime has been reclaimed by macOS when space ran low; if
  `/Library/Developer/CoreSimulator/Volumes/` is empty, ask before
  re-downloading it (about 8 GB).
- Quick space without deleting anything that has to be downloaded again:
  each simulator runtime keeps a 2 to 4 GB launch cache under
  `/Library/Developer/CoreSimulator/Caches/dyld/`. Drop the ones for
  runtimes not in use with
  `xcrun simctl runtime dyld_shared_cache remove com.apple.CoreSimulator.SimRuntime.<name>`
  (they are rebuilt when that runtime is next booted).
- Simulator taps sent right after a launch, an alert or a navigation are
  often dropped: look at the screen before repeating one.
- Temporary folders do not survive a reboot. Never promise that a build
  made today will still be there tomorrow.

## Design system

Use these; do not style screens ad hoc. The two platforms share names
where they can.

| | Android | iOS |
|---|---|---|
| Components | `ui/components/Ds.kt`: `ScreenHeader`, `DetailHeader`, `Tile`, `StatValue`, `StatRow`, `StatTile`, `PillChip`, `TagChip`, `LabelBadge`, `PrimaryButton`, `TonalButton`, `ListRow`, `RowDivider`, `Overline`, `IconBadge` | `Views/Theme/FitTheme.swift`: `Tile`, `fitCard()`, `StatValue`, `StatRow`, `PillChip`, `ListRow`, `RowDivider`, `Overline`, `IconBadge`, `PrimaryButtonStyle`, `TonalButtonStyle`, `CompactButtonStyle`, `FitFieldStyle` |
| Spacing, radii | `FitRadius` (card 20, control 12, badge 6); buttons and chips are capsules | `Fit` (gutter 20, card gap 12, section gap 24, same radii) |
| Type | `ui/theme/Type.kt`; numbers use `Numeric.hero/stat/setRow/detail`, tabular digits, sized in sp | `Font.fitSectionTitle/fitRowTitle/fitSupporting/fitMeta/fitOverline`; numbers `fitHeroStat/fitStat/fitSetNumber/fitSetHint`, SF Rounded, all Dynamic Type |
| Colours | `ui/theme/Color.kt`, `SemanticColors.kt` (`FitTrackTheme.colors.success/warning/danger/info`) | `Color+FitTrack.swift` and `FitTheme.swift` (`fitPrimary`, `fitTertiary`, `fitTrackSuccess`, `fitTrackWarning`, `fitSurfaceHigh`, `fitOutline`) |
| Motion | `ui/theme/FitMotion.kt` (`snappy`, `bouncy`, `fade`, `countUp`); `ui/components/Motion.kt` (`RollingDigits`, `rememberCountUp`) | `Views/Theme/FitMotion.swift` (`snappy`, `bouncy`, `fade`, `count`, `fitRollingDigits`, `CountingText`) |
| Haptics | `FitHaptics` via `rememberFitHaptics()` | `FitHaptics` |
| Charts | `ui/components/ProgressChart.kt` (hand-drawn, no chart library) | `Views/Theme/FitCharts.swift` (`TrendChart`, `VolumeBarChart`, `ChangeChip`; Swift Charts) |

- All motion goes through the `FitMotion` tokens and is instant when the
  system Reduce Motion / "Remove animations" setting is on. Call sites name
  the event (`setDone`, `success`, `selection`), not the generator.
- Text must survive the largest system text size; numbers scale too.
- Charts: headline number with a change chip showing the absolute change
  ("+29.5 kg", never a percentage), line over a gradient, dashed
  PR rule on strength series, rounded volume bars, drag to scrub, and
  "Log one more session to see a trend." under two points.
- The feature guide and "What's new" list live in `FeatureCatalog`
  (`ui/guide/` on Android, `Services/` on iOS). Add an entry when a
  user-visible feature ships.
- Exercise how-to text is short cue points from `exercise_cues.json`
  (bundled on both platforms), not paragraphs.

## Where things stand (2026-12-06)

Shipped on both platforms: feature tiers 1 to 3 (including CSV import,
shortcuts, widgets, watch apps), the UX review top five, the feature guide
and What's new, and all four modernize steps (shell and colours, one
component set, type scale, motion/haptics/charts), backup and restore to a
file, and the user's own routines. Neither phone has the backup and routines
build yet: both are one build behind (the iPhone's is app-only, no widget,
no watch app).

Open decisions, waiting on the owner:

- iOS widget and watch app on the devices: blocked on the owner accepting
  the Apple Program License Agreement, then the watchOS platform download.
- `AndroidManifest.xml` has `android:allowBackup="true"`, so Android's own
  backup may copy app data to the owner's Google account. Keep it (a free
  safety net) or turn it off (strictly on-device)?
- Android dependency upgrades that would allow shared-element transitions,
  newer haptics and the Live Update chip (deliberately out of step 4).

Known rough edges:

- Android: the Home tab does nothing when My Plan was opened from Home's
  setup card; Insights can show a spinner for about 30 s on the emulator;
  the streak flame bounces on cold start; chart date ticks repeat when every point is on one
  day; Android lost the Current / Best / Change row under the chart.
- Body fat accepts impossible values (for example 1880%); seen on one
  platform, check both.
- iOS: after ±15 s the rest bar's progress line is measured against the
  adjusted total.
- Not yet seen on any device: Reduce Motion behaviour, Body Metrics chart
  (behind Pro), predictive back preview on Android.
