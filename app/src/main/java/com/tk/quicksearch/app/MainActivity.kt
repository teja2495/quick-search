package com.tk.quicksearch.app

import com.tk.quicksearch.search.searchScreen.setContentWithFrostedCards
import com.tk.quicksearch.search.apps.appLock.AppLockGate
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.os.Bundle
import android.view.WindowManager
import android.graphics.PixelFormat
import android.os.Trace
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tk.quicksearch.app.navigation.MainContent
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.app.navigation.NavigationRequest
import com.tk.quicksearch.app.navigation.RootDestination
import com.tk.quicksearch.app.navigation.SettingsNavigationMemory
import com.tk.quicksearch.app.startup.StartupCoordinator
import com.tk.quicksearch.pinnedNotifications.PinnedNotifications
import com.tk.quicksearch.app.startup.StartupMode
import com.tk.quicksearch.app.startup.StartupTrace
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.overlay.OverlayModeController
import com.tk.quicksearch.search.searchScreen.LockScreenAccessibilityService
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import com.tk.quicksearch.settings.notesSettings.NotesNavigationMemory
import com.tk.quicksearch.shared.ui.theme.QuickSearchTheme
import com.tk.quicksearch.shared.util.AppLanguageManager
import com.tk.quicksearch.search.data.preferences.BootstrapPreferences
import com.tk.quicksearch.shared.util.CrashLogManager
import com.tk.quicksearch.shared.util.isAssistantLaunch
import com.tk.quicksearch.widgets.searchWidget.SearchWidget
import com.tk.quicksearch.widgets.searchWidget.MicAction
import com.tk.quicksearch.widgets.searchWidget.VoiceSearchHandler
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.tk.quicksearch.shared.util.lockPortraitOrientationOnPhones
import com.tk.quicksearch.shared.util.isDarkTheme
import com.tk.quicksearch.shared.util.rememberBackgroundIsDark
import com.tk.quicksearch.shared.util.setSystemBarsDark

open class MainActivity : FragmentActivity() {
    private data class PendingContactActionPickerRequest(
        val contactId: Long,
        val isPrimary: Boolean,
        val serializedAction: String?,
    )

    companion object {
        const val ACTION_VOICE_SEARCH_SHORTCUT = "com.tk.quicksearch.action.VOICE_SEARCH_SHORTCUT"
        /** Public intent action that opens the hosted Widgets panel. */
        const val ACTION_OPEN_WIDGETS_PANEL = "com.tk.quicksearch.action.OPEN_WIDGETS_PANEL"
        /** Public intent action that opens the Notification History screen. */
        const val ACTION_OPEN_NOTIFICATION_HISTORY =
            "com.tk.quicksearch.action.OPEN_NOTIFICATION_HISTORY"
        /** Public intent action that opens the Manage Apps screen. */
        /** Public intent action that opens the overlay, even when Overlay Mode is off. */
        const val ACTION_OPEN_OVERLAY = "com.tk.quicksearch.action.OPEN_OVERLAY"
        /** Public intent action that opens full-screen search, even when Overlay Mode is on. */
        const val ACTION_OPEN_FULL_SCREEN = "com.tk.quicksearch.action.OPEN_FULL_SCREEN"
        const val ACTION_SEARCH_TARGET_SHORTCUT = "com.tk.quicksearch.action.SEARCH_TARGET_SHORTCUT"
        const val EXTRA_SHORTCUT_QUERY = "com.tk.quicksearch.extra.SHORTCUT_QUERY"
        const val EXTRA_SHORTCUT_TARGET_ENGINE = "com.tk.quicksearch.extra.SHORTCUT_TARGET_ENGINE"
        const val EXTRA_BASELINE_PROFILE_SKIP_ONBOARDING =
            "com.tk.quicksearch.extra.BASELINE_PROFILE_SKIP_ONBOARDING"

        private const val EXTRA_CONTACT_ACTION_PICKER = "overlay_contact_action_picker"
        private const val EXTRA_CONTACT_ACTION_PICKER_ID = "overlay_contact_action_picker_id"
        private const val EXTRA_CONTACT_ACTION_PICKER_IS_PRIMARY = "overlay_contact_action_picker_primary"
        private const val EXTRA_CONTACT_ACTION_PICKER_SERIALIZED_ACTION =
            "overlay_contact_action_picker_serialized_action"
        private const val TRACE_ON_CREATE_ENTRY = "QS.Startup.MainActivity.OnCreate"
        private const val TRACE_SET_CONTENT = "QS.Startup.MainActivity.SetContent"
        private const val TRACE_SEARCH_SURFACE_FIRST_COMPOSE =
            "QS.Startup.MainActivity.SearchSurfaceFirstCompose"
        private const val TRACE_CORE_SURFACE_READY = "QS.Startup.CoreSurface.Ready"
        private const val TRACE_WALLPAPER_PREVIEW_READY = "QS.Startup.WallpaperPreview.Ready"
        private const val TRACE_SUGGESTIONS_READY = "QS.Startup.Suggestions.Ready"
        private const val QUICK_SEARCH_BACKUP_EXTENSION = ".quicksearch"

    }

