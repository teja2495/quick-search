# Quick Search startup: consolidated findings and plan

Written 2026-12-08 against `main` at `697503990`. No app code has been changed.

This merges the four startup reviews (Opus, Fable, Neon, Astra) into one plan. Opus is the base. Each finding from the others was checked against the code before it was kept, and two claims were dropped (see the end).

**Nothing here has been measured.** "Verified" below means the code does what the finding says. It does not mean the cost is known. There are no millisecond estimates in this document on purpose: the before/after numbers will come from the measurement plan, and only measured changes will be reported.

Paths are relative to `app/src/main/java/com/tk/quicksearch/` unless they start with `app/` or `benchmark/`.

---

## How a launch works today

1. **Process start (cold only).** There is no `Application` class. androidx.startup runs `WorkManagerInitializer`, `ProcessLifecycleInitializer` and OkHttp's `PlatformInitializer` on the main thread before any activity code.
2. **`MainActivity.onCreate`** (`app/MainActivity.kt:149`). Crash handler, language, edge-to-edge, `PinnedNotifications.show`, preferences, then the overlay hand-off check (`:180`). Then it reads `searchViewModel`, which builds the **whole initial UI state on the main thread** (`SearchViewModelInitialStateFactory`). Then `setContent`, then `handleIntent`.
3. **No starting window.** The window is translucent and the v31 theme sets `windowDisablePreview` (`app/src/main/res/values-v31/themes.xml:11`). Android shows nothing after the tap until the app draws its first frame, so every millisecond before that frame is visible lag.
4. **First composition and first frame.** Several lifecycle observers register during this first composition and receive a replayed `ON_RESUME`, which restarts their work one frame later (finding D3).
5. **After the first draw** (`app/startup/StartupCoordinator.kt`). Phase 1 loads the cached app list and preferences on IO and re-runs the current query. The coordinator then waits for the keyboard inset to become non-zero (up to 350 ms), waits 32 ms more, publishes the held-back Home content and starts phase 2 and the deferred phase (`search/core/SearchStartupCoordinator.kt:55-69`). The full wallpaper loads and the wallpaper accent is computed in separate composables.
6. **The keyboard.** The search field asks for focus only after it has been laid out and the screen has recomposed (`search/searchScreen/components/SearchBar.kt:408`).

Much is already done well: post-first-draw gating, phased startup, the startup snapshot, the wallpaper preview, the `MainRootState` projection, trace markers and a baseline profile. The problems below are mostly about ordering and races, not missing infrastructure.

---

## Summary

| # | Finding | What the user sees | Confidence | Source |
|---|---|---|---|---|
| A1 | Wallpaper preview races the first frame | Flat colour, then the image fades in while the blur animates up from 0 | Certain it can happen; how often is unmeasured | All four |
| A2 | Launch cover over the system wallpaper | Monochrome gradient, then a 700 ms dissolve | Certain (by design) | All four |
| A3 | Accent and status bar colour resolved after the first frame | Colours change and bar icons flip during the keyboard slide | Certain | Fable, Opus, Neon |
| A4 | Snapshot appearance values win over live preferences | Wrong dimming or blur after a light/dark switch, then a snap | Certain about the code; only visible after a change | Neon |
| A5 | Preview-to-full swap, frosted cards, pixel scan in composition | A second sharpness change; cards turn frosted late | Certain | Fable, Opus, Neon |
| B1 | Focus requested after layout | Keyboard starts later than it could | Certain; gain likely small | All four |
| B2 | Heavy work released 32 ms into the keyboard slide | Keyboard animation competes with grid and phase 2 | Certain about timing; stutter unmeasured | Fable, Astra, Opus, Neon |
| B3 | Per-frame relayout during the IME slide outside one-handed mode | Possible missed frames during the slide | Certain about the structure; cost unmeasured | Neon, Opus |
| B4 | Startup typing hazards | A fast backspace may be undone; alias typed early gets incomplete results | Plausible; needs reproduction | Neon, Opus |
| C1 | App grid and Home sections arrive late and expand | Home fills in during the keyboard slide and moves | Certain | Fable, Opus, Neon |
| C2 | Layout changes after the first frame (pill, engine strip, widgets, `key(...)`) | Home or the search bar shifts | Certain for each mechanism | Opus, Neon |
| D1 | Initial state built on the main thread | Later first frame on cold start | Certain about the work; cost unmeasured | All four |
| D2 | ViewModel `init` builds handlers eagerly | Later first frame on cold start | Certain about the work; cost unmeasured | Fable, Opus, Neon |
| D3 | Replayed `ON_RESUME` restarts observers on frame 2 | Duplicate work during the first frames | Certain | Neon |
| D4 | Main-thread binder calls in the first commit | Small delays on frames 1–2 | Certain they exist; each small | Neon, Fable, Opus |
| D5 | Pinned notifications posted in `onCreate` | Later first frame on every activity creation | Certain; cost unmeasured | All four |
| D6 | WorkManager initialised at process start | Later cold start | Certain; cost unmeasured | Opus |
| D7 | Whole-tree recomposition per startup state update | Long frames during launch, mostly in the overlay | Certain about the structure; cost unmeasured | Fable, Neon |
| E1 | Overlay mode starts `MainActivity` first | Slower overlay open from the app icon | Certain | Fable, Opus |
| E2 | Overlay re-sets content on every reopen and waits 32 ms | Slower, heavier warm overlay opens | Certain | Astra, Opus, Neon |
| F1 | Caches cleared at `TRIM_MEMORY_BACKGROUND` | Warm starts redecode the wallpaper and icons | Certain about the code; frequency unmeasured | Fable, Opus |
| G1 | Baseline profile stale, skips the common launch, missing for F-Droid | Slower cold start in release builds | Likely | Fable, Opus |
| G2 | Benchmark can't produce the requested comparison | No before/after numbers | Certain | Fable, Astra, Opus |

