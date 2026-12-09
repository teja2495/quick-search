# Quick Search Startup Speed, First-Frame Fidelity & Smoothness Plan (Consolidated)

> **Status:** Verified source audit and phased engineering plan (`main` at `697503990f82`). No application code has been modified yet.
> **Important:** **Nothing here has been measured on a device yet.** Every finding below is verified directly against the current source code, while every expected impact is an unmeasured hypothesis until Step 0 collects baseline traces and benchmarks. Any item shown by traces to be negligible will be dropped, and only measured before/after improvements will be reported.
> **Paths:** Relative to `app/src/main/java/com/tk/quicksearch/` unless prefixed with `app/` or `benchmark/`.

---

## 1. Executive Summary

Quick Search already has strong startup infrastructure: phased initialization (`StartupCoordinator`, `SearchStartupCoordinator`), a persisted Home surface snapshot (`StartupSurfaceStore`), a startup background preview (`StartupBackgroundPreview`), `MainRootState` slicing, `UiSurfaceMemoryManager`, and Macrobenchmarks in `:benchmark`.

The remaining startup latency, plain-background-to-wallpaper flicker, keyboard stutter, and layout shifts come from **five compounding root-cause areas**:

1. **First-frame background, accent, and system-bar flicker:** `LaunchTransitionCover` paints an opaque Monochrome gradient over `MainActivity` and dissolves it over 700 ms; the startup background preview races frame 1 (falling back to solid `colorScheme.background` and animating blur `0 -> target`); `QuickSearchTheme` and `rememberBackgroundIsDark` start with `null` appearance and flip colors/icons mid-launch; `SearchScreen` runs pixel analysis synchronously on the main thread during composition; and `SearchViewModelInitialStateFactory` prefers stale snapshot visual fields over live `StartupPreferences`.
2. **Frame-1/2 main-thread & lifecycle storms:** `PinnedNotifications.show()` and `SearchViewModelInitialStateFactory` / `SearchViewModel.init` block `MainActivity.onCreate` before `setContent`; `rememberResumeRefreshKey()` and 5 other `LifecycleEventObserver`s fail to skip the initial replayed `ON_RESUME`, causing **double registration** of 10+ system Binder callbacks (`CameraManager`, `ConnectivityManager`, `NotificationManager`, etc.) and a frame-2 recomposition spike; 15+ Glance sources and two `AppWidgetHost`s run eagerly on frame 1; and startup emits 14+ separate state updates across nested full-`uiState` collectors.
3. **Keyboard slide collision, focus delay, and startup typing hazards:** `QS.Home.KeyboardVisible` fires on the first non-zero inset, so `SearchStartupCoordinator` releases the app grid and Phases 2–3 **32 ms into the keyboard slide**; non-one-handed bottom-bar and top-bar compact layouts trigger per-frame relayout during IME animation; focus waits for `onGloballyPositioned` + recomposition; `MainActivity` composes Home before `handleIntent()` applies incoming queries; and early typing has real edge-case bugs (backspace/autocorrect sync clobbering, missing Phase-3 `rerunCurrentQuery()`, dropped pre-focus hardware keys, and async `VIEW` import race).
4. **Late-arriving content shifting layout:** Non-Pinned app grids and Home sections arrive after launch with `AppsSection` `expandIn` height animation; `HomePinnedWidgetsStore` swaps `Column` -> `HomeWidgetStack` mid-launch; `searchEnginesState` can jump `Hidden -> Compact` in Phase 3; `SearchContentArea` wraps `ContentLayout` in a destructive `key(state.backgroundSource, state.showWallpaperBackground)`; and the "Open Keyboard" pill delays 200 ms then grows over 400 ms pushing Home up.
5. **Overlay overhead, warm-start eviction, and stale/missing Baseline Profiles:** Overlay mode from the launcher icon runs most of `MainActivity.onCreate` before redirecting; warm overlay intents re-call `setContentWithFrostedCards`; `OverlayRoot` renders an invisible frame 1 (`alpha = 0f`) + `delay(32)` and registers a dead wallpaper receiver; `MainActivity.onTrimMemory` evicts wallpaper/icon caches on routine `TRIM_MEMORY_BACKGROUND`; and the Baseline Profile is 179 commits stale, only exercises `initialQuery = "settings"`, and is completely missing for `fdroidRelease`.

---

## 2. How a Launch Runs Today

1. **Process start (cold only):** No custom `Application` class exists; `androidx.startup` runs `WorkManagerInitializer`, `ProcessLifecycleInitializer`, and OkHttp's `PlatformInitializer` on the main thread before any activity code.
2. **`MainActivity.onCreate`** (`app/MainActivity.kt:149`): Installs crash handler, applies language, enables edge-to-edge, calls `super.onCreate`, runs `PinnedNotifications.show(this)` synchronously, configures translucent window format, loads prefs, checks for overlay handoff, touches `searchViewModel` (synchronously building initial state + eager delegates/repositories on the main thread), calls `setupContent()` (`setContent`), schedules `StartupCoordinator`, and *only then* calls `handleIntent(intent)`.
3. **First frame & frame 2:** `Theme.QuickSearch` is translucent with `windowDisablePreview=true` (API 31+), so Android draws no starting window—every millisecond before frame 1 is visible lag. During frame-1 commit, `Lifecycle.addObserver` synchronously replays `ON_RESUME` to unguarded observers, triggering double IPC registrations and a frame-2 recomposition pass.
4. **Keyboard & phased startup:** `SearchBar` waits for `onGloballyPositioned` + recomposition to request focus. When the IME inset first becomes `> 0` (start of the slide), `SearchStartupCoordinator` waits 32 ms and releases `publishPendingSnapshotSuggestions()` plus Phases 2 and 3 right on top of the active keyboard animation.

---

## 3. Detailed Findings & Fix Designs

### Group A: First-Frame Background, Accent & System-Bar Fidelity

