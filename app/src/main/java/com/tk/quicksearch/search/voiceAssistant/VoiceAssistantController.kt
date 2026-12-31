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
import com.tk.quicksearch.search.voiceSearch.VoiceRecognition
import com.tk.quicksearch.search.voiceSearch.VoiceRecognitionSession
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource

/** The voice assistant of the search surface being shown, or null where it isn't offered. */
internal val LocalVoiceAssistantController = staticCompositionLocalOf<VoiceAssistantController?> { null }

/**
 * Opens, closes, and drives the voice assistant. The words go through the normal search query, so the voice assistant
 * shows the same results as typing, and Show more results only has to step out of the way.
 */
@Stable
internal class VoiceAssistantController {
    var isOpen by mutableStateOf(false)
        private set

    /** What was heard. Kept while listening again, until the first new word replaces it. */
    var transcript by mutableStateOf("")
        private set

    /** Set when the surface left the screen, so the voice assistant is simply gone when it comes back. */
    var closesInstantly by mutableStateOf(false)
        private set

    internal var onQueryChange: (String) -> Unit = {}
    internal var onClearQuery: () -> Unit = {}
    internal var onRequestAnswer: (String, QuickAnswerSource) -> Unit = { _, _ -> }
    internal var startListening: () -> Unit = {}
    internal var cancelListening: () -> Unit = {}
    internal var hideKeyboard: () -> Unit = {}

    /** The system voice screen covers this one while it runs; its text comes back here. */
    internal var isAwaitingSystemVoiceInput = false

    fun open() {
        if (isOpen) return
        transcript = ""
        closesInstantly = false
        isOpen = true
        hideKeyboard()
        onClearQuery()
        startListening()
    }

    fun toggleListening() {
        if (VoiceRecognitionSession.isListening.value) VoiceRecognitionSession.stop() else startListening()
    }

    /** Leaves the voice assistant and starts over with an empty search. */
    fun close(instantly: Boolean = false) {
        if (!isOpen) return
        leave(instantly)
        onClearQuery()
    }

    /** Leaves the voice assistant but keeps the spoken query, so the regular results take over. */
    fun showMoreResults() {
        if (isOpen) leave(instantly = false)
    }

    fun requestAnswer(query: String, source: QuickAnswerSource) = onRequestAnswer(query, source)

    internal fun onHeard(text: String) {
        if (!isOpen || text.isBlank() || text == transcript) return
        transcript = text
        onQueryChange(text)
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
internal fun rememberVoiceAssistantController(
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onRequestAnswer: (String, QuickAnswerSource) -> Unit,
): VoiceAssistantController {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val owner = remember(context) { context.findActivity() ?: context }
    val controller = remember { VoiceAssistantController() }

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

    controller.onQueryChange = onQueryChange
    controller.onClearQuery = onClearQuery
    controller.onRequestAnswer = onRequestAnswer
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
