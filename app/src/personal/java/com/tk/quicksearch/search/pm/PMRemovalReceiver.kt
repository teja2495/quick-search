package com.tk.quicksearch.search.pm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PMRemovalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.tk.myapp.action.VAULT_REMOVED") return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                // Invalidate in-flight reads before waiting for the vault mutex.
                PMService.lock()
                PMService.refresh(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}
