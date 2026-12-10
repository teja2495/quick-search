package com.tk.quicksearch.search.data

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/*
 * Mechanics shared by the in-memory search snapshots (contacts, file names, calendar rows). Each
 * snapshot keeps its own freshness rules; these helpers only cover how they load and wait.
 */

/** One daemon thread per snapshot, so a load never blocks app exit and loads never run in parallel. */
internal fun snapshotLoadExecutor(threadName: String): ExecutorService =
    Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, threadName).apply { isDaemon = true }
    }

/**
 * Runs [action] on the main thread [delayMillis] after the latest [schedule], dropping any run still
 * pending, so a burst of provider changes triggers one reload.
 */
internal class DebouncedMainTask(
    private val delayMillis: Long,
    action: () -> Unit,
) {
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val runnable = Runnable(action)

    fun schedule(delayMillis: Long = this.delayMillis) {
        handler.removeCallbacks(runnable)
        handler.postDelayed(runnable, delayMillis)
    }

    fun cancel() {
        handler.removeCallbacks(runnable)
    }
}

private const val SNAPSHOT_WAIT_POLL_MILLIS = 50L

/**
 * Waits for a shared snapshot load, calling [checkCancelled] every 50ms so a superseded keystroke
 * stops waiting (by throwing) while the load carries on for the next one. A failed load surfaces
 * as [java.util.concurrent.ExecutionException].
 */
internal fun <T> Future<T>.awaitSnapshotLoad(checkCancelled: () -> Unit): T {
    while (true) {
        try {
            return get(SNAPSHOT_WAIT_POLL_MILLIS, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            checkCancelled()
        }
    }
}