| # | Finding | Verified Location(s) |
|---|---|---|
| **A1** | Startup wallpaper/custom-image preview races frame 1, animates blur `0 -> target`, and redundantly decodes full wallpaper when blurred | `shared/util/StartupBackgroundPreview.kt`, `search/core/SearchViewModelInitialStateFactory.kt:82-100`, `search/searchScreen/searchRoute/SearchScreenWallpaper.kt:147-269`, `search/searchScreen/SearchScreenBackground.kt:64-176`, `shared/util/WallpaperUtils.kt:147-152`, `app/startup/StartupCoordinator.kt:176-189` |
| **A2** | `LaunchTransitionCover` draws a Monochrome gradient over `MainActivity` (up to 800 ms ceiling + 700 ms fade) | `app/LaunchTransitionCover.kt:31-90`, `app/MainActivity.kt:133, 262, 420-425, 524-541` |
| **A3** | Wallpaper-derived accent & system-bar icon contrast start `null` and flip mid-launch; `ImageAppearanceUtils.fromImageBitmap` runs synchronously during composition | `shared/ui/theme/Theme.kt:288-367`, `shared/util/SystemBarAppearance.kt:53-80`, `search/searchScreen/SearchScreen.kt:351-358`, `shared/util/ImageAppearanceUtils.kt:33-128` |
| **A4** | Stale `StartupSurfaceSnapshot` overrides live `StartupPreferences` visual fields; AMOLED root draws dark gray underneath | `search/core/SearchViewModelInitialStateFactory.kt:270-339`, `app/MainActivity.kt:423` |
| **A5** | Frosted card backdrop bakes twice asynchronously (`preview` then `full`) and flips `isActive` mid-launch; cold no-preview fallback is a flat solid color | `search/searchScreen/FrostedCardBackdrop.kt`, `search/searchScreen/SearchScreenBackground.kt` |

#### A1. Startup Background Preview Race, Blur-From-Zero Animation & Redundant Full Decode
- **What happens:** `StartupBackgroundPreview.prefetch()` starts on `Dispatchers.IO` only inside `SearchViewModelInitialStateFactory` (microseconds before `setContent`). `SearchScreenWallpaper` only calls `peek()`, which never waits. On a cold miss, frame 1 draws solid `colorScheme.background` (or sharp system wallpaper on `HomeActivity` when blur > 0); when the preview lands, `SearchScreenBackground` cross-fades alpha `0 -> 1` and animates `animatedBlurRadius` from `0 -> target`, thrashing RenderEffect blur every frame. Even when the preview wins, a full `WallpaperManager` decode immediately runs in parallel and swaps in—even though at blur >= 16 dp `WallpaperUtils.wallpaperDivisorForBlur` uses divisor 4 (<= 600 px, *smaller* than the 720 px preview).
- **Fix:**
  1. Store the preview path + identity metadata (wallpaper ID / custom image URI + blur/crop parameters) in the lightweight bootstrap preferences file and kick off decode on `Dispatchers.IO` at the very start of `onCreate` (before ViewModel construction), independently of whether Home-content snapshots are enabled.
  2. When a preview exists and is still decoding at first composition, compare a short bounded wait (e.g., ~30–40 ms cap, never blocking on missing/corrupt files) against an immediate fallback so frame 1 always renders the real image when available.
  3. On initial launch render (`isInitializing`), **snap** `wallpaperLayerAlpha = 1f`, `fallbackLayerAlpha = 0f`, and `animatedBlurRadius = targetBlurRadius` immediately—never animate blur up from `0` during startup (reserve animation strictly for live Settings edits).
  4. Save the preview pre-cropped/scaled for the active configuration, reuse it directly without a second full decode when the wallpaper ID / URI is unchanged and blur >= 16 dp, and deduplicate `StartupCoordinator.scheduleBackgroundPreload()` vs `SearchScreenWallpaper`'s `produceState`. Defer any remaining sharp full-res upgrade until after the IME settles, swapping resolution in place with no crossfade or blur reset.
- **Expected impact:** Eliminates plain-background-to-wallpaper flash, sharp-to-blurred pop on `HomeActivity`, per-frame RenderEffect blur animation during launch, and redundant decode CPU contention.
- **Risk:** *Medium.* Must key previews by wallpaper ID / custom image URI, orientation, and rendering inputs so external wallpaper changes invalidate cleanly; must preserve low-memory eviction and revoked-URI fallback.

#### A2. `LaunchTransitionCover` Monochrome Gradient on `MainActivity`
- **What happens:** Whenever `MainActivity` (non-Home) uses `BackgroundSource.SYSTEM_WALLPAPER`, `LaunchTransitionCover` paints an opaque Monochrome theme gradient on every `onStart` (cold and warm), holds until `onEnterAnimationComplete()` (with an 800 ms ceiling when the callback does not fire), then fades over `AppMotion.DurationExtraLong` (700 ms). Without wallpaper read permission, the user directly sees a Monochrome gradient dissolve into the wallpaper. With permission, the bitmap hides the cover once loaded, but any preview miss exposes it.
- **Fix (verify before changing):**
  1. When wallpaper bitmap access is available and A1 guarantees the preview on frame 1, do not arm `LaunchTransitionCover`.
  2. For `SYSTEM_WALLPAPER` without wallpaper read permission, `MainActivity.kt:540` already calls `setTranslucent(false)` on API 30+ before `setContent`. **Record the transition frame-by-frame** (from another launcher and from a regular app, cold and warm) to test whether the previous app still leaks through on API 30+.
     - **Option (a) (preferred if clean):** Drop `LaunchTransitionCover` on API 30+ where `FLAG_SHOW_WALLPAPER` + `setTranslucent(false)` occludes the previous app cleanly; keep a cover only on API 28–29.
     - **Option (b) (fallback if previous app leaks):** Replace the Monochrome gradient with a gradient derived from `WallpaperManager.getWallpaperColors()` (no storage permission needed) and shorten the fade dramatically.
     - **Avoid** routing launcher launches to a separate opaque `Activity` subclass unless necessary, as it risks duplicate search surfaces, back-stack, and Recents regressions.
- **Expected impact:** Eliminates the Monochrome-to-wallpaper dissolve on entry and warm return.
- **Risk:** *Medium–High.* Removing the cover prematurely can expose the underlying app or reintroduce ghosted frames; strictly gate on frame-by-frame capture across launchers and API levels.

#### A3. Async Wallpaper Accent, System-Bar Contrast & Synchronous Composition Pixel Scan
- **What happens:** With `AccentColorMode.FROM_WALLPAPER` (default), `QuickSearchTheme` (`Theme.kt:289`) and `rememberBackgroundIsDark` (`SystemBarAppearance.kt:53`) start at `null` on cold start and resolve asynchronously on a background thread—causing accent colors and status/nav bar icons to flip mid-launch and recomposing every color reader in the app during the keyboard slide (explicitly noted in `Theme.kt:313`). Additionally, `SearchScreen.kt:354` runs `ImageAppearanceUtils.fromImageBitmap(stateResult.imageBitmap)` **synchronously on the main thread during composition** for both preview and full bitmaps.
- **Fix:**
  1. Persist `ImageAppearance(isDark, accentColorArgb)` keyed by wallpaper ID / custom image URI inside `StartupPreferences` (`StartupPreferenceDecoder`, per `AGENTS.md`) and seed both `produceState` initial values synchronously on frame 1. Keep the async verification off-main to catch external wallpaper changes.
  2. Remove the synchronous `ImageAppearanceUtils.fromImageBitmap(...)` call from `SearchScreen.kt:354`; consume the already-persisted / off-main `ImageAppearance`.
