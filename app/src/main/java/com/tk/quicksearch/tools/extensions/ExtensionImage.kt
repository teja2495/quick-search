package com.tk.quicksearch.tools.extensions

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.tk.quicksearch.shared.ui.theme.AppColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val CACHE_BYTES = 8 * 1024 * 1024

/** Decoded covers, keyed by URL and the size they were decoded for. */
private val imageCache =
    object : LruCache<String, ImageBitmap>(CACHE_BYTES) {
        override fun sizeOf(
            key: String,
            value: ImageBitmap,
        ): Int = value.width * value.height * 4
    }

fun clearExtensionImageMemoryCache() = imageCache.evictAll()

private suspend fun loadImage(
    url: String,
    sizePx: Int,
): ImageBitmap? {
    val key = "$sizePx|$url"
    imageCache.get(key)?.let { return it }
    return try {
        val bytes = ExtensionHttp.getBytes(url)
        withContext(Dispatchers.Default) { decodeSampled(bytes, sizePx) }?.also { imageCache.put(key, it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

/** Decodes to about [sizePx] on the longer side, never below it unless the image is smaller. */
private fun decodeSampled(
    bytes: ByteArray,
    sizePx: Int,
): ImageBitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    val longerSide = maxOf(options.outWidth, options.outHeight)
    if (longerSide <= 0) return null
    var sample = 1
    while (longerSide / (sample * 2) >= sizePx) sample *= 2
    options.inJustDecodeBounds = false
    options.inSampleSize = sample
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}

/**
 * A result's cover, with the extension's icon in its place while it loads or when it is missing.
 * Decorative: the title beside it already names the result. [modifier] sets the size, and
 * [longerSide] is the longer side of it.
 */
@Composable
internal fun ExtensionImage(
    url: String?,
    type: ExtensionType,
    longerSide: Dp,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    val sizePx = with(LocalDensity.current) { longerSide.roundToPx() }
    val image by produceState(initialValue = url?.let { imageCache.get("$sizePx|$it") }, url, sizePx) {
        if (url == null) {
            value = null
        } else {
            // A sharper version of the same cover replaces the current one only once it has loaded.
            loadImage(url, sizePx)?.let { value = it }
        }
    }
    Box(
        modifier =
            modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = AppColors.TintFaintAlpha)),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Icon(
                imageVector = type.icon(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
