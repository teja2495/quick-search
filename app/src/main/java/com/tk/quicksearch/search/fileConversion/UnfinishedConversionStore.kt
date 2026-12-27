package com.tk.quicksearch.search.fileConversion

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import com.tk.quicksearch.search.models.DeviceFile
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** A conversion that was started and hasn't finished, with all that's needed to start it again. */
internal data class UnfinishedConversion(
    val id: Long,
    val source: DeviceFile,
    val format: ConversionFormat,
    val reduction: SizeReduction?,
)

/**
 * Remembers conversions until they finish, so the ones cut off when Android closes the app can be
 * offered again. Kept out of preferences, which go into backups that another phone can restore.
 * Not thread-safe; [FileConversionManager] uses it from one thread at a time.
 */
internal class UnfinishedConversionStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "unfinished_conversions.json"))

    fun read(): List<UnfinishedConversion> {
        if (!file.baseFile.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(file.readFully().decodeToString())
            // One that can't be read, such as from a newer version of the app, doesn't lose the rest.
            (0 until array.length()).mapNotNull { index -> runCatching { decode(array.getJSONObject(index)) }.getOrNull() }
        }.getOrDefault(emptyList())
    }

    fun add(conversion: UnfinishedConversion) = write(read() + conversion)

    fun remove(id: Long) {
        val conversions = read()
        if (conversions.any { it.id == id }) write(conversions.filterNot { it.id == id })
    }

    private fun write(conversions: List<UnfinishedConversion>) {
        // Failing to save only means an interruption goes unreported.
        runCatching {
            if (conversions.isEmpty()) {
                file.delete()
                return
            }
            val bytes = JSONArray(conversions.map(::encode)).toString().encodeToByteArray()
            val stream = file.startWrite()
            try {
                stream.write(bytes)
                file.finishWrite(stream)
            } catch (exception: java.io.IOException) {
                file.failWrite(stream)
                throw exception
            }
        }
    }

    private fun encode(conversion: UnfinishedConversion) =
        JSONObject()
            .put("id", conversion.id)
            .put("uri", conversion.source.uri.toString())
            .put("name", conversion.source.displayName)
            .putOpt("mimeType", conversion.source.mimeType)
            .put("lastModified", conversion.source.lastModified)
            .putOpt("relativePath", conversion.source.relativePath)
            .putOpt("volumeName", conversion.source.volumeName)
            .put("format", conversion.format.name)
            .putOpt("reduction", conversion.reduction?.let(SizeReductionJson::encode))

    private fun decode(json: JSONObject) =
        UnfinishedConversion(
            id = json.getLong("id"),
            source =
                DeviceFile(
                    uri = Uri.parse(json.getString("uri")),
                    displayName = json.getString("name"),
                    mimeType = json.stringOrNull("mimeType"),
                    lastModified = json.getLong("lastModified"),
                    isDirectory = false,
                    relativePath = json.stringOrNull("relativePath"),
                    volumeName = json.stringOrNull("volumeName"),
                ),
            format = ConversionFormat.valueOf(json.getString("format")),
            reduction = json.optJSONObject("reduction")?.let(SizeReductionJson::decode),
        )

    private fun JSONObject.stringOrNull(key: String): String? = if (has(key)) getString(key) else null
}

internal object SizeReductionJson {
    fun encode(reduction: SizeReduction): JSONObject {
        val json = JSONObject().put("bytes", reduction.bytes).put("format", reduction.format.name)
        return when (reduction) {
            is SizeReduction.Image -> json.put("type", "image").put("size", reduction.size.name)
            is SizeReduction.Document -> json.put("type", "document").put("size", reduction.size.name)
            is SizeReduction.Pdf -> json.put("type", "pdf").put("size", reduction.size.name)
            is SizeReduction.Video ->
                json
                    .put("type", "video")
                    .put("shortSide", reduction.shortSide)
                    .put("resize", reduction.resize)
                    .put("videoBitrate", reduction.videoBitrate)
                    .put("audioBitrate", reduction.audioBitrate)
                    .put("isHdr", reduction.isHdr)
                    .put("hasAudio", reduction.hasAudio)
            is SizeReduction.Audio -> json.put("type", "audio").put("bitrate", reduction.bitrate)
        }
    }

    fun decode(json: JSONObject): SizeReduction {
        val bytes = json.getLong("bytes")
        val format = ConversionFormat.valueOf(json.getString("format"))
        fun size() = PictureSize.valueOf(json.getString("size"))
        return when (val type = json.getString("type")) {
            "image" -> SizeReduction.Image(size(), format, bytes)
            "document" -> SizeReduction.Document(size(), format, bytes)
            "pdf" -> SizeReduction.Pdf(size(), bytes)
            "video" ->
                SizeReduction.Video(
                    shortSide = json.getInt("shortSide"),
                    resize = json.getBoolean("resize"),
                    videoBitrate = json.getInt("videoBitrate"),
                    audioBitrate = json.getInt("audioBitrate"),
                    isHdr = json.getBoolean("isHdr"),
                    hasAudio = json.getBoolean("hasAudio"),
                    bytes = bytes,
                )
            "audio" -> SizeReduction.Audio(json.getInt("bitrate"), bytes)
            else -> error("Unknown size reduction $type")
        }
    }
}
