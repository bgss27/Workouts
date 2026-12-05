# FitTrack Android: modernization review

Date: 2026-12-05. Scope: how current the Android app looks and feels, not task flow (see `ux-review-2026-11-28.md` for that). Review only; no source or build files were changed.

Conventions used below:
- `AND` = `app/src/main/java/com/fittrack/app`
- `[Mxx]` = a screenshot in `docs/ux-review/android-screenshots/`, indexed at the end
- Effort: **S** = half a day or less, **M** = one to two days, **L** = three days or more
- "Observed" means seen on the emulator; "inferred" means read from code. Section 6 lists which is which.

## 1. Verdict

FitTrack has a real identity: electric lime on near-black, big numerals, a tidy tile system. The five tab screens and the workout screen look deliberate, and Home is the best screen in the app [M02]. It does not yet feel like a 2026 Android app, for one main reason: **the identity stops at the edges of the hand-built design system.** Everything outside it is either a template default or a stock Material component in a clashing colour:

- The launcher icon is the Android Studio teal (`#008577`) with a white mark, and the app cold-starts on a white splash before cutting to a black UI, even with the phone in dark mode [M19].
- Every stock Material 3 component the app uses (filter chips, tonal buttons, segmented buttons) renders navy blue beside the lime [M11] [M07] [M08] [M25].
- Motion is close to absent: about a dozen animation call sites in 15,700 lines of UI code, nearly all fixed-duration tweens, and default cross-fades between screens.
- The charts are bare polylines with no axes [M13], the widget is a mostly empty rectangle [M21], and on a tablet the phone layout simply stretches [M24].

None of this needs a redesign. It needs the existing design language applied everywhere, then a motion and component refresh on top.

## 2. Options for a direction

One build fact first, because it changes the cost of everything: the root `build.gradle.kts` is already on **AGP 8.13.2**, Kotlin 2.1.0 and Gradle 9.0.0. The comment at `app/build.gradle.kts:94-97` that says AGP 8.7.3 is stale. AGP 8.13 supports compileSdk 36, so the first SDK step is cheaper than that comment implies.

| | A. Tighten what is there | B. Brand-first Expressive (recommended) | C. Full Material You |
|---|---|---|---|
| What it is | Keep Material 3 as is. Fix colour roles, icon, splash, charts, widget, component consistency, basic motion. | Everything in A, then move to Material 3 Expressive components and motion, keeping the Volt palette as the default. Dynamic colour becomes an opt-in theme choice. | Dynamic colour by default, stock M3 Expressive components everywhere, retire most of `Ds.kt`. |
| Upgrades needed | None | Two toolchain steps (section 3, "Tech currency") | Same as B |
| Effort | About 1.5 to 2 weeks | A plus about 2 to 3 weeks | About 3 to 4 weeks |
| Risk to user data | None | Low if Room stays on 2.6.1 through both steps | Same as B |
| Trade-off | Biggest visible gain per day. Still no springs, button groups, wavy progress or Live Updates. | Looks current and still looks like FitTrack. Costs an AGP 9 migration. | Looks like every other Material You app. The lime hero, completion states and charts all need re-deriving from an unknown wallpaper colour, and the iOS app can no longer match. |

**Recommendation: B, done as A first.** A's items need no upgrades and carry most of the visible improvement, so ship them, then take the two toolchain steps and adopt Expressive.

On dynamic colour specifically: keep the brand palette as the default and add "Match my wallpaper" as a fourth theme choice in Settings (`dynamicDarkColorScheme` / `dynamicLightColorScheme`, API 31+, no upgrade needed). The semantic colours in `SemanticColors.kt` stay fixed either way. The home-screen widget is the exception: it sits on the user's wallpaper, so it should use dynamic colour by default (recommendation 10). The fitness apps I could check keep a fixed brand accent (Hevy's July 2026 notes describe a Material 3 rebuild; a secondary source says Google's Fitbit redesign uses Expressive with a fixed accent); I could not verify Strong, Fitbod or Strava.

## 3. Top recommendations, ranked by impact for effort

