# FitTrack iOS: modern-look review

5 December 2026. Visual design and iOS feel only; task flow was covered in `ux-review-2026-11-28.md` and is not repeated here.

Reviewed on an iPhone 17 Pro simulator running iOS 26.3 (the only runtime installed), from a Debug build of the current working tree, plus a read of every view file. Screenshots are in `ios-screenshots/`. Anything marked *inferred* was not seen on screen.

---

## 1. Verdict

FitTrack has a good identity (near-black surfaces, one lime accent, rounded numerals) but it is only half applied, and the half that is applied fights iOS 26. The single biggest reason the app does not feel current is one function: `FitAppearance.apply()` paints opaque custom navigation and tab bar appearances, and on iOS 26 that makes the large title disappear on every scrolling screen (a blank band sits where "FitTrack", "Calendar", "Settings" should be), cuts scrolling content off with a hard edge, and puts a dark slab on top of the system's glass sheets. I confirmed this by removing that one call in a scratch copy: titles and the scroll-edge blur came straight back. Behind that sit three more causes: white text on lime (1.18:1, unreadable on the paywall's main button), two visual languages side by side (blue-black custom tiles next to neutral-grey system lists, eleven corner radii, three button shapes), and type that is too small and does not scale (65% of all text styles are 11 to 12 pt; stat numerals are a fixed 26 pt). Fix the bars, the lime pairing, the type scale and the card system, and the app will look like a 2026 iOS app without a redesign.

---

## 2. Proposed visual direction

**Principle: the system owns the chrome, the theme owns the content.** Bars, sheets, alerts, menus and standard controls stay stock, so they are Liquid Glass on iOS 26 and standard materials on iOS 17 and 18 with no extra code. Apple's guidance is to remove custom bar and sheet backgrounds and to keep glass for the control layer only; content stays opaque. FitTrack's tiles are content, so they stay as quiet, flat, themed surfaces. Hevy, Strong and other trackers have already shipped this split.

### Type scale

All Dynamic Type styles, no fixed sizes. Numbers are always SF Rounded, bold, monospaced digits.

| Role | Style | Now |
|---|---|---|
| Screen title | system large title (stock weight) | invisible on iOS 26; 32 pt heavy via UIKit |
| Section heading | `.title3.weight(.semibold)` | `.headline` |
| Row or card title | `.body.weight(.semibold)` (17 pt) | `.subheadline.bold()` (15 pt) |
| Supporting text | `.subheadline` (15 pt), secondary colour | `.caption` (12 pt) at 60% opacity |
| Meta, timestamps, units | `.footnote` (13 pt) | `.caption2` (11 pt) |
| Overline, badges | `.caption.weight(.semibold)`, tracking 1.2, capped at xxxLarge | `.caption2` uncapped |
| Hero stat | `.system(.largeTitle, design: .rounded).bold()` | fixed 26 pt |
| Tile stat, timers | `.system(.title, design: .rounded).bold()` + `.monospacedDigit()` | fixed 26 pt, or SF Pro `.title2` |
| Set-row numerals | `.system(.title3, design: .rounded).weight(.semibold)` | mixed |

### Colour roles

| Role | Dark | Light | Rule |
|---|---|---|---|
| Accent fill | lime `#C6FF4A` | forest `#1F7A1F` | one filled accent control per screen |
| Ink on accent | `#0B1A00` | white | never white on lime |
| Accent as text or icon | lime | forest | interactive things and the one key stat only |
| Completion | lime | forest | same colour as the accent; retire the separate Material green in the workout |
| Secondary text | `fitOnSurfaceVariant` | same token | one grey; no `.opacity()` greys |
| Categories (steps, volume, tips) | `fitSecondary`, `fitTertiary` | same | no raw `.blue`, `.teal`, `.yellow`, `.orange` |
| Danger | `fitTrackDanger` | same | destructive actions, missed days |
| Field fill | raise to about `#2A2C38` | `fitSurfaceHigh` | 1.30:1 against the card, up from 1.14:1 |

