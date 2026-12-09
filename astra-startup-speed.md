# Quick Search startup speed analysis

Reviewed revision `697503990`. The strongest starting point is the work that runs before Quick Search can draw its editor. Notification maintenance runs even on a launch that immediately redirects to the overlay. On a populated Pinned tab, building the first screen can also validate apps that the user will never see there. Both are specific enough to isolate in a trace. Their order here reflects how directly the code establishes the work and how easily it can be tested. Device timings and frame captures are still pending.

This review combines [Astra](startup-speed-astra.md), [Opus](startup-speed-opus.md), [Fable](startup-speed-fable.md), and [Neon](startup-speed-neon.md).

## Findings

### 1. Notification maintenance precedes the destination decision

MainActivity calls `PinnedNotifications.show` before it decides to open OverlayActivity. Even an empty combined notification triggers a cancellation, channel setup and a read of separate actions. Configured actions can also build compact and expanded views and post notifications. This applies when the activity is created. A hot return to a surviving activity has a different path. [MainActivity](app/src/main/java/com/tk/quicksearch/app/MainActivity.kt) · [PinnedNotifications](app/src/main/java/com/tk/quicksearch/pinnedNotifications/PinnedNotifications.kt)

Trace empty and configured launches separately. If the cost is material, schedule a single reconciliation using current settings after the destination draws. A redirecting activity can finish before its job runs, so the work needs an owner that survives the handoff. Check restoration and removal of both combined and separate actions.

### 2. Building the initial search state can validate more apps than the first screen displays

Before composition, the initial-state factory reads preferences, conditionally decodes the Home snapshot, loads history-related state and checks permissions. On the blank-query, folder-free cached Pinned path, it validates suggested, pinned and recent apps together. The ViewModel also initializes services and listeners. Their costs can vary independently with snapshot size, tab selection and process state. [Initial-state factory](app/src/main/java/com/tk/quicksearch/search/core/SearchViewModelInitialStateFactory.kt) · [SearchViewModel](app/src/main/java/com/tk/quicksearch/search/core/SearchViewModel.kt)

Time snapshot decoding, package checks and service initialization separately on the same populated fixture. First test limiting early validation to visible pins and moving the remaining checks into phase one. Preserve profile, exclusion and permission checks before displaying cached data. Measure both the first accepted edit and the first usable grid so moving work later cannot hide a regression.

### 3. The wallpaper transition has two independent causes

| Launch condition | What the code does | What to test |
|---|---|---|
| Regular Main surface relying on Android to display system wallpaper | A Monochrome cover hides the underlying app during entry, then fades. The 800 ms timeout is the fallback for a missing transition callback. An opaque child image can conceal the cover. | Capture entry from both another launcher and an ordinary app. A replacement must show the intended wallpaper while still concealing the previous app. |
| Custom image or bitmap-backed wallpaper | Preview prefetch depends on a matching path in the optional startup snapshot. The first composition can occur before pixels arrive. Blurred Home can briefly have sharp system wallpaper underneath. | Compare a memory hit, a cold preview decode and a missing preview. Record the first frame with the final crop, tint and blur, plus the later full-resolution swap. |

Prepare a small preview when appearance changes and make it available independently of the Home-content snapshot. Keep decoding off the main thread. On a cold miss, compare the visible fallback with the delay a bounded first-frame wait would introduce. A timeout always leaves a possible miss. [Launch cover](app/src/main/java/com/tk/quicksearch/app/LaunchTransitionCover.kt) · [Wallpaper rendering](app/src/main/java/com/tk/quicksearch/search/searchScreen/searchRoute/SearchScreenWallpaper.kt)

### 4. Image appearance can change after launch and is also sampled during composition

The theme and system-bar icon brightness resolve image appearance asynchronously. Separately, SearchScreen samples the bitmap during composition inside a `remember` keyed by the bitmap and background mode. Replacing the preview with a full bitmap can trigger another sample. This identifies a specific CPU operation and a potential visible color change. [Theme](app/src/main/java/com/tk/quicksearch/shared/ui/theme/Theme.kt) · [System bars](app/src/main/java/com/tk/quicksearch/shared/util/SystemBarAppearance.kt) · [SearchScreen](app/src/main/java/com/tk/quicksearch/search/searchScreen/SearchScreen.kt) · [Image sampling](app/src/main/java/com/tk/quicksearch/shared/util/ImageAppearanceUtils.kt)

Trace sampling on each image arrival and capture the accent and bar icons across frames. If material, share the off-main appearance result wherever the same image and settings determine the output. Test invalidation after a wallpaper change while the app is stopped and after switching custom images.

### 5. Keyboard readiness and Home-content timing have different signals

