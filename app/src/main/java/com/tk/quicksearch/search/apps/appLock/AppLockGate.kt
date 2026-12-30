package com.tk.quicksearch.search.apps.appLock

import com.tk.quicksearch.shared.ui.components.AppMessages
import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.tk.quicksearch.R
import java.lang.ref.WeakReference

/**
 * Single entry point for anything that opens, inspects, or uninstalls a locked app. Every such path
 * goes through [runAfterUnlock] so a locked app can't be reached from a surface the lock missed.
 */
object AppLockGate {
    @Volatile
    private var resumedActivity: WeakReference<FragmentActivity>? = null

    @Volatile
    private var trackingActivities = false

    /**
     * Remembers the resumed activity so code holding only the application context (the ViewModel's
     * navigation) can still show a prompt, and drives [OwnAppLock]. Safe to call from every activity's onCreate.
     */
    fun trackActivities(application: Application) {
        if (trackingActivities) return
        trackingActivities = true
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    if (activity is FragmentActivity) resumedActivity = WeakReference(activity)
                    OwnAppLock.onActivityResumed(activity)
                }

                override fun onActivityPaused(activity: Activity) {
                    if (resumedActivity?.get() === activity) resumedActivity = null
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = OwnAppLock.onActivityStarted(activity)
                override fun onActivityStopped(activity: Activity) = OwnAppLock.onActivityStopped(activity)
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }

    fun isProtected(context: Context, packageName: String): Boolean =
        if (packageName == context.packageName) {
            OwnAppLock.needsUnlock(context)
        } else {
            AppLock.isLocked(context, packageName)
        }

    /** Runs [action] right away for unlocked apps, otherwise only after biometric authentication. */
    fun runAfterUnlock(
        context: Context,
        packageName: String,
        appName: String? = null,
        onCancelled: () -> Unit = {},
        action: () -> Unit,
    ) {
        if (!isProtected(context, packageName)) {
            action()
            return
        }
        authenticate(
            context,
            context.getString(R.string.app_lock_prompt_unlock, appName?.takeIf { it.isNotBlank() } ?: appLabel(context, packageName)),
            BiometricManager.Authenticators.BIOMETRIC_WEAK,
            onCancelled,
        ) {
            if (packageName == context.packageName) OwnAppLock.onUnlocked()
            // Already unlocked here, so Extend App Lock shouldn't ask again as the app opens.
            AppLockLaunchWatcher.allowLaunchFromQuickSearch(packageName)
            action()
        }
    }

    /** Like [runAfterUnlock] for actions that may open any of [packageNames]; one prompt covers them. */
    fun runAfterUnlockAny(
        context: Context,
        packageNames: Collection<String>,
        onCancelled: () -> Unit = {},
        action: () -> Unit,
    ) {
        val lockedPackage = packageNames.firstOrNull { isProtected(context, it) }
        if (lockedPackage == null) {
            action()
        } else {
            runAfterUnlock(context, lockedPackage, onCancelled = onCancelled, action = action)
        }
    }

    /**
     * Shows a biometric prompt on the activity behind [context]. A fresh prompt is built for every
     * request because BiometricPrompt keeps one callback per activity, so a prompt remembered from
     * earlier would deliver its success to whichever caller registered last.
     */
    fun authenticate(
        context: Context,
        promptTitle: String,
        allowedAuthenticators: Int,
        onCancelled: () -> Unit = {},
        onAuthenticated: () -> Unit,
    ) {
        val activity =
            context.findFragmentActivity()
                ?: resumedActivity?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
        if (activity == null) {
            // Fail closed: without an activity to host the prompt the locked app stays shut.
            AppMessages.show(context, R.string.app_lock_unavailable)
            onCancelled()
            return
        }
        val authenticators = resolveAuthenticators(activity, allowedAuthenticators)
        if (authenticators == null) {
            // No biometric and no screen lock: the prompt would fail at once, so say why.
            AppMessages.show(context, R.string.app_lock_requires_screen_lock, long = true)
            onCancelled()
            return
        }
        // BiometricPrompt must be built and shown on the main thread.
        activity.runOnUiThread {
            val prompt =
                BiometricPrompt(
                    activity,
                    ContextCompat.getMainExecutor(activity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            onAuthenticated()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (errorCode !in SilentErrorCodes && errString.isNotBlank()) {
                                AppMessages.show(activity, errString)
                            }
                            onCancelled()
                        }
                    },
                )
            val promptInfo =
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(promptTitle)
                    .setAllowedAuthenticators(authenticators)
                    .apply {
                        if (authenticators and BiometricManager.Authenticators.DEVICE_CREDENTIAL == 0) {
                            setNegativeButtonText(activity.getString(android.R.string.cancel))
                        }
                    }.build()
            prompt.authenticate(promptInfo)
        }
    }

    /** The activity behind [context], or the one on screen when [context] is the application. */
    internal fun hostActivity(context: Context): ComponentActivity? =
        (context.findComponentActivity() ?: resumedActivity?.get())?.takeUnless { it.isFinishing || it.isDestroyed }

    /** Errors the user caused or that need no explanation; everything else is shown. */
    private val SilentErrorCodes =
        setOf(
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
            BiometricPrompt.ERROR_CANCELED,
        )

    /**
     * Returns the authenticators the device can actually use for [requested], or null if none.
     * A biometric-only request falls back to biometric-or-screen-lock when no class 2 biometric is
     * enrolled (no fingerprint, or only a "convenience" face unlock), since BiometricPrompt would
     * otherwise error out before showing anything.
     */
    private fun resolveAuthenticators(context: Context, requested: Int): Int? {
        val biometricManager = BiometricManager.from(context)
        if (biometricManager.canAuthenticate(requested) == BiometricManager.BIOMETRIC_SUCCESS) {
            return requested
        }
        val keyguardManager = context.getSystemService(KeyguardManager::class.java)
        if (keyguardManager?.isDeviceSecure != true) return null
        if (requested and BiometricManager.Authenticators.DEVICE_CREDENTIAL != 0) return requested
        return BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }

    internal fun appLabel(context: Context, packageName: String): String =
        runCatching {
            val packageManager = context.packageManager
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        }.getOrDefault(packageName)

    private tailrec fun Context.findComponentActivity(): ComponentActivity? =
        when (this) {
            is ComponentActivity -> this
            is ContextWrapper -> baseContext.findComponentActivity()
            else -> null
        }

    private tailrec fun Context.findFragmentActivity(): FragmentActivity? =
        when (this) {
            is FragmentActivity -> this
            is ContextWrapper -> baseContext.findFragmentActivity()
            else -> null
        }
}
