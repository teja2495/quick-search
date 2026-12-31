package com.tk.quicksearch.search.voiceAssistant

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.VoiceSearchPreferences
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.voiceSearch.VoiceRecognition
import com.tk.quicksearch.search.voiceSearch.VoiceRecognitionSession
import com.tk.quicksearch.shared.ui.components.AppMessages

/** The voice assistant of the search surface being shown, or null where it isn't offered. */
internal val LocalVoiceAssistantController = staticCompositionLocalOf<VoiceAssistantController?> { null }

/**
 * Opens, closes, and drives the voice assistant. The words go through the normal search query, so the voice assistant
 * shows the same results as typing, and Show more results only has to step out of the way.
 */
@Stable
internal class VoiceAssistantController(internal val actions: VoiceAssistantActions) {
    val router = VoiceAssistantRouter(this)

    var isOpen by mutableStateOf(false)
        private set

    /** What was heard. Kept while listening again, until the first new word replaces it. */
    var transcript by mutableStateOf("")
        private set

    /** Set when the surface left the screen, so the voice assistant is simply gone when it comes back. */
    var closesInstantly by mutableStateOf(false)
        private set

    /** Counts everything heard, so asking the same thing again is a new request. */
    var speechVersion by mutableIntStateOf(0)
        private set

    /** False once the last thing said was dealt with, so listening again in silence doesn't repeat it. */
    var hasNewRequest = false
        private set

    internal var startListening: () -> Unit = {}
    internal var cancelListening: () -> Unit = {}
    internal var hideKeyboard: () -> Unit = {}

    /** The system voice screen covers this one while it runs; its text comes back here. */
    internal var isAwaitingSystemVoiceInput = false

    fun open() {
        if (isOpen) return
        transcript = ""
        hasNewRequest = false
        router.reset()
        closesInstantly = false
        isOpen = true
        hideKeyboard()
        actions.clearQuery()
        actions.warmUp()
        startListening()
    }

    fun toggleListening() {
        if (VoiceRecognitionSession.isListening.value) VoiceRecognitionSession.stop() else startListening()
    }

    /** Leaves the voice assistant and starts over with an empty search. */
    fun close(instantly: Boolean = false) {
        if (!isOpen) return
        leave(instantly)
        actions.clearQuery()
    }

    /** Leaves the voice assistant but keeps the spoken query, so the regular results take over. */
    fun showMoreResults() {
        if (isOpen) leave(instantly = false)
    }

    /** Searches for what the user meant, which can differ from the words in [transcript]. */
    fun search(query: String) {
        if (isOpen) actions.search(query)
    }

    fun markHandled() {
        hasNewRequest = false
    }

    /** Claims the last thing said for an action. False when it was already acted on, or the user has left. */
    fun takeRequest(): Boolean = (isOpen && hasNewRequest).also { hasNewRequest = false }

    internal fun onHeard(text: String) {
        if (!isOpen || text.isBlank()) return
        hasNewRequest = true
        speechVersion++
        router.reset()
        transcript = text
        actions.search(text)
    }

    private fun leave(instantly: Boolean) {
        closesInstantly = instantly
        isOpen = false
        isAwaitingSystemVoiceInput = false
        cancelListening()
    }
}

/**
 * Creates the surface's [VoiceAssistantController]. Asks for the microphone the first time, and falls back
 * to the system voice screen when listening inside the app isn't possible.
 */
@Composable
internal fun rememberVoiceAssistantController(viewModel: SearchViewModel): VoiceAssistantController {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val owner = remember(context) { context.findActivity() ?: context }
    val controller = remember(viewModel) { VoiceAssistantController(VoiceAssistantActions(viewModel)) }

    val systemVoiceLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            controller.isAwaitingSystemVoiceInput = false
            VoiceRecognition.fallbackResultText(result)?.let(controller::onHeard)
        }
    val launchSystemVoiceInput = {
        controller.isAwaitingSystemVoiceInput = true
        try {
            systemVoiceLauncher.launch(VoiceRecognition.fallbackIntent(context))
        } catch (_: ActivityNotFoundException) {
            controller.isAwaitingSystemVoiceInput = false
            AppMessages.show(context, R.string.voice_input_not_available)
        }
    }
    val startInAppOrSystem: () -> Unit = {
        when {
            !controller.isOpen -> Unit
            VoiceRecognition.canUseInAppInput(context) ->
                VoiceRecognitionSession.start(
                    context = context,
                    owner = owner,
                    onText = controller::onHeard,
                    onUnavailable = { if (controller.isOpen) launchSystemVoiceInput() },
                )
            else -> launchSystemVoiceInput()
        }
    }
    val currentStart by rememberUpdatedState(startInAppOrSystem)
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { currentStart() }

    controller.cancelListening = { VoiceRecognitionSession.cancel(owner) }
    controller.hideKeyboard = {
        focusManager.clearFocus()
        keyboard?.hide()
    }
    controller.startListening = {
        if (VoiceRecognition.shouldRequestPermission(context) &&
            !VoiceSearchPreferences.wasMicButtonPermissionAsked(context)
        ) {
            VoiceSearchPreferences.markMicButtonPermissionAsked(context)
            runCatching { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                .onFailure { startInAppOrSystem() }
        } else {
            startInAppOrSystem()
        }
    }

    DisposableEffect(lifecycleOwner, controller) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP && !controller.isAwaitingSystemVoiceInput) {
                    controller.close(instantly = true)
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            // Opening one of the app's own pages keeps the query, so its results are there on return.
            if (controller.isOpen) controller.cancelListening()
        }
    }
    return controller
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