### 1. Fix the first second: launcher icon and splash. **S**
- **Now (observed):** teal template icon and a white splash with the system in dark mode [M19]; the same teal icon in the widget picker [M20]. `res/values/colors.xml` sets `ic_launcher_background` to `#008577`; `res/values/themes.xml` parents `Theme.FitTrack` on `android:Theme.Material.Light.NoActionBar`; `res/mipmap-anydpi-v26/ic_launcher.xml` has no `<monochrome>` layer.
- **Change:** near-black background with a Volt mark, a `<monochrome>` layer for themed icons, and a dark splash. Since the app defaults to Dark regardless of the system, the splash should always be dark.
- **Approach:** set `android:windowBackground` and (in `values-v31`) `android:windowSplashScreenBackground` to `#0B0C10`, or adopt `androidx.core:core-splashscreen` with `Theme.SplashScreen`.
- **Needs:** nothing.
- **iOS:** check the launch screen and app icon use the same mark and colours.

### 2. Repair the colour roles so stock components stop turning navy. **S**
- **Now (observed):** `Theme.kt:22-25` maps `secondary` / `secondaryContainer` to Sky blue. Stock M3 components use `secondaryContainer` for selection, so they render navy: the days-per-week chip above a lime pill and the "Add to Plan" buttons [M11], "Cancel timer" [M07], the KG/LB toggle [M08], Home Workout chips [M25], and the time-of-day banner on the workout screen [M04] (`AND/ui/workout/ActiveWorkoutScreen.kt:454-456`).
- **Change:** make `secondaryContainer` a lime-tinted neutral and move Sky to a semantic `info` colour in `FitTrackColors`. Also give the dark scheme a real five-step surface ladder: `Color.kt` sets `DarkSurfaceContainerHighest` to the same value as `DarkSurfaceContainerLow` (`#15161C`), which flattens every stock card, sheet and menu.
- **Approach:** edit the two `ColorScheme` blocks only; about 30 call sites correct themselves.
- **Needs:** nothing.
- **iOS:** the earlier review noted `.yellow` / `.orange` / `.accentColor` leaks; same clean-up.

### 3. One component vocabulary. **M**
- **Now (observed):** three chip styles (lime `PillChip`, outlined `FilterChip`, outlined `AssistChip`), three text-field styles (filled borderless in Settings, `OutlinedTextField` in the plate calculator, log-past and check-in forms, bare fields in set rows), two card styles (bordered `Tile` at a 20 dp gutter on tab screens, default `Card` at 16 dp on History, Workout Detail, Insights, Progress, Routines), and three button shapes. See [M11] [M12] [M08]. There are also two different exercise pickers: a small `AlertDialog` in the workout (`ActiveWorkoutScreen.kt:625`, [M06]) and a bottom sheet in Log Past Workout (`LogPastWorkoutScreen.kt:413`).
- **Change:** route everything through `Ds.kt`. Use the bottom-sheet picker in both places, full height. Replace the muted olive `ExtendedFloatingActionButton` on routine detail, which covers the last card [M12], with a docked primary bar.
- **Approach now:** swap call sites to `Tile`, `PillChip`, `fitTextFieldColors()`, `PrimaryButton`. Give `PillChip` real selection semantics (`Modifier.selectable(..., role = Role.RadioButton)`): the accessibility tree currently reports the selected "All" pill as `selected=false`.
- **Approach after step 2:** use `ButtonGroup` with `ToggleButton` for the two-to-five option choices (theme, Measurements/Photos, This week/Last week, KG/LB, RPE 6 to 10). Keep the scrolling pill row for long muscle lists.
- **Needs:** nothing for the clean-up; material3 1.5 for button groups.

### 4. Real charts. **M**
- **Now (observed):** `AND/ui/components/ProgressChart.kt:60-135` draws a polyline on a `Canvas` with no axes, gridlines, dates or touch. The max and min values sit in the top corners, which reads as "76.0 … 69.7" with no meaning, and the stat row overlaps the plot [M13]. The selected exercise below it is a full-bleed olive `ListItem` with square corners.
- **Change:** y gridlines with labels, date ticks on x, a gradient area fill, point markers, a PR marker, and drag-to-scrub with a value callout and a haptic tick.
- **Approach:** either extend the existing `Canvas` (`pointerInput` + `detectDragGestures`, `Brush.verticalGradient`, `TextMeasurer`), or adopt Vico. Vico 3.4 needs compileSdk 37, so on today's toolchain extend the Canvas. The Weekly Volume range bars [M14] are already good; reuse their style for per-exercise volume.
- **Needs:** nothing for the Canvas route.
- **iOS:** Swift Charts gives the equivalent with scrubbing.