- **Expected impact:** Eliminates mid-launch accent flash, status-bar icon flip, a full-tree theme recomposition during the IME slide, and main-thread pixel scanning (especially costly on tablets).
- **Risk:** *Low.* After an external wallpaper change while the process was dead, frame 1 uses the prior accent until the async check updates it—strictly better than flashing the fallback accent on every cold launch.

#### A4. Authoritative Live `StartupPreferences` & AMOLED Root Surface
- **What happens:** `SearchViewModelInitialStateFactory.kt:270-339` reads stale `startupSnapshot` fields *ahead* of live `startupPreferencesReader` for `wallpaperBackgroundAlpha`, `wallpaperBlurRadius`, `appTheme`, `overlayThemeIntensity`, `oneHandedMode`, `fontScaleMultiplier`, `useSystemFont`, `showAppLabels`, `appIconSizeStep`, `phoneAppGridColumns`, `appSuggestionsEnabled`, and `isSearchEngineCompactMode`. When day/night mode flips or a setting changed since the last snapshot, frame 1 renders stale visual config and snaps in Phase 1. Also, `MainActivity.kt:423` draws `MaterialTheme.colorScheme.background` (dark gray) instead of `Color.Black` under AMOLED.
- **Fix:**
  1. Make the single-pass typed `StartupPreferences` (`StartupPreferencesFacade` + `StartupPreferenceDecoder`) the authoritative source for all frame-1 visual, layout, theme, and engine-mode settings—resolving light/dark alpha and blur for the *current* `Configuration.uiMode`. Reserve `StartupSurfaceStore` strictly for heavy derived content caches.
  2. Paint `Color.Black` directly on the root container in `MainActivity.kt:423` when AMOLED dark theme is active.
- **Expected impact:** Eliminates frame-1-to-Phase-1 brightness, blur, theme, density, and AMOLED flashes.
- **Risk:** *Low.*

#### A5. Frosted Card Backdrop & Cold No-Preview Fallback
- **What happens:** `PublishFrostedWallpaper` (`search/searchScreen/FrostedCardBackdrop.kt`) bakes a blurred card bitmap asynchronously in `LaunchedEffect(wallpaperBitmap)`—running twice on cold start (preview, then full) and flipping `isActive` from `false -> true` mid-launch. On the rare true cold miss (no preview yet), `SearchScreenBackground` falls back to a flat solid color.
- **Fix:** Bake/cache the small frosted-card source once from the preview (keyed by wallpaper/image identity + blur) so cards are frosted from frame 1 without rebaking when the full bitmap swaps in. On true cold no-preview misses, fall back to the theme gradient or `WallpaperManager.getWallpaperColors()` gradient instead of a flat solid color.
- **Expected impact:** Eliminates frosted-card visual pop and improves first-ever-launch aesthetics.
- **Risk:** *Low.*

---

### Group B: Main-Thread Bottlenecks Before & On Frames 1–2

| # | Finding | Verified Location(s) |
|---|---|---|
| **B1** | Initial `ON_RESUME` replay storm double-registers listeners and forces a full frame-2 recomposition | `search/searchScreen/searchScreenLayout/glance/GlanceStatusRow.kt:108-119`, `shared/ui/theme/Theme.kt:275-280`, `glance/{NowPlaying,UpcomingAlarm,LowBattery,UpcomingReminders}Glance.kt`, `search/searchScreen/searchRoute/{SearchRoute,SearchRouteGestures}.kt` |
| **B2** | 15+ Glance Binder IPCs, eager `AppWidgetHost`s, `requestRebind`, and preference allocations run on frame 1 | `search/searchScreen/searchScreenLayout/glance/AtAGlanceSection.kt`, `FlashlightGlance.kt:36-60` (and sibling `*Glance.kt`), `app/navigation/NavigationManager.kt:485-486`, `search/apps/AppGridView.kt:104-108`, `ContentLayout.kt:106`, `SearchRoute.kt:219` |
| **B3** | `SearchViewModelInitialStateFactory` sequential disk reads + main-thread `PackageManager` IPC; `SearchViewModel.init` defeats `by lazy` | `search/core/SearchViewModelInitialStateFactory.kt:37-149, 367-382`, `search/core/SearchViewModel.kt:517-524` |
| **B4** | `PinnedNotifications.show()` runs synchronously in `MainActivity.onCreate` before `setContent` and overlay redirect | `app/MainActivity.kt:163`, `pinnedNotifications/PinnedNotifications.kt:120-143` |
| **B5** | Cold-start `WorkManagerInitializer`, unconditional `updateRecentsVisibility` Binder call, `HomeActivity` `isDefaultHomeApp()`, and 4x 2 MB fonts (trace-gated) | Merged manifest (`WorkManagerInitializer`), `app/MainActivity.kt:380, 543`, `app/HomeActivity.kt:37`, `app/src/standard/res/font/` |
| **B6** | 14+ separate startup state emissions across nested full-`uiState` collectors | `search/core/SearchStartupLifecycleDelegate.kt`, `SearchStartupLifecycleLoading.kt`, `app/navigation/NavigationManager.kt:444`, `overlay/OverlayActivity.kt:192`, `overlay/OverlayRoot.kt:201` |

#### B1. Fix the Initial `ON_RESUME` Replay Storm
- **What happens:** Compose commits frame 1 *after* `Activity.onResume()`, so `lifecycle.addObserver()` immediately replays `ON_RESUME` synchronously. `SearchScreenWallpaper.kt:127-136` explicitly guards against this with `isInitialResume = true`, but `rememberResumeRefreshKey()` (`GlanceStatusRow.kt:108`), `Theme.kt:275`, `NowPlayingGlance`, `UpcomingAlarmGlance`, `LowBatteryGlance`, `UpcomingRemindersGlance`, `SearchRoute`, and `SearchRouteGestures` do not. Every one increments `refreshKey++` / `wallpaperChangeVersion++` on frame 1, causing frame 2 to dispose and re-register every BroadcastReceiver/system callback twice (e.g., `FlashlightGlance.kt:40-63` calls `registerTorchCallback`, then immediately `unregisterTorchCallback` + `registerTorchCallback`) and triggering a full recomposition spike.
- **Fix:** Guard `rememberResumeRefreshKey()` centrally to skip the initial replayed `ON_RESUME` (increment only after an `ON_PAUSE`/`ON_STOP` cycle). Migrate all Glance observers and `Theme.kt` to use the same guard. Skip redundant initial-resume `handleOnResume()` / `isDefaultHomeApp()` on cold start in `SearchRoute` / `SearchRouteGestures`, and run subsequent warm-resume `isDefaultHomeApp()` checks on `Dispatchers.IO`.
- **Expected impact:** Cuts frame-1/2 IPC registrations roughly in half and eliminates a major frame-2 recomposition spike right as the keyboard begins sliding.
- **Risk:** *Low.* Verify real `ON_PAUSE -> ON_RESUME` returns (e.g., returning from Settings or another app) still bump `refreshKey`.