    /**
     * True when Android can draw the system wallpaper behind this window, so the System wallpaper
     * background shows without the wallpaper permission.
     */
    open val canShowSystemWallpaperBackdrop: Boolean
        get() = true

    private val searchViewModel: SearchViewModel by viewModels()
    private lateinit var userPreferences: UserAppPreferences
    private lateinit var startupCoordinator: StartupCoordinator
    private lateinit var voiceSearchHandler: VoiceSearchHandler
    private val pageBackdropTrimState = mutableIntStateOf(0)
    internal val pageBackdropTrimVersion: Int get() = pageBackdropTrimState.intValue
    private val navigationRequest = mutableStateOf<NavigationRequest?>(null)
    // True when the overlay handed off to this activity, so leaving goes back to the overlay.
    private val returnToOverlay = mutableStateOf(false)
    private var overlayReturnQuery: String? = null
    private val launchCover = LaunchTransitionCover(enabled = this !is HomeActivity)
    private var pendingSearchTargetShortcut: Pair<String, SearchTarget>? = null
    private var pendingContactActionPickerRequest: PendingContactActionPickerRequest? = null
    private var hasMainUiActivated = false
    private var hasSearchSurfaceComposeTraced = false
    private var hasCoreSurfaceReadyTraced = false
    private var hasWallpaperPreviewReadyTraced = false
    private var hasSuggestionsReadyTraced = false
    private var isActivityInstanceTracked = false
    private var importClassificationJob: Job? = null
    private var isFirstLaunchAtActivityStart = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        StartupTrace.beginSurface(javaClass.simpleName)
        CrashLogManager.install(this)
        AppLockGate.trackActivities(application)
        Trace.beginSection(TRACE_ON_CREATE_ENTRY)
        try {
            AppLanguageManager.applySavedAppLanguage(this)
            // Must be called before super.onCreate for edge-to-edge to work correctly on all versions
            val statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            val navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            enableEdgeToEdge(statusBarStyle, navigationBarStyle)

            super.onCreate(savedInstanceState)
            // Disable activity opening animation for instant appearance
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)

            initializePreferences()
            PinnedNotifications.reconcileAfterLaunch(this)
            // Hand off to the overlay before any window or surface setup it would throw away.
            if (launchOverlayIfNeeded(intent)) {
                return
            }
            lockPortraitOrientationOnPhones()
            UiSurfaceMemoryManager.onSurfaceCreated()
            isActivityInstanceTracked = true
            window.setBackgroundDrawable(null)
            if (this !is HomeActivity) {
                // Clearing the background leaves the window OPAQUE, and the renderer fixes its
                // opacity when the window attaches, ignoring later setFormat calls. Choose
                // TRANSLUCENT now so frames are cleared once the System wallpaper backdrop makes
                // the root transparent; otherwise moving content leaves ghosted copies behind.
                window.setFormat(PixelFormat.TRANSLUCENT)
            }

