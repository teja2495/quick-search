package com.tk.quicksearch.search.pm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.copySensitiveText

/**
 * Copies from the vault, marked sensitive and cleared after 30 seconds when scheduling permits. An alarm does the clearing
 * because Quick Search is usually in the background, possibly frozen, by then.
 */
@RequiresApi(Build.VERSION_CODES.P)
internal object PMClipboard {
    private const val LABEL = "quicksearch_secure"
    private const val CLEAR_AFTER_MS = 30_000L

    fun copy(context: Context, text: String): Boolean {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return false
        if (!copySensitiveText(context, LABEL, text)) return false
        val clear =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, PMClipboardReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val time = SystemClock.elapsedRealtime() + CLEAR_AFTER_MS
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, time, clear)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, time, clear)
        }
        return true
    }

    /** Leaves a newer copy alone when Android lets Quick Search see that it is one (only while on screen). */
    fun clear(context: Context) {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        val label = runCatching { clipboard.primaryClipDescription?.label }.getOrNull()
        if (label != null && label.toString() != LABEL) return
        runCatching { clipboard.clearPrimaryClip() }
    }
}

class PMClipboardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PMClipboard.clear(context)
    }
}