Keep forest green fills in light mode: a lime fill on a white card is 1.18:1 at its edge, so the button shape would vanish.

### Materials, radii, spacing

- **Materials:** none in content. Remove the one `.ultraThinMaterial` tile on Home. Glass appears only where the system puts it, plus one custom bottom action bar in the workout.
- **Radii, all `.continuous`:** card 20, control and field 12, buttons and chips capsule, small badge 6. On iOS 26 inner shapes can use `ConcentricRectangle()` so they follow the card.
- **Spacing:** 4-pt grid. Screen gutter 20 everywhere (Home currently uses 16). 12 between tiles, 24 between sections, 16 inside tiles.
- **Elevation:** no shadows; depth comes from surface steps and the system's glass.

### Motion

1. Numbers animate as numbers (`.contentTransition(.numericText())`).
2. State changes are springs (`.snappy` for controls, `.bouncy` for celebration); no linear fades.
3. Every completion has a matched symbol effect and haptic.
4. Navigation into detail zooms from its source where available.
5. Everything respects Reduce Motion.

---

## 3. Top recommendations, ranked by visual impact for effort

### 1. Give the bars and sheets back to the system. Effort S.

- **Now:** `FitAppearance.apply()` (`Views/Theme/FitTheme.swift:258-275`, called at `FitTrackApp.swift:44`) sets opaque `UINavigationBarAppearance` and `UITabBarAppearance`. On iOS 26.3 the large title is missing on Home, Calendar, Exercises, Settings, Insights, Routines, Upgrade and the Add Exercise sheet, leaving a 55 to 110 pt empty band ([01](ios-screenshots/01-home-empty-dark.png), [15](ios-screenshots/15-home-populated-dark.png), [19](ios-screenshots/19-insights-empty-dark.png), [20](ios-screenshots/20-paywall-top-dark.png), [23](ios-screenshots/23-home-light.png)). Scrolling content is cut by a hard-edged slab ([06](ios-screenshots/06-settings-scrolled-dark.png), [13](ios-screenshots/13-workout-bottom-stack-dark.png)). Glass sheets get an opaque dark header ([12](ios-screenshots/12-plate-calc-sheet-dark.png), [08](ios-screenshots/08-exercise-picker-dark.png)).
- **Proof:** with that one call commented out in a scratch copy, the large title renders and content scrolls under the bar with the system blur ([30](ios-screenshots/30-experiment-system-bars-home-dark.png), [31](ios-screenshots/31-experiment-system-bars-settings-dark.png)). I removed the whole function; which of its lines is responsible was not isolated.
- **Change:** delete the function and its call. Keep `.tint(Color.fitPrimary)`. Also drop the hand-made bar backgrounds (`Color.fitBackground.opacity(0.96)` at `ActiveWorkoutView.swift:314-344` and `GuideView.swift:169`) and the opaque backgrounds inside sheets (for example the `Form` in `WorkoutControls.swift` `ExerciseNoteSheet`).
- **SwiftUI:** nothing to add for the base fix. Optional on iOS 26: `.tabBarMinimizeBehavior(.onScrollDown)` on the `TabView` in `ContentView.swift`, and `.scrollEdgeEffectStyle(.soft, for: .top)` where a softer edge is wanted.
- **Availability:** the deletion is iOS-17-safe (17 and 18 fall back to the standard translucent bar; *inferred*, no 17 runtime to check). The two optional modifiers need `if #available(iOS 26, *)`.
- **Android:** no change; Android already shows its large titles.

### 2. Never put white on lime. Effort S.

