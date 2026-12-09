package com.tk.quicksearch.search.data.appShortcutRepository

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.UserHandle
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import com.tk.quicksearch.shared.ui.theme.DesignTokens

@Composable
internal fun ShortcutIcon(
    icon: ImageBitmap?,
    displayName: String,
    size: Dp,
) {
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = displayName,
                modifier = Modifier.fillMaxSize().padding(DesignTokens.SpacingXSmall),
                contentScale = ContentScale.Fit,
            )
        } else {
            val fallback =
                displayName
                    .trim()
                    .take(1)
                    .uppercase(Locale.getDefault())
                    .ifBlank { "?" }
            Text(
                text = fallback,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
internal fun rememberShortcutIcon(
    shortcut: StaticShortcut,
    iconSizePx: Int,
): ImageBitmap? {
    val context = LocalContext.current
    val cacheKey = remember(shortcut, iconSizePx) { shortcutIconCacheKey(shortcut, iconSizePx) }
    val cachedIcon = remember(cacheKey) { ShortcutIconMemoryCache.get(cacheKey) }
    // Keyed per shortcut: shortcuts of one app can share every icon source field, so a slot
    // reused by a different shortcut (e.g. after one is disabled) must still reload.
    val iconState =
        produceState(initialValue = cachedIcon, key1 = cacheKey) {
            if (cachedIcon != null) {
                value = cachedIcon
                return@produceState
            }
            if (ShortcutIconMemoryCache.isRecentFailure(cacheKey)) {
                value = null
                return@produceState
            }
            value = null
            value =
                withContext(Dispatchers.IO) {
                    loadShortcutIconBitmap(
                        context = context,
                        shortcut = shortcut,
                        iconSizePx = iconSizePx,
                        cacheKey = cacheKey,
                    )
                }
        }
    return cachedIcon ?: iconState.value
}

/** Blocking variant of [rememberShortcutIcon] for non-Compose surfaces such as notifications. */
fun loadShortcutIconAndroidBitmap(
    context: Context,
    shortcut: StaticShortcut,
    iconSizePx: Int,
): Bitmap? = loadShortcutIconBitmap(context, shortcut, iconSizePx)?.asAndroidBitmap()

/**
 * Warms [ShortcutIconMemoryCache] for the top visible [shortcuts] on [Dispatchers.IO] without
 * blocking search result delivery. Respects coroutine cancellation between items.
 */
suspend fun prefetchShortcutIcons(
    context: Context,
    shortcuts: List<StaticShortcut>,
    iconSizePx: Int,
) {
    if (shortcuts.isEmpty() || iconSizePx <= 0) return
    val appContext = context.applicationContext
    withContext(Dispatchers.IO) {
        for (shortcut in shortcuts) {
            currentCoroutineContext().ensureActive()
            val cacheKey = shortcutIconCacheKey(shortcut, iconSizePx)
            if (ShortcutIconMemoryCache.get(cacheKey) != null ||
                ShortcutIconMemoryCache.isRecentFailure(cacheKey)
            ) {
                continue
            }
            loadShortcutIconBitmap(
                context = appContext,
                shortcut = shortcut,
                iconSizePx = iconSizePx,
                cacheKey = cacheKey,
            )
        }
    }
}

private fun loadShortcutIconBitmap(
    context: Context,
    shortcut: StaticShortcut,
    iconSizePx: Int,
    cacheKey: String = shortcutIconCacheKey(shortcut, iconSizePx),
): ImageBitmap? {
    ShortcutIconMemoryCache.get(cacheKey)?.let { return it }
    if (ShortcutIconMemoryCache.isRecentFailure(cacheKey)) return null
    return loadShortcutIconBitmapUncached(context, shortcut, iconSizePx, cacheKey)
        .also { icon -> if (icon == null) ShortcutIconMemoryCache.markFailure(cacheKey) }
}

private fun loadShortcutIconBitmapUncached(
    context: Context,
    shortcut: StaticShortcut,
    iconSizePx: Int,
    cacheKey: String,
): ImageBitmap? {

    val embedded = shortcut.iconBase64?.takeIf { it.isNotBlank() }
    if (embedded != null) {
        val decoded = kotlin.runCatching { Base64.decode(embedded, Base64.DEFAULT) }.getOrNull()
        val bitmap =
            decoded?.let { bytes -> decodeScaledBitmap(bytes, iconSizePx) }
                ?.takeUnless { it.isFullyTransparent() }
        return bitmap?.asImageBitmap()?.also { ShortcutIconMemoryCache.put(cacheKey, it) }
    }

    loadLauncherAppsShortcutIcon(context, shortcut, iconSizePx)?.let { icon ->
        ShortcutIconMemoryCache.put(cacheKey, icon)
        return icon
    }

    val resId = shortcut.iconResId ?: return null
    val targetContext =
        kotlin.runCatching { context.createPackageContext(shortcut.packageName, 0) }.getOrNull()
            ?: return null
    // Shortcut drawables often reference theme attributes, which only resolve against the
    // owning app's theme; the bare package context theme leaves them transparent.
    val appTheme = targetContext.applicationInfo.theme
    if (appTheme != 0) {
        kotlin.runCatching { targetContext.setTheme(appTheme) }
    }

    val drawable =
        kotlin.runCatching { targetContext.resources.getDrawable(resId, targetContext.theme) }
            .getOrNull()
            ?: return null

    val sizePx = iconSizePx.coerceAtLeast(1)
    return kotlin.runCatching { drawable.toBitmap(width = sizePx, height = sizePx) }
        .getOrNull()
        ?.takeUnless { it.isFullyTransparent() }
        ?.asImageBitmap()
        ?.also { ShortcutIconMemoryCache.put(cacheKey, it) }
}

internal fun Bitmap.isFullyTransparent(): Boolean {
    if (!hasAlpha()) return false
    val w = width
    val h = height
    if (w <= 0 || h <= 0) return true
    // Fast-path: check center and four quadrant sample pixels before allocating a full pixel array.
    val midX = w ushr 1
    val midY = h ushr 1
    if (getPixel(midX, midY) ushr 24 != 0) return false
    val qx1 = w ushr 2
    val qy1 = h ushr 2
    val qx3 = (w * 3) ushr 2
    val qy3 = (h * 3) ushr 2
    if (getPixel(qx1, qy1) ushr 24 != 0 ||
        getPixel(qx3, qy1) ushr 24 != 0 ||
        getPixel(qx1, qy3) ushr 24 != 0 ||
        getPixel(qx3, qy3) ushr 24 != 0
    ) {
        return false
    }
    val pixels = IntArray(w * h)
    getPixels(pixels, 0, w, 0, 0, w, h)
    for (pixel in pixels) {
        if (pixel ushr 24 != 0) return false
    }
    return true
}

private fun shortcutIconCacheKey(shortcut: StaticShortcut, iconSizePx: Int): String {
    val launcherIntent = shortcut.launcherAppsIntent()
    return buildString(64) {
        append(shortcut.packageName)
        append('|')
        append(shortcut.id)
        append('|')
        if (launcherIntent != null) {
            append(launcherIntent.getStringExtra(EXTRA_LAUNCHER_APPS_SHORTCUT_PACKAGE).orEmpty())
            append(':')
            append(launcherIntent.getStringExtra(EXTRA_LAUNCHER_APPS_SHORTCUT_ID).orEmpty())
            append(':')
            append(launcherIntent.getLongExtra(EXTRA_LAUNCHER_APPS_SHORTCUT_USER_SERIAL, -1L))
        }
        append('|')
        append(shortcut.iconResId ?: 0)
        append('|')
        append(shortcut.iconBase64?.hashCode() ?: 0)
        append('|')
        append(iconSizePx)
    }
}

private fun StaticShortcut.launcherAppsIntent() =
    intents.firstOrNull { intent -> intent.action == ACTION_LAUNCHER_APPS_SHORTCUT }

private fun decodeScaledBitmap(bytes: ByteArray, iconSizePx: Int): Bitmap? {
    val targetSize = iconSizePx.coerceAtLeast(1)
    val bounds =
        BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, this)
        }
    val sampleSize =
        calculateInSampleSize(
            width = bounds.outWidth,
            height = bounds.outHeight,
            targetSize = targetSize,
        )
    return BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sampleSize },
    )
}

