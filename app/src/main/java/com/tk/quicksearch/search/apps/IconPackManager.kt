package com.tk.quicksearch.search.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.content.res.Resources
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.Log
import android.util.Xml
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import com.tk.quicksearch.search.core.IconPackInfo
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private const val MAX_ICON_BITMAP_SIZE = 512

data class IconPackDrawableInfo(
    val drawableName: String,
    val targetPackages: Set<String>,
)

/**
 * Discovers installed icon packs and loads icons from their appfilter and drawable catalogs.
 */
object IconPackManager {
    private const val TAG = "IconPackManager"
    private const val DEFAULT_MASK_SCALE_FACTOR = 1f
    private const val MIN_MASK_SCALE_FACTOR = 0.4f
    private const val MAX_MASK_SCALE_FACTOR = 1.6f
    private const val DEFAULT_FALLBACK_ICON_SIZE = 192
    private const val MAX_FALLBACK_ICON_SIZE = MAX_ICON_BITMAP_SIZE

    private data class IconPackRenderData(
        val packageMapping: Map<String, String>,
        val backDrawables: List<String> = emptyList(),
        val maskDrawable: String? = null,
        val overlayDrawable: String? = null,
        val scaleFactor: Float = DEFAULT_MASK_SCALE_FACTOR,
    )

    // Common intents/categories used by popular icon packs (Nova, Lawnchair, etc.)
    private val ICON_PACK_ACTIONS =
        listOf(
            "com.novalauncher.THEME",
            "com.anddoes.launcher.THEME",
            "org.adw.launcher.THEMES",
            "org.adw.launcher.icons.ACTION_PICK_ICON",
        )
    private val ICON_PACK_CATEGORIES =
        listOf(
            "com.novalauncher.THEME",
            "com.anddoes.launcher.THEME",
            "com.teslacoilsw.launcher.THEME",
        )

    private val renderDataCache = ConcurrentHashMap<String, IconPackRenderData>()
    private val drawableCatalogCache = ConcurrentHashMap<String, Set<String>>()
    private val resourcesCache = ConcurrentHashMap<String, Resources>()

    /**
     * Returns a sorted list of installed icon packs.
     */
    fun findInstalledIconPacks(context: Context): List<IconPackInfo> {
        val packageManager = context.packageManager
        val packages = discoverIconPackPackages(packageManager)
        return packages
            .mapNotNull { packageName ->
                createIconPackInfo(packageManager, packageName)
            }.sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    /**
     * Discovers packages that contain icon packs by querying known intent actions and categories,
     * then excluding home launchers (e.g. Nova, Lawnchair) that also declare THEME intents.
     *
     * Avoid scanning all installed APK resources as a fallback. Opening arbitrary APK assets can
     * trigger native allocation failures on some devices/firmware.
     */
    private fun discoverIconPackPackages(packageManager: PackageManager): Set<String> {
        val packages = mutableSetOf<String>()

        ICON_PACK_ACTIONS.forEach { action ->
            val intent = Intent(action)
            packages.addAll(queryPackages(packageManager, intent))
        }

        ICON_PACK_CATEGORIES.forEach { category ->
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            packages.addAll(queryPackages(packageManager, intent))
        }

        packages.removeAll(getHomeLauncherPackages(packageManager))
        return packages
    }

    private fun getHomeLauncherPackages(packageManager: PackageManager): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return queryPackages(packageManager, intent)
    }

    /**
     * Creates an IconPackInfo object for the given package, or null if the package cannot be resolved.
     */
    private fun createIconPackInfo(
        packageManager: PackageManager,
        packageName: String,
    ): IconPackInfo? =
        runCatching {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            val label = packageManager.getApplicationLabel(appInfo).toString()
            IconPackInfo(
                packageName = packageName,
                label = label.ifBlank { packageName },
            )
        }.getOrNull()

