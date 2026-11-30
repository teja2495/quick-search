package com.tk.quicksearch.settings.aboutSettings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val CURRENT_RELEASE_NOTES_ASSET_FILE_NAME = "RELEASE_NOTES.md"
private const val PREVIOUS_RELEASE_NOTES_ASSET_FILE_NAME = "PREVIOUS_RELEASE_NOTES.md"

@Volatile
private var cachedReleaseNotesMarkdown: String? = null

/**
 * Builds the full release history once per process: this version's notes from RELEASE_NOTES.md,
 * followed by every earlier version from PREVIOUS_RELEASE_NOTES.md.
 */
internal suspend fun preloadReleaseNotesMarkdown(context: Context): String? {
    cachedReleaseNotesMarkdown?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            val current =
                context.assets.open(CURRENT_RELEASE_NOTES_ASSET_FILE_NAME).bufferedReader().use { it.readText() }
            val previous =
                context.assets.open(PREVIOUS_RELEASE_NOTES_ASSET_FILE_NAME).bufferedReader().use { it.readText() }
            buildString {
                append("### Version ").append(BuildConfig.VERSION_NAME).append("\n\n")
                append(current.trim())
                append("\n\n")
                append(previous.trim())
            }
        }.getOrNull()
            ?.also { cachedReleaseNotesMarkdown = it }
    }
}

private data class ReleaseNotesVersion(
    val title: String,
    val items: List<String>,
)

/** Splits the history into one entry per "### Version x.y" heading, keeping each line's text. */
private fun parseReleaseNotesVersions(markdown: String): List<ReleaseNotesVersion> {
    val bulletPattern = Regex("^[-*+]\\s+(.+)$")
    val versions = mutableListOf<ReleaseNotesVersion>()
    var title: String? = null
    var items = mutableListOf<String>()
    fun flush() {
        title?.let { versions += ReleaseNotesVersion(it, items) }
        items = mutableListOf()
    }
    markdown.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
        if (line.startsWith("#")) {
            flush()
            title = line.trimStart('#').trim()
        } else {
            items += bulletPattern.matchEntire(line)?.groupValues?.get(1)?.trim() ?: line
        }
    }
    flush()
    return versions
}

@Composable
internal fun ReleaseNotesList(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val markdown by
        produceState(initialValue = cachedReleaseNotesMarkdown, context) {
            if (value == null) value = preloadReleaseNotesMarkdown(context) ?: ""
        }

    when (val current = markdown) {
        null -> Unit
        "" ->
            Text(
                text = stringResource(R.string.release_notes_previous_versions_unavailable),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = modifier,
            )
        else -> {
            val versions = remember(current) { parseReleaseNotesVersions(current) }
            Column(modifier = modifier.fillMaxWidth()) {
                versions.forEachIndexed { index, version ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = DesignTokens.SpacingXLarge),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                    ReleaseNotesVersionSection(version = version, isLatest = index == 0)
                }
            }
        }
    }
}

@Composable
private fun ReleaseNotesVersionSection(
    version: ReleaseNotesVersion,
    isLatest: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
        Text(
            text = version.title,
            style = if (isLatest) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = DesignTokens.SpacingXSmall),
        )
        version.items.forEach { item ->
            Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
                Text(
                    text = "\u2022",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = item,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
