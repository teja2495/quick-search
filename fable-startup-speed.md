# Quick Search startup: consolidated findings and plan

Written 2026-12-08 against `main` at `697503990`. No code has been changed.

This merges the four startup reviews (`startup-speed-astra.md`, `-fable.md`, `-neon.md`, `-opus.md`) into one list, keeping the findings that held up and dropping the ones that did not.

## Read this first

- **Nothing here is measured.** Every finding comes from reading the code. No expected impact below has a number attached, because none of the four reviews measured one. Step 0 of the plan produces the numbers.
- **Each finding has a status.**
  - **Checked** means I opened the code while consolidating and the claim matched.
  - **Reported** means one or more reviews state it with file references, but I did not re-open that code.
  - **Unconfirmed** means the claim is plausible but something in the code argues against it, so it needs a look before any work starts.
- **The app already has the infrastructure**: phased startup, a Home snapshot, a wallpaper preview, trace markers and a baseline profile. What is left is mostly ordering, races and work landing during the keyboard animation.
- **The five things to fix first:**
  1. The launch cover shows a Monochrome gradient and then dissolves to the wallpaper (A1).
  2. The wallpaper or custom image can miss the first frame, then fades in with the blur animating up from zero (A2).
  3. The accent colour and status bar icon colour are resolved after the first frame (A3).
  4. Resume observers fire on the very first resume and redo their work on the second frame (C1).
  5. Home content and the heavy startup phases are released 32 ms into the keyboard slide (C2).

Paths are relative to `app/src/main/java/com/tk/quicksearch/` unless they start with `app/` or `benchmark/`.

## How a launch runs today

1. **Process start (cold only).** There is no `Application` class. androidx.startup runs its initializers on the main thread before any activity code.
2. **`MainActivity.onCreate`** (`app/MainActivity.kt:149`). Crash handler, language, edge-to-edge, `super.onCreate`, pinned notifications, window format, preferences, then the overlay check.
3. **ViewModel.** The first read of `searchViewModel` builds the ViewModel and its whole initial state on the main thread.
4. **First frame.** The window is translucent with no starting window, so nothing changes on screen until the app draws.
5. **After the first draw.** Phase 1 loads the cached app list and preferences on IO.
6. **Keyboard.** The search field asks for focus after it has been laid out and the screen has recomposed.
7. **Release.** When the keyboard inset first becomes non-zero, the coordinator waits 32 ms, then publishes the held-back Home content and starts phase 2 and the deferred phase.

## Findings

Source letters: A = Astra, F = Fable, N = Neon, O = Opus.

### A. The first frame is not the final picture

| # | Finding | Where | Source | Status |
|---|---------|-------|--------|--------|
| A1 | Launch cover paints a Monochrome gradient over the system wallpaper, holds up to 800 ms, then fades over 700 ms | `app/LaunchTransitionCover.kt`, `app/MainActivity.kt:133, 262, 420` | A F N O | Reported by all four |
| A2 | Wallpaper preview decode races the first frame; on a miss the screen shows a solid colour, then fades the image in while the blur animates from 0 | `shared/util/StartupBackgroundPreview.kt`, `search/searchScreen/SearchScreenBackground.kt:69-92` | A F N O | Reported by all four |
| A3 | Wallpaper accent and status bar icon colour start as `null` and swap in later, recomposing every colour reader | `shared/ui/theme/Theme.kt:289`, `shared/util/SystemBarAppearance.kt:53` | F N O | Checked (`produceState` starts at `null`) |
| A4 | Initial state takes blur, dimming, theme and one-handed mode from the snapshot ahead of live preferences | `search/core/SearchViewModelInitialStateFactory.kt:270-300` | N | Checked that the snapshot wins; whether it can be stale is unconfirmed |
| A5 | Frosted cards bake their blur twice (preview, then full bitmap) and switch treatment after launch | `search/searchScreen/FrostedCardBackdrop.kt` | N O | Reported |
| A6 | Preview is later replaced by a full-size bitmap, a visible sharpness jump at low blur | `search/searchScreen/searchRoute/SearchScreenWallpaper.kt:158, 228` | F | Reported |