- **Now:** white on `#C6FF4A` is 1.18:1. Seen on "Subscribe Now" and both plan badges ([21](ios-screenshots/21-paywall-tiers-dark.png)), "Browse Routines" ([02](ios-screenshots/02-myplan-empty-dark.png)), the selected calendar day ([03](ios-screenshots/03-calendar-dark.png)), the selected RPE chip ([13](ios-screenshots/13-workout-bottom-stack-dark.png)) and the "All" filter chip ([18](ios-screenshots/18-progress-chart-dark.png)). Light mode is fine at 5.44:1 ([22](ios-screenshots/22-paywall-tiers-light.png)), which is why it was missed. Sources: eight lime `.borderedProminent` buttons (`UpgradeView.swift:141`, `MyPlanView.swift:17,52`, `HomeView.swift:551`, `CalendarView.swift:195`, `RoutineListView.swift:74`, `SettingsView.swift:236,380`) and hard-coded `.white` labels (`UpgradeView.swift:266`, `HomeView.swift:364,917`, `InsightsView.swift:149,173`, `ActiveWorkoutView.swift:1683-1684,1705`, `CalendarView.swift:308,313`, `RoutineListView.swift:270-271`).
- **Change:** every lime fill takes `Color.fitOnPrimary` ink (15.3:1 in dark, white in light, already defined).
- **SwiftUI:** replace `.borderedProminent` with the existing `PrimaryButtonStyle`, and replace `.foregroundColor(.white)` on accent backgrounds with `.foregroundStyle(Color.fitOnPrimary)`. Fold the five chip implementations (`PillChip`, `FilterChipView`, `LogPastFilterChip`, `ProgressionChip`, `OpenPill`) into `PillChip` so this cannot regress.
- **Availability:** iOS-17-safe.
- **Android:** none; Android already pairs lime with dark ink.

### 3. Workout screen: one bottom bar, no tab bar, calmer top bar. Effort M.

- **Now:** up to four layers stack at the bottom: rest bar, Add exercise and Finish, the floating tab bar, and the keyboard's Next and Done pill overlapping the tab bar ([13](ios-screenshots/13-workout-bottom-stack-dark.png)). At a large text size that stack covers about 40% of the screen ([25](ios-screenshots/25-workout-ax2-light.png)). The top bar holds a back chevron, a lime "Discard" right beside it, the title, a timer and an unexplained `f(x)` glyph. The view also creates its own `NavigationStack` while already pushed (`ActiveWorkoutView.swift:201`).
- **Change:** hide the tab bar during a workout. Merge the rest bar and the action bar into one bar: countdown and Skip on the left while resting, Add and Finish always on the right. Move Discard and Plate calculator into one ellipsis menu, with Discard destructive. Mark the default action in the "Finish workout?" alert, where Cancel and Save currently look identical.
- **SwiftUI:** `.toolbar(.hidden, for: .tabBar)`; `Menu` with `Button(role: .destructive)`. Bottom bar: on iOS 26 `safeAreaBar(edge: .bottom)` holding a `GlassEffectContainer`, Finish as `.buttonStyle(.glassProminent)` tinted lime with dark ink, Add as `.buttonStyle(.glass)`; on iOS 17 keep `safeAreaInset` with `.background(.bar)`.
- **Availability:** hiding the tab bar, the menu and the merge are iOS-17-safe; the glass bar needs `if #available(iOS 26, *)`.
- **Android:** apply the same merge if the rest bar and action bar are separate rows there (not compared in this review).

### 4. A real type scale, scalable numerals, one secondary colour. Effort M.