---

## A. The background isn't final on the first frame

### A1. The wallpaper or custom image can miss the first frame

- **Found:**
  - The 720 px startup preview JPEG is decoded on `Dispatchers.IO`, starting from the ViewModel constructor (`search/core/SearchViewModelInitialStateFactory.kt:91-100`).
  - The first composition only *peeks* at it, and `peek` never waits (`shared/util/StartupBackgroundPreview.kt:38-43`). If the decode hasn't finished, `isAwaitingStartupImage` styles the screen for an image but there are no pixels yet, and `search/searchScreen/SearchScreenBackground.kt` draws its fallback, a solid `colorScheme.background`.
  - When the bitmap lands, `SearchScreenBackground.kt:69-92` animates the wallpaper alpha 0→1, the fallback alpha 1→0, the tint, **and the blur radius from 0 to its target**. The user sees a flat colour, then a sharp image, then a blurred one.
  - Same path for System wallpaper (with read permission) and Custom image, in `MainActivity`, `HomeActivity` and the overlay. On `HomeActivity` with blur, the user can see the sharp system wallpaper first, then the blurred bitmap.
  - The prefetch starts only when the optional Home snapshot has a matching preview path (Astra), so a missing or invalidated snapshot also loses the preview.
- **Plan:**
  1. Keep the preview path and its key (wallpaper ID or image URI) in the small bootstrap preferences, independent of the Home snapshot, and start the decode at the very top of `onCreate`.
  2. At first composition, if that decode is still running, wait for it for a short bounded time (cap decided by measurement). Return immediately when there's no preview file. Never decode a full bitmap on the main thread.
  3. Save the preview at the size and blur it's drawn with. When the bitmap is present on the first frame, snap alpha and blur to their targets. If it arrives late, fade only the alpha, with the blur already at target. Keep the current animations for changes made in Settings.
- **Expected impact:** The image is in the first frame on every launch that has a preview. The cap trades a little first-frame time for a background that never changes after it appears.
- **Risk:** Low to medium. The wait must be bounded and must never block on a missing or corrupt file. Check restored settings, revoked URI access, wallpaper changes while stopped, orientation and memory trim.

### A2. System wallpaper without read permission: a Monochrome gradient, then a dissolve

- **Found:** `app/LaunchTransitionCover.kt:31-90`, used at `app/MainActivity.kt:133`, `:262` and `:420`. When `MainActivity` shows the System wallpaper and can't read its pixels, the root is covered with the Monochrome theme gradient until `onEnterAnimationComplete` (or 800 ms), then it fades over `DurationExtraLong` (700 ms). `onStart` re-arms it, so warm starts get it too. It exists because the window is translucent and the previous app showed through.
- **Why the obvious fix isn't enough:** `updateSystemWallpaperWindowFlag` already calls `setTranslucent(false)` in `onCreate` on API 30+ (`app/MainActivity.kt:540`), but per the code comment the system only respects it after the opening transition.
- **Plan:** Measure first, then pick:
  - **(a) Preferred:** Record frame by frame on API 30+ to see whether anything still shows through now that `setTranslucent(false)` runs before the window attaches. If nothing does, drop the cover on API 30+ and keep it for API 29 and below.
  - **(b)** If something does show through, keep the cover but paint it from `WallpaperManager.getWallpaperColors()` (no permission needed) and shorten the fade.
  - **(c) Not recommended:** Route launcher launches to an opaque activity like `HomeActivity`. That changes task and instance behaviour: two search surfaces could be alive, and back-stack and Recents behaviour would change.
- **Expected impact:** With (a), the wallpaper shows from the first frame and the dissolve goes away. With (b), it's much less noticeable but still a change.
- **Risk:** Medium for (a): if the previous app does show through, it flashes for a frame or two, which is why (a) is gated on the recording. Low for (b). The platform starting window and the first app frame are checked separately, before and after Android 12.

