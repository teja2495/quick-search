package com.tk.quicksearch.search.voiceSearch

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppMessages

/**
 * The search screen's mic action. Listens in the search bar when the device supports it and the
 * microphone is granted, otherwise opens the system voice screen; it never asks for the permission
 * (turning on the mic icon does). Tapping it while listening stops listening. Listening is
 * cancelled when the screen stops.
 */
@Composable
fun rememberVoiceInputStarter(onQueryChange: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    val fallbackLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            VoiceRecognition.fallbackResultText(result)?.let { currentOnQueryChange(it) }
        }
    val owner = remember(context) { context.findActivity() ?: context }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, owner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) VoiceRecognitionSession.cancel(owner)
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return remember(context, owner, fallbackLauncher) {
        {
            val launchFallback = {
                try {
                    fallbackLauncher.launch(VoiceRecognition.fallbackIntent(context))
                } catch (_: ActivityNotFoundException) {
                    AppMessages.show(context, R.string.voice_input_not_available)
                }
            }
            when {
                VoiceRecognitionSession.isListening.value -> VoiceRecognitionSession.stop()
                VoiceRecognition.canUseInAppInput(context) ->
                    VoiceRecognitionSession.start(
                        context = context,
                        owner = owner,
                        onText = { currentOnQueryChange(it) },
                        onUnavailable = launchFallback,
                    )
                else -> launchFallback()
            }
        }
    }
}

/**
 * Wraps the mic icon setting so turning it on asks for the microphone, every time it's turned on
 * while the permission is missing. A refusal just leaves voice search on the system voice screen.
 * Devices without a speech recognition service are never asked.
 */
@Composable
fun rememberMicIconToggle(onToggle: (Boolean) -> Unit): (Boolean) -> Unit {
    val context = LocalContext.current
    val currentOnToggle by rememberUpdatedState(onToggle)
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return remember(context, permissionLauncher) {
        { enabled ->
            currentOnToggle(enabled)
            if (enabled && VoiceRecognition.shouldRequestPermission(context)) {
                runCatching { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
