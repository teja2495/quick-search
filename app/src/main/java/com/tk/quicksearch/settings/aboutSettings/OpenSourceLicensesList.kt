package com.tk.quicksearch.settings.aboutSettings

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppLoadingIndicator
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A library's name and where its license text is. The text loads only when its page opens. */
internal data class OpenSourceLicenseEntry(
    val title: String,
    val source: Source,
) {
    sealed interface Source {
        /** A byte range of the file the Gradle plugin generates. */
        data class Generated(
            val offset: Int,
            val length: Int,
        ) : Source

        data class Asset(
            val fileName: String,
        ) : Source
    }
}

/** The license whose page is open, set right before navigating to it. */
internal object OpenSourceLicenseNavigationMemory {
    var selected: OpenSourceLicenseEntry? = null
}

private sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>

    data class Loaded<T>(
        val value: T,
    ) : LoadState<T>

    data object Failed : LoadState<Nothing>
}

private fun <T> T?.toLoadState(): LoadState<T> = if (this == null) LoadState.Failed else LoadState.Loaded(this)

/** Every bundled library as a compact tile that opens its license page. */
@Composable
internal fun OpenSourceLicensesList(
    onOpen: (OpenSourceLicenseEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Starts from the cache so coming back from a license keeps the About page's scroll position.
    val state by
        produceState(
            initialValue = OpenSourceLicenses.cachedEntries?.let { LoadState.Loaded(it) } ?: LoadState.Loading,
            context,
        ) {
            if (value is LoadState.Loaded) return@produceState
            value = withContext(Dispatchers.IO) { runCatching { OpenSourceLicenses.entries(context) }.getOrNull() }.toLoadState()
        }

    SegmentedGroup(modifier = modifier, title = stringResource(R.string.settings_open_source_licenses_title)) {
        when (val current = state) {
            LoadState.Loading -> LicenseLoading()
            LoadState.Failed -> LicenseLoadFailed()
            is LoadState.Loaded ->
                current.value.forEachIndexed { index, entry ->
                    SegmentedTile(index = index, count = current.value.size, onClick = { onOpen(entry) }) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth().padding(DesignTokens.SpacingLarge),
                        )
                    }
                }
        }
    }
}

/** The license text of [entry], or an error when there is none, such as after the process restarted. */
@Composable
internal fun OpenSourceLicensePage(
    entry: OpenSourceLicenseEntry?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val state by
        produceState<LoadState<String>>(initialValue = LoadState.Loading, context, entry) {
            value =
                withContext(Dispatchers.IO) {
                    entry?.let { runCatching { OpenSourceLicenses.text(context, it) }.getOrNull() }
                }.toLoadState()
        }

    Box(modifier = modifier) {
        when (val current = state) {
            LoadState.Loading -> LicenseLoading()
            LoadState.Failed -> LicenseLoadFailed()
            is LoadState.Loaded -> {
                val linkColor = MaterialTheme.colorScheme.primary
                Text(
                    text =
                        remember(current.value, linkColor, context) {
                            buildLicenseAnnotatedText(
                                text = current.value,
                                linkColor = linkColor,
                                onUrlClick = { url -> openUrl(context, url) },
                            )
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = DesignTokens.SpacingLarge),
                )
            }
        }
    }
}

@Composable
private fun LicenseLoading() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = DesignTokens.SpacingLarge),
        contentAlignment = Alignment.Center,
    ) {
        AppLoadingIndicator()
    }
}

@Composable
private fun LicenseLoadFailed() {
    Text(
        text = stringResource(R.string.settings_open_source_licenses_load_failed),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(horizontal = DesignTokens.SpacingLarge),
    )
}

private object OpenSourceLicenses {
    /**
     * Licenses the Gradle plugin doesn't collect, one "<name>.txt" each: fonts, icons, native code, and
     * dependencies whose POM names no license. Those only some builds bundle are in src/standard/assets.
     */
    private const val ASSETS_FOLDER = "licenses"

    /** Names and locations only, so keeping them for the life of the process is cheap. */
    @Volatile
    var cachedEntries: List<OpenSourceLicenseEntry>? = null
        private set

    /** Null when no license is bundled. */
    fun entries(context: Context): List<OpenSourceLicenseEntry>? {
        cachedEntries?.let { return it }
        val generated =
            context.resources
                .openRawResource(R.raw.third_party_license_metadata)
                .bufferedReader()
                .useLines { lines -> lines.mapNotNull(::parseMetadataLine).toList() }
        val bundled =
            context.assets.list(ASSETS_FOLDER).orEmpty().map { fileName ->
                OpenSourceLicenseEntry(fileName.removeSuffix(".txt"), OpenSourceLicenseEntry.Source.Asset(fileName))
            }
        return (generated + bundled)
            .sortedBy { it.title.lowercase() }
            .takeIf { it.isNotEmpty() }
            ?.also { cachedEntries = it }
    }

    fun text(
        context: Context,
        entry: OpenSourceLicenseEntry,
    ): String? =
        when (val source = entry.source) {
            is OpenSourceLicenseEntry.Source.Asset ->
                context.assets.open("$ASSETS_FOLDER/${source.fileName}").use { it.readBytes().decodeToString() }
            is OpenSourceLicenseEntry.Source.Generated -> {
                val bytes = context.resources.openRawResource(R.raw.third_party_licenses).use { it.readBytes() }
                val end = (source.offset + source.length).coerceAtMost(bytes.size)
                if (source.offset < end) bytes.decodeToString(source.offset, end) else null
            }
        }?.trim()?.takeIf { it.isNotEmpty() }

    /** A line is "<offset>:<length> <title>". */
    private fun parseMetadataLine(line: String): OpenSourceLicenseEntry? {
        val range = line.trim().substringBefore(' ')
        val title = line.trim().substringAfter(' ', "").trim()
        val offset = range.substringBefore(':').toIntOrNull()?.takeIf { it >= 0 } ?: return null
        val length = range.substringAfter(':', "").toIntOrNull() ?: return null
        if (title.isEmpty()) return null
        return OpenSourceLicenseEntry(title, OpenSourceLicenseEntry.Source.Generated(offset, length))
    }
}

private val URL_REGEX = Regex("""https?://[^\s)]+""")

private fun buildLicenseAnnotatedText(
    text: String,
    linkColor: Color,
    onUrlClick: (String) -> Unit,
) =
    buildAnnotatedString {
        var cursor = 0
        URL_REGEX.findAll(text).forEach { match ->
            append(text.substring(cursor, match.range.first))
            val url = match.value
            withLink(LinkAnnotation.Clickable(tag = url) { onUrlClick(url) }) {
                withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                    append(url)
                }
            }
            cursor = match.range.last + 1
        }
        append(text.substring(cursor))
    }
