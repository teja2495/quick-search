package com.tk.quicksearch.search.contacts.actions

import android.app.Activity
import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * WhatsApp can accept a call request and then close without calling (for example for your own
 * number, or while another call is running), and it reports nothing back. That shows up as one of
 * our screens returning to the foreground moments after the launch with no new call running.
 */
internal object WhatsAppCallFallback {
    /** Returning later than this is treated as the user ending or leaving a real call. */
    private const val RETURN_WINDOW_MS = 3_000L

    /** WhatsApp closes its landing screen shortly before showing the call screen, so wait out that gap. */
    private const val SETTLE_MS = 1_000L

    private val handler = Handler(Looper.getMainLooper())
    private var activeWatch: Watch? = null

    /** Call right before launching the WhatsApp call. Replaces any earlier watch. */
    @Synchronized
    fun watch(
        application: Application,
        onCallNotStarted: () -> Unit,
    ) {
        stopWatching()
        activeWatch = Watch(application, onCallNotStarted).also { it.start() }
    }

    @Synchronized
    fun stopWatching() {
        activeWatch?.stop()
        activeWatch = null
    }

    private fun isCallActive(context: Context): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        return audioManager != null && audioManager.mode != AudioManager.MODE_NORMAL
    }

    private class Watch(
        private val application: Application,
        private val onCallNotStarted: () -> Unit,
    ) : Application.ActivityLifecycleCallbacks {
        // An unrelated call may already be running, so only a newly started one counts as success.
        private val wasCallActive = isCallActive(application)
        private var hasLeftApp = false
        private var isSettling = false
        private var isWindowOver = false

        private val settle =
            Runnable {
                stopWatching()
                if (wasCallActive || !isCallActive(application)) {
                    Log.w("WhatsAppActions", "WhatsApp closed without calling, opening chat")
                    onCallNotStarted()
                }
            }

        private val endWindow =
            Runnable {
                isWindowOver = true
                if (!isSettling) stopWatching()
            }

        fun start() {
            application.registerActivityLifecycleCallbacks(this)
            handler.postDelayed(endWindow, RETURN_WINDOW_MS)
        }

        fun stop() {
            application.unregisterActivityLifecycleCallbacks(this)
            handler.removeCallbacks(settle)
            handler.removeCallbacks(endWindow)
        }

        override fun onActivityPaused(activity: Activity) {
            hasLeftApp = true
            isSettling = false
            handler.removeCallbacks(settle)
            if (isWindowOver) stopWatching()
        }

        override fun onActivityResumed(activity: Activity) {
            if (!hasLeftApp || isWindowOver) return
            isSettling = true
            handler.removeCallbacks(settle)
            handler.postDelayed(settle, SETTLE_MS)
        }

        override fun onActivityCreated(
            activity: Activity,
            savedInstanceState: Bundle?,
        ) = Unit

        override fun onActivityStarted(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(
            activity: Activity,
            outState: Bundle,
        ) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}