### A3. The accent colour and status bar icon colour resolve after the first frame

- **Found:**
  - The accent defaults to "From wallpaper". `QuickSearchTheme` computes the image appearance in a `produceState` that starts at `null` (`shared/ui/theme/Theme.kt:289`). The result is cached only in memory (`shared/util/WallpaperUtils.kt`), so every cold start uses the theme accent first, then switches.
  - The `Theme.kt` comment notes that a new `ColorScheme` "recomposes every color reader in the app, which lands on the first frame of the keyboard animation".
  - `rememberBackgroundIsDark` (`shared/util/SystemBarAppearance.kt:61`) starts `null` too, so status and navigation bar icons can flip.
- **Plan:** Save the last computed appearance (accent ARGB and `isDark`, plus the wallpaper ID or image URI it came from) with the startup preferences, decoded once in `StartupPreferenceDecoder`. Use it as the initial value of both `produceState` calls. Keep the existing async check; it changes the colours only if the key changed.
- **Expected impact:** No colour change and no bar icon flip on launch, and one fewer whole-tree recomposition during the keyboard slide.
- **Risk:** Low. After a wallpaper change while the app was dead, the first frame shows the old accent and then corrects itself, which is today's behaviour on that one launch.

### A4. Snapshot appearance values take priority over live preferences

- **Found:** `SearchViewModelInitialStateFactory.kt:270-293` uses `startupSnapshot?.wallpaperBackgroundAlpha ?: startupPreferencesReader.getWallpaperBackgroundAlpha(initialIsDarkMode)`, and the same pattern for blur, `appTheme`, overlay intensity and one-handed mode. The live reader resolves alpha and blur for the *current* light/dark mode; the snapshot holds whatever was saved last. After a day/night switch, or any change that didn't rewrite the snapshot, the first frame uses the old dimming and blur, then phase 1 corrects it.
- **Plan:** Read these settings from the typed `StartupPreferences` (already decoded in one pass) and keep the snapshot for derived content only (apps, pinned items, history, preview metadata).
- **Expected impact:** No brightness, blur or theme snap after a light/dark switch or a settings change.
- **Risk:** Low. Each moved field needs the same default and the same light/dark resolution as today.

### A5. Smaller background changes after launch

- **Preview to full bitmap:** Even when the preview wins, `WallpaperManager` later supplies a bitmap of up to 2400 px. With little blur that's a visible jump in sharpness. With strong blur the full bitmap is drawn smaller than the preview, so the second decode isn't needed. **Plan:** Skip the full decode when the preview already matches the drawn size and blur, and run any remaining decode after the keyboard settles.
- **Frosted cards:** `PublishFrostedWallpaper` (`search/searchScreen/FrostedCardBackdrop.kt:124-145`) bakes its blur in a `LaunchedEffect` keyed on the bitmap, so on a cold start it bakes twice (preview, then full) and the cards go from flat to frosted. **Plan:** Bake from the preview so cards are frosted from the first frame, and bake once more only if the source really changed.
- **Pixel scan in composition:** `search/searchScreen/SearchScreen.kt:354` calls `ImageAppearanceUtils.fromImageBitmap` inside `remember`, on the main thread during composition, once for the preview and once for the full bitmap. **Plan:** Use the cached appearance from A3 instead.
- **No preview at all** (first launch, after a wallpaper change): the fallback is a solid colour. **Plan:** Use the theme gradient or the `getWallpaperColors()` gradient from A2(b).
- **AMOLED:** Check whether the root under `SearchScreenBackground` (`app/MainActivity.kt:423`) paints `colorScheme.background` rather than black. Fix only if a frame capture shows a difference.
- **Risk:** Low for all. They need a visual check in light and dark.

---

## B. Keyboard and typing

### B1. Focus is requested only after layout and another recomposition

- **Found:**
  - `SearchBar.kt:408-418` asks for focus in a `LaunchedEffect` keyed on `hasLaidOutSearchField` and `pageSettled`. That flag is set from a layout callback, so focus comes on the second pass at the earliest, after the window already has focus.
  - The activity declares `stateAlwaysVisible|adjustResize`. When the window gains focus, the system tries to show the IME with no focused editor, and Compose starts a second input session when focus arrives.
  - In bottom-bar mode with the inset engine strip, `search/searchScreen/SearchBarGeometry.kt:73-84` keys the full-bleed shape on `imeAnimationTarget > 0`, so the bar starts in its floating shape and morphs once the IME starts.