- **Now:** 222 of 342 font calls in `Views/` are `.caption` or `.caption2`; `.body` appears five times. `StatValue` is a fixed 26 pt (`FitTheme.swift:133-149`), so at accessibility sizes the labels outgrow the numbers and collide into "ELAPSEDDONE" ([25](ios-screenshots/25-workout-ax2-light.png)), and Home's quick actions break mid-word: "Work-out", "Rou-tines", "Progres-s" ([28](ios-screenshots/28-home-quick-actions-ax2-light.png)). Secondary text is made three ways: `.opacity()` 51 times, `.secondary` 66 times, `fitOnSurfaceVariant` 37 times. The rest countdown is SF Pro while the elapsed timer beside it is SF Rounded ([10](ios-screenshots/10-workout-set-done-rest-dark.png)).
- **Change:** adopt the scale in section 2. One secondary colour. All numerals rounded, bold, monospaced.
- **SwiftUI:** `Font.system(.title, design: .rounded).bold()` with `.monospacedDigit()` in `StatValue`; `@ScaledMetric(relativeTo:)` for icon and tap-target sizes; `@Environment(\.dynamicTypeSize)` with `isAccessibilitySize` (or `ViewThatFits`) to switch the three stat columns and the four quick actions to a vertical or 2 by 2 layout; `.dynamicTypeSize(...DynamicTypeSize.xxxLarge)` on overlines only.
- **Availability:** iOS-17-safe.
- **Android:** worth mirroring the role-to-size mapping; Android text sizes were not measured here.

### 5. One card, four radii, one button shape. Effort M.

- **Now:** `Tile` is used in four files; 18 other cards are hand-rolled `.background(Color.fitSurfaceLow).cornerRadius(n)`. There are eleven distinct radii and 49 non-continuous `.cornerRadius()` calls. Home shows four card treatments in one scroll: radius 12 borderless, a greyer material upsell, a radius 20 bordered tile, radius 10 quick actions ([15](ios-screenshots/15-home-populated-dark.png)). The workout screen mixes radius-14 slabs, capsules and radius-12 buttons next to the system's capsule chrome ([13](ios-screenshots/13-workout-bottom-stack-dark.png)).
- **Change:** every card goes through `Tile`. Radii from section 2. All buttons become capsules so they match iOS 26 controls.
- **SwiftUI:** change `PrimaryButtonStyle` and `TonalButtonStyle` to `Capsule()`; replace `.cornerRadius(n)` with `.clipShape(RoundedRectangle(cornerRadius:, style: .continuous))` via `Fit` constants. On iOS 26, `ConcentricRectangle()` for shapes nested in a tile.
- **Availability:** iOS-17-safe; `ConcentricRectangle` needs `if #available(iOS 26, *)`.
- **Android:** buttons are already capsules; align the card radius token only.

### 6. Put lime on a budget; one "done" colour; no stray system colours. Effort S to M.

- **Now:** the workout screen has eleven lime elements at once: Discard, timer, `f(x)`, elapsed, RPE chip, Add set, Done, Skip, Finish, the tab, the weather icon ([13](ios-screenshots/13-workout-bottom-stack-dark.png)). Every row title in the exercise picker is lime because rows are tinted `Button`s (`ActiveWorkoutView.swift:480-518`, [08](ios-screenshots/08-exercise-picker-dark.png)); every Exercises row has a lime subtitle ([04](ios-screenshots/04-exercises-dark.png)). Completed sets use Material green beside lime, so the screen has two greens, and the check is white on that green at 2.36:1 ([10](ios-screenshots/10-workout-set-done-rest-dark.png)). 25 raw system colours appear: blue steps and volume badges ([15](ios-screenshots/15-home-populated-dark.png), [19](ios-screenshots/19-insights-empty-dark.png)), yellow star and trophy ([20](ios-screenshots/20-paywall-top-dark.png)), orange, teal, red.
- **Change:** lime is for the one primary action, completion, and the key stat. Row titles are primary, subtitles secondary. Completion is a lime check with dark ink and a 12% lime row tint. Category badges use `fitSecondary` and `fitTertiary`. The Pro star becomes lime.
- **SwiftUI:** `.buttonStyle(.plain)` or `.foregroundStyle(.primary)` on picker rows; `IconBadge` with theme tints in place of raw colours; `SetCompleteButton` (`ActiveWorkoutView.swift:1634-1666`) switches to `fitPrimary` and `fitOnPrimary`.
- **Availability:** iOS-17-safe.
- **Android:** already uses lime for completion; check the same raw-colour badges there.