private fun calculateInSampleSize(width: Int, height: Int, targetSize: Int): Int {
    if (width <= targetSize && height <= targetSize) return 1
    var sampleSize = 1
    var halfWidth = width / 2
    var halfHeight = height / 2
    while (halfWidth / sampleSize >= targetSize && halfHeight / sampleSize >= targetSize) {
        sampleSize *= 2
    }
    return sampleSize.coerceAtLeast(1)
}

internal data class LauncherShortcutInfoKey(
    val packageName: String,
    val shortcutId: String,
    val userSerial: Long,
)

internal object LauncherAppsShortcutInfoCache {
    @Volatile
    private var entries: Map<LauncherShortcutInfoKey, ShortcutInfo> = emptyMap()
    private val fallbackEntries = LruCache<LauncherShortcutInfoKey, ShortcutInfo>(256)
    private val userHandleBySerial = ConcurrentHashMap<Long, UserHandle>()

    fun replaceAll(
        newEntries: Map<LauncherShortcutInfoKey, ShortcutInfo>,
        userHandles: Map<Long, UserHandle>,
    ) {
        entries = newEntries
        synchronized(fallbackEntries) { fallbackEntries.evictAll() }
        userHandleBySerial.clear()
        userHandleBySerial.putAll(userHandles)
    }