### 5. Make the rest timer the motion centrepiece. **M**
- **Now (observed):** the rest bar is static text with three text buttons (`AND/ui/components/RestTimerSheet.kt:95`, [M04]). The sheet repeats the number with outlined preset buttons and a navy cancel [M07]. The notification is a plain two-line "Resting" in the Silent group with the countdown in small header text and no actions [M09] (`AND/notifications/RestTimerNotifier.kt:69-84`).
- **Change:** show progress in the bar, roll the digits, shift colour in the last ten seconds, tick haptically for the last three. Put −15 / +15 / Skip on the notification.
- **Approach now:** `LinearProgressIndicator(progress = { … })` along the bar's top edge, `AnimatedContent` per digit with `fontFeatureSettings = "tnum"`, `NotificationCompat.Builder.addAction` and `setColor`.
- **Approach after step 1:** `NotificationCompat.ProgressStyle` plus `setRequestPromotedOngoing(true)` and the `POST_PROMOTED_NOTIFICATIONS` permission, which makes the countdown an Android 16 Live Update chip in the status bar (core 1.17, compileSdk 36). After step 2, swap to the wavy linear progress indicator.
- **iOS:** the equivalent is a Live Activity with the Dynamic Island countdown.

### 6. A motion system and real screen transitions. **M**
- **Now (inferred from code):** `AND/ui/navigation/NavGraph.kt:42` sets no transitions, so every push and every tab switch uses navigation-compose's default cross-fade. The manifest has no `android:enableOnBackInvokedCallback`, so there is no predictive back at targetSdk 35. All animation specs are `tween(…, FastOutSlowInEasing)`; the only spring is on the celebration icon. Haptics use only `LongPress` and `TextHandleMove`.
- **Change:** quick fade-through between tabs, horizontal shared-axis for pushes with predictive back, a shared element from a recent-workout row to its detail and from a routine card to its detail, `animateItem()` when sets are added or removed, and a spring on the set check.
- **Approach:** `enterTransition` / `popExitTransition` on `NavHost`; opt in to predictive back in the manifest; `SharedTransitionLayout` with `Modifier.sharedBounds`; a small `FitMotion` object of spring specs now, `MaterialTheme.motionScheme` after step 2.
- **Needs:** shared-element APIs are stable from Compose animation 1.10 and the semantic haptics (`HapticFeedbackType.Confirm`, `SegmentTick`, `ToggleOn`) arrive in Compose UI 1.8, so both come with step 1.

### 7. Numerals and type. **S to M**
- **Now (observed):** the numbers read most often, weight and reps in a set row, are 16 sp (`AND/ui/components/SetInputRow.kt:427`, [M04]). Tabular figures are applied in only two places (`RestTimerSheet.kt:128`, `ActiveWorkoutScreen.kt:359`), so other counters shift width as digits change. Everything is system Roboto.
- **Change:** set-row numerals at 20 to 22 sp; a `numeric` text-style family with `tnum` for every stat, timer and table; right-align the numbers in the Workout Detail table.
- **Approach:** add the styles beside `Typography` in `Type.kt`. Optional: bundle Google Sans Flex (open-sourced under OFL in November 2025) as a variable font for display and numerals. Bundling keeps it on-device, in line with the no-hosted-services preference; I did not verify that it supports `tnum`.
- **Needs:** nothing.
- **iOS:** `.monospacedDigit()` on the same values.

### 8. Navigation chrome: collapsing headers, large text, large screens. **M**
- **Now (observed):** `ScreenHeader` is pinned and content clips under it at a hard line [M16]. At font scale 1.3 the "Exercises" tab label wraps to two lines and pushes its icon out of line [M22], and "Add exercise" clips inside its fixed 56 dp button [M23]. On a landscape tablet the phone layout stretches edge to edge with five items spread across a bottom bar [M24].
- **Change:** let the large title scroll away and leave a compact one; stop the label wrap; use a navigation rail and a content max-width on wide screens.
- **Approach:** `LargeTopAppBar` with `TopAppBarDefaults.exitUntilCollapsedScrollBehavior()` and a transparent container (or put the header in the list as its first item); `heightIn(min = 56.dp)` instead of `height(56.dp)` in `Ds.kt:286, 313`; `NavigationSuiteScaffold` from `material3-adaptive-navigation-suite` plus `Modifier.widthIn(max = 640.dp)` on content.
- **Needs:** nothing today. Targeting API 36 makes this more pressing, because Android 16 ignores orientation and resizability restrictions on large screens.

