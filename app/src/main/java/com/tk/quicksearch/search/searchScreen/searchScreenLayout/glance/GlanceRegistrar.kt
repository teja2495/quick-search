package com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance

import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs At a Glance rows' system registrations (receivers, torch and network callbacks), and the
 * launch-time wallpaper receivers, on one background thread. Each is a binder call, and the rows register during the first composition, so
 * on the main thread they lengthened the first frame. One thread keeps every unregister after its
 * register. Callbacks still arrive where they did: receivers on the main thread, others on the
 * handler they were registered with.
 */
internal object GlanceRegistrar {
    private val executor =
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "QS-GlanceRegistrar").apply { isDaemon = true }
        }

    /**
     * Calls [register] off the main thread; it returns whether the registration took. Returns the
     * dispose action, which calls [unregister] (also off the main thread) only if it did.
     */
    fun register(
        register: () -> Boolean,
        unregister: () -> Unit,
    ): () -> Unit {
        val disposed = AtomicBoolean(false)
        val registered = AtomicBoolean(false)
        executor.execute {
            if (!disposed.get()) registered.set(runCatching(register).getOrDefault(false))
        }
        return {
            disposed.set(true)
            executor.execute {
                if (registered.getAndSet(false)) runCatching(unregister)
            }
        }
    }
}