    fun get(packageName: String, shortcutId: String, userSerial: Long): ShortcutInfo? {
        val key = LauncherShortcutInfoKey(packageName, shortcutId, userSerial)
        entries[key]?.let { return it }
        return synchronized(fallbackEntries) { fallbackEntries.get(key) }
    }

    fun putFallback(packageName: String, shortcutId: String, userSerial: Long, info: ShortcutInfo) {
        val key = LauncherShortcutInfoKey(packageName, shortcutId, userSerial)
        synchronized(fallbackEntries) { fallbackEntries.put(key, info) }
    }

    fun getUserHandle(
        context: Context,
        launcherApps: LauncherApps,
        userSerial: Long,
    ): UserHandle? {
        if (userSerial >= 0L) {
            userHandleBySerial[userSerial]?.let { return it }
        }
        val resolved =
            runCatching {
                val userManager =
                    context.getSystemService(Context.USER_SERVICE) as android.os.UserManager
                val direct =
                    if (userSerial >= 0L) {
                        userManager.getUserForSerialNumber(userSerial)
                    } else {
                        null
                    }
                direct
                    ?: launcherApps.profiles.firstOrNull { profile ->
                        userManager.getSerialNumberForUser(profile) == userSerial
                    }
                    ?: launcherApps.profiles.firstOrNull()
            }.getOrNull()
        if (resolved != null && userSerial >= 0L) {
            userHandleBySerial[userSerial] = resolved
        }
        return resolved
    }

    fun removePackage(packageName: String) {
        val current = entries
        if (current.isNotEmpty()) {
            entries = current.filterKeys { it.packageName != packageName }
        }
        synchronized(fallbackEntries) {
            for (key in fallbackEntries.snapshot().keys) {
                if (key.packageName == packageName) {
                    fallbackEntries.remove(key)
                }
            }
        }
    }

    fun clear() {
        entries = emptyMap()
        synchronized(fallbackEntries) { fallbackEntries.evictAll() }
        userHandleBySerial.clear()
    }
}

private fun decodeLauncherAppsShortcutDrawable(
    launcherApps: LauncherApps,
    info: ShortcutInfo,
    density: Int,
    sizePx: Int,
): ImageBitmap? {
    val drawable =
        runCatching { launcherApps.getShortcutIconDrawable(info, density) }.getOrNull()
            ?: return null
    return runCatching { drawable.toBitmap(width = sizePx, height = sizePx) }
        .getOrNull()
        ?.takeUnless { it.isFullyTransparent() }
        ?.asImageBitmap()
}