**A1. Launch cover.**
- **Why it exists:** the window is translucent, and without the cover the previous app showed through during the opening transition.
- **Fix, in order of preference:**
  1. Record the launch frame by frame on API 30+. `setTranslucent(false)` already runs before the window attaches (`app/MainActivity.kt:540`). If nothing shows through, drop the cover on API 30+.
  2. Otherwise keep the cover, paint it from `WallpaperManager.getWallpaperColors()` (no permission needed), and shorten the fade.
  3. Not recommended: an opaque window for launcher-icon launches. It changes task, Recents and predictive-back behaviour.
- **Risk:** medium for option 1, low for option 2.

**A2. Preview race.**
- **Fix:**
  1. Store the preview path in the bootstrap preferences and start the decode at the top of `onCreate`, before the ViewModel exists.
  2. If the decode is still running at first composition, wait a short bounded time (30 to 50 ms, set by measurement).
  3. If the image still arrives late, fade only its alpha. Never animate the blur up from zero during startup.
- **Risk:** low to medium. The wait must return at once when there is no preview, and a stale preview must be caught by wallpaper ID or image URI.

**A3. Accent and status bar colour.**
- **Fix:** save accent ARGB and `isDark` in the startup snapshot, keyed by wallpaper ID or image URI. Seed both `produceState` calls from it. Keep the async check for real wallpaper changes.
- **Risk:** low. The launch right after a wallpaper change shows the old accent briefly.

**A4. Snapshot ahead of live preferences.**
- **Fix:** read visual and layout settings from the startup preferences, and keep the snapshot for content only (apps, pins, history).
- **First step:** confirm the snapshot is not rewritten on every settings change. If it is, this finding is void.

**A5 and A6.** Bake the frosted source from the preview, and skip the full decode when the preview is already at or above the size the blur needs. Both depend on A2.

### B. Main-thread work before the first frame

| # | Finding | Where | Source | Status |
|---|---------|-------|--------|--------|
| B1 | `PinnedNotifications.show` runs in `onCreate` before the overlay check | `app/MainActivity.kt:163`, `pinnedNotifications/PinnedNotifications.kt:120` | A F N O | Checked |
| B2 | Initial state reads several preference files, parses the snapshot JSON, runs permission checks and one `PackageManager` call per snapshot app | `search/core/SearchViewModelInitialStateFactory.kt` | A F N O | Reported by all four |
| B3 | `SearchViewModel.init` builds the handler container and several delegates eagerly | `search/core/SearchViewModel.kt:517-523` | F N O | Checked |
| B4 | WorkManager initializes at process start | `app/src/main/AndroidManifest.xml:938` | O | Partly checked: the manifest removes only the emoji initializer. Confirm against the merged manifest |
| B5 | Overlay mode runs most of `MainActivity.onCreate` before handing off | `app/MainActivity.kt:179-182` | F O | Checked |
| B6 | Small binder calls: Recents visibility on every launch, default-launcher check in `HomeActivity` | `app/MainActivity.kt:380, 543`, `app/HomeActivity.kt:37` | F N O | Reported |