            val skipOnboardingForBaselineProfile =
                (BuildConfig.BUILD_TYPE == "nonMinifiedRelease" ||
                    BuildConfig.BUILD_TYPE == "benchmarkRelease") &&
                    intent.getBooleanExtra(EXTRA_BASELINE_PROFILE_SKIP_ONBOARDING, false)
            if (skipOnboardingForBaselineProfile && BootstrapPreferences.isFirstLaunch(this)) {
                // Benchmark builds only: record onboarding as done, like a returning user, so the
                // post-draw first-launch reconciliation doesn't recreate the activity every launch.
                userPreferences.setFirstLaunchCompleted()
            }
            isFirstLaunchAtActivityStart =
                !skipOnboardingForBaselineProfile && BootstrapPreferences.isFirstLaunch(this)

            // Before the window attaches, so the first frame already has the wallpaper behind it.
            updateSystemWallpaperWindowFlag(
                canShowSystemWallpaperBackdrop &&
                    searchViewModel.uiState.value.backgroundSource ==
                    com.tk.quicksearch.search.core.BackgroundSource.SYSTEM_WALLPAPER,
            )
            Trace.beginSection(TRACE_SET_CONTENT)
            try {
                setupContent()
            } finally {
                Trace.endSection()
            }

            startupCoordinator =
                StartupCoordinator(
                    context = this,
                    activity = this,
                    lifecycleScope = lifecycleScope,
                    viewModel = searchViewModel,
                    userPreferences = userPreferences,
                    isFirstLaunch = isFirstLaunchAtActivityStart,
                    mode = StartupMode.MAIN,
                )
            startupCoordinator.scheduleAfterFirstDraw(window)