    /**
     * Loads an app icon bitmap from the specified icon pack, or null if unavailable.
     * [loadBaseIcon] overrides the app's own icon used by the pack's masked fallback; work profile
     * callers pass the work profile icon so apps not installed in the personal profile still work.
     * [maxSize] caps the rendered size in pixels so callers that show small icons don't rasterize
     * full-size pack drawables first. Caller must invoke this on a background thread.
     */
    fun loadIconBitmap(
        context: Context,
        iconPackPackage: String,
        targetPackage: String,
        loadBaseIcon: (() -> Drawable?)? = null,
        maxSize: Int = MAX_ICON_BITMAP_SIZE,
    ): ImageBitmap? {
        val resources = getIconPackResources(context, iconPackPackage) ?: return null
        val renderData = loadAppFilterRenderData(iconPackPackage, resources)
        val drawableName = renderData.packageMapping[targetPackage]

        if (!drawableName.isNullOrBlank()) {
            val drawable = loadDrawable(resources, iconPackPackage, drawableName) ?: return null
            return drawable.toBitmapSafely(maxSize)
        }

        val shouldMaskUnsupportedIcons =
            UserAppPreferences(context).isIconPackUnsupportedIconMaskEnabled()
        if (!shouldMaskUnsupportedIcons) return null

        return buildMaskedFallbackIcon(
            context = context,
            resources = resources,
            iconPackPackage = iconPackPackage,
            targetPackage = targetPackage,
            renderData = renderData,
            loadBaseIcon = loadBaseIcon,
            maxSize = maxSize,
        )
    }

    /**
     * Returns icon-pack drawables together with the app packages they are declared for.
     *
     * The drawable resource name is often unrelated to the app's display name, so callers that
     * offer search should use [targetPackages] as well as [drawableName].
     */
    fun getIconDrawables(context: Context, iconPackPackage: String): List<IconPackDrawableInfo> {
        val resources = getIconPackResources(context, iconPackPackage) ?: return emptyList()
        return mergeIconPackDrawables(
            packageMapping = loadAppFilterRenderData(iconPackPackage, resources).packageMapping,
            catalogDrawableNames = loadDrawableCatalog(iconPackPackage, resources),
        )
    }

    /** Returns true only when the pack explicitly maps the app to a loadable icon. */
    fun hasExplicitIcon(
        context: Context,
        iconPackPackage: String,
        targetPackage: String,
    ): Boolean {
        val resources = getIconPackResources(context, iconPackPackage) ?: return false
        val drawableName =
            loadAppFilterRenderData(iconPackPackage, resources).packageMapping[targetPackage]
                ?: return false
        return loadDrawable(resources, iconPackPackage, drawableName) != null
    }

    /** Returns true when the pack changes the app's icon, through its own icon or the pack's mask. */
    fun changesAppIcon(
        context: Context,
        iconPackPackage: String,
        targetPackage: String,
    ): Boolean {
        val resources = getIconPackResources(context, iconPackPackage) ?: return false
        val renderData = loadAppFilterRenderData(iconPackPackage, resources)
        if (!renderData.packageMapping[targetPackage].isNullOrBlank()) {
            return hasExplicitIcon(context, iconPackPackage, targetPackage)
        }
        if (!UserAppPreferences(context).isIconPackUnsupportedIconMaskEnabled()) return false

        // Same background choice as buildMaskedFallbackIcon.
        val backDrawable =
            renderData.backDrawables.takeIf { it.isNotEmpty() }?.let { backgrounds ->
                backgrounds[Math.floorMod(targetPackage.hashCode(), backgrounds.size)]
            }
        return listOfNotNull(backDrawable, renderData.maskDrawable, renderData.overlayDrawable)
            .any { loadDrawable(resources, iconPackPackage, it) != null }
    }

    /** Loads one explicitly selected drawable from an icon pack, at most [maxSize] pixels per side. */
    fun loadDrawableBitmap(
        context: Context,
        iconPackPackage: String,
        drawableName: String,
        maxSize: Int = MAX_ICON_BITMAP_SIZE,
    ): ImageBitmap? {
        val resources = getIconPackResources(context, iconPackPackage) ?: return null
        return loadDrawable(resources, iconPackPackage, drawableName)?.toBitmapSafely(maxSize)
    }

    fun clearAllCaches() {
        renderDataCache.clear()
        drawableCatalogCache.clear()
        resourcesCache.clear()
    }