- **Plan:** Request focus as soon as the focus node is attached in the first composition, under exactly today's conditions (keyboard on launch is on, not returning from an in-app page, not the welcome morph, not the Home-gesture suppression, not number-pad mode). Keep the current effect as the fallback. When a keyboard is about to open on launch, start the inset engine strip in its full-bleed shape. When keyboard on launch is off, set `SOFT_INPUT_STATE_HIDDEN` before `setContent` so the system never tries to show it.
- **Expected impact:** The keyboard opens in one pass, a frame or more earlier. No search bar shape change on launch in bottom-bar mode. Gets its own metric, "time to keyboard ready".
- **Risk:** Medium. Focus has many special cases: overlay, `HomeActivity` gesture dismissal, Settings return, number pad, hardware keyboard, voice, dialogs and the welcome animation. Each gets a manual check. If one regresses, keep today's path for that case.

### B2. Heavy work is released 32 ms into the keyboard slide

- **Found:** "Keyboard visible" fires when the inset first becomes non-zero, which is the first frame of the slide. After 32 ms the coordinator publishes the grid and starts phase 2 and the deferred phase (`search/core/SearchStartupCoordinator.kt:27`, `:55-69`; `search/core/SearchStartupLifecycleLoading.kt:190`). The slide runs on the main thread, so grid composition, icon work and a burst of state updates compete with it. A3 (colour swap) and C1 (grid arrival) also land inside this window.
- **Plan:** Fix A3 and C1 first so nothing needs composing during the slide. Then, if traces still show overlap, signal at the end of the slide (`rememberImeOpening` in `search/searchScreen/ImeSlidePadding.kt:115` already tracks this) with the existing 350 ms cap as the fallback for floating, disabled and hardware keyboards. Typing and query-critical work proceed immediately either way.
- **Expected impact:** A smoother keyboard animation. This is likely the item that matters most for "one smooth animation".
- **Risk:** Medium. Waiting for the end of the slide delays phase 2. Phase 1 already loads the app list and re-runs the query, so typed text isn't lost, but this needs a fast-typing check.

### B3. Per-frame relayout during the IME slide outside one-handed mode

- **Found:** The GPU-layer slide (`safeDrawingPaddingWithImeSlide`) is enabled only when `!isOverlayPresentation && showBottomSearchBar && oneHandedMode` and the query is blank (`search/searchScreen/SearchScreenContent.kt:454-461`). In every other layout, `adjustResize` and the inset padding re-measure the screen on every frame of the IME animation.
- **Plan:** Measure `FrameTimingMetric` across the slide after A3, B2 and C1 are fixed. Extend the layer-translation approach to the bottom bar without one-handed mode and to the top bar's empty-query layout only if frames are still missed.
- **Expected impact:** Unknown until measured.
- **Risk:** Medium to high if changed. IME insets differ across OEMs, navigation modes and floating keyboards. Keep the API 30 guard and the `imePadding()` fallback.

### B4. Startup typing hazards

- **Hardware keys before focus:** `MainActivity.dispatchKeyEvent` (`app/MainActivity.kt:299`) handles Escape and the Settings shortcut and passes everything else through. Until the field has focus, printable keys go nowhere. **Plan:** While startup auto-focus is pending, keep printable key events (not shortcuts, Escape or navigation keys) and replay them into the query once the field is focused. **Risk:** Low.
- **Fast backspace during sync:** `shouldDeferTextFieldValueSync` (`search/searchScreen/components/SearchBarControls.kt:226`) defers only when the ViewModel query is a shorter prefix of the local text. If a backspace lands while an older, longer query is still being acknowledged, the field can be overwritten with the stale text. **Plan:** Reproduce it with a fast type-then-backspace test first. If it reproduces, replace the length/prefix check with a local edit revision so only programmatic changes (clear, alias consumption, voice, intent query) overwrite the field. **Risk:** Medium; add unit tests for typing, backspace, autocorrect, alias consumption and clear-on-stop.
- **Phase 3 doesn't re-run the query:** Phase 1 re-runs it after the app catalog loads (`SearchStartupLifecycleLoading.kt:175`), but `launchDeferredInitialization` (`SearchStartupLifecycleDelegate.kt:424`), which sets up aliases, search engines, shortcuts and settings search, doesn't. An alias or shortcut typed in the first moments can give incomplete results until the next keystroke. **Plan:** At the end of phase 3, re-run the query if it's not blank. **Risk:** Low.

---

## C. Content arriving late or shifting the layout

### C1. The app grid and Home sections arrive late and expand

- **Found:**
  - `SearchViewModelInitialStateFactory.kt:51-62` puts snapshot apps into the first frame only when the **Pinned** tab is selected, there are no folders and the query is empty. Otherwise Home starts as `Initializing`.
  - The grid is published by `publishPendingSnapshotSuggestions` after phase 1 and the keyboard wait. Meanwhile `ContentLayout` hides other Home content (`hideOtherContent = waitingForSuggestions`), then reveals it with the Apps section expanding in (`search/searchScreen/searchScreenLayout/ContentLayout.kt:316`), which pushes its neighbours.
  - Why it's held back: snapshot apps are checked for uninstalls with one `PackageManager` call per app (`search/data/AppCatalogChange.kt:105-145`; `withAvailableStartupApps` at `SearchViewModelInitialStateFactory.kt:367`), across the union of suggested, pinned and recent apps.
  - Icons are cached in memory only, so a cold start loads each one through `PackageManager`.