### 7. Give Home a hero. Effort M.

- **Now:** eight dark boxes of equal weight; the first is a setup prompt, the second an upsell; nothing says "start here" ([15](ios-screenshots/15-home-populated-dark.png)). The four quick actions are small cards of unequal height with misaligned 12 pt labels.
- **Change:** top tile is today's session with one full-width lime "Start workout" button, the only lime fill on the screen. Progress tile next, with larger numerals and a seven-dot week strip. Quick actions become a 2 by 2 grid of equal tiles with an `IconBadge` and a 15 pt semibold label. Upsell drops to a slim row at the bottom.
- **SwiftUI:** `Grid` or `LazyVGrid` with two flexible columns; `Tile`; `StatValue` at hero size. On iOS 18 and later, `.matchedTransitionSource(id:in:)` on a recent-workout row with `.navigationTransition(.zoom(sourceID:in:))` on its detail.
- **Availability:** iOS-17-safe; the zoom needs `if #available(iOS 18, *)`.
- **Android:** Android already has hero tiles and a gradient progress card; this brings iOS level with it.

### 8. Rebuild the set row and its fields. Effort M.

- **Now:** fields are 1.14:1 against their card and nearly disappear in dark ([10](ios-screenshots/10-workout-set-done-rest-dark.png)). RPE chips use `Color(.tertiarySystemBackground)` (`ActiveWorkoutView.swift:1683,1722,1743`): neutral grey beside blue-black fields in dark, and white on white, so invisible, in light ([24](ios-screenshots/24-workout-light.png)). Stray list separators with uneven insets cut through the card, and the exercise header floats outside it.
- **Change:** field fill about `#2A2C38` with a 1 pt outline and a 2 pt lime ring when focused. RPE as a connected capsule group in `fitSurfaceHigh`. No separators inside the card. Header inside the card. Numerals at title3 rounded.
- **SwiftUI:** `.listRowSeparator(.hidden)` and `.listRowBackground(Color.clear)`, or move from `List(.insetGrouped)` to `ScrollView` with `LazyVStack` of `Tile`s; `@FocusState` to drive the ring.
- **Availability:** iOS-17-safe.
- **Android:** the field-contrast token is shared, so change it on both.

### 9. Motion and feedback pass. Effort S to M.

- **Now:** zero `symbolEffect`, zero `contentTransition`, zero `sensoryFeedback`, zero Reduce Motion checks; two springs in the whole app; haptics are eight scattered UIKit generator calls. Ticking a set is an instant swap.
- **Change and SwiftUI:** `.contentTransition(.numericText(countsDown: true))` on the rest countdown, elapsed time and Home stats. `.contentTransition(.symbolEffect(.replace))` on the set check with `.sensoryFeedback(.success, trigger:)`. `.symbolEffect(.bounce, value:)` on the streak flame and the celebration seal. `withAnimation(.snappy)` for adding and removing sets and for the rest bar appearing. Gate all of it on `@Environment(\.accessibilityReduceMotion)`.
- **Availability:** iOS-17-safe. `.symbolEffect(.drawOn)` for the celebration check needs iOS 26.
- **Android:** equivalent number animation and haptics; separate work.

### 10. Style the charts. Effort M.

- **Now:** default Swift Charts: one lime dot on a full default grid, grey trailing labels, no headline number, no selection; the volume chart is one thin 60%-opacity bar ([18](ios-screenshots/18-progress-chart-dark.png); `HomeView.swift:863-883`). The Progress screen also lacks `.fitScreenBackground()`, so its body is pure black under a blue-black bar.
- **Change:** a headline above each chart (latest estimated 1RM in hero numerals with a change chip). Line with a lime-to-clear area beneath, last point emphasised. Horizontal grid lines only, three or four y values, y-axis padded to the data rather than starting at zero. Dashed rule for the personal record. Scrub to read values. Bars with rounded tops; selected bar full lime, others 35%. A friendly state for fewer than two points.
- **SwiftUI:** `AreaMark` with a `LinearGradient`, `LineMark` with `.interpolationMethod(.monotone)`, `RuleMark` with `.annotation`, `.chartXSelection(value:)`, `.chartYScale(domain:)`, `AxisMarks(values: .automatic(desiredCount: 4))`.
- **Availability:** iOS-17-safe.
- **Android:** mirror the styling in the Compose chart.