    /**
     * Queries the package manager for activities that match the given intent,
     * returning a set of package names.
     */
    private fun queryPackages(
        packageManager: PackageManager,
        intent: Intent,
    ): Set<String> =
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }.mapNotNull { it.activityInfo?.packageName }.toSet()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query icon packs for intent $intent", e)
            emptySet()
        }

    /**
     * Retrieves the Resources object for the specified icon pack package,
     * using cached values when available.
     */
    private fun getIconPackResources(
        context: Context,
        iconPackPackage: String,
    ): Resources? {
        resourcesCache[iconPackPackage]?.let { return it }

        val resources =
            runCatching {
                val packageManager = context.packageManager
                packageManager.getResourcesForApplication(iconPackPackage)
            }.onFailure {
                Log.w(TAG, "Unable to load resources for icon pack $iconPackPackage", it)
            }.getOrNull() ?: return null

        resourcesCache[iconPackPackage] = resources
        return resources
    }

    /**
     * Loads and caches the appfilter mapping from the icon pack's XML file,
     * returning a map of package names to drawable names.
     */
    private fun loadAppFilterRenderData(
        iconPackPackage: String,
        resources: Resources,
    ): IconPackRenderData {
        renderDataCache[iconPackPackage]?.let { return it }

        val renderData = parseAppFilter(resources, iconPackPackage)
        renderDataCache[iconPackPackage] = renderData
        return renderData
    }

    /** Loads the complete icon list exposed by standard icon-pack drawable.xml catalogs. */
    private fun loadDrawableCatalog(
        iconPackPackage: String,
        resources: Resources,
    ): Set<String> =
        drawableCatalogCache.getOrPut(iconPackPackage) {
            getDrawableCatalogFromAssets(resources).takeIf { it.isNotEmpty() }
                ?: getDrawableCatalogFromResources(resources, iconPackPackage)
        }

    private fun getDrawableCatalogFromAssets(resources: Resources): Set<String> =
        runCatching { resources.assets.open("drawable.xml") }
            .getOrNull()
            ?.use(::parseDrawableCatalog)
            .orEmpty()

    private fun getDrawableCatalogFromResources(
        resources: Resources,
        packageName: String,
    ): Set<String> {
        val xmlResId = resources.getIdentifier("drawable", "xml", packageName)
        if (xmlResId == 0) return emptySet()

        return runCatching {
            parseDrawableCatalog(resources.getXml(xmlResId))
        }.onFailure {
            Log.w(TAG, "Failed to parse drawable.xml from resources for $packageName", it)
        }.getOrDefault(emptySet())
    }

    private fun parseDrawableCatalog(stream: InputStream): Set<String> =
        runCatching {
            val parser = Xml.newPullParser()
            parser.setInput(stream, null)
            parseDrawableCatalog(parser)
        }.onFailure {
            Log.w(TAG, "Failed to parse drawable.xml from assets", it)
        }.getOrDefault(emptySet())

    private fun parseDrawableCatalog(parser: XmlPullParser): Set<String> {
        val drawableNames = linkedSetOf<String>()
        var eventType = parser.eventType

        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG && parser.name.equals("item", ignoreCase = true)) {
                parser.getAttributeValue(null, "drawable")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(drawableNames::add)
            }
            eventType = parser.next()
        }
        return drawableNames
    }

    /**
     * Parses the appfilter.xml file from the icon pack, trying assets first, then resources.
     * Returns a mapping of package names to drawable names.
     */
    private fun parseAppFilter(
        resources: Resources,
        packageName: String,
    ): IconPackRenderData {
        // Try assets/appfilter.xml first
        getAppFilterFromAssets(resources)?.let { return it }

        // Fallback to res/xml/appfilter.xml
        return getAppFilterFromResources(resources, packageName)
    }

    /**
     * Attempts to parse appfilter.xml from the assets directory.
     */
    private fun getAppFilterFromAssets(resources: Resources): IconPackRenderData? =
        runCatching { resources.assets.open("appfilter.xml") }
            .getOrNull()
            ?.use { stream -> parseIconPackXml(stream) }

    /**
     * Attempts to parse appfilter.xml from the res/xml directory.
     */
    private fun getAppFilterFromResources(
        resources: Resources,
        packageName: String,
    ): IconPackRenderData {
        val xmlResId = resources.getIdentifier("appfilter", "xml", packageName)
        if (xmlResId == 0) return IconPackRenderData(emptyMap())

        return try {
            val parser = resources.getXml(xmlResId)
            parseIconPackXml(parser) ?: IconPackRenderData(emptyMap())
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse appfilter.xml from resources for $packageName", e)
            IconPackRenderData(emptyMap())
        }
    }

    /**
     * Parses an InputStream containing icon pack XML data.
     */
    private fun parseIconPackXml(stream: InputStream): IconPackRenderData? =
        try {
            val parser = Xml.newPullParser()
            parser.setInput(stream, null)
            parseIconPackXml(parser)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse appfilter.xml from assets", e)
            null
        }

    /**
     * Parses XML using the provided XmlPullParser, extracting package-to-drawable mappings
     * from "item" elements with "component" and "drawable" attributes.
     */
    private fun parseIconPackXml(parser: XmlPullParser): IconPackRenderData? {
        val mapping = mutableMapOf<String, String>()
        val backDrawables = mutableListOf<String>()
        var maskDrawable: String? = null
        var overlayDrawable: String? = null
        var scaleFactor = DEFAULT_MASK_SCALE_FACTOR

        return try {
            var xmlEventType = parser.eventType
            while (xmlEventType != XmlPullParser.END_DOCUMENT) {
                if (xmlEventType == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "item" -> {
                            val component = parser.getAttributeValue(null, "component")
                            val drawableName = parser.getAttributeValue(null, "drawable")
                            val packageAttr = parser.getAttributeValue(null, "package")

                            val packageName =
                                when {
                                    !packageAttr.isNullOrBlank() -> packageAttr
                                    else -> extractPackageFromComponent(component)
                                }

                            if (!packageName.isNullOrBlank() && !drawableName.isNullOrBlank()) {
                                // Keep the first mapping we see for a package to avoid overriding with aliases.
                                mapping.putIfAbsent(packageName, drawableName)
                            }
                        }
                        "iconback" -> {
                            backDrawables += extractImageAttributes(parser)
                        }
                        "iconmask" -> {
                            if (maskDrawable.isNullOrBlank()) {
                                maskDrawable = extractImageAttributes(parser).firstOrNull()
                            }
                        }
                        "iconupon" -> {
                            if (overlayDrawable.isNullOrBlank()) {
                                overlayDrawable = extractImageAttributes(parser).firstOrNull()
                            }
                        }
                        "scale" -> {
                            val parsedScale = parser.getAttributeValue(null, "factor")?.toFloatOrNull()
                            if (parsedScale != null && parsedScale > 0f) {
                                scaleFactor = parsedScale.coerceIn(MIN_MASK_SCALE_FACTOR, MAX_MASK_SCALE_FACTOR)
                            }
                        }
                    }
                }
                xmlEventType = parser.next()
            }
            IconPackRenderData(
                packageMapping = mapping,
                backDrawables = backDrawables.distinct(),
                maskDrawable = maskDrawable,
                overlayDrawable = overlayDrawable,
                scaleFactor = scaleFactor,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Error parsing icon pack XML", e)
            null
        }
    }

    private fun extractImageAttributes(parser: XmlPullParser): List<String> =
        buildList {
            for (index in 0 until parser.attributeCount) {
                val name = parser.getAttributeName(index) ?: continue
                if (name.startsWith("img", ignoreCase = true) || name.equals("drawable", ignoreCase = true)) {
                    val value = parser.getAttributeValue(index)
                    if (!value.isNullOrBlank()) {
                        add(value)
                    }
                }
            }
        }

    /**
     * Extracts the package name from an Android component string like "ComponentInfo{com.package/.Activity}".
     */
    private fun extractPackageFromComponent(component: String?): String? {
        if (component.isNullOrBlank()) return null
        // ComponentInfo{com.package/.Activity}
        val braceStart = component.indexOf('{')
        val slashIndex = component.indexOf('/', startIndex = braceStart + 1)
        val braceEnd = component.indexOf('}', startIndex = slashIndex + 1)

        if (braceStart != -1 && slashIndex != -1 && (braceEnd == -1 || braceEnd > slashIndex)) {
            return component.substring(braceStart + 1, slashIndex).takeIf { it.isNotBlank() }
        }
        return null
    }

    /**
     * Loads a drawable from the icon pack resources, trying drawable/ and mipmap/ directories.
     */
    private fun loadDrawable(
        resources: Resources,
        packageName: String,
        drawableName: String,
    ): Drawable? {
        val drawableId = resources.getIdentifier(drawableName, "drawable", packageName)
        val mipmapId = resources.getIdentifier(drawableName, "mipmap", packageName)
        val resId =
            when {
                drawableId != 0 -> drawableId
                mipmapId != 0 -> mipmapId
                else -> 0
            }

        if (resId == 0) return null

        return runCatching {
            ResourcesCompat.getDrawable(resources, resId, null)
        }.onFailure {
            Log.w(TAG, "Unable to load drawable $drawableName from $packageName", it)
        }.getOrNull()
    }

    private fun buildMaskedFallbackIcon(
        context: Context,
        resources: Resources,
        iconPackPackage: String,
        targetPackage: String,
        renderData: IconPackRenderData,
        loadBaseIcon: (() -> Drawable?)?,
        maxSize: Int,
    ): ImageBitmap? {
        if (
            renderData.backDrawables.isEmpty() &&
            renderData.maskDrawable.isNullOrBlank() &&
            renderData.overlayDrawable.isNullOrBlank()
        ) {
            return null
        }

        val appDrawable =
            loadBaseIcon?.invoke()
                ?: runCatching { context.packageManager.getApplicationIcon(targetPackage) }
                    .onFailure { Log.w(TAG, "Unable to load base icon for $targetPackage", it) }
                    .getOrNull()
                ?: return null

        val selectedBackName =
            renderData
                .backDrawables
                .takeIf { it.isNotEmpty() }
                ?.let { backgrounds ->
                    backgrounds[Math.floorMod(targetPackage.hashCode(), backgrounds.size)]
                }

        val backDrawable = selectedBackName?.let { loadDrawable(resources, iconPackPackage, it) }
        val maskDrawable = renderData.maskDrawable?.let { loadDrawable(resources, iconPackPackage, it) }
        val overlayDrawable = renderData.overlayDrawable?.let { loadDrawable(resources, iconPackPackage, it) }

        if (backDrawable == null && maskDrawable == null && overlayDrawable == null) return null

        val targetSize =
            resolveTargetSize(appDrawable, backDrawable, maskDrawable, overlayDrawable)
                .coerceAtMost(maxSize.coerceAtLeast(1))
        val output = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val outputCanvas = Canvas(output)

        backDrawable?.run {
            setBounds(0, 0, targetSize, targetSize)
            draw(outputCanvas)
        }

        val iconLayer = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val iconCanvas = Canvas(iconLayer)
        // Factors above 1 enlarge the icon past the canvas; the canvas clips it, matching KISS/Kvaesitso.
        val iconSize = (targetSize * renderData.scaleFactor).toInt().coerceAtLeast(1)
        val iconOffset = (targetSize - iconSize) / 2

        appDrawable.setBounds(iconOffset, iconOffset, iconOffset + iconSize, iconOffset + iconSize)
        appDrawable.draw(iconCanvas)

        if (maskDrawable != null) {
            // ADW/Nova convention: opaque mask pixels are cut out of the icon.
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
            // Render mask into an owned bitmap buffer so recycling cannot affect shared resource bitmaps.
            val maskBitmap = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
            val maskCanvas = Canvas(maskBitmap)
            maskDrawable.setBounds(0, 0, targetSize, targetSize)
            maskDrawable.draw(maskCanvas)
            iconCanvas.drawBitmap(maskBitmap, 0f, 0f, paint)
            paint.xfermode = null
            if (!maskBitmap.isRecycled) {
                maskBitmap.recycle()
            }
        }

        outputCanvas.drawBitmap(iconLayer, 0f, 0f, null)
        if (!iconLayer.isRecycled) {
            iconLayer.recycle()
        }

        overlayDrawable?.run {
            setBounds(0, 0, targetSize, targetSize)
            draw(outputCanvas)
        }

        return output.asImageBitmap()
    }

    private fun resolveTargetSize(vararg drawables: Drawable?): Int {
        val maxIntrinsic =
            drawables
                .asSequence()
                .flatMap { drawable ->
                    sequenceOf(drawable?.intrinsicWidth ?: 0, drawable?.intrinsicHeight ?: 0)
                }.filter { it > 0 }
                .maxOrNull()
        return (maxIntrinsic ?: DEFAULT_FALLBACK_ICON_SIZE).coerceAtMost(MAX_FALLBACK_ICON_SIZE)
    }
}