#### B2. Defer Frame-1 Glance Binder IPC, Eager Widget Hosts & Notification Rebind
- **What happens:** On frame 1 of Home, 15+ Glance composables perform synchronous main-thread Binder IPC (`CameraManager.registerTorchCallback`, `ConnectivityManager`, `NotificationManager.currentInterruptionFilter`, `Settings.Global`, `WifiManager`, `BatteryManager`, `AlarmManager`) and read separate `SharedPreferences` files. `NavigationManager.kt:485-486` eagerly constructs both `WidgetsPanelHost` and `HomeWidgetHost` even with zero widgets. `AppGridView.kt:104-108` calls `NotificationDotsPermission.requestRebind(context)` on Main. `ContentLayout`, `SearchRoute`, and `SearchRouteGestures` construct fresh `UserAppPreferences` / `CalendarPreferences` objects during composition.
- **Fix:**
  1. Gate every Glance item on an already-loaded preferences snapshot first (zero IPC if disabled), move initial reads to `Dispatchers.IO`, and attach system listeners after first draw (`startupPhase >= PHASE_1`), caching last-known state in memory for warm starts.
  2. Lazily instantiate `WidgetsPanelHost` (only when swiping to the Widgets page or when widgets exist) and `HomeWidgetHost` (only when `homePinnedWidgets.isNotEmpty()`).
  3. Move `NotificationDotsPermission.requestRebind(context)` to `Dispatchers.IO` in Phase 3.
  4. Pass ViewModel-owned preference values instead of allocating `UserAppPreferences(context)` / `CalendarPreferences(context)` in composables.
- **Expected impact:** Removes a large pileup of main-thread Binder IPC from frames 1–2.
- **Risk:** *Low–Medium.* Pair with Group D layout stabilization so live-status Glance rows appearing after IO never shift the search bar or app grid.

#### B3. Streamline `SearchViewModel` Construction & `SearchViewModelInitialStateFactory`
- **What happens:** Before `setContent`, touching `searchViewModel` runs `SearchViewModelInitialStateFactory.create()` on the main thread: sequential blocking reads across multiple `SharedPreferences` files, snapshot JSON parsing, history key-set building, permission checks, and (on the cached Pinned-tab path) `withAvailableStartupApps()` running synchronous `PackageManager` IPC for the union of `suggestedApps + pinnedApps + recentApps`. Immediately after, `SearchViewModel.init` (`:517-524`) calls `initializeServices()`, `setupAiSearchStateListener()`, and `managementApiDelegate.folderManager.observeAvailability(uiState)`, defeating `by lazy` on `SearchHandlerContainer`, `aiSearchHandler`, `managementApiDelegate`, `historyDelegate` (5 repositories), `FolderManager`, `NavigationHandler`, and `ContactActionHandler`.
- **Fix:**
  1. Kick off parallel `getSharedPreferences` pre-warming (and snapshot JSON decode on `Dispatchers.IO`) at the start of `attachBaseContext`/`onCreate` so files are already parsed when needed; consolidate frame-1 primitives into `StartupPreferences` (`StartupPreferenceDecoder`).
  2. Move `withAvailableStartupApps()` off the main thread to Phase 1 on `Dispatchers.IO` (relying on `AppCatalogChangeReceiver` to prune removed packages proactively, with Phase 1 as the safety net; validate visible pins first if any immediate check is retained).
  3. Restore true laziness in `SearchViewModel.init`: defer `setupAiSearchStateListener()`, `FolderManager.observeAvailability(uiState)` (which already filters on `StartupPhase.COMPLETE`), `setupReminderChangeListener()`, and `setupStartupHomeSurfaceCacheListener()` until post-first-frame / first use. Keep existing permission, profile, and exclusion checks intact before displaying private rows (contacts, files, calendar, notes).
- **Expected impact:** Earlier cold-start first frame, especially on populated profiles and after cold disk caches.
- **Risk:** *Medium.* Verify early intents (share, process-text, search-target shortcut, contact picker) still lazily initialize required handlers cleanly; tapping an app uninstalled while the process was dead must fail gracefully before Phase 1 prunes it.

#### B4. Defer `PinnedNotifications.show()` Off `MainActivity.onCreate`
- **What happens:** `MainActivity.onCreate:163` calls `PinnedNotifications.show(this)` synchronously before checking for overlay redirect and before `setContent`. Even with no configured actions, it reads SharedPreferences, cancels a notification, and sets up the channel (Binder IPC); with pinned items, it constructs `UserAppPreferences`, decodes icons, and builds `RemoteViews`.
- **Fix:** Schedule one application-scoped reconciliation on `Dispatchers.IO` after the destination draws (so even a short-lived redirecting activity doesn't cancel it). Short-circuit `cancel` / channel creation when no pinned notifications exist and none were posted, and skip work when settings/locale haven't changed.
- **Expected impact:** Removes unrelated disk/IPC work from cold starts, recreations, and overlay redirects.
- **Risk:** *Low.* Retain restoration, removals, separate actions, and locale/config-change refreshes.

#### B5. Process-Start & Small Main-Thread Costs (Trace-Gated)
- **What happens:**
  - `androidx.work.WorkManagerInitializer` runs on the main thread during cold process start before `MainActivity` even though launch needs no WorkManager jobs.
  - `updateRecentsVisibility` (`MainActivity.kt:380, 543`) queries `ActivityManager.appTasks` on every launch even when the value matches the manifest default / last applied state.
  - `HomeActivity.kt:37` calls `isDefaultHomeApp()` synchronously before `super.onCreate` (needed for window flags unless cached-hint + post-frame redirect is proven safe).
  - `app/src/standard/res/font/` holds four ~2 MB Google Sans font files loaded on first text measurement.
- **Fix:** Guard `updateRecentsVisibility` to skip unchanged values immediately (trivial, zero risk). Only apply on-demand `WorkManager` initialization (adding a minimal `Application` implementing `Configuration.Provider`), font background pre-warming, or `HomeActivity` hint caching if Step 0 system traces show meaningful cost.
- **Expected impact:** Small-to-moderate cold-start trim; strictly trace-gated.
- **Risk:** *Low* (for Recents/fonts); *Low–Medium* for on-demand WorkManager (verify Glance widgets, backups, and custom-info workers still initialize WorkManager cleanly).

#### B6. Batch Startup State Emissions & Narrow `uiState` Collection Scopes
- **What happens:** Startup Phases 1–3 emit 14+ separate updates across 4 `MutableStateFlow`s (`config`, `permission`, `feature`, `results`), each re-firing `SearchViewModel.uiState`'s `combine`. Meanwhile, `NavigationContent`, `SearchRoute`, `OverlayActivity`, and `OverlayRoot` collect full `SearchUiState` in nested scopes (unlike `MainActivity`'s `MainRootState`), recomposing the entire tree on every update.
- **Fix:** Coalesce each startup phase into at most one atomic state batch, and give `NavigationContent` and `OverlayRoot` narrow `map { ... }.distinctUntilChanged()` slices matching only the fields they read.
- **Expected impact:** Cuts launch-window full-tree recompositions from ~14+ down to ~2–3, reducing CPU contention during launch and keyboard slide.
- **Risk:** *Low–Medium.* Preserve state ordering invariants relied on by downstream listeners.