**Fixes.**
- **B1:** run once after the first draw, off the main thread, and skip when nothing changed. Use an application-scoped job so a redirecting activity that finishes early does not drop it (Astra's point). Risk: low.
- **B2:** call `getSharedPreferences` for every first-frame file at the top of `onCreate` so they load in parallel, move the per-app uninstall check off the main thread, and let `AppCatalogChangeReceiver` prune the snapshot on removal. Risk: low to medium; a removed app could show for a moment.
- **B3:** trace what gets constructed, then move the AI listener, folder availability and reminder listener to after the first draw. Risk: medium; share, process-text and assistant launches need the handlers early.
- **B4:** switch to on-demand initialization. This needs a new minimal `Application` class. Risk: low to medium; Glance widgets and the backup jobs use WorkManager.
- **B5:** make the overlay decision first, from the bootstrap preferences and the intent. Risk: low.
- **B6:** skip the Recents call when the value is unchanged. Leave the Home check unless a trace shows it matters.

### C. Work landing during the keyboard animation

| # | Finding | Where | Source | Status |
|---|---------|-------|--------|--------|
| C1 | Resume observers bump on the replayed first `ON_RESUME`, restarting effects and re-registering listeners on frame 2 | `search/searchScreen/searchScreenLayout/glance/GlanceStatusRow.kt:108-119`, `shared/ui/theme/Theme.kt:271-285`, four `*Glance.kt` files | N | Checked: no guard, while `SearchScreenWallpaper.kt:127-136` guards this exact case |
| C2 | "Keyboard visible" fires on the first non-zero inset, so Home content and phases 2 and 3 start 32 ms into the slide | `search/core/SearchStartupCoordinator.kt:27, 55-69` | A F N O | Reported by all four |
| C3 | Full UI state is collected at several levels, so each of a dozen or more startup updates recomposes large composables; the overlay root has no narrow slice | `app/navigation/NavigationManager.kt:444`, `search/searchScreen/searchRoute/SearchRoute.kt:114`, `overlay/OverlayRoot.kt:201` | A F N | Reported |
| C4 | At a Glance rows register system listeners on the first frame (torch callback, connectivity, do-not-disturb and more) | `search/searchScreen/searchScreenLayout/glance/` | N | Partly checked: the torch callback registers in composition scope |
| C5 | Outside one-handed mode, the content is laid out again on every frame of the keyboard slide | `search/searchScreen/SearchScreenContent.kt:454-463` | N O | Reported |
| C6 | Full wallpaper decode and icon loading run right after the first draw, alongside the slide | `app/startup/StartupCoordinator.kt:197`, `shared/util/WallpaperUtils.kt:482` | F N | Reported |

**Fixes.**
- **C1:** skip the replayed first resume inside `rememberResumeRefreshKey()` and the `Theme.kt` observer, the same way `SearchScreenWallpaper.kt` does, and move the four glance files onto the shared helper. Risk: low. Returning from Settings or another app must still refresh.
- **C2:** signal when the keyboard reaches its final height (`rememberImeOpening` exists in `ImeSlidePadding.kt:115`), keep the 350 ms cap, and let typing proceed at once. Risk: medium; phase 2 starts about 300 ms later.
- **C3:** one state write per phase, and a narrow slice for the overlay root like `MainRootState`. Risk: low to medium; batching must not reorder dependent updates.
- **C4:** check each glance item's enabled toggle first, and attach listeners after the first draw. Risk: low to medium; rows could appear later, so pair it with D2.
- **C5:** only if frames are still missed after C1 to C4. Extending the layer-translation slide to other layouts is the riskiest change in this document because keyboard insets differ by OEM.
- **C6:** follows from A6; run any remaining decode after the keyboard settles.

### D. Content arriving late and moving the layout

| # | Finding | Where | Source | Status |
|---|---------|-------|--------|--------|
| D1 | The app grid is in the first frame only for the Pinned tab with no folders; otherwise it arrives after the keyboard wait and expands in | `search/core/SearchViewModelInitialStateFactory.kt:51-62`, `search/searchScreen/searchScreenLayout/ContentLayout.kt:316` | F N O | Reported |
| D2 | Home sections and glance rows arrive in several waves and push content | `ContentLayout.kt`, `widgetsPanel/HomePinnedWidgets.kt:152` | F N | Reported |
| D3 | The "Open Keyboard" pill appears after 200 ms and grows over 400 ms, pushing Home up | `search/searchScreen/SearchScreenContent.kt:81, 337-347` | O | Checked (the 200 ms constant) |
| D4 | Bottom search bar starts in floating geometry and morphs to full-bleed once the keyboard target is known | `search/searchScreen/components/SearchBarGeometry.kt:72-84` | N | Reported |
| D5 | The search engine strip can go from hidden to compact in the deferred phase, moving the bottom bar | `search/core/SearchStartupLifecycleDelegate.kt:567-580` | N | Reported |
| D6 | `key(backgroundSource, showWallpaperBackground)` wraps the whole content layout, so a late change rebuilds Home | `search/searchScreen/searchScreenLayout/SearchContentArea.kt:590` | N | Checked that the wrapper exists; whether those values change after launch is unconfirmed |
| D7 | App icons are cached in memory only, so a cold start loads each one through `PackageManager` | `search/apps/AppIconManager.kt:117` | F | Reported |

**Fixes.**
- **D1:** show the snapshot grid in the first frame for every tab, check for uninstalls in the background, and apply fresh suggestions only when they differ, without animation. Risk: medium.
- **D2:** reserve each section's height from the snapshot so sections fade in without moving anything.
- **D3:** when no keyboard will open, compose the pill visible in the first frame with no enter animation. Risk: low to medium.
- **D4:** seed the full-bleed state when the keyboard is going to open. Risk: low.
- **D5:** initialize the strip from the startup preferences. Depends on the A4 check.
- **D6:** remove the wrapper only after confirming nothing inside relies on being recreated.
- **D7:** a small disk cache for the visible grid's icons. This is the largest new piece of code here and must be keyed by app version, icon pack, shape and themed-icon setting. Treat it as optional.

### E. Keyboard focus and typing

| # | Finding | Where | Source | Status |
|---|---------|-------|--------|--------|
| E1 | Focus is requested only after layout and another recomposition, after the window has already gained focus | `search/searchScreen/components/SearchBar.kt:408-418` | A F N O | Reported by all four |
| E2 | Hardware-keyboard keys pressed before the field has focus are dropped | `app/MainActivity.kt:299` | O | Unconfirmed; reasoned from the code, not reproduced |
| E3 | Text sync between the field and the ViewModel may overwrite a fast backspace or autocorrect | `SearchBar.kt:299-377` | N | Unconfirmed; Astra read the same code and found no input-loss bug |
| E4 | Queries typed before the deferred phase finishes may miss aliases and shortcuts | `search/core/SearchStartupLifecycleDelegate.kt` | N | Unconfirmed: the only re-run is after phase 1 (`SearchStartupLifecycleLoading.kt:175`), but the deferred phase also waits while a query is active (`:637, :653`) |

**Fixes.**
- **E1:** request focus when the focus node attaches in the first composition, under exactly today's conditions (keyboard on launch, not returning from an in-app page, not the welcome morph, not Home-gesture suppression, not number pad). Keep the current effect as the fallback. Risk: medium; this area has many special cases.
- **E2 to E4:** reproduce first with a fast-typing test that compares the final field text with the ViewModel query. Fix only what reproduces. Do not rewrite the text sync on suspicion.

### F. Overlay and warm start

| # | Finding | Where | Source | Status |
|---|---------|-------|--------|--------|
| F1 | `onNewIntent` calls `renderOverlayContent()` again on every warm reopen | `overlay/OverlayActivity.kt:107-113` | A N O | Checked |
| F2 | The overlay waits 32 ms before starting its 400 ms entry animation | `overlay/OverlayRoot.kt:97, 146` | N | Checked |
| F3 | The overlay registers a wallpaper-changed receiver that bumps a counter nothing reads | `overlay/OverlayRoot.kt:158, 172` | N | Checked (the counter has no reader) |
| F4 | `TRIM_MEMORY_BACKGROUND` clears wallpaper and icon caches for the non-Home app, so warm starts redecode | `app/MainActivity.kt:281-291` | F O | Checked |

**Fixes.**
- **F1:** hold the animation token and glance mode in Compose state and update that state. Risk: low to medium.
- **F2:** measure whether the delay is visible before removing it; it may exist to avoid a flash.
- **F3:** delete the receiver and counter. Risk: none.
- **F4:** on `BACKGROUND`, keep the preview bitmap and first-screen icons, and clear the rest. Clear everything on critical levels. Risk: medium; a few MB more retained memory can cost some warm starts.

### G. Build and measurement

| # | Finding | Where | Source | Status |
|---|---------|-------|--------|--------|
| G1 | Baseline profile last regenerated 2026-11-18, 178 commits ago | `app/src/standardRelease/generated/baselineProfiles/` | F O | Checked |
| G2 | The profile generator always launches with the query "settings", so the empty-query Home launch is never profiled | `benchmark/.../BaselineProfileGenerator.kt:34, 49, 64, 79` | O | Checked |
| G3 | The F-Droid build has no generated profile, only the hand-written 158-line `app/src/main/baseline-prof.txt` | `app/src/` | O | Checked |
| G4 | The benchmark has no time-to-keyboard metric, no warm Home or overlay, no intent launches, and runs on an empty install | `benchmark/.../StartupBenchmark.kt` | A F O | Reported |
| G5 | Existing trace markers do not prove what their names suggest: `KeyboardVisible` fires on the first inset, `FirstInputAccepted` can fire on programmatic text | `SearchScreenContent.kt:227`, `SearchBar.kt:370` | A | Checked that both markers exist |

**Fixes.** Add empty-query generator journeys with a wallpaper and a theme background, regenerate, and commit a profile for F-Droid too. Extend the benchmark as described in step 0.

## Dropped from the source reports

- **Neon's millisecond estimates** ("5 to 40 ms", "15 to 30%"). None were measured.
- **Neon C4, Home flashing before an intent query is applied.** `handleIntent` runs inside `onCreate` (`app/MainActivity.kt:216`), which finishes before the first composition, and `onQueryChange` is a direct call. Re-add it only if a frame capture shows the flash.
- **Neon's synchronous preview decode on the main thread.** Replaced by the bounded wait in A2.
- **Fable's opaque-window fix for the launch cover.** Kept only as the not-recommended option in A1.
- **Font pre-warming.** Both reviews that raised it said to do it only if a trace shows it matters.

## Plan

**Step 0: measure the current build.**
- Extend the benchmark: time to keyboard at full height, warm Home and overlay, intent launches, and a populated install with each background mode.
- Add a counter for startup frames drawn with a fallback background (target 0).
- Capture one system trace per entry point to size B2, B3, B4, C1, C3 and C4.
- Resolve the unconfirmed items (A4, D6, E2 to E4).
- Drop anything a trace shows to be negligible.

**Step 1: low-risk speed.** G1 to G3, B1, B5, B6, F3.

**Step 2: first-frame correctness.** A2, A3, then A5 and A6.

**Step 3: keyboard smoothness.** C1, C2, C3, C4, C6.

**Step 4: keyboard start.** E1, then whichever of E2 to E4 reproduced.

**Step 5: layout stability.** D1 to D5, D6 if confirmed, D7 only if wanted.

**Step 6: medium-risk items, one at a time.** A1 after the frame-by-frame check, B2 to B4, F1, F2, F4.

**Step 7:** C5 only if frames are still missed.

**Step 8:** regenerate the profile, re-run step 0 on the same device, and write the side-by-side comparison. Anything inside run-to-run noise is reported as no measurable change.

Each step ends with `scripts/verify.sh` and a build to check on the phone.

## Measurement rules

- Same device, Android version, refresh rate, keyboard, permissions, default launcher and data for both runs.
- Release-like build with the profile applied.
- At least 15 to 20 launches per condition, reported as median and P90.
- Cold, warm and hot starts in separate rows.
- Metrics: time to initial display, time to keyboard at full height, frame duration P50/P90/P99, frame overrun and janky frame count.
- First-frame background and layout movement confirmed by frame-by-frame recording, not by trace markers alone.

## Manual checks after each step

For launcher icon, Home, assistant, web search, share, process text and overlay:

- the keyboard opens once, with no close and reopen
- the Home gesture with the keyboard open dismisses it
- returning from Settings or Widgets does not raise the keyboard
- the welcome animation, number pad and a hardware keyboard work
- intent queries and the retained query are kept; clear-on-launch still clears
- no background flash in any of the five background modes, light and dark
- bottom search bar, one-handed mode and Compact Layout do not jump
- tablet, portrait and landscape

## Decisions for you

1. **Where to measure.** The benchmark installs a debug-signed build of `com.tk.quicksearch`. Over a Play or F-Droid copy that needs an uninstall, which deletes your data. A spare device or second user profile avoids that; the emulator is repeatable but its timings will not match a phone.
2. **Launch cover (A1).** Try dropping it on API 30+ if the recording is clean, and fall back to the wallpaper-tinted cover otherwise?
3. **First-frame hold (A2).** Accept up to about 50 ms of first-frame delay in exchange for the image always being in the first frame?
4. **`Application` class (B4).** Add one to defer WorkManager, or leave WorkManager alone?
5. **Icon disk cache (D7).** Include it, or stop at reserved space with icons fading in?