private fun loadLauncherAppsShortcutIcon(
    context: Context,
    shortcut: StaticShortcut,
    iconSizePx: Int,
): ImageBitmap? {
    val launcherIntent = shortcut.launcherAppsIntent() ?: return null
    val packageName =
        launcherIntent.getStringExtra(EXTRA_LAUNCHER_APPS_SHORTCUT_PACKAGE)
            ?.takeIf { it.isNotBlank() }
            ?: return null
    val shortcutId =
        launcherIntent.getStringExtra(EXTRA_LAUNCHER_APPS_SHORTCUT_ID)
            ?.takeIf { it.isNotBlank() }
            ?: return null
    val userSerial = launcherIntent.getLongExtra(EXTRA_LAUNCHER_APPS_SHORTCUT_USER_SERIAL, -1L)
    val launcherApps =
        context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return null
    val density = context.resources.displayMetrics.densityDpi
    val sizePx = iconSizePx.coerceAtLeast(1)

    // Fast path: reuse ShortcutInfo captured during bulk loadShortcutsViaLauncherApps (1 Binder IPC).
    LauncherAppsShortcutInfoCache.get(packageName, shortcutId, userSerial)?.let { cachedInfo ->
        decodeLauncherAppsShortcutDrawable(launcherApps, cachedInfo, density, sizePx)?.let { return it }
    }

    if (!launcherApps.hasShortcutHostPermission()) return null

    val userHandle =
        LauncherAppsShortcutInfoCache.getUserHandle(context, launcherApps, userSerial)
            ?: return null

    val query =
        LauncherApps.ShortcutQuery().apply {
            setPackage(packageName)
            setShortcutIds(listOf(shortcutId))
            setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
            )
        }
    val info: ShortcutInfo =
        runCatching { launcherApps.getShortcuts(query, userHandle) }
            .getOrNull()
            .orEmpty()
            .firstOrNull { it.`package` == packageName && it.id == shortcutId && it.isEnabled }
            ?: return null
    LauncherAppsShortcutInfoCache.putFallback(packageName, shortcutId, userSerial, info)
    return decodeLauncherAppsShortcutDrawable(launcherApps, info, density, sizePx)
}

private object ShortcutIconMemoryCache {
    private const val MAX_CACHE_SIZE_BYTES = 4 * 1024 * 1024
    private const val BYTES_PER_PIXEL = 4

    private val cache =
        object : LruCache<String, ImageBitmap>(MAX_CACHE_SIZE_BYTES) {
            override fun sizeOf(key: String, value: ImageBitmap): Int =
                (value.width.toLong() * value.height.toLong() * BYTES_PER_PIXEL)
                    .coerceIn(1, Int.MAX_VALUE.toLong())
                    .toInt()
        }

    fun get(key: String): ImageBitmap? = synchronized(cache) { cache.get(key) }

    fun put(key: String, icon: ImageBitmap) {
        synchronized(cache) { cache.put(key, icon) }
    }

    // Icons that failed to load, with when they failed. Rows scrolled back into view skip the
    // system lookups for a while; the time limit lets a transient failure (e.g. an app still
    // installing) recover without clearing the whole cache.
    private const val FAILURE_RETRY_MS = 60_000L
    private val failures = LruCache<String, Long>(256)

    fun isRecentFailure(key: String): Boolean =
        synchronized(failures) {
            val failedAt = failures.get(key) ?: return false
            if (android.os.SystemClock.elapsedRealtime() - failedAt < FAILURE_RETRY_MS) {
                true
            } else {
                failures.remove(key)
                false
            }
        }

    fun markFailure(key: String) {
        synchronized(failures) { failures.put(key, android.os.SystemClock.elapsedRealtime()) }
    }

    fun clear() {
        synchronized(cache) { cache.evictAll() }
        synchronized(failures) { failures.evictAll() }
    }
}

fun clearShortcutIconMemoryCache() {
    ShortcutIconMemoryCache.clear()
    LauncherAppsShortcutInfoCache.clear()
}