internal fun filterIconPackDrawables(
    iconDrawables: List<IconPackDrawableInfo>,
    query: String,
    installedAppLabels: Map<String, String>,
): List<IconPackDrawableInfo> {
    val normalizedQuery = query.trim()
    if (normalizedQuery.isEmpty()) return iconDrawables.sortedBy { it.drawableName }

    fun String.matchesQuery() = contains(normalizedQuery, ignoreCase = true)
    fun String.startsWithQuery() = startsWith(normalizedQuery, ignoreCase = true)

    return iconDrawables
        .asSequence()
        .filter { icon ->
            icon.drawableName.matchesQuery() ||
                icon.targetPackages.any { packageName ->
                    packageName.matchesQuery() || installedAppLabels[packageName]?.matchesQuery() == true
                }
        }.sortedWith(
            compareBy<IconPackDrawableInfo> { icon ->
                !icon.targetPackages.any { packageName ->
                    installedAppLabels[packageName]?.startsWithQuery() == true
                }
            }.thenBy { icon ->
                !icon.targetPackages.any { packageName -> packageName.startsWithQuery() }
            }.thenBy { icon -> !icon.drawableName.startsWithQuery() }
                .thenBy { it.drawableName },
        ).toList()
}

internal fun mergeIconPackDrawables(
    packageMapping: Map<String, String>,
    catalogDrawableNames: Set<String>,
): List<IconPackDrawableInfo> {
    val targetPackagesByDrawable =
        packageMapping.entries
            .filter { it.value.isNotBlank() }
            .groupBy({ it.value }, { it.key })

    return (targetPackagesByDrawable.keys + catalogDrawableNames.filter { it.isNotBlank() })
        .map { drawableName ->
            IconPackDrawableInfo(
                drawableName = drawableName,
                targetPackages = targetPackagesByDrawable[drawableName].orEmpty().toSortedSet(),
            )
        }.sortedBy { it.drawableName }
}

