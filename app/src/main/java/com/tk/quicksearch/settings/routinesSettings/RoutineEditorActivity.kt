package com.tk.quicksearch.settings.routinesSettings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tk.quicksearch.R
import com.tk.quicksearch.routines.Routine
import com.tk.quicksearch.routines.RoutineRepository
import com.tk.quicksearch.search.apps.appLock.AppLockGate
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.settings.shared.SettingsScreenBackground
import com.tk.quicksearch.shared.ui.components.PredictiveBackSlideHandler
import com.tk.quicksearch.shared.ui.components.predictiveBackSlide
import com.tk.quicksearch.shared.ui.components.rememberPredictiveBackSlideState
import com.tk.quicksearch.shared.ui.theme.QuickSearchTheme
import com.tk.quicksearch.shared.util.AppLanguageManager
import com.tk.quicksearch.shared.util.isDarkTheme
import com.tk.quicksearch.shared.util.setSystemBarsDark

/** Creates a routine, or edits the one whose id it was opened with. */
class RoutineEditorActivity : ComponentActivity() {
    /** Its own instance, so picking items doesn't touch what is typed on Home. */
    private val searchViewModel: SearchViewModel by viewModels()

    /** Set when the back gesture has already slid the page away, so closing adds no animation. */
    private var closedByBackGesture = false

    /** Every way out (header back, back key, back gesture) ends here. */
    @Suppress("DEPRECATION")
    override fun finish() {
        super.finish()
        if (closedByBackGesture) {
            overridePendingTransition(0, 0)
        } else {
            overridePendingTransition(R.anim.custom_info_slide_in_left, R.anim.custom_info_slide_out_right)
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLockGate.trackActivities(application)
        AppLanguageManager.applySavedAppLanguage(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val preferences = UserAppPreferences(applicationContext)
        val repository = RoutineRepository(applicationContext)
        val existing = intent.getIntExtra(EXTRA_ROUTINE_ID, 0).takeIf { it > 0 }?.let(repository::get)
        setContent {
            val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()
            val useDarkSystemBars = preferences.getAppThemeMode().isDarkTheme()
            SideEffect { setSystemBarsDark(useDarkSystemBars) }
            QuickSearchTheme(
                fontScaleMultiplier = preferences.getFontScaleMultiplier(),
                useSystemFont = preferences.shouldUseSystemFont(),
                appTheme = preferences.getAppTheme(),
                appThemeMode = preferences.getAppThemeMode(),
                backgroundSource = preferences.getBackgroundSource(),
                customImageUri = preferences.getCustomImageUri(),
                accentColorMode = preferences.getAccentColorMode(),
                customAccentColorArgb = preferences.getCustomAccentColorArgb(),
                deviceThemeEnabled = preferences.isDeviceThemeEnabled(),
            ) {
                val backSlide = rememberPredictiveBackSlideState()
                PredictiveBackSlideHandler(backSlide) {
                    closedByBackGesture = true
                    finish()
                }
                SettingsScreenBackground(
                    appTheme = preferences.getAppTheme(),
                    overlayThemeIntensity = preferences.getOverlayThemeIntensity(),
                    deviceThemeEnabled = preferences.isDeviceThemeEnabled(),
                    amoledThemeEnabled = preferences.isAmoledThemeEnabled(),
                    modifier = Modifier.predictiveBackSlide(backSlide).background(MaterialTheme.colorScheme.background),
                ) {
                    RoutineEditor(
                        initial = existing ?: Routine(),
                        searchState = searchState,
                        onQueryChange = searchViewModel::onQueryChange,
                        onBack = ::finish,
                        onSave = { routine ->
                            if (existing == null) {
                                repository.add(routine)
                                finish()
                            } else {
                                // Edits save as they're made, so the editor stays open.
                                repository.update(routine)
                            }
                        },
                        onDelete = {
                            existing?.let { repository.delete(it.id) }
                            finish()
                        },
                    )
                }
            }
        }
        window.decorView.post { searchViewModel.startStartupPhasesAfterFirstFrame() }
    }

    companion object {
        private const val EXTRA_ROUTINE_ID = "routine_id"

        /** Opens the routine with [id], or a new one. */
        @Suppress("DEPRECATION")
        fun open(
            context: Context,
            id: Int = 0,
        ) {
            context.startActivity(Intent(context, RoutineEditorActivity::class.java).putExtra(EXTRA_ROUTINE_ID, id))
            (context as? Activity)?.overridePendingTransition(R.anim.custom_info_slide_in_right, R.anim.custom_info_slide_out_left)
        }
    }
}
