package com.tk.quicksearch.search.fileConversion

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Writes 16-bit PCM to a WAV file, and fills in the header's sizes on [close]. */
internal class WavWriter(file: File) : Closeable {
    private val output = RandomAccessFile(file, "rw").apply { setLength(0) }
    private var sampleRate = 0
    private var channels = 0
    private var dataSize = 0L

    init {
        output.write(ByteArray(HEADER_SIZE))
    }

    fun setFormat(
        sampleRate: Int,
        channels: Int,
    ) {
        if (dataSize > 0 && (sampleRate != this.sampleRate || channels != this.channels)) {
            throw IOException("The audio format changes partway through")
        }
        this.sampleRate = sampleRate
        this.channels = channels
    }

    /** Appends native-order samples; floats are converted to 16-bit. */
    fun write(
        samples: ByteBuffer,
        isFloat: Boolean,
    ) {
        val bytes =
            if (isFloat) {
                val floats = samples.order(ByteOrder.nativeOrder()).asFloatBuffer()
                val converted = ByteBuffer.allocate(floats.remaining() * 2).order(ByteOrder.LITTLE_ENDIAN)
                while (floats.hasRemaining()) {
                    converted.putShort((floats.get().coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort())
                }
                converted.array()
            } else {
                // Android only runs on little-endian devices, which is the order WAV uses.
                ByteArray(samples.remaining()).also(samples::get)
            }
        // The header stores sizes in 32 bits.
        if (dataSize + bytes.size > MAX_DATA_SIZE) throw IOException("Too long for a WAV file")
        output.write(bytes)
        dataSize += bytes.size
    }

    override fun close() {
        output.use {
            val header =
                ByteBuffer
                    .allocate(HEADER_SIZE)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .put("RIFF".toByteArray())
                    .putInt((dataSize + HEADER_SIZE - 8).toInt())
                    .put("WAVEfmt ".toByteArray())
                    .putInt(16)
                    .putShort(1)
                    .putShort(channels.toShort())
                    .putInt(sampleRate)
                    .putInt(sampleRate * channels * 2)
                    .putShort((channels * 2).toShort())
                    .putShort(16)
                    .put("data".toByteArray())
                    .putInt(dataSize.toInt())
            it.seek(0)
            it.write(header.array())
        }
    }

    private companion object {
        const val HEADER_SIZE = 44
        const val MAX_DATA_SIZE = 0xFFFF_FFFFL - HEADER_SIZE
    }
}