### 9. Widget. **S to M**
- **Now (observed):** the picker shows a blank grid with the teal icon instead of a preview [M20]. The placed widget is a large rectangle with small text bunched in the vertical centre [M21]. It uses a hard-coded palette that follows the system day/night setting, not the app theme, and a fixed 20 dp radius (`AND/widget/FitTrackWidget.kt:67-68, 145-150`).
- **Change:** a real preview, content that fills the cell (large streak numeral, week dots, full-width Start), the system corner radius, and Material You colours.
- **Approach:** `GlanceTheme { }` with `GlanceTheme.colors`; `android:previewLayout` in `fittrack_widget_info.xml`; `@android:dimen/system_app_widget_background_radius`; a third `SizeMode.Responsive` size for 2×2. Glance 1.2.0 adds generated previews (`providePreview`) and still builds on compileSdk 35.
- **iOS:** the WidgetKit widget should get the same content hierarchy.

### 10. Workout screen Expressive pass. **M to L, after step 2**
- **Now (observed):** functional and clean after the top-five fixes [M04] [M05], but built from plain rows: outlined assist chips for Rest / Add note / How to, a circle check, an RPE row of five loose circles, two full-width buttons and a separate rest tile at the bottom.
- **Change:** one floating bottom surface holding the rest countdown and the Add / Finish actions; the check as a toggle that morphs shape and springs when ticked; RPE as a connected button group; Finish promoted only once a set is done (already in the UX review as F12).
- **Approach:** `HorizontalFloatingToolbar`, `FilledIconToggleButton` with expressive shapes, `ButtonGroup`. `LoadingIndicator` and `MaterialShapes` are still experimental in material3 1.5.0, so use them sparingly.
- **Needs:** material3 1.5.0.

### 11. Completion moments. **S to M**
- **Now (observed):** a dialog card over the dimmed workout with confetti in pink, purple and yellow that match nothing else in the app [M10]; two `LongPress` buzzes (`AND/ui/workout/PostWorkoutCelebration.kt:55-57`).
- **Change:** a full-screen summary with numerals that count up, brand-coloured confetti (Volt, white, Sky), the PR row as the hero when there is one, and a single `Confirm` haptic.
- **Approach:** `Animatable` for the count-up, Konfetti `colors = listOf(Volt, …)` at `PostWorkoutCelebration.kt:75`, shared-element transition from the Finish button.
- **Needs:** nothing; `Confirm` haptic comes with step 1.

### 12. Paywall, empty states and the Insights loader. **M**
- **Now (observed):** the paywall is a star icon, a bullet list and three radio cards [M17]; the price still reads "$29.99/yr / year" (`AND/ui/paywall/UpgradeScreen.kt:86`). Every empty state is the same static icon badge, title and button [M01]. Insights shows a spinner and "Running ML analysis…" for several seconds, under the title "ML Insights".
- **Change:** lead the paywall with what Pro looks like (a short carousel of the Insights, Weekly Volume and Body screens), make the plan cards selectable without a radio button, and pin the CTA with the price. Replace empty states with a ghost preview of the content that will appear. Replace the spinner with skeleton cards.
- **Approach:** `HorizontalPager` today (already used in the app) or the M3 carousel; `Modifier.selectable` on plan cards; a `placeholder`-style shimmer drawn with `Brush.linearGradient`.
- **Needs:** nothing.
- **iOS:** the paywall should share the same structure and feature list.

### Tech currency: what the upgrades cost

