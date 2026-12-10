package com.tk.quicksearch.search.data

import android.os.CancellationSignal
import android.os.OperationCanceledException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Runs a blocking content-provider read with a [CancellationSignal] that is cancelled with the
 * calling coroutine, so a superseded keystroke's query stops instead of running to the end.
 */
internal suspend fun <T> withQueryCancellation(block: suspend (CancellationSignal) -> T): T =
    coroutineScope {
        val signal = CancellationSignal()
        val result =
            async {
                try {
                    block(signal)
                } catch (e: OperationCanceledException) {
                    throw CancellationException("MediaStore query cancelled").apply { initCause(e) }
                }
            }
        try {
            result.await()
        } catch (e: CancellationException) {
            signal.cancel()
            throw e
        }
    }