- **Plan:**
  1. Put the snapshot Home surface (any tab, and folders the snapshot already resolved) into the first frame. Run the uninstall check on a background thread started from `onCreate`, and remove a missing app without animation. `AppCatalogChangeReceiver` can also prune the snapshot when a package is removed.
  2. Place sections at their final height with opacity-only entry, not `expandIn`. When phase 1's fresh data lands, apply it only if it differs, with no fade.
  3. Start decoding the visible grid's icons on IO as soon as the snapshot is read, so most are in the cache when the grid composes. A disk icon cache is a separate, optional step (decision 3).
- **Expected impact:** Home is complete from the first frame and nothing arrives during the keyboard slide. This also removes the reason to hold content back.
- **Risk:** Medium. An app uninstalled while Quick Search was dead could show briefly; tapping it must fail gracefully. Ranking differences could reorder icons, mitigated by applying only real differences. Check Recent, Most used and Pinned tabs, folders and work-profile apps.

### C2. Other layout changes after the first frame

- **Open Keyboard pill:** With keyboard on launch off, the pill appears after `OPEN_KEYBOARD_ACTION_APPEAR_DELAY_MS` = 200 ms (`search/searchScreen/SearchScreenContent.kt:81`) and grows over 400 ms, and per the comment in `search/searchScreen/SearchScreenBottomChrome.kt` "growing the pill pushes all of Home up". **Plan:** When the launch state already says no keyboard will open, compose the pill visible on the first frame with no enter animation. Keep the delay when a keyboard show is pending. **Risk:** Low to medium.
- **Search engine strip:** The initial `searchEnginesState` is `Compact` only when the snapshot says so and cached targets exist; otherwise `Hidden` (`SearchViewModelInitialStateFactory.kt:216-221`). If the snapshot is missing or stale, the strip appears later and, in bottom-bar mode, moves the search bar up. **Plan:** Read compact mode and row count from `StartupPreferences` so the strip's height is fixed from the first frame. **Risk:** Low.
- **Pinned Home widgets:** `HomePinnedWidgetsStore.load` runs in a `LaunchedEffect` from an empty list (`widgetsPanel/HomePinnedWidgets.kt:371`), and `ContentLayoutColumn` switches its container to `HomeWidgetStack` once widgets exist (`search/searchScreen/searchScreenLayout/ContentLayoutColumn.kt:44-47`). On a cold start, users with Home widgets get the whole Home tree rebuilt once the store loads. **Plan:** Keep a "has Home widgets" flag in the startup preferences so the right container is chosen on the first frame. **Risk:** Low.
- **`key(...)` around Home:** `search/searchScreen/searchScreenLayout/SearchContentArea.kt:590` wraps `ContentLayout` in `key(state.backgroundSource, state.showWallpaperBackground)`. If either value changes after the first frame (A4 makes that possible), the whole Home composition is destroyed and rebuilt, resetting scroll and animations. **Plan:** Fix A4 first. Then check what inside `ContentLayout` relies on the forced rebuild, and remove the key if nothing does. **Risk:** Low to medium; changing the background in Settings must still update every card.
- **At a Glance rows** load on separate coroutines and appear one at a time. **Plan:** Confirm with a recording whether they move anything the user is looking at; if so, publish the first batch together. The search bar is already outside the scrolling column.

---

## D. Main-thread work before and around the first frame

### D1. The initial UI state is built on the main thread from several disk reads

- **Found:** `search/core/SearchViewModel.kt:104-118` and `SearchViewModelInitialStateFactory.create`. Before `setContent`, the main thread loads several SharedPreferences files one after another (bootstrap, main, `startup_surface_store`, search history, others via `UserAppPreferences`), parses the snapshot JSON (stored as a string in a preferences XML), parses recent items and folders, runs the per-app `PackageManager` check (C1), and runs permission checks including `NotificationDotsPermission.canEnableNotificationDots` (`:348`).
- **Plan:**
  1. At the top of `onCreate`, call `getSharedPreferences` for every file the first frame needs, so their disk loads run in parallel on Android's loader threads while the framework sets up the activity.
  2. Move the uninstall check off the main thread (C1).
  3. Time `QS.Startup.MainActivity.OnCreate` before and after. If the snapshot parse shows up, start it on a background thread from the top of `onCreate` too.
- **Expected impact:** An earlier first frame on cold start; size depends on the files on the device. Warm starts gain less.
- **Risk:** Low. Same reads, earlier and in parallel.

### D2. ViewModel `init` builds the handler container eagerly

