package com.tk.quicksearch.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.lang.ref.WeakReference

/**
 * Updates from GitHub releases. Tapping Update on the Home card downloads the latest APK and opens
 * the system installer. If the user leaves or cancels, the card comes back and the next tap reuses
 * the downloaded file, so this never reports [AppUpdateState.READY_TO_INSTALL].
 */
object UpdateHelper {
    private const val TAG = "UpdateHelper"
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

    // A download outlives the activity that started it. Everything below is used on the main thread.
    private val scope = MainScope()
    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var lastCheckAtMs = 0L
    private var currentActivity = WeakReference<Activity>(null)
    private var stateListener: (AppUpdateState) -> Unit = {}

    fun checkForUpdates(
        activity: Activity,
        onUpdateStateChanged: (AppUpdateState) -> Unit,
    ) {
        // Debug builds have another application ID, so a release would install beside them.
        if (BuildConfig.DEBUG) return
        attach(activity, onUpdateStateChanged)
        lastCheckAtMs = SystemClock.elapsedRealtime()
        if (downloadJob?.isActive == true) {
            onUpdateStateChanged(AppUpdateState.DOWNLOADING)
            return
        }
        val context = activity.applicationContext
        checkJob?.cancel()
        checkJob =
            scope.launch {
                try {
                    if (!isCheckEnabled(context)) {
                        stateListener(AppUpdateState.NONE)
                        return@launch
                    }
                    val client = GitHubUpdateClient(context)
                    val release = client.cachedRelease(CHECK_INTERVAL_MS) ?: client.fetchLatestRelease()
                    if (release.isNewer()) {
                        stateListener(AppUpdateState.AVAILABLE)
                    } else {
                        client.clearDownloads()
                        stateListener(AppUpdateState.NONE)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to check for updates", e)
                }
            }
    }

    /** Re-checks on resume at most every few hours, because a Home launcher is rarely recreated. */
    fun checkForUpdatesIfDue(
        activity: Activity,
        onUpdateStateChanged: (AppUpdateState) -> Unit,
    ) {
        // The deferred startup check runs first; don't add work to the launch path.
        if (lastCheckAtMs == 0L) return
        attach(activity, onUpdateStateChanged)
        if (SystemClock.elapsedRealtime() - lastCheckAtMs < CHECK_INTERVAL_MS) return
        checkForUpdates(activity, onUpdateStateChanged)
    }

    fun startUpdate(
        activity: Activity,
        onUpdateStateChanged: (AppUpdateState) -> Unit,
    ) {
        attach(activity, onUpdateStateChanged)
        if (downloadJob?.isActive == true) return
        checkJob?.cancel()
        val context = activity.applicationContext
        stateListener(AppUpdateState.DOWNLOADING)
        Toast.makeText(context, R.string.update_downloading, Toast.LENGTH_SHORT).show()
        downloadJob =
            scope.launch {
                try {
                    val client = GitHubUpdateClient(context)
                    // The release on the card may have been replaced by a newer one since the check.
                    val release = client.fetchLatestRelease()
                    if (release == null || !release.isNewer()) {
                        stateListener(AppUpdateState.NONE)
                        return@launch
                    }
                    val apk = client.downloadApk(release)
                    stateListener(AppUpdateState.AVAILABLE)
                    openInstaller(apk)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to download the update", e)
                    stateListener(AppUpdateState.AVAILABLE)
                    Toast.makeText(context, R.string.update_download_failed, Toast.LENGTH_LONG).show()
                }
            }
    }

    /** Unused here: the installer opens as soon as the download finishes. */
    fun completeUpdate(activity: Activity) = Unit

    private fun attach(
        activity: Activity,
        onUpdateStateChanged: (AppUpdateState) -> Unit,
    ) {
        if (currentActivity.get() !== activity) currentActivity = WeakReference(activity)
        stateListener = onUpdateStateChanged
    }

    /** Does nothing when the user has left the app; the card is waiting when they return. */
    private fun openInstaller(apk: File) {
        val activity = currentActivity.get() ?: return
        val isResumed =
            (activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true
        if (!isResumed) return
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", apk)
        val intent =
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, APK_MIME_TYPE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            activity.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No installer available", e)
            Toast
                .makeText(activity, activity.getString(R.string.common_error_unable_to_open, apk.name), Toast.LENGTH_LONG)
                .show()
        }
    }

    private suspend fun isCheckEnabled(context: Context): Boolean =
        withContext(Dispatchers.IO) {
            UserAppPreferences(context).isBooleanSettingEnabled(BooleanSettings.GITHUB_UPDATES.setting)
        }

    private fun GitHubRelease?.isNewer(): Boolean = this != null && versionCode > BuildConfig.VERSION_CODE
}
