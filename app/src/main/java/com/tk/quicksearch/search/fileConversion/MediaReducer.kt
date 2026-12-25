package com.tk.quicksearch.search.fileConversion

import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import android.os.Build

/** Works out the sizes video and audio can be reduced to, from their length and the bitrates to encode at. */
internal object MediaReducer {
    private data class VideoPreset(
        val shortSide: Int,
        val videoBitrate: Int,
        val audioBitrate: Int,
    )

    private val videoPresets =
        listOf(
            VideoPreset(1_080, 5_000_000, 128_000),
            VideoPreset(720, 2_500_000, 128_000),
            VideoPreset(480, 1_200_000, 96_000),
            VideoPreset(360, 700_000, 96_000),
        )
    private val audioBitrates = listOf(128_000, 96_000, 64_000)

    private const val HIGH_FRAME_RATE = 40
    private const val HIGH_FRAME_RATE_COST = 1.5

    fun videoOptions(
        context: Context,
        source: Uri,
    ): List<SizeReduction> {
        val tracks = MediaConverter.trackFormats(context, source)
        val video = tracks.firstOrNull { it.mime.startsWith("video/") } ?: return emptyList()
        val audio = tracks.firstOrNull { it.mime.startsWith("audio/") }
        if (!listOfNotNull(video, audio).all(MediaConverter::canDecode)) return emptyList()
        val transfer = video.intOrNull(MediaFormat.KEY_COLOR_TRANSFER)
        val isHdr = transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == MediaFormat.COLOR_TRANSFER_HLG
        // Older versions can't turn HDR into the standard colors H.264 players expect.
        if (isHdr && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        return videoOptions(
            shortSide = minOf(video.intOrNull(MediaFormat.KEY_WIDTH) ?: 0, video.intOrNull(MediaFormat.KEY_HEIGHT) ?: 0),
            frameRate = video.intOrNull(MediaFormat.KEY_FRAME_RATE) ?: 0,
            durationUs = durationUs(tracks),
            isHdr = isHdr,
            hasAudio = audio != null,
        )
    }

    internal fun videoOptions(
        shortSide: Int,
        frameRate: Int,
        durationUs: Long,
        isHdr: Boolean,
        hasAudio: Boolean,
    ): List<SizeReduction.Video> {
        if (shortSide <= 0 || durationUs <= 0) return emptyList()
        return videoPresets
            .map { preset ->
                val videoBitrate =
                    if (frameRate > HIGH_FRAME_RATE) (preset.videoBitrate * HIGH_FRAME_RATE_COST).toInt() else preset.videoBitrate
                val totalBitrate = videoBitrate + if (hasAudio) preset.audioBitrate else 0
                SizeReduction.Video(
                    shortSide = minOf(preset.shortSide, shortSide),
                    resize = preset.shortSide < shortSide,
                    videoBitrate = videoBitrate,
                    audioBitrate = preset.audioBitrate,
                    isHdr = isHdr,
                    hasAudio = hasAudio,
                    bytes = bytes(totalBitrate, durationUs),
                )
            }
            // Presets above the video's own size all keep that size; the last fits it best.
            .associateBy { it.shortSide }
            .values
            .toList()
    }

    fun audioOptions(
        context: Context,
        source: Uri,
    ): List<SizeReduction> {
        val tracks = MediaConverter.trackFormats(context, source).filter { it.mime.startsWith("audio/") }
        if (tracks.isEmpty() || !MediaConverter.canDecode(tracks.first())) return emptyList()
        return audioBitrates.map { SizeReduction.Audio(it, bytes(it, durationUs(tracks))) }
    }

    private fun bytes(
        bitrate: Int,
        durationUs: Long,
    ): Long = (bitrate / 8.0 * durationUs / 1_000_000).toLong()

    private fun durationUs(tracks: List<MediaFormat>): Long =
        tracks.maxOf { if (it.containsKey(MediaFormat.KEY_DURATION)) it.getLong(MediaFormat.KEY_DURATION) else 0L }

    private fun MediaFormat.intOrNull(key: String): Int? =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrNull() else null

    private val MediaFormat.mime: String get() = getString(MediaFormat.KEY_MIME).orEmpty()
}