---

### Group C: Keyboard Focus, Smooth IME Slide-Up & Startup Typing Safety

| # | Finding | Verified Location(s) |
|---|---|---|
| **C1** | Heavy Phase 2/3 & grid publication is released **32 ms into the keyboard slide** | `search/core/SearchStartupCoordinator.kt:27, 55-69`, `search/searchScreen/SearchScreenContent.kt:220-230` |
| **C2** | Per-frame IME relayout outside one-handed empty-query mode; bottom search bar jumps from floating inset to full-bleed | `search/searchScreen/SearchScreenContent.kt:454-466`, `search/searchScreen/SearchBarGeometry.kt:72-104` |
| **C3** | Focus requested 1–2 frames late (`onGloballyPositioned` + recomposition) while manifest declares `stateAlwaysVisible` | `search/searchScreen/components/SearchBar.kt:408-419, 592-596`, `app/src/main/AndroidManifest.xml` |
| **C4** | Startup typing bugs: backspace/autocorrect sync clobber, initial `ON_START` reset, missing Phase-3 `rerunCurrentQuery()`, dropped hardware keys, async `VIEW` import race | `search/searchScreen/components/SearchBar.kt:299-377`, `search/core/SearchStartupLifecycleDelegate.kt:525-635`, `app/MainActivity.kt:299, 562` |
| **C5** | `MainActivity.onCreate` calls `setupContent()` before `handleIntent(intent)` (Home flash on Share/Search/Process-Text intents) | `app/MainActivity.kt:198, 216` |

#### C1. Stop Releasing Heavy Startup Work Into the Middle of the Keyboard Slide
- **What happens:** `SearchScreenContent.kt:220-230` fires `onStartupKeyboardVisible()` when `imeInsets.getBottom(density) > 0`—the **first frame** of the IME opening animation, not the end. `SearchStartupCoordinator` then delays just `32 ms` (`KeyboardStartupSettleMs`) and dumps `publishPendingSnapshotSuggestions()`, Phase 2, and Phase 3 straight onto the main thread while the 250–300 ms keyboard slide is actively animating.
- **Fix:** Signal `onStartupKeyboardSettled()` when the keyboard actually finishes opening (reusing `rememberImeOpening` / `WindowInsetsAnimationCompat` end), keeping the bounded ~350 ms fallback for disabled, floating, or hardware keyboards. Combined with D1 (putting cached Home content in frame 1), nothing heavy needs to run *during* the IME slide, while typing and query-critical paths still execute immediately.
- **Expected impact:** Directly eliminates the primary source of dropped frames during the keyboard slide-up animation.
- **Risk:** *Medium.* Delays Phase 2/3 by ~200–300 ms while the IME slides; pair with C4 (`rerunCurrentQuery()` after Phase 3) so rapid typing during the slide never loses keystrokes or misses alias/shortcut/setting results.

#### C2. Eliminate Per-Frame IME Relayout & Floating-to-Full-Bleed Jump
- **What happens:**
  - `safeDrawingPaddingWithImeSlide` (GPU `graphicsLayer` translation) is restricted to `!isOverlayPresentation && showBottomSearchBar && state.oneHandedMode && state.query.isBlank() && expandedSection == NONE && !isSearchHistoryExpanded`. Bottom search bar without one-handed mode and top search bar + compact engine strip (`Modifier.imePadding()`) trigger full Compose measure/layout on every single IME animation frame.
  - `insetEngineStripFullBleedFractionState` (`SearchBarGeometry.kt:72-84`) keys on `WindowInsets.imeAnimationTarget.getBottom(density) > 0`, which is `0` on frame 1 before focus arrives—so the bottom bar starts floating and then morphs horizontally and vertically to full-bleed on frame 2.
- **Fix:**
  1. Once C1 and A3 are fixed, measure `FrameTimingMetric` during IME slide across all layouts. Where per-frame relayout frames are still missed, extend the `graphicsLayer` translation approach (guarded on API 30+, with floating-keyboard fallback) to standard bottom-bar mode and the top-bar docked compact engine strip.
  2. When `autoFocusOnStart` (`openKeyboardOnLaunch`) is `true` and keyboard isn't suppressed, seed `insetEngineStripFullBleedFractionState` initial target to `1f` on frame 1 so the bottom search bar starts in its final full-bleed geometry with zero morph.
- **Expected impact:** Smooth 60/120 Hz IME slide across all search-bar layouts and no sideways/vertical bar jump on launch.
- **Risk:** *Medium–High.* IME animation insets vary across OEMs (Samsung One UI, Pixel, Xiaomi, 3-button vs gesture nav, floating/split IMEs). Gate on measurement and test every layout mode thoroughly.

#### C3. Request Search-Field Focus Without Waiting an Extra Layout Pass
- **What happens:** `PersistentSearchBar` (`SearchBar.kt:408-419`) gates `focusRequester.requestFocus()` on `hasLaidOutSearchField` (set in `onGloballyPositioned`), forcing an extra recomposition before focus is requested. Because the window declares `stateAlwaysVisible`, window focus triggers an IME show before the field is focused, leading to a second input session or 1–2 frames of delay.
- **Fix:** Request focus in the first composition's post-commit effect (once attached, under the exact existing guardrails: `openKeyboardOnLaunch`, not returning from an in-app page, not welcome morph, not Home gesture suppression, not number pad), keeping `onGloballyPositioned` only as a safe fallback. When `openKeyboardOnLaunch` is `false`, set `SOFT_INPUT_STATE_HIDDEN` before `setContent`. Keep one eligible request per search entry.
- **Expected impact:** 1+ frame earlier keyboard start and a single clean IME open pass.
- **Risk:** *Medium.* Focus timing interacts with welcome morph, Home-gesture dismiss, Settings/Widgets return, dialogs/voice, number pad, physical keyboards, and manual IME dismissal—exercise all of them explicitly.