### 11. Empty states and the paywall. Effort M.

- **Now, empty states:** My Plan shows a dark grey rectangle hugging the message on a pure black screen because the background is applied to the shrink-wrapped `VStack` (`MyPlanView.swift:12-22`, [02](ios-screenshots/02-myplan-empty-dark.png)); this survives the bar fix. Insights is hand-rolled ([19](ios-screenshots/19-insights-empty-dark.png)). `ContentUnavailableView` is used nowhere.
- **Now, paywall:** a 60 pt system-yellow star, no title, six feature rows pushing plans below the fold, radio glyphs, an unreadable button, fine print at 40% opacity (3.79:1 dark, 2.82:1 light), and the tab bar still showing ([20](ios-screenshots/20-paywall-top-dark.png), [21](ios-screenshots/21-paywall-tiers-dark.png)).
- **Change:** `ContentUnavailableView` with a label, description and one action for every empty state. Paywall: present without the tab bar; a lime glow behind the brand mark instead of the star; three benefit rows; plan tiles with a 2 pt lime ring and a filled checkmark; the button pinned at the bottom; fine print at footnote size in the secondary colour at full opacity.
- **SwiftUI:** `ContentUnavailableView { Label(...) } description: { ... } actions: { ... }`; for My Plan, `.frame(maxWidth: .infinity, maxHeight: .infinity)` before `.fitScreenBackground()`. Paywall: `.toolbar(.hidden, for: .tabBar)`, `safeAreaInset(edge: .bottom)` for the button, `MeshGradient` for the glow.
- **Availability:** iOS-17-safe; `MeshGradient` needs `if #available(iOS 18, *)` with a `RadialGradient` fallback.
- **Android:** the paywall hierarchy changes apply equally; its ink colours are already right.

### 12. App icon and widget in brand colours. Effort M.

- **Now:** the icon is a blue gradient with a white dumbbell, unrelated to the lime and near-black inside the app, shipped as flat PNGs with no dark, tinted or clear variants. The widget hard-codes lime (`FitTrackWidgets.swift:30`) on `.fill.tertiary` (line 113), so in light mode lime text sits on light grey at about 1.06:1, and it ignores tinted and clear rendering (*inferred from code*; the widget was not placed on a home screen). The watch app uses system `.green`.
- **Change:** a layered icon, near-black base with a lime dumbbell layer, with all appearance variants. Widget uses asset colours with light and dark values and marks its number and button as accentable. Watch uses brand lime.
- **SwiftUI and tools:** Icon Composer `.icon` file in Xcode 26; `@Environment(\.widgetRenderingMode)`, `.widgetAccentable()`, `.containerBackground(Color.fitBackground, for: .widget)`.
- **Availability:** widget changes are iOS-17-safe. The Icon Composer file is built with Xcode 26 and Xcode generates the icons for earlier systems.
- **Android:** check that the launcher icon carries the same mark and colours (not checked here).

---

## 4. Screen-by-screen notes

**Home** ([01](ios-screenshots/01-home-empty-dark.png), [15](ios-screenshots/15-home-populated-dark.png), [23](ios-screenshots/23-home-light.png)). Blank band where the title belongs. Four card treatments. The progress tile is the best thing on the screen. "Recent Workouts" rows show the duration in lime as if tappable. Light mode is tidy but reads as a generic green app because the lime is gone. The app forces dark on first launch regardless of the system setting (`ThemeMode.defaultMode`, `FitTheme.swift:74`); defaulting to System is the iOS convention.