| Step | Change | Unlocks | Risk |
|---|---|---|---|
| 0 | None | Recommendations 1 to 4, 7 to 9, 11, 12, and the "now" halves of 5 and 6 | None |
| 1 | compileSdk and targetSdk 36 on the existing AGP 8.13.2; Compose BOM 2026.06.01 (material3 1.4.0, Compose UI 1.11); core 1.17; Health Connect client 1.1.0; Glance 1.2.0 | Semantic haptics, stable shared elements, `MotionScheme`, Live Update notifications, stable Health Connect, generated widget previews | Low. Targeting 36 turns predictive back on by default and removes the edge-to-edge opt-out; the app is already edge-to-edge and uses `BackHandler`, so both should be fine. Health Connect 1.1.0 changes `Metadata` construction. |
| 2 | AGP 9.x (9.3.1 or later for compileSdk 37.1), a newer Gradle, Kotlin 2.2 with matching KSP, compileSdk 37; Compose BOM 2026.12.00 (material3 1.5.0) | Stable Expressive components (`ButtonGroup`, `SplitButton`, `ToggleButton`, wavy progress, floating toolbars, expressive theming), Vico 3.x, custom predictive-back transitions in navigation-compose 2.10 | Medium. AGP 9 is a major version and touches both the `app` and `wear` modules. |

Notes on these steps:
- Google Play has required targetSdk 36 for new apps and updates since 2026-08-31, so step 1 is needed before the next Play upload regardless of this review.
- Version requirements come from release notes and library metadata read today. The material3 notes conflict on whether 1.5.0 itself needs compileSdk 37, but Compose UI 1.13 does. Confirm each step with a dry-run build before committing to it.
- **Data safety:** none of this touches Room. Keep Room on 2.6.1 through both steps and treat any Room upgrade (2.8.5 is current; Room 3 is a separate package, not an upgrade) as its own change. After the Kotlin/KSP bump in step 2, check that `app/schemas/…/12.json` is byte-identical, then install over a schema-12 database on an emulator with `adb install -r` before the phone sees the build. The code has no destructive-migration fallback today; keep it that way.
- Not worth doing now: per-app language. There is no `localeConfig` and no `stringResource` call anywhere, so every string is hard-coded in Kotlin; extracting them is an L on its own and only pays off if you localise.

## 4. Screen-by-screen notes

- **Home** [M01] [M02] [M03]: the strongest screen. The four unlabelled header icons are the weakest part visually as well as for discovery. The plan row is a natural shared-element source. In light mode the forest-green buttons sit beside a neon-lime hero and read as two brands; pick one green family for light.
- **Active workout** [M04] [M05] [M23]: clear hierarchy, 48 dp targets, labelled controls. Numerals are too small, the rest bar is static, and the time-of-day banner is the only navy object on the screen.
- **Exercise picker** [M06]: a small dialog whose list background does not match the dialog surface. Replace with the full-height sheet.
- **Rest timer sheet and plate calculator** [M07] [M08]: stock outlined buttons, outlined fields and navy accents; the two least on-brand surfaces in the workout.
- **My Plan**: consistent with Home. The numbered exercise lists are dense but legible.
- **Calendar** [M15]: clean and well spaced. The day-detail card could show the workout's exercises instead of "Workout complete".
- **Exercises**: good search field and pill row; the expanded card's start/end photo pager is a nice touch. Rows without a loaded thumbnail show a grey dumbbell placeholder [M06].
- **Routines and routine detail** [M11] [M12]: the least consistent screens. Two chip rows in two styles, navy buttons, olive header cards, and a FAB covering content.
- **Progress** [M13]: see recommendation 4.
- **Insights and Weekly Volume** [M14]: Weekly Volume is good. Insights is a single default card after a long spinner, and still titled "ML Insights" (`AND/ui/insights/MuscleInsightScreen.kt:46`).
- **Body metrics and photos**: the gradient "Latest" hero works. The check-in sheet is a stack of outlined fields in a different style from Settings. It also accepted a body-fat value of 1880 % during this review.
- **History and Workout Detail**: default cards, 16 dp gutter, a plain left-aligned table. Functional but generic.
- **Settings** [M16]: well grouped. The theme picker is three pills; it is where the wallpaper-colour option belongs.
- **Paywall** [M17]: see recommendation 12.
- **Feature guide and What's new** [M18]: clear and on-brand. The sheet would benefit from the same icon-badge motion as the rest of the app, nothing more.
- **Home Workout sheet** [M25]: navy chips, and "Generate workout" is cut off at the sheet's initial height; open it fully expanded (`skipPartiallyExpanded = true`).
- **Widget** [M20] [M21]: see recommendation 9.

## 5. What already looks good and should be kept