#### C4. Harden Startup Typing Fidelity (Soft Keyboard, Hardware Keyboard & Intents)
- **What happens:**
  1. `shouldDeferTextFieldValueSync` only defers when `stateQuery.length < localText.length && localText.startsWith(stateQuery)`—a fast **backspace or IME autocorrect/swipe** while a prior state update is in flight fails this check and gets overwritten by stale `stateQuery`.
  2. The `ON_START` lifecycle observer (`SearchBar.kt:351`) unconditionally resets `localInputAwaitingStateAck = null` and overwrites `textFieldState` with `latestQuery`, which replays on initial frame-1 commit.
  3. Phase 3 (`SearchStartupLifecycleDelegate.launchDeferredInitialization`) loads `aliasHandler`, `searchEngineManager`, `appShortcutSearchHandler`, `appSettingsSearchHandler`, and `settingsSearchHandler` without calling `rerunCurrentQuery()` when `query.isNotBlank()`, leaving early-typed alias/shortcut/setting queries incomplete until another character is typed.
  4. `MainActivity.dispatchKeyEvent` (`MainActivity.kt:299`) drops printable hardware-keyboard keys pressed before startup focus completes.
  5. `MainActivity.handleIntent` (`MainActivity.kt:562`) classifies `ACTION_VIEW` imports asynchronously; verify a late result cannot overwrite a newer intent or user edit.
- **Fix:**
  1. Replace the prefix/length heuristic with a monotonic edit/programmatic-sync token so external ViewModel mutations (clear, alias consumption, voice, intent) always sync while stale user-typing echoes never overwrite local edits, backspaces, or IME composition.
  2. Skip the initial replayed `ON_START` text reset (only resync after a real `ON_STOP -> ON_START` cycle).
  3. At the end of Phase 3, call `rerunCurrentQuery()` if `resultsState.query.isNotBlank()`.
  4. Buffer printable hardware-keyboard keys (excluding shortcuts, Escape, navigation) while startup auto-focus is pending and replay them once focused.
  5. Guard `importClassificationJob` completion against newer intents or active user edits.
- **Expected impact:** Zero dropped or clobbered edits during rapid startup typing on soft or physical keyboards, and complete results for early alias/shortcut queries.
- **Risk:** *Low–Medium.* Add unit tests covering rapid typing, backspace, autocorrect, prefix-alias consumption, retained-query selection, and `clearQueryOnLaunch`.

#### C5. Apply Incoming Intent Queries Before `setupContent()`
- **What happens:** `MainActivity.onCreate` calls `setupContent()` at line 198 *before* `handleIntent(intent)` at line 216. For `ACTION_SEND`, `ACTION_PROCESS_TEXT`, `ACTION_SEARCH`, and `ACTION_WEB_SEARCH` intents, frame 1 composes empty-query Home and then immediately tears it down for search results.
- **Fix:** Extract any synchronous incoming query from `intent` before `setupContent()` and seed the ViewModel's initial query before frame 1 composes (keeping single-use payload semantics intact).
- **Expected impact:** Eliminates Home-to-Search flash and wasted Home composition on share, process-text, search, and assistant intents.
- **Risk:** *Low.*

---

### Group D: Layout Stability & Smooth Content Entry

| # | Finding | Verified Location(s) |
|---|---|---|
| **D1** | Non-Pinned app grids and Home sections arrive late with `AppsSection` `expandIn` height jump; `HomePinnedWidgetsStore` swaps root `Column -> HomeWidgetStack` | `search/core/SearchViewModelInitialStateFactory.kt:51-62`, `search/searchScreen/searchScreenLayout/{ContentLayout,ContentLayoutSections,ContentLayoutColumn}.kt`, `widgetsPanel/HomePinnedWidgets.kt:152-158` |
| **D2** | `searchEnginesState` can jump `Hidden -> Compact` in Phase 3 (shifting bottom search bar); destructive `key(state.backgroundSource, state.showWallpaperBackground)` wraps `ContentLayout` | `search/core/SearchViewModelInitialStateFactory.kt:216-221`, `search/core/SearchStartupLifecycleDelegate.kt:567-579`, `search/searchScreen/searchScreenLayout/SearchContentArea.kt:590` |
| **D3** | "Open Keyboard" pill delays 200 ms then grows over 400 ms, pushing Home up when keyboard-on-launch is off | `search/searchScreen/SearchScreenContent.kt:81, 337-347`, `search/searchScreen/SearchScreenBottomChrome.kt:341-353` |

#### D1. Render Cached Home Content at Fixed Geometry on Frame 1
- **What happens:** Only the Pinned tab with zero folders enters frame 1; Recents/Most Used/folder tabs start in `ScreenVisibilityState.Initializing`, hide other Home sections (`hideOtherContent`), and later animate in with `AppsSection` `expandIn`, shifting siblings. Separately, `HomePinnedWidgetsStore.load()` starts from `emptyList()` in `LaunchedEffect` and later swaps `ContentLayoutColumn` from `Column` to `HomeWidgetStack`, rebuilding the tree.
- **Fix:**
  1. Render cached snapshot Home apps (any tab, and pre-resolved folders) in frame 1 at their fixed grid height (no `expandIn` height animation on launch); apply Phase-1 deltas only when they actually differ, without height jumps.
  2. Persist a lightweight `hasHomePinnedWidgets` flag in `StartupPreferences` so `ContentLayoutColumn` picks `Column` vs `HomeWidgetStack` accurately on frame 1.
  3. Reserve fixed icon tile bounds and decode the visible 5–10 grid icons in parallel on `Dispatchers.IO` starting in `StartupCoordinator` (optionally adding a bounded, versioned disk icon cache as a separate opt-in step if desired).
  4. Coalesce initial At a Glance IO updates into a single publication wave and keep the search-bar anchor strictly decoupled from Home content height.
- **Expected impact:** Complete, stable Home layout from frame 1 with zero vertical expansion jumps.
- **Risk:** *Medium.* Keep the frame-1 grid strictly bounded to the visible row count and verify TTID/frame timing in Macrobenchmark so adding frame-1 nodes doesn't regress first-frame speed.

#### D2. Lock Search Engine Strip Geometry & Remove Destructive `ContentLayout` Key
- **What happens:** Because `searchEnginesState` falls back to `Hidden` when the snapshot is stale/absent and flips to `Compact` in Phase 3, bottom search bar mode can jump upward mid-launch. Meanwhile, `SearchContentArea.kt:590` wraps `ContentLayout` in `key(state.backgroundSource, state.showWallpaperBackground)`, destroying the entire Home composition tree if either flag reconciles after frame 1.
- **Fix:** Initialize `searchEnginesState` directly from authoritative live `StartupPreferences` (`isSearchEngineCompactMode`, row count, enabled targets) so its height is locked from frame 1, and remove the destructive `key(...)` wrapper after verifying all child surfaces react to state cleanly.
- **Expected impact:** Zero bottom-bar vertical jump and zero mid-launch tree destruction.
- **Risk:** *Low.*

