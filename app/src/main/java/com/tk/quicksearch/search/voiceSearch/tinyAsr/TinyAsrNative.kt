package com.tk.quicksearch.search.voiceSearch.tinyAsr

/**
 * TinyASR's native library, built by `native/tinyasr/build.sh`. Pointers are passed as Longs. A model
 * and its sessions must be used from one thread. F-Droid builds don't include the library.
 */
internal object TinyAsrNative {
    init {
        System.loadLibrary("quicksearch_tinyasr")
    }

    /** Throws [IllegalStateException] with the reason when a file can't be read. */
    external fun loadModel(modelPath: String, vadPath: String): Long

    external fun freeModel(models: Long)

    /** The model's language codes, one per line. */
    external fun languages(models: Long): String

    external fun newSession(models: Long, language: String): Long

    /** Feeds 16 kHz mono audio and returns the new events as UTF-8 JSON; see [TinyAsrTranscript]. */
    external fun push(session: Long, samples: FloatArray, count: Int): ByteArray?

    external fun finish(session: Long): ByteArray?

    external fun freeSession(session: Long)

    /** The language detector, from the contents of its file and the voice detector's; 0 when unreadable. */
    external fun loadDetector(model: ByteArray, vad: ByteArray): Long

    external fun freeDetector(detector: Long)

    /** How many of the first [count] 16 kHz samples are speech, or negative on an error. */
    external fun speechSamples(detector: Long, samples: FloatArray, count: Int): Int

    /**
     * The likeliest of the comma-separated [candidates], or null when there is no speech. Puts its
     * probability, 0 to 1, in the first element of [confidence]; it's low when none of them fits well.
     */
    external fun detectLanguage(
        detector: Long,
        samples: FloatArray,
        count: Int,
        candidates: String,
        confidence: FloatArray,
    ): String?
}