- The Volt-on-near-black identity and the dark-first default. It is distinctive and holds contrast.
- The gradient progress hero on Home and its numerals-first layout.
- The `Tile` / `IconBadge` / `ListRow` system on the tab screens and Settings.
- The Weekly Volume range bars.
- The set row after the top-five fixes: 48 dp targets, a clear completed state, and proper TalkBack labels ("Set 1, Working, change type or delete", "Mark set complete", "Rest 15 seconds less").
- The rest bar's position in thumb reach with −15 / +15 / Skip.
- Edge-to-edge on pushed screens, and status-bar icons that follow the app theme.
- Stock Material date and time pickers, themed correctly.
- The Feature guide and What's new sheet.
- Font scaling at 1.3 holds everywhere except the two clipping cases in recommendation 8.

## 6. What was verified and what was not

**Observed on an emulator** (Pixel 7 profile, Android 15 / API 35, the existing debug APK, which includes the new guide):
- Empty and populated states of Home, My Plan, Calendar, Exercises and Settings.
- A full workout: picker, set entry, rest bar, rest sheet, plate calculator, exercise and set-type menus, how-to, finish dialog, celebration with and without a PR, and the rest-timer notification.
- Log Past Workout with its date and time pickers; Progress charts with three data points; History; Workout Detail; Insights and Weekly Volume (debug Pro on); Body Metrics and Photos; Routines and routine detail; paywall; Feature guide; What's new; Home Workout sheet.
- Dark and light themes (in-app System setting plus `cmd uimode night`), font scale 1.3 on Home, the workout and the celebration, cold start in both system modes, the widget in its picker and placed in dark and light, and a landscape tablet size via `wm size`.
- The accessibility tree via `uiautomator` (labels, sizes, selected state).

**Inferred from code, not seen:**
- Screen transitions and their timing, predictive back, and haptic behaviour (stills only; headless emulator).
- The themed-icon result (no `<monochrome>` layer in the XML).
- Per-app language support.

**Not checked:**
- TalkBack spoken output and Switch Access.
- Font scale above 1.3, display-size scaling, high-contrast text.
- A real foldable or tablet; the tablet shot is a resized phone image.
- Android 16 or 17 behaviour (only the API 35 image is installed), including Live Updates.
- The Wear OS app, launcher shortcuts, Health Connect screens and real purchase flows.
- Exercise photos offline.
- Whether the step 1 and step 2 dependency sets actually build; nothing was compiled.

## Screenshot index

All in `docs/ux-review/android-screenshots/`.

| Ref | File | Shows |
|---|---|---|
| M01 | m01-home-empty-dark.png | Home, fresh install, dark |
| M02 | m02-home-plan-dark.png | Home with a plan and workouts, dark |
| M03 | m03-home-light.png | Home, light |
| M04 | m04-workout-dark-restbar.png | Workout with target chip, completed set, rest bar |
| M05 | m05-workout-light.png | Same, light |
| M06 | m06-exercise-picker-dialog.png | Add Exercise dialog |
| M07 | m07-rest-timer-sheet.png | Rest timer sheet |
| M08 | m08-plate-calculator-sheet.png | Plate calculator sheet |
| M09 | m09-rest-notification.png | Rest-timer notification in the shade |
| M10 | m10-celebration.png | Workout complete dialog with confetti |
| M11 | m11-routines-mixed-chips.png | Routines list: navy and lime chips, navy buttons |
| M12 | m12-routine-detail-fab.png | Routine detail with FAB over content |
| M13 | m13-progress-chart.png | Progress charts |
| M14 | m14-weekly-volume.png | Weekly Volume |
| M15 | m15-calendar.png | Calendar with workouts |
| M16 | m16-settings-theme.png | Settings, theme picker, content clipped under header |
| M17 | m17-paywall.png | Upgrade screen |
| M18 | m18-whats-new-sheet.png | What's new sheet |
| M19 | m19-splash-white.png | Cold-start splash with the system in dark mode |
| M20 | m20-widget-picker-preview.png | Widget picker entry and preview |
| M21 | m21-widget-dark.png | Placed widget, dark |
| M22 | m22-font130-home.png | Home at font scale 1.3 (tab label wraps) |
| M23 | m23-font130-workout.png | Workout at font scale 1.3 ("Add exercise" clips) |
| M24 | m24-tablet-landscape-home.png | Home on a landscape tablet size |
| M25 | m25-home-workout-sheet.png | Home Workout sheet, CTA cut off |