**My Plan** ([02](ios-screenshots/02-myplan-empty-dark.png)). The most visibly broken screen: opaque title slab, pure black body, grey rectangle, white-on-lime button. Populated state was not seen.

**Calendar** ([03](ios-screenshots/03-calendar-dark.png)). Glass toolbar buttons look right. The selected day is a rounded square 4 pt from the screen edge with a white numeral on lime; make it a circle with dark ink, inset to the gutter. In light mode the "worked out" dot on the selected day is dark green on forest green and disappears. "Start" is bare lime text and should be a button.

**Exercises** ([04](ios-screenshots/04-exercises-dark.png)). The most current-looking screen because it is a stock inset list. Lime subtitle on every row is noise. One row ("Hollow Hold") has a broken separator inset caused by a `Label` in the row.

**Settings** ([05](ios-screenshots/05-settings-dark.png), [06](ios-screenshots/06-settings-scrolled-dark.png), [31](ios-screenshots/31-experiment-system-bars-settings-dark.png)). Stock `Form`, looks native. Section header colours differ ("Help" white, others grey; `SettingsView.swift:88`). Weight and Height rows draw their separator only under the unit (`SettingsView.swift:111-123`); use `LabeledContent`. Helper text sits in rows; move it to section footers. Its neutral-grey rows next to the blue-black tiles elsewhere are the "two languages" problem; either tint with `.listRowBackground(Color.fitSurfaceLow)` everywhere or accept system grey everywhere, not both.

**Active workout** ([10](ios-screenshots/10-workout-set-done-rest-dark.png), [13](ios-screenshots/13-workout-bottom-stack-dark.png), [24](ios-screenshots/24-workout-light.png), [25](ios-screenshots/25-workout-ax2-light.png)). Covered by recommendations 3, 6 and 8. The status strip is good. The progression chip ("Target 60 kg × 9, Apply") is a nice touch but its pale green Apply pill is low contrast in light mode. An empty workout is a void: two tiles and 500 pt of nothing; it needs an empty state with an "Add exercise" action.

**Exercise picker** ([08](ios-screenshots/08-exercise-picker-dark.png)). All titles lime. Photo thumbnails with saturated red backgrounds sit beside grey placeholder glyphs; give thumbnails a common neutral backing or a monochrome treatment. The bottom glass search field is correct iOS 26 behaviour.

**Rest timer sheet** ([11](ios-screenshots/11-rest-timer-sheet-dark.png)). Looks modern: inset glass sheet, 56 pt rounded numerals. The lower half is empty and "Cancel timer" is a grey slab (`.borderedProminent.tint(.secondary)`, `ActiveWorkoutView.swift:1830`); use a smaller detent (`.height`) and a plain destructive button.

**Plate calculator** ([12](ios-screenshots/12-plate-calc-sheet-dark.png)). Two-tone: glass sheet with an opaque dark header (*inferred* to clear with recommendation 1; not re-checked). "KG" and "LB" in capitals clash with "kg" everywhere else.

**Finish and celebration** ([14](ios-screenshots/14-workout-complete-dark.png)). The lime seal with dark check is on brand. The card is a custom opaque dialog over a 55% black dim with a `.shadow`; it looks heavy beside the system alert that precedes it. Present it as a sheet with a medium detent, or keep the card and drop the shadow. The personal-record variant swaps in a system-yellow trophy; keep it lime. At large text sizes the stat numerals are smaller than their labels.

**Progress** ([18](ios-screenshots/18-progress-chart-dark.png)). Recommendation 10. "Select an exercise to view progress" still shows under an already-selected exercise's chart.

**Insights** ([19](ios-screenshots/19-insights-empty-dark.png)). Missing title, blue badge, hand-rolled empty state. Populated state not seen.