#### D3. Show "Open Keyboard" Pill Immediately When Keyboard-on-Launch Is Off
- **What happens:** When `openKeyboardOnLaunch` is `false` (top bar, non-overlay), the "Open Keyboard" pill waits `OPEN_KEYBOARD_ACTION_APPEAR_DELAY_MS` (200 ms) and then animates height over `DurationLarge` (400 ms), pushing all of Home up.
- **Fix:** When the launch state already knows no keyboard will open, compose the pill visible from frame 1 with no enter animation. Keep the delay only when a keyboard open is actually pending (to avoid a flash).
- **Expected impact:** Eliminates the 600 ms post-launch vertical jump for keyboard-off users.
- **Risk:** *Low–Medium.* Check keyboard-on, keyboard-off, physical keyboard, number pad, and returning from Settings (`openKeyboardPillMemory`).

---

### Group E: Overlay, Warm Starts & Build / Baseline Profiles

| # | Finding | Verified Location(s) |
|---|---|---|
| **E1** | Overlay mode from app icon runs most of `MainActivity.onCreate` before redirecting to `OverlayActivity` | `app/MainActivity.kt:149-182, 330` |
| **E2** | Warm `OverlayActivity.onNewIntent` re-calls `setContentWithFrostedCards`; `OverlayRoot` paints `alpha = 0f` + `delay(32)` + dead wallpaper receiver + first-orientation height jump | `overlay/OverlayActivity.kt:107-113`, `overlay/OverlayRoot.kt:143-186, 208-259` |
| **E3** | `MainActivity.onTrimMemory` evicts wallpaper & icon caches on routine `TRIM_MEMORY_BACKGROUND` (non-Home) | `app/MainActivity.kt:281-291`, `app/UiSurfaceMemoryManager.kt` |
| **E4** | Baseline Profile is 179 commits stale, never records empty-query/wallpaper/keyboard launches, and is **missing entirely for `fdroidRelease`** | `app/src/standardRelease/generated/baselineProfiles/`, `app/src/main/baseline-prof.txt`, `benchmark/.../BaselineProfileGenerator.kt` |

#### E1. Fast-Path Overlay Handoff in `MainActivity.onCreate`
- **What happens:** With Overlay Mode enabled, launcher/assistant/share/search intents enter `MainActivity`, which installs crash logging, applies language, enables edge-to-edge, posts pinned notifications, configures window format, and loads full preferences before starting `OverlayActivity` and finishing.
- **Fix:** Mirror the overlay-mode flag in the tiny bootstrap preferences file and perform the overlay redirect check at the very top of `MainActivity.onCreate` (right after `super.onCreate`), skipping all Main-only setup on the handoff path. Keep both flags in sync on Settings changes and backup imports.
- **Expected impact:** Faster overlay open from the app icon and intents (notch/edge/tile launches already go directly to `OverlayActivity`).
- **Risk:** *Low–Medium.* Ensure Settings import/backup updates the mirrored bootstrap flag and pinned notifications still reconcile via application scope (B4).

#### E2. Single-Mount `OverlayActivity` & Instant Visible `OverlayRoot`
- **What happens:** `OverlayActivity.onNewIntent` calls `renderOverlayContent()` (`setContentWithFrostedCards`) again on every warm reopen. `OverlayRoot` paints frame 1 at `alpha = 0f`, waits `delay(32)`, then plays a 400 ms enter animation while registering a dead `ACTION_WALLPAPER_CHANGED` receiver (`wallpaperChangeVersion` is never read). On first launch in a new orientation (`reservedKeyboardHeight == 0.dp`), the overlay renders full height and shrinks when the IME appears.
- **Fix:**
  1. Call `setContentWithFrostedCards` once per `OverlayActivity`; expose incoming presentation mode, anchor, animation token, and one-shot voice/text payloads as Compose state.
  2. Remove the invisible frame 1 and `delay(32)` in `OverlayRoot`; render visible immediately with a short GPU-only settle.
  3. Delete the unused `ACTION_WALLPAPER_CHANGED` receiver and dead `wallpaperChangeVersion`.
  4. Seed a reasonable default fallback `reservedKeyboardHeight` per orientation until a real measurement is persisted.
- **Expected impact:** Removes 32+ ms of blank-frame latency, warm-relaunch composition churn, and first-orientation overlay jump.
- **Risk:** *Low–Medium.* Check direct vs Main-redirected entry, repeat intents while visible, pinned-glance-only mode, underlying-app blur, and concurrent Main + Overlay surfaces.

#### E3. Stop Dropping Startup Caches on `TRIM_MEMORY_BACKGROUND`
- **What happens:** `MainActivity.onTrimMemory:281-291` clears `UiSurfaceMemoryManager.clearMemoryCaches()` at `TRIM_MEMORY_BACKGROUND` for non-Home launches (which Android sends routinely after backgrounding), forcing every warm return to miss wallpaper and icon caches, re-decode full wallpaper, and rebuild frosted blur. `HomeActivity` is already exempt.
- **Fix:** On `TRIM_MEMORY_BACKGROUND` (and while a search surface is alive), keep the bounded startup preview bitmap and first-screen icons while clearing larger secondary caches; evict everything on `TRIM_MEMORY_RUNNING_CRITICAL`, `TRIM_MEMORY_COMPLETE`, and `onLowMemory`. Route strictly through `UiSurfaceMemoryManager`.
- **Expected impact:** Turns routine warm starts into cache-hit, near-hot returns without re-decoding wallpaper/icons.
- **Risk:** *Medium.* Measure retained footprint so keeping a few MB does not cause Android to kill the cached process earlier; confirm via traces how frequently `TRIM_MEMORY_BACKGROUND` triggers.

#### E4. Expand & Regenerate Baseline Profiles (Including `fdroidRelease`)
- **What happens:** `app/src/standardRelease/generated/baselineProfiles/` was last generated 2026-11-18 (179 commits stale). Every journey in `BaselineProfileGenerator.kt` passes `initialQuery = "settings"`, never capturing empty-query Home + keyboard + wallpaper launches. Worse, **`fdroidRelease` has no generated profile at all**—F-Droid users only get the outdated 158-line hand-written `app/src/main/baseline-prof.txt`.
- **Fix:** After all startup changes land, add empty-query Home + keyboard + wallpaper/theme journeys to `BaselineProfileGenerator.kt`, regenerate profiles for both `standardRelease` and `fdroidRelease`, and commit both so reproducible F-Droid builds ship the full profile.
- **Expected impact:** Faster release cold starts and fewer JIT stalls on first frame for both Play and F-Droid users.
- **Risk:** *None* to app behavior.