Initial focus depends on field layout and page state. The keyboard-visible marker fires at the first positive keyboard inset. After phase one, the coordinator can wait up to 350 ms for that signal and delays another 32 ms if it receives it. The signal may already have arrived during phase one. Home publication can therefore overlap the keyboard slide, and the constants alone cannot place it on a particular animation frame. The first-input marker observes an empty-to-nonempty text change, which also misses edits to a prefilled query. [Search bar](app/src/main/java/com/tk/quicksearch/search/searchScreen/components/SearchBar.kt) · [Visibility signal](app/src/main/java/com/tk/quicksearch/search/searchScreen/SearchScreenContent.kt) · [Startup coordinator](app/src/main/java/com/tk/quicksearch/search/core/SearchStartupCoordinator.kt)

Correlate focus, input connection, an accepted IME edit, Home publication and the end of keyboard motion on one timeline. If publication overlaps missed frame deadlines, move only nonessential updates beyond that interval. Keep typed queries responsive and preserve deliberate dismissal, Home gestures, hardware keyboards and return from Settings.

### 6. The delayed “Open Keyboard” button provides a reproducible layout case

On an eligible top-bar layout, the button waits 200 ms after it becomes eligible to appear. Its entrance can move Home content. A keyboard-off launch with this button enabled isolates that movement from the keyboard slide. Separately, a cached Pinned grid can appear immediately while other Home grids wait for publication. [Button eligibility and delay](app/src/main/java/com/tk/quicksearch/search/searchScreen/SearchScreenContent.kt) · [Bottom chrome](app/src/main/java/com/tk/quicksearch/search/searchScreen/SearchScreenBottomChrome.kt) · [Grid publication](app/src/main/java/com/tk/quicksearch/search/core/SearchStartupLifecycleLoading.kt)

Capture the button, grid and search-bar positions separately. If the button causes displacement on a known keyboard-off launch, test displaying it at its final size on the first frame. Preserve the suppression that prevents it flashing while the keyboard opens. Compare a populated Pinned tab with Recents before reserving space for late rows.

### 7. A reused overlay takes the content setup path again

OverlayActivity calls its render method from both initial creation and new-intent handling. Its root collects the full search UI state. Repeated setup is observable in code. Its impact on editor retention, recomposition and frame time needs a warm-reopen trace. [OverlayActivity](app/src/main/java/com/tk/quicksearch/overlay/OverlayActivity.kt)

Compare a direct cold overlay, a Main-to-overlay redirect, and a second intent delivered to an existing overlay. If repeated setup has a measurable cost, retain the root and update the mode, anchor and animation token as state. Verify that supplied text and voice actions are consumed once, including transitions between glance-only and full search.

### 8. Baseline-profile generation misses empty-query startup

The launcher, Home and overlay startup-profile journeys all open with the query `settings`. The startup benchmark already exercises empty-query launches, so there is a concrete mismatch between the path being measured and the one used to generate the profile. Generated profile files are checked in under standardRelease, alongside a separate shared hand-written profile. [Generator](benchmark/src/main/java/com/tk/quicksearch/benchmark/BaselineProfileGenerator.kt) · [Benchmark](benchmark/src/main/java/com/tk/quicksearch/benchmark/StartupBenchmark.kt) · [Generated standard profile](app/src/standardRelease/generated/baselineProfiles/baseline-prof.txt) · [Shared profile](app/src/main/baseline-prof.txt)

Add empty-query journeys alongside immediate search. Compare old and regenerated profiles against identical application code to isolate their contribution. Inspect the packaged profile for each release flavor before drawing distribution-specific conclusions.

## Measurement and decision order

| Outcome | Evidence to collect on the baseline and candidate |
|---|---|
| First displayed app frame | Time to initial display, reported separately for cold process start, warm activity recreation and hot return. |
| First correct background | Frame capture from launch through the full-image swap. Record the first correct frame and any later regression or exposure of the previous app. |
| First accepted input | Timestamp a controlled IME edit and verify the resulting field text and ViewModel query. Include a prefilled intent, rapid edits and deletion. Record probe cadence and keyboard animation end separately. |
| Smoothness and useful content | Frame deadlines missed / total, p95 frame overrun, first usable Home grid or search results, and search-bar position during keyboard motion. Correlate outliers with named trace sections. |

1. Capture the unchanged baseline on an isolated, populated test device or benchmark package. Start with regular cold launch, populated Pinned versus Recents, keyboard-off with the button enabled, and a reused overlay. Record device, refresh rate, IME, compilation mode, permissions and cache state.
2. Measure notification work and initial-state construction first. Change one cause at a time. Use matched baseline and candidate runs, alternate batches, and retain traces. Target at least 20 launches per primary condition and report medians, p90, sample counts and variation.
3. Use the wallpaper and keyboard captures to choose visual or scheduling changes. Cover readable and unreadable system wallpaper, custom image hits and misses, theme gradient, AMOLED and Material You. Check top and bottom bars, Compact Layout, one-handed mode and tablet on the affected routes.
4. Verify actual Home entry, assistant/search/share/process-text payloads, overlay redirects and hot returns. Run the profile comparison separately. Report improvements only where the measured difference exceeds run-to-run noise.
