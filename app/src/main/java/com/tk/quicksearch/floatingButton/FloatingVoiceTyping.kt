package com.tk.quicksearch.floatingButton

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.preferences.FloatingButtonKind
import com.tk.quicksearch.search.voiceSearch.VoiceRecognition
import com.tk.quicksearch.search.voiceSearch.VoiceRecognitionSession
import com.tk.quicksearch.search.voiceSearch.tinyAsr.TinyAsrStore
import com.tk.quicksearch.shared.ui.components.AppMessages
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The floating mic for voice typing in any app, shown while a text field is selected. A tap listens with TinyASR, and the text is typed
 * into the selected text field once the user pauses or taps again. Main thread only.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class FloatingVoiceTyping(
    private val service: AccessibilityService,
    /** Turns the service's access to text fields on only while the floating mic is. */
    onTurnedOnChange: (Boolean) -> Unit,
) {
    private val scope = MainScope()
    private var listening: Job? = null
    private var textFieldCheck: Job? = null

    val overlay =
        FloatingButtonOverlay(
            service = service,
            kind = FloatingButtonKind.VOICE_TYPING,
            iconRes = R.drawable.ic_widget_mic,
            descriptionRes = R.string.voice_floating_icon_title,
            isAvailable = { TinyAsrStore.isSelected(service) },
            availabilityKey = BooleanSettings.SPEECH_TO_TEXT_TINY_ASR.setting.preferenceKey,
            onTurnedOnChange = onTurnedOnChange,
            onHidden = ::cancel,
            isNeeded = false,
            onTap = ::onTap,
        )

    fun detach() {
        overlay.detach()
        cancel()
        scope.cancel()
    }

    /**
     * Shows the mic only while a text field is selected. Waits a moment, as moving between fields
     * leaves one before selecting the next, and while listening, so that what was said isn't lost.
     */
    fun onTextFieldChange() {
        textFieldCheck?.cancel()
        textFieldCheck =
            scope.launch {
                delay(TEXT_FIELD_SETTLE_MS)
                listening?.join()
                overlay.setNeeded(textField?.hasTextField == true)
            }
    }

    private val textField: VoiceTypingInputMethod? get() = service.inputMethod as? VoiceTypingInputMethod

    private fun onTap() {
        if (listening?.isActive == true) {
            VoiceRecognitionSession.stop()
            return
        }
        if (!VoiceRecognition.hasPermission(service)) {
            show(R.string.voice_floating_icon_mic_needed)
            openAppInfo()
            return
        }
        val models = TinyAsrStore.readyModels(service)
        if (models == null) {
            show(R.string.speech_to_text_needed)
            TinyAsrStore.downloadIfUnmetered(service)
            return
        }
        if (textField?.hasTextField != true) {
            show(R.string.voice_floating_icon_no_field)
            return
        }
        var text = ""
        VoiceRecognitionSession.startDictation(
            context = service,
            models = models,
            owner = this,
            onText = { text = it },
            onUnavailable = { show(R.string.voice_input_not_available) },
        )
        listening =
            scope.launch {
                overlay.setListening(true)
                val levels = launch { VoiceRecognitionSession.level.collect(overlay::setVoiceLevel) }
                try {
                    VoiceRecognitionSession.isListening.first { !it }
                    if (text.isNotEmpty()) type(text)
                } finally {
                    levels.cancel()
                    overlay.setListening(false)
                }
            }
    }

    /** Stops without typing, such as when the screen turns off or Quick Search opens. */
    private fun cancel() {
        listening?.cancel()
        listening = null
        VoiceRecognitionSession.cancel(this)
    }

    private fun type(text: String) {
        if (textField?.type(text) == true) return
        // The text field is gone, so keep what was said.
        val clipboard = service.getSystemService(ClipboardManager::class.java) ?: return
        runCatching { clipboard.setPrimaryClip(ClipData.newPlainText(null, text)) }
            .onSuccess { show(R.string.home_copied) }
            .onFailure { error -> Log.w(TAG, "dictation not copied", error) }
    }

    private fun openAppInfo() {
        val intent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", service.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { service.startActivity(intent) }
            .onFailure { error -> Log.w(TAG, "app info not opened", error) }
    }

    private fun show(
        @StringRes message: Int,
    ) = AppMessages.show(service, message)

    companion object {
        private const val TAG = "FloatingVoiceTyping"
        private const val TEXT_FIELD_SETTLE_MS = 100L

        /** Accessibility services can type without reading the screen only since Android 13. */
        @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.TIRAMISU)
        val isSupported: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && TinyAsrStore.isSupported
    }
}