**Routines** (seen in light, no screenshot kept). Missing title. Program header tiles tinted green with indented day rows work well. "Add to Plan" capsules are white on forest and fine in light; they are `.borderedProminent` (`RoutineListView.swift:74`), so in dark they will be white on lime (*inferred*; Routines was not opened in dark).

**Paywall** ([20](ios-screenshots/20-paywall-top-dark.png), [21](ios-screenshots/21-paywall-tiers-dark.png), [22](ios-screenshots/22-paywall-tiers-light.png)). Recommendation 11.

**Feature guide and What's new** (code only). Uses theme tokens and `PrimaryButtonStyle` correctly. The "PRO" badge embeds a lock emoji in the text (`GuideView.swift:110`); use `Label("PRO", systemImage: "lock.fill")`.

**Widget, watch, icon** (code and asset only). Recommendation 12. The widget's dark-ink-on-lime button is right and should be the model for the app.

---

## 5. Keep these

- The lime and near-black identity, and the fact that `AccentColor` and `fitPrimary` already carry proper light and dark values.
- `Tile`, `Overline`, `IconBadge`, `StatValue`: the right components; they need to be used everywhere, not replaced.
- Rounded bold numerals with tracked overline labels in the progress tile and status strip.
- The streak chip: lime fill, dark ink. This is the correct pairing; copy it.
- The docked rest bar as a concept, and the 56 pt countdown in the rest timer sheet.
- The system glass toolbar buttons on Calendar and the workout screen, and the stock floating tab bar.
- The stock `Form` in Settings and the stock list in Exercises.
- The lime verified seal on the completion card.
- The sparkline on exercise rows and the share card.
- Light mode's forest green as a text and fill colour; it passes contrast everywhere it was seen.

---

## 6. What was verified, what was inferred, what could not be checked

**Seen on screen (iOS 26.3 simulator, iPhone 17 Pro, Debug build):**
- Dark theme: Home (empty and populated), My Plan (empty), Calendar, Exercises, Settings, active workout (empty, set entry, completed set with rest bar, keyboard up), exercise picker, rest timer sheet, plate calculator, finish alert, completion card, Progress, Insights (empty), paywall.
- Light theme: Settings, paywall, Home, active workout, exercise picker, Calendar (populated), Routines.
- Large text (AX2, `accessibility-large`), light theme: Home and active workout, plus the finish alert and personal-record card.
- Two short workouts were logged through the UI to get populated states.
- The bar experiment: scratch copy with `FitAppearance.apply()` commented out, rebuilt and relaunched; Home, Settings and My Plan viewed.
- 24 screenshots are saved; some screens above were viewed without keeping a screenshot.

**Computed, not eyeballed:** all contrast ratios (WCAG formula from the hex values in `FitTheme.swift`), and the counts of fonts, radii, colours and modifiers (grep over `Views/`).

**Inferred from code only:**
- How the app looks on iOS 17 and 18. No such runtime is installed, so every "iOS-17-safe" label means the API exists on 17, not that the result was seen there.
- Widget appearance in light, tinted and clear modes; the watch app; the Feature guide and What's new sheet; Body Metrics; Home Workout sheet; CSV import; populated My Plan and Insights; a progress chart with more than one data point.
- That the plate calculator's dark header disappears with recommendation 1.
- iOS 26 API behaviour for `safeAreaBar`, `GlassEffectContainer`, `tabBarMinimizeBehavior` and `ConcentricRectangle` comes from Apple's documentation, not from trying them in this project.

**Could not be checked:**
- A physical device, so no judgement on haptics, real glass refraction or outdoor legibility.
- Increase Contrast, Reduce Transparency, Reduce Motion and VoiceOver.
- iPad and landscape.
- One oddity seen once and not reproduced: after popping back from Insights, the "3 min" label on Home drew in system blue instead of lime for one screenshot.

**How the build was made:** the real scheme embeds the watch app and no watchOS runtime is installed, so the build used a scratch copy of the project with the watch embed removed. Nothing in the repository was changed apart from files under `docs/ux-review/`.