- **Found:** `SearchViewModel.kt:517-523` calls `initializeServices()` (constructs `SearchHandlerContainer`), `setupAiSearchStateListener()` (touches `aiSearchHandler`), `setupStartupHomeSurfaceCacheListener()`, `setupReminderChangeListener()` and `managementApiDelegate.folderManager.observeAvailability(...)`. This defeats the `by lazy` on several handlers and repositories, on the main thread, before the first frame.
- **Plan:** Trace what actually gets constructed. Anything not needed for the first frame or first keystroke (AI listener, folder availability, reminder listener) moves after the first draw. Handlers stay lazy until first use.
- **Expected impact:** Unknown until traced; possibly significant on cold start because it pulls in many classes.
- **Risk:** Medium. An early intent (share, process text, search-target shortcut, contact action picker) must still work; those entry points are in the test matrix.

### D3. Observers restart on a replayed `ON_RESUME` one frame after launch

- **Found:** `rememberResumeRefreshKey()` (`search/searchScreen/searchScreenLayout/glance/GlanceStatusRow.kt:108-119`) increments its key on every `ON_RESUME`. It registers in a `DisposableEffect` during the first composition, which happens after `onResume`, so `addObserver` immediately replays `ON_RESUME` and the key goes 0→1. Every effect keyed on it restarts. The same pattern is in `shared/ui/theme/Theme.kt:277` (bumps `wallpaperChangeVersion`, which restarts the accent `produceState` from A3) and in `NowPlayingGlance`, `UpcomingAlarmGlance`, `LowBatteryGlance` and `UpcomingRemindersGlance`. `SearchScreenWallpaper.kt:127-136` already guards against exactly this with `isInitialResume`.
- **Plan:** Skip the first replayed `ON_RESUME` in `rememberResumeRefreshKey()` the same way, move the four glance files onto it, and guard the observer in `Theme.kt`.
- **Expected impact:** No duplicated glance and accent work on frame 2.
- **Risk:** Low. Returning from Settings or another app (a real pause and resume) must still refresh permissions, wallpaper, default-launcher status and glance rows.

### D4. Main-thread binder calls in the first commit

- At a Glance rows register system callbacks on the main thread in their first `DisposableEffect`s, for example `CameraManager.registerTorchCallback` in `FlashlightGlance.kt:59`, plus `DoNotDisturbGlance` and `ConnectivityGlance`. **Plan:** Read each row's enabled setting first and register nothing for disabled rows; for enabled ones, do the first state read on IO.
- `AppGridView.kt:104-108` calls `NotificationDotsPermission.requestRebind` in a `LaunchedEffect` on every launch with notification dots on. **Plan:** Move it to IO after startup.
- `app/navigation/NavigationManager.kt:485-486` creates the widgets panel host and the Home widget host on the first frame even with no widgets. **Plan:** Create each on first use.
- `updateRecentsVisibility` queries `ActivityManager.appTasks` right after every launch (`app/MainActivity.kt:380`, `:543`). **Plan:** Skip it when the value matches the last applied one.
- `HomeActivity` calls `isDefaultHomeApp()` before `super.onCreate` (`app/HomeActivity.kt:37`). **Plan:** Leave it unless a trace shows a cost; the Home window needs the answer.
- **Risk for all:** Low. Glance rows that read state on IO must not appear late in a way that moves content (C2).

### D5. Pinned notifications are posted in `onCreate`

- **Found:** `app/MainActivity.kt:163` calls `PinnedNotifications.show(this)` before the overlay check. It reads preferences, parses JSON, cancels a notification and creates the channel even when the feature isn't used, and with pinned items it builds `RemoteViews` and posts (`pinnedNotifications/PinnedNotifications.kt:120`).
- **Plan:** Run one application-scoped reconciliation after the first draw, on a background thread, using the latest settings, and skip it when nothing has changed since the last post.
- **Expected impact:** An earlier first frame on every activity creation, more for users with pinned notifications.
- **Risk:** Low. The notification is restored a moment later. A short-lived hand-off activity must not lose the job, hence application scope.

### D6. WorkManager is initialised at process start

- **Found:** The merged manifest includes `androidx.work.WorkManagerInitializer` under `InitializationProvider`. It runs on the main thread before `MainActivity`, though nothing on the launch path needs it.
- **Plan:** Remove that initializer and use on-demand initialisation, which needs a minimal `Application` class implementing `Configuration.Provider` (new code; decision 4).
- **Expected impact:** Some time off cold start only.
- **Risk:** Low to medium. Widgets, backup and custom-info jobs use WorkManager; each gets checked.

### D7. The whole screen recomposes on every startup state update