---

## 4. Phased Implementation Order

1. **Step 0 — Baseline Measurement (before any app code changes):** Add measurement-only trace hooks/benchmarks (Section 5) and capture full before metrics + system traces on unchanged `main`. Use traces to size B3, B4, B5, B6, and E3 and drop anything negligible.
2. **Step 1 — First-Frame Fidelity (A1, A3, A4, A5):** Guaranteed frame-1 preview, zero blur-from-0 animation, persisted accent/isDark, no main-thread `ImageAppearanceUtils`, authoritative live `StartupPreferences`, AMOLED black root, single frosted bake.
3. **Step 2 — Frame-1/2 Storms & Main-Thread Startup (B1, B2, B4, B6, E1, then B3 & trace-justified B5):** Fix `ON_RESUME` replay storm, defer Glance/widget/notification IPC, batch startup state emissions & narrow collectors, fast-path overlay redirect, streamline ViewModel init.
4. **Step 3 — Keyboard Smoothness & Startup Typing (C1, C3, C4, C5, then C2 if traces still show IME relayout jank):** Gate Phase 2/3 on IME end, earlier focus, typing-sync hardening + Phase-3 `rerunCurrentQuery()`, pre-`setContent` intent query, and GPU IME slide where justified.
5. **Step 4 — Layout Stability & Overlay Polish (D1, D2, D3, E2, E3):** Frame-1 Home grid at fixed height, locked compact search engine strip, no destructive `ContentLayout` key, immediate Open Keyboard pill when keyboard-off, single-mount instant `OverlayRoot`, bounded `TRIM_MEMORY_BACKGROUND` retention.
6. **Step 5 — `LaunchTransitionCover` Prototype (A2):** Frame-by-frame device check on API 30+ before dropping cover (or falling back to `getWallpaperColors()` tinted cover).
7. **Step 6 — Baseline Profile Regeneration & Final Comparison (E4):** Regenerate `standardRelease` + `fdroidRelease` profiles, re-run the exact Step 0 benchmark matrix on the same device, and report side-by-side verified numbers only.

Each step ends with `scripts/verify.sh` and a manual visual pass before moving on.

---

## 5. Before-and-After Measurement Plan

### 5.1 Gaps to Close in `benchmark/StartupBenchmark.kt` First
Current `StartupBenchmark.kt` covers launcher cold/warm/hot and Home/overlay cold, but:
- Forces normal launch / explicit targets (bypassing overlay redirect and real intents).
- Runs against an empty install (no wallpaper, custom image, pinned items, or populated history).
- Has no keyboard-ready metric (`QS.Home.KeyboardVisible` fires on first inset, not IME animation end; `QS.Home.FirstInputAccepted` can fire programmatically and misses prefilled queries).
- Lacks warm Home, warm overlay, and Share/Process-Text/Search/Assist journeys.

### 5.2 Metrics Table (Same Device, Same Compilation Mode, >= 20 Iterations, Alternating Batches)

| Metric (per route & start state) | Before | After | Exact Signal & Reporting |
|---|---|---|---|
| **Cold start to first app frame (TTID) & full display (TTFD)** | Pending | Pending | Macrobenchmark `StartupTimingMetric` (`StartupMode.COLD`), median & P90 in ms (`reportFullyDrawn` once frame-1 background + cached Home + focused field are ready) |
| **Warm & hot start to first app frame** | Pending | Pending | `StartupTimingMetric` (`StartupMode.WARM` retained process/recreated activity & `StartupMode.HOT` surviving activity), median & P90 in ms |
| **First correct-background frame** | Pending | Pending | Frame-by-frame screen capture + trace counter of startup frames drawn with fallback/cover background (target: `0`); confirm no full-image pop or underlying-app leak |
| **Time until keyboard is ready for typing** | Pending | Pending | Separate async trace sections from launch timestamp: (1) `ToSearchFieldFocused`, (2) `ToKeyboardVisible` (first inset), (3) `ToKeyboardAnimationEnd` (`WindowInsetsAnimation` end), plus an early controlled input probe verifying launch-to-first-accepted IME edit and zero dropped/corrupted edits |
| **Frame smoothness during launch & IME slide** | Pending | Pending | Perfetto `FrameTimeline` + `FrameTimingMetric` over the full launch window AND isolated IME-slide window: `frameDurationCpuMs` P50/P90/P99, `frameOverrunMs` P95/worst, missed deadlines / total frames (%) |

### 5.3 Test & Verification Matrix

- **Entry points & intents:** App icon (normal & overlay redirect), real Home gesture (from another app & while already Home), Assistant (text/voice), Web Search, `ACTION_SEND`, `ACTION_PROCESS_TEXT`, direct Overlay (notch/edge/tile), cold + warm + hot.
- **Background modes:** System wallpaper (readable/unreadable/live, blur on/off), Custom image (cached/cold/missing, blur on/off), Theme gradient, AMOLED dark, Material You (light/dark), theme change while stopped.
- **Layouts & input:** Top bar, bottom bar, bottom bar + one-handed, Compact Layout on/off, phone & tablet portrait/landscape, keyboard-on vs keyboard-off, physical keyboard, number pad, rapid typing + backspace + autocorrect during hydration, deliberate IME dismissal, returning from Settings/Widgets.
- **Controlled conditions:** Same physical device, OS version, refresh rate, animation scale, IME, permissions, populated fixture, thermal state, and release-like compilation (`Partial(BaselineProfileMode.Require)` and `None`). Report absolute values, sample counts, deltas, and explicitly flag noise or regressions.

---

## 6. Decisions Needed Before Starting

1. **Benchmark device & data safety:** The `:benchmark` release APK uses package `com.tk.quicksearch` (debug-signed), which cannot install over a Play/F-Droid-signed copy without uninstalling and wiping user data. Use a spare physical device (recommended), a second Android user profile, or a separate benchmark application ID?
2. **`LaunchTransitionCover` (A2):** Proceed with the frame-by-frame check to drop the cover on API 30+ if nothing leaks through, falling back to a `getWallpaperColors()` tinted cover if it does?
3. **First-frame preview wait tradeoff (A1):** OK to use a short bounded wait (~30–40 ms cap) on cold preview misses so frame 1 shows the exact wallpaper/image instead of a solid fallback, or strictly prioritize raw TTID?
4. **Optional disk icon cache (D1) & `Application` class for WorkManager (B5):** Keep disk icon caching as an opt-in follow-up (after reserved-height frame-1 grid), and only add a minimal `Application` class for on-demand `WorkManager` if Step 0 traces show `WorkManagerInitializer` is a real cold-start cost?
