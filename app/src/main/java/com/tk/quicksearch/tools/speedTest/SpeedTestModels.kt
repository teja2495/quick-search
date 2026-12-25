package com.tk.quicksearch.tools.speedTest

enum class SpeedTestStatus {
    Idle,

    /** The user has not yet agreed to M-Lab publishing the test's data. */
    NeedsConsent,
    Running,
    Success,
    Error,
}

enum class SpeedTestPhase {
    Connecting,
    Download,
    Upload,
}

enum class SpeedTestError {
    /** The device is offline or the connection failed. */
    Connection,

    /** M-Lab has no server to offer, or this network has run too many tests today. */
    Unavailable,
}

data class SpeedTestState(
    val status: SpeedTestStatus = SpeedTestStatus.Idle,
    val phase: SpeedTestPhase = SpeedTestPhase.Connecting,
    /** How much of the whole test is done, from 0 to 1. */
    val progress: Float = 0f,
    val measurement: SpeedTestMeasurement = SpeedTestMeasurement(),
    val error: SpeedTestError? = null,
    val activeQuery: String? = null,
)

/** What a test has measured so far. A value is null until it is known. */
data class SpeedTestMeasurement(
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val latencyMs: Double? = null,
    val serverLocation: String? = null,
)

data class SpeedTestProgress(
    val phase: SpeedTestPhase,
    val fraction: Float,
    val measurement: SpeedTestMeasurement,
)

class SpeedTestException(val error: SpeedTestError) : Exception()