- **Found:** Startup publishes many separate updates across phases 1, 2 and the deferred phase (`updateConfigState`, `updatePermissionState`, `updateFeatureState`, `updateResultsState`). `NavigationManager.kt:444`, `SearchRoute.kt:114`, `OverlayActivity.kt:192` and `OverlayRoot.kt:201` collect the full UI state. `MainActivity` already avoids this with `MainRootState`; the overlay root doesn't.
- **Plan:** Give the overlay root a narrow projection like `MainRootState`. Batch each phase's updates into one write where the order doesn't matter.
- **Expected impact:** Fewer long frames during launch, mostly in the overlay.
- **Risk:** Low to medium. Batching must not reorder updates later code depends on; the existing startup tests cover values, not ordering.

---

## E. Overlay

### E1. Overlay mode starts `MainActivity` first

- **Found:** With Overlay Mode on, the launcher icon, assistant, share and search intents create `MainActivity`, which runs crash-log setup, language, edge-to-edge, the pinned notification and preferences before handing off (`app/MainActivity.kt:179-182`).
- **Plan:** Make the overlay decision first in `onCreate`, from the bootstrap preferences and the intent, and skip everything else on that path.
- **Expected impact:** A faster overlay open from those entry points. Notch, edge gesture and tile launches already go straight to the overlay.
- **Risk:** Low to medium. If the flag moves to the bootstrap file it must stay in sync, including after a settings import. No launcher alias that points straight at the overlay: it would multiply the 20+ icon aliases.

### E2. Reopening a running overlay re-sets its content, and every open waits 32 ms

- **Found:**
  - `overlay/OverlayActivity.kt:107-113`: `onNewIntent` calls `renderOverlayContent()`, which calls `setContentWithFrostedCards` again.
  - `overlay/OverlayRoot.kt:146` waits `OVERLAY_ENTER_START_DELAY_MS` (32 ms) before starting the entry animation, so the content stays at `alpha = overlayEntryProgress` = 0 until then (`:307-329`). The code comment says the delay lets the animation play after the window is visible.
  - `OverlayRoot.kt:158-172` registers an `ACTION_WALLPAPER_CHANGED` receiver that increments `wallpaperChangeVersion`, which nothing reads.
- **Plan:** Set content once per activity and keep the intent-driven values (animation token, pinned-glance mode and anchor) in Compose state, with voice and supplied text as one-shot events. Measure whether the 32 ms wait is still needed; remove it if a recording shows no flash. Delete the unused receiver.
- **Expected impact:** Lighter warm overlay opens and an earlier visible overlay.
- **Risk:** Low to medium. The pinned-glance toggle and open animation token must still restart correctly, and a consumed query must not replay. Check direct and redirected entry, repeat intents while visible, and dismiss/return.

---

## F. Warm start

### F1. Going to the background clears the wallpaper and icon caches

- **Found:** `app/MainActivity.kt:281-291`. Any `onTrimMemory` level from `RUNNING_LOW` up, except `UI_HIDDEN`, calls `UiSurfaceMemoryManager.clearMemoryCaches()`. That includes `TRIM_MEMORY_BACKGROUND`. `HomeActivity` is exempt; the regular launch isn't. A warm start after a while in the background redecodes the wallpaper and icons and goes back through the A1 race.
- **Plan:** On `BACKGROUND`, keep the startup preview and the first screen's icons (bounded) and clear the rest. Clear everything on `RUNNING_CRITICAL`, `COMPLETE` and `onLowMemory`.
- **Expected impact:** Warm starts look like hot starts more often.
- **Risk:** Medium. The cached process keeps a few MB more and may be evicted slightly sooner. Measure the retained size and how often the trim actually arrives before changing it.

---

## G. Build and measurement tooling

### G1. The baseline profile is stale, skips the common launch, and is missing for F-Droid

- **Found:**
  - `app/src/standardRelease/generated/baselineProfiles/` was last regenerated on 2026-11-18; 178 commits have landed since.
  - Every generator journey launches with `initialQuery = "settings"` (`benchmark/.../BaselineProfileGenerator.kt:34`, `:49`, `:64`, `:79`). The most common launch, an empty query with Home and the keyboard opening, is never recorded.
  - Only `standardRelease` has a generated profile. F-Droid builds get the 158-line hand-written `app/src/main/baseline-prof.txt`.
- **Plan:** Add empty-query journeys (launcher, Home, overlay) with a wallpaper and a theme background, regenerate as the last step, and generate and commit a profile for `fdroidRelease` too, since F-Droid builds from what's committed.
- **Expected impact:** Faster cold start in release builds; report only what the benchmark shows.
- **Risk:** None to behaviour.

### G2. The benchmark can't produce the requested comparison

