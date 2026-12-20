package com.tk.quicksearch.search.pm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue

/** Main thread only. The sheet and pending reads belong to one generation, even across re-unlocks. */
internal class PMSession {
    var generation by mutableLongStateOf(0L)
        private set
    var key: ByteArray? = null
        private set
    private var expiresAt = 0L

    fun start(key: ByteArray, expiresAt: Long) {
        check(this.key == null)
        this.key = key
        this.expiresAt = expiresAt
    }

    fun expired(now: Long): Boolean = key != null && now >= expiresAt

    fun lock() {
        generation++
        key?.fill(0)
        key = null
    }
}

/** A different removal ID means Toolkit deleted and later replaced its vault while we were away. */
internal class PMVaultState(val present: Boolean, val removalId: String) {
    fun invalidates(savedId: String?): Boolean = !present || (savedId != null && removalId != savedId)
}