            initializeVoiceSearchHandler()
            updateReturnToOverlay(intent)
            handleIntent(intent)
        } finally {
            Trace.endSection()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (launchOverlayIfNeeded(intent)) {
            return
        }
        updateReturnToOverlay(intent)
        handleIntent(intent)
        if (hasMainUiActivated) {
            maybeExecutePendingSearchTargetShortcut()
            maybeExecutePendingContactActionPickerRequest()
        }
    }

    /**
     * Handles Back once the search surface has no more in-app state to dismiss.
     *
     * Regular Quick Search launches return to the task underneath. The launcher
     * entry point overrides this so Back at Home remains on the Home surface.
     */
    protected open fun handleSearchBackPressed() {
        moveTaskToBack(true)
    }

    override fun onResume() {
        super.onResume()
        LockScreenAccessibilityService.onAppSurfaceResumed()
        UpdateHelper.checkForUpdatesIfDue(this, searchViewModel::onUpdateStateChanged)
    }

    override fun onPause() {
        super.onPause()
        LockScreenAccessibilityService.onAppSurfacePaused()
        com.tk.quicksearch.shared.util.expireDefaultHomeAppStatusReuse()
        com.tk.quicksearch.shared.util.expireDefaultDigitalAssistantStatusReuse()
    }

    override fun onStart() {
        super.onStart()
        UiSurfaceMemoryManager.onSurfaceStarted()
        launchCover.onStart(lifecycleScope)
    }

    override fun onEnterAnimationComplete() = super.onEnterAnimationComplete().also { launchCover.onEnterAnimationComplete() }

    override fun onStop() {
        super.onStop()
        UiSurfaceMemoryManager.onSurfaceStopped()
        searchViewModel.handleOnStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!isActivityInstanceTracked) return
        isActivityInstanceTracked = false
        UiSurfaceMemoryManager.onSurfaceDestroyed(isChangingConfigurations)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // UI_HIDDEN only means the user left the app; keep icons cached so they reappear instantly.
        // As the Home app, BACKGROUND too: every Home press would otherwise redecode icons and wallpaper.
        val isHomeInBackground =
            level == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND && this is HomeActivity && canShowSystemWallpaperBackdrop
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            pageBackdropTrimState.intValue++
            if (!isHomeInBackground) UiSurfaceMemoryManager.clearMemoryCaches()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        pageBackdropTrimState.intValue++
        UiSurfaceMemoryManager.clearMemoryCaches()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_ESCAPE && event.action == KeyEvent.ACTION_UP) {
            finish()
            return true
        }
        if (event.isOpenSettingsShortcut()) {
            navigationRequest.value = NavigationRequest(destination = RootDestination.Settings)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>,
        menu: Menu?,
        deviceId: Int,
    ) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data.add(quickSearchKeyboardShortcuts(this, includeOpenSettings = true))
    }

    private fun initializePreferences() {
        userPreferences = UserAppPreferences(this)
    }

    private fun updateReturnToOverlay(intent: Intent?) {
        returnToOverlay.value =
            intent?.getBooleanExtra(OverlayModeController.EXTRA_RETURN_TO_OVERLAY, false) ?: false
        overlayReturnQuery = intent?.getStringExtra(OverlayModeController.EXTRA_OVERLAY_RETURN_QUERY)
    }

    private fun launchOverlayIfNeeded(intent: Intent?): Boolean {
        val forceNormalLaunch =
            intent?.action == ACTION_OPEN_FULL_SCREEN ||
                intent?.getBooleanExtra(OverlayModeController.EXTRA_FORCE_NORMAL_LAUNCH, false)
                    ?: false
        val forceOverlayLaunch = intent?.action == ACTION_OPEN_OVERLAY
        if (!forceNormalLaunch && (forceOverlayLaunch || userPreferences.isOverlayModeEnabled())) {
            val isVoiceShortcutLaunch = intent?.action == ACTION_VOICE_SEARCH_SHORTCUT
            val isWidgetsPanelLaunch = intent?.action == ACTION_OPEN_WIDGETS_PANEL
            if (isWidgetsPanelLaunch) return false
            if (intent?.action == ACTION_OPEN_NOTIFICATION_HISTORY) return false
            val isAssistantLaunch = intent.isAssistantLaunch()
            val startVoiceForAssistant =
                isAssistantLaunch && userPreferences.isAssistantLaunchVoiceModeEnabled()
            val startVoiceFromShortcut = isVoiceShortcutLaunch
            val startVoiceFromWidget =
                intent?.getBooleanExtra(SearchWidget.EXTRA_START_VOICE_SEARCH, false) ?: false
            val micAction =
                intent
                    ?.getStringExtra(SearchWidget.EXTRA_MIC_ACTION)
                    ?.let { actionString ->
                        MicAction.entries.find { it.value == actionString }
                    }
                    ?: MicAction.DEFAULT_VOICE_SEARCH
            OverlayModeController.startOverlay(
                context = this,
                startVoiceSearch =
                    startVoiceForAssistant || startVoiceFromShortcut || startVoiceFromWidget,
                micAction = micAction,
                initialQuery = extractQueryFromIntent(intent),
            )
            finish()
            return true
        }
        return false
    }

    private fun initializeVoiceSearchHandler() {
        voiceSearchHandler = VoiceSearchHandler(this, searchViewModel::onVoiceQueryChange)
    }

    private fun setupContent() {
        setContentWithFrostedCards {
            val rootStateFlow =
                remember {
                    searchViewModel.uiState.map(MainRootState::from).distinctUntilChanged()
                }
            val uiState by rootStateFlow.collectAsStateWithLifecycle(
                initialValue = MainRootState.from(searchViewModel.uiState.value),
            )
            LaunchedEffect(uiState.showInRecents) {
                updateRecentsVisibility(showInRecents = uiState.showInRecents)
            }
            LaunchedEffect(uiState.showStatusBar) {
                updateStatusBarVisibility(showStatusBar = uiState.showStatusBar)
            }
            val showsSystemWallpaperBackdrop =
                canShowSystemWallpaperBackdrop &&
                    uiState.backgroundSource ==
                    com.tk.quicksearch.search.core.BackgroundSource.SYSTEM_WALLPAPER
            SideEffect { updateSystemWallpaperWindowFlag(showsSystemWallpaperBackdrop) }
            // Home and the widgets panel show the wallpaper or custom image, so the bars follow it
            // there. Settings and setup pages cover it with an opaque background, so they follow
            // the theme.
            val themeIsDark = uiState.appThemeMode.isDarkTheme()
            val backgroundIsDark =
                rememberBackgroundIsDark(
                    backgroundSource = uiState.backgroundSource,
                    customImageUri = uiState.customImageUri,
                    systemWallpaperShown = showsSystemWallpaperBackdrop,
                )
            var wallpaperCovered by remember { mutableStateOf(false) }
            val useDarkSystemBars = backgroundIsDark?.takeUnless { wallpaperCovered } ?: themeIsDark
            SideEffect { setSystemBarsDark(useDarkSystemBars) }
            QuickSearchTheme(
                fontScaleMultiplier = uiState.fontScaleMultiplier,
                useSystemFont = uiState.useSystemFont,
                appTheme = uiState.appTheme,
                appThemeMode = uiState.appThemeMode,
                backgroundSource = uiState.backgroundSource,
                customImageUri = uiState.customImageUri,
                accentColorMode = uiState.accentColorMode,
                customAccentColorArgb = uiState.customAccentColorArgb,
                deviceThemeEnabled = uiState.deviceThemeEnabled,
            ) {
                com.tk.quicksearch.reminders.ReminderEditorHost()
                com.tk.quicksearch.inAppBrowser.InAppBrowserHost()
                com.tk.quicksearch.shared.localNetwork.LocalNetworkPermissionHost()
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .then(
                                if (showsSystemWallpaperBackdrop) {
                                    launchCover.backdropModifier()
                                } else {
                                    Modifier.background(MaterialTheme.colorScheme.background)
                                },
                            ),
                ) {
                    LaunchedEffect(Unit) {
                        if (!hasSearchSurfaceComposeTraced) {
                            hasSearchSurfaceComposeTraced = true
                            Trace.beginSection(TRACE_SEARCH_SURFACE_FIRST_COMPOSE)
                            Trace.endSection()
                        }
                        if (!hasMainUiActivated) {
                            hasMainUiActivated = true
                            maybeExecutePendingSearchTargetShortcut()
                            maybeExecutePendingContactActionPickerRequest()
                        }
                    }

                    LaunchedEffect(
                        uiState.startupBackgroundPreviewPath,
                        uiState.wallpaperAvailable,
                        uiState.backgroundSource,
                    ) {
                        val hasImageBackground = uiState.backgroundSource != com.tk.quicksearch.search.core.BackgroundSource.THEME
                        val backgroundReady =
                            uiState.startupBackgroundPreviewPath != null || uiState.wallpaperAvailable
                        if (hasImageBackground && backgroundReady && !hasWallpaperPreviewReadyTraced) {
                            hasWallpaperPreviewReadyTraced = true
                            Trace.beginSection(TRACE_WALLPAPER_PREVIEW_READY)
                            Trace.endSection()
                        }
                    }

                    LaunchedEffect(uiState.appSuggestionsReady) {
                        if (uiState.appSuggestionsReady && !hasSuggestionsReadyTraced) {
                            hasSuggestionsReadyTraced = true
                            Trace.beginSection(TRACE_SUGGESTIONS_READY)
                            Trace.endSection()
                        }
                    }

                    LaunchedEffect(
                        uiState.isStartupCoreSurfaceReady,
                        uiState.startupBackgroundPreviewPath,
                        uiState.wallpaperAvailable,
                        uiState.backgroundSource,
                        uiState.appSuggestionsReady,
                    ) {
                        val backgroundReady =
                            uiState.backgroundSource == com.tk.quicksearch.search.core.BackgroundSource.THEME ||
                                uiState.startupBackgroundPreviewPath != null ||
                                uiState.wallpaperAvailable
                        val ready =
                            uiState.isStartupCoreSurfaceReady ||
                                (backgroundReady && uiState.appSuggestionsReady)
                        if (ready && !hasCoreSurfaceReadyTraced) {
                            hasCoreSurfaceReadyTraced = true
                            searchViewModel.markStartupCoreSurfaceReady()
                            Trace.beginSection(TRACE_CORE_SURFACE_READY)
                            Trace.endSection()
                        }
                    }

                    MainContent(
                        context = this@MainActivity,
                        userPreferences = userPreferences,
                        searchViewModel = searchViewModel,
                        isFirstLaunch = isFirstLaunchAtActivityStart,
                        allowSystemWallpaperBackdrop = showsSystemWallpaperBackdrop,
                        onSearchBackPressed = ::handleSearchBackPressed,
                        navigationRequest = navigationRequest.value,
                        onNavigationRequestHandled = { navigationRequest.value = null },
                        returnToOverlay = returnToOverlay.value,
                        onFinishActivity = {
                            if (returnToOverlay.value) {
                                OverlayModeController.startOverlay(this@MainActivity, initialQuery = overlayReturnQuery)
                            }
                            finish()
                        },
                        onWallpaperCoveredChange = { wallpaperCovered = it },
                    )
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun updateStatusBarVisibility(showStatusBar: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (showStatusBar) {
            controller.show(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    /**
     * Lets Android draw the system wallpaper behind this translucent window while it is the
     * background, so the widgets panel and search show it however they were opened, without the
     * wallpaper permission. [HomeActivity] sets up its own window once in onCreate.
     */
    private fun updateSystemWallpaperWindowFlag(showWallpaper: Boolean) {
        if (this is HomeActivity) return
        val flag = WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER
        val isShowingWallpaper = window.attributes.flags and flag != 0
        if (showWallpaper == isShowingWallpaper) return
        if (showWallpaper) {
            // onCreate already picked TRANSLUCENT so the renderer clears frames; keep the
            // surface format in step in case anything reset it.
            window.setFormat(PixelFormat.TRANSLUCENT)
            window.addFlags(flag)
        } else {
            window.clearFlags(flag)
        }
        // The translucent theme would otherwise leave the activity underneath (another launcher)
        // visible through the transparent root. Android only infers occlusion from the wallpaper
        // flag at some visibility updates, so state it: opaque while the wallpaper is the backdrop.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setTranslucent(!showWallpaper)
    }

    private fun updateRecentsVisibility(showInRecents: Boolean) {
        if (this is HomeActivity) return
        applyRecentsVisibility(showInRecents)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            val intentSnapshot = Intent(intent)
            importClassificationJob?.cancel()
            importClassificationJob =
                lifecycleScope.launch {
                    val settingsImportUri =
                        withContext(Dispatchers.IO) {
                            extractSettingsImportUri(intentSnapshot)
                        }
                    if (settingsImportUri != null) {
                        navigationRequest.value =
                            NavigationRequest(
                                destination = RootDestination.Settings,
                                settingsImportUri = settingsImportUri.toString(),
                            )
                    } else {
                        handleIntentAfterImportClassification(intentSnapshot)
                    }
                }
            return
        }

        handleIntentAfterImportClassification(intent)
    }

    private fun handleIntentAfterImportClassification(intent: Intent?) {
        if (intent?.action == ACTION_OPEN_FULL_SCREEN) {
            searchViewModel.clearQuery()
            navigationRequest.value = NavigationRequest(destination = RootDestination.Search)
        }

        if (isHomeOrLauncherLaunch(intent)) {
            val activeSettingsDetail = SettingsNavigationMemory.getLastOpenedSettingsDetail()
            val isHomeGestureLaunch = intent?.hasCategory(Intent.CATEGORY_HOME) == true
            val shouldNavigateHomeOnRelaunch =
                isHomeGestureLaunch || activeSettingsDetail != SettingsDetailType.API_KEY_SETUP
            if (shouldNavigateHomeOnRelaunch) {
                navigationRequest.value = NavigationRequest(destination = RootDestination.Search)
            }
            // HomeActivity is singleTask, so returning to the launcher can deliver a new HOME
            // intent without stopping the existing search surface first.
            if (isHomeGestureLaunch && userPreferences.isClearQueryOnLaunchEnabled()) {
                searchViewModel.clearQuery()
            }
        }

        val incomingText = extractQueryFromIntent(intent)
        if (incomingText != null) {
            searchViewModel.onQueryChange(incomingText)
        }

        if (intent?.action == ACTION_SEARCH_TARGET_SHORTCUT) {
            val query = intent.getStringExtra(EXTRA_SHORTCUT_QUERY)?.trim().orEmpty()
            val engineName = intent.getStringExtra(EXTRA_SHORTCUT_TARGET_ENGINE)
            val engine = engineName?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() }
            if (query.isNotBlank() && engine != null) {
                pendingSearchTargetShortcut = query to SearchTarget.Engine(engine)
            }
        }
        if (intent?.action == ACTION_VOICE_SEARCH_SHORTCUT) {
            voiceSearchHandler.handleMicAction(MicAction.DEFAULT_VOICE_SEARCH)
        }
        if (intent?.action == ACTION_OPEN_WIDGETS_PANEL) {
            navigationRequest.value = NavigationRequest(destination = RootDestination.WidgetsPanel)
        }
        if (intent?.action == ACTION_OPEN_NOTIFICATION_HISTORY) {
            navigationRequest.value =
                NavigationRequest(
                    destination = RootDestination.Settings,
                    settingsDetailType = SettingsDetailType.NOTIFICATION_HISTORY,
                )
        }
        if (
            intent.isAssistantLaunch() &&
                userPreferences.isAssistantLaunchVoiceModeEnabled()
        ) {
            voiceSearchHandler.handleMicAction(MicAction.DEFAULT_VOICE_SEARCH)
        }

        if (intent?.getBooleanExtra(OverlayModeController.EXTRA_OPEN_SETTINGS, false) == true) {
            val requestedDetail =
                intent.getStringExtra(OverlayModeController.EXTRA_OPEN_SETTINGS_DETAIL)
                    ?.let { name ->
                        runCatching { SettingsDetailType.valueOf(name) }.getOrNull()
                    }
                    ?: SettingsNavigationMemory.getLastOpenedSettingsDetail()
            val requestedNoteId = intent.getLongExtra(OverlayModeController.EXTRA_OPEN_NOTE_ID, -1L)
            if (requestedDetail == SettingsDetailType.NOTE_EDITOR && requestedNoteId > 0L) {
                NotesNavigationMemory.setPendingNoteId(requestedNoteId)
            }
            navigationRequest.value =
                NavigationRequest(
                    destination = RootDestination.Settings,
                    settingsDetailType = requestedDetail,
                )
            intent.removeExtra(OverlayModeController.EXTRA_OPEN_SETTINGS)
            intent.removeExtra(OverlayModeController.EXTRA_OPEN_SETTINGS_DETAIL)
            intent.removeExtra(OverlayModeController.EXTRA_OPEN_NOTE_ID)
        }
        intent?.getStringExtra(OverlayModeController.EXTRA_OPEN_PAGE)?.let { name ->
            RootDestination.entries.firstOrNull { it.name == name }?.let { page ->
                navigationRequest.value = NavigationRequest(destination = page)
            }
            intent.removeExtra(OverlayModeController.EXTRA_OPEN_PAGE)
        }
        val contactActionIntent = intent
        if (contactActionIntent?.getBooleanExtra(
                EXTRA_CONTACT_ACTION_PICKER,
                false,
            ) == true
        ) {
            val contactId =
                contactActionIntent.getLongExtra(
                    EXTRA_CONTACT_ACTION_PICKER_ID,
                    -1L,
                )
            val isPrimary =
                contactActionIntent.getBooleanExtra(
                    EXTRA_CONTACT_ACTION_PICKER_IS_PRIMARY,
                    true,
                )
            val serializedAction =
                contactActionIntent.getStringExtra(
                    EXTRA_CONTACT_ACTION_PICKER_SERIALIZED_ACTION,
                )
            if (contactId != -1L) {
                pendingContactActionPickerRequest =
                    PendingContactActionPickerRequest(
                        contactId = contactId,
                        isPrimary = isPrimary,
                        serializedAction = serializedAction,
                    )
            }
            contactActionIntent.removeExtra(EXTRA_CONTACT_ACTION_PICKER)
            contactActionIntent.removeExtra(EXTRA_CONTACT_ACTION_PICKER_ID)
            contactActionIntent.removeExtra(
                EXTRA_CONTACT_ACTION_PICKER_IS_PRIMARY,
            )
            contactActionIntent.removeExtra(
                EXTRA_CONTACT_ACTION_PICKER_SERIALIZED_ACTION,
            )
        }

        // Handle voice search from widget
        val shouldStartVoiceSearch =
            intent?.getBooleanExtra(SearchWidget.EXTRA_START_VOICE_SEARCH, false) ?: false
        if (shouldStartVoiceSearch) {
            intent.removeExtra(SearchWidget.EXTRA_START_VOICE_SEARCH)
            val micActionString = intent.getStringExtra(SearchWidget.EXTRA_MIC_ACTION)
            val micAction =
                micActionString?.let { actionString ->
                    MicAction.entries.find { it.value == actionString }
                }
                    ?: MicAction.DEFAULT_VOICE_SEARCH
            voiceSearchHandler.handleMicAction(micAction)
        }
    }

    private fun isHomeOrLauncherLaunch(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_MAIN) return false
        return intent.hasCategory(Intent.CATEGORY_LAUNCHER) ||
            intent.hasCategory(Intent.CATEGORY_HOME)
    }

    private fun extractSettingsImportUri(intent: Intent?): Uri? {
        if (intent?.action != Intent.ACTION_VIEW) return null
        val data = intent.data ?: return null
        val type = intent.type?.lowercase().orEmpty()
        val path = data.path?.lowercase().orEmpty()
        val segment = data.lastPathSegment?.lowercase().orEmpty()

        val displayName =
            runCatching {
                contentResolver
                    .query(data, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        val columnIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (columnIndex >= 0 && cursor.moveToFirst()) {
                            cursor.getString(columnIndex)
                        } else {
                            null
                        }
                    }
            }.getOrNull()
                ?.lowercase()
                .orEmpty()

        val hasBackupExtension =
            path.endsWith(QUICK_SEARCH_BACKUP_EXTENSION) ||
                segment.endsWith(QUICK_SEARCH_BACKUP_EXTENSION) ||
                displayName.endsWith(QUICK_SEARCH_BACKUP_EXTENSION)
        if (hasBackupExtension) return data

        // Some providers hide file names; accept openable binary/text file intents as a fallback.
        val isOpenable = intent.categories?.contains(Intent.CATEGORY_OPENABLE) == true
        val isGenericFileType =
            type == "application/octet-stream" ||
                type == "application/json" ||
                type == "*/*" ||
                type.isBlank()
        return if (isOpenable && isGenericFileType) data else null
    }

    private fun maybeExecutePendingSearchTargetShortcut() {
        val pending = pendingSearchTargetShortcut ?: return
        lifecycleScope.launch {
            repeat(30) {
                val dispatched =
                    runCatching {
                        searchViewModel.openSearchTarget(pending.first, pending.second)
                    }.isSuccess
                if (dispatched) {
                    pendingSearchTargetShortcut = null
                    return@launch
                }
                delay(50)
            }
            pendingSearchTargetShortcut = null
        }
    }

    private fun maybeExecutePendingContactActionPickerRequest() {
        val pending = pendingContactActionPickerRequest ?: return
        pendingContactActionPickerRequest = null
        searchViewModel.requestContactActionPicker(
            contactId = pending.contactId,
            isPrimary = pending.isPrimary,
            serializedAction = pending.serializedAction,
        )
    }
}