- **Found:** `benchmark/src/main/java/com/tk/quicksearch/benchmark/StartupBenchmark.kt` measures launcher cold/warm/hot and Home/overlay cold. Gaps:
  - no time-to-keyboard metric (`QS.Home.KeyboardVisible` exists but isn't measured, and it fires on the first non-zero inset, not when typing works);
  - no warm Home or warm overlay;
  - no share, process-text, search or assistant launches;
  - it runs against an empty install, so no wallpaper, custom image, pinned items or history;
  - frame timing isn't tied to the keyboard window.
- **Plan:** See the measurement plan below.

---

## Proposed order

1. **Measure the current build** on unchanged `main` (measurement plan below). Anything a trace shows to be negligible is dropped.
2. **Small, low-risk speed items:** D5, D3, D4, E1, D1.
3. **Background final on the first frame:** A1, A3, A4, A5.
4. **Keyboard and typing:** B1, B4, then B2.
5. **Nothing late, no jumps:** C1, C2, E2.
6. **Medium-risk items, one at a time, each measured:** A2 (after the frame-by-frame check), D2, D6, D7, F1.
7. **B3 only** if the numbers still show missed frames during the slide.
8. **Regenerate the baseline profile** (G1), re-run the same matrix, and write the before/after report.

Each step stays narrow and ends with `scripts/verify.sh` and a build for manual testing.

---

## Measurement plan (before and after)

Capture the baseline before changing any app code, then re-run the identical suite on the final build.

**Metrics, per device, entry point and start state, as median and P90:**

| Metric | How |
|---|---|
| Cold start to first displayed frame | `StartupTimingMetric` TTID |
| Warm start to first displayed frame | Same, with a live process and a recreated activity. Hot (surviving activity) reported in its own row |
| Time until the keyboard is ready for typing | Async trace section from launch to the end of the IME show animation. Separately, a controlled early-typing probe with identical timing on both builds, reporting launch-to-first-accepted edit and any lost or wrong characters |
| Frame smoothness during launch | `FrameTimingMetric`: `frameDurationCpuMs` P50/P90/P99, `frameOverrunMs`, and janky frames / total, over the same launch window on both builds, with the IME slide reported separately |
| Background correct on the first frame | Trace counter of frames drawn with a fallback background (target 0), confirmed with a frame-by-frame screen recording for A1 and A2 |

**Added entry points:** warm Home, warm overlay, and assistant, share, process-text and web search intents. Each run checks the process and activity state and the actual default-Home role.

**Configuration matrix:**
- backgrounds: System wallpaper readable and unreadable, with and without blur; custom image cached, cold and missing; theme gradient; AMOLED; Material You
- search bar: top, bottom, bottom with one-handed mode, Compact Layout
- light and dark
- one tablet, if available

**Conditions:** same physical device, Android version, refresh rate, animation scale, keyboard app, permissions, default launcher, data fixture and compilation mode for both builds. At least 15–20 iterations per primary condition, with baseline and candidate batches alternated. Raw runs and traces are kept. Anything that doesn't move by more than the run-to-run noise is reported as "no measurable change". Keyboard metrics are marked not applicable where keyboard on launch is off.

---

## Manual checks after each step

For every entry point (launcher icon, Home, assistant, web search, share, process text, overlay):

- the keyboard opens once, with no flash or close-reopen
- the Home gesture with the keyboard open dismisses it
- returning from Settings or Widgets doesn't pop the keyboard
- the welcome animation, the number pad and a hardware keyboard all work
- an initial query from an intent is kept, and so is the retained query on relaunch
- clear query on launch still clears
- no background flash in any background mode, light or dark
- the bottom search bar and Compact Layout don't jump
- tablet, portrait and landscape

---

## Decisions for you

1. **Where to benchmark.** The benchmark installs and repeatedly kills `com.tk.quicksearch`. On your phone that would need an uninstall over a Play- or F-Droid-signed copy, which wipes your data. Options: a spare device, a second user profile, or the `Pixel_8_API_35` emulator (repeatable, but not real-phone timings). Recommended: a real device that doesn't hold your data.
2. **The launch cover (A2).** OK to try option (a), dropping the cover on API 30+ if a frame-by-frame recording shows nothing behind, and fall back to (b) otherwise?
3. **Icons on the first cold frame (C1).** Stop at decoding the visible icons early on IO, or also add a disk icon cache? The cache is the only way to guarantee real icons on the first cold frame, and it's the largest new piece of code in the plan (keyed by app version, icon pack, shape and themed icons).
4. **WorkManager (D6).** OK to add an `Application` class for on-demand initialisation, or leave WorkManager alone?
5. **The first-frame wait (A1).** OK to hold the first frame for a short, capped time so the wallpaper is always in it? It trades a little cold-start time for never showing a plain background first.

---

## Dropped from the source reports

- **"Share and search intents show Home, then switch to search" (Neon C4):** not true. `handleIntent` runs in `onCreate` before Compose builds the first frame, and for non-`VIEW` intents it sets the query synchronously (`app/MainActivity.kt:217`, `:562-611`), so the first frame already has the query.
- **Millisecond estimates (Neon):** none were measured, so none are repeated here.
- **Opaque activity for launcher launches (Fable finding 1):** kept only as the not-recommended option A2(c), because it changes task, back-stack and Recents behaviour.