private fun Drawable.toBitmapSafely(maxSize: Int = MAX_ICON_BITMAP_SIZE): ImageBitmap? =
    runCatching {
        val sizeLimit = maxSize.coerceIn(1, MAX_ICON_BITMAP_SIZE)
        when (this) {
            is BitmapDrawable -> bitmap?.toStableImageBitmap(sizeLimit)
            else -> {
                // Vector and adaptive drawables are drawn straight at the capped size, so a large
                // intrinsic size never allocates a full-size bitmap just to be scaled down.
                val width = intrinsicWidth
                val height = intrinsicHeight
                val rendered =
                    if (width > 0 && height > 0 && maxOf(width, height) > sizeLimit) {
                        val scale = sizeLimit.toFloat() / maxOf(width, height)
                        toBitmap(
                            (width * scale).toInt().coerceAtLeast(1),
                            (height * scale).toInt().coerceAtLeast(1),
                        )
                    } else {
                        toBitmap()
                    }
                rendered.toStableImageBitmap(sizeLimit)
            }
        }
    }.getOrNull()

private fun Bitmap.toStableImageBitmap(maxSize: Int = MAX_ICON_BITMAP_SIZE): ImageBitmap? {
    if (isRecycled || width <= 0 || height <= 0) return null
    val scale = minOf(1f, maxSize.toFloat() / maxOf(width, height))
    val boundedBitmap =
        if (scale < 1f) {
            Bitmap.createScaledBitmap(
                this,
                (width * scale).toInt().coerceAtLeast(1),
                (height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            this
        }
    val stableBitmap = boundedBitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    if (boundedBitmap !== this) boundedBitmap.recycle()
    if (!stableBitmap.hasVisiblePixels()) {
        stableBitmap.recycle()
        return null
    }
    return stableBitmap.asImageBitmap()
}

private fun Bitmap.hasVisiblePixels(): Boolean {
    if (!hasAlpha()) return true

    val rowPixels = IntArray(width)
    repeat(height) { row ->
        getPixels(rowPixels, 0, width, 0, row, width, 1)
        if (rowPixels.any { pixel -> pixel ushr 24 != 0 }) return true
    }
    return false
}
