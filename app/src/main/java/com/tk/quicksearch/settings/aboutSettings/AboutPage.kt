package com.tk.quicksearch.settings.aboutSettings

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.intentHelpers.SearchIntents
import com.tk.quicksearch.settings.shared.ExternalLinkCookie
import com.tk.quicksearch.shared.featureFlags.FeatureFlag
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileContent
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.RenderMarkdownDocument

/**
 * A public API or dataset the app uses without a key. [license] is set where the data's license asks
 * for credit. Names and licenses aren't translated.
 */
private data class OpenApiCredit(
    val name: String,
    @param:StringRes val usedForRes: Int,
    val url: String,
    val license: String? = null,
)

/** Only services this build can reach, and none that belong to a feature still behind a flag. */
private fun openApiCredits(): List<OpenApiCredit> =
    buildList {
        add(OpenApiCredit("Open-Meteo", R.string.weather_toggle_title, "https://open-meteo.com/", "CC BY 4.0"))
        add(OpenApiCredit("GeoNames", R.string.weather_toggle_title, "https://www.geonames.org/", "CC BY 4.0"))
        add(OpenApiCredit("Free Dictionary API", R.string.dictionary_toggle_title, "https://dictionaryapi.dev/"))
        add(OpenApiCredit("Wiktionary", R.string.dictionary_toggle_title, "https://www.wiktionary.org/", "CC BY-SA"))
        add(
            OpenApiCredit(
                "Currency API (fawazahmed0)",
                R.string.currency_converter_toggle_title,
                "https://github.com/fawazahmed0/exchange-api",
                "CC0 1.0",
            ),
        )
        add(OpenApiCredit("European Central Bank", R.string.currency_converter_toggle_title, "https://www.ecb.europa.eu/"))
        add(OpenApiCredit("Wikipedia", R.string.settings_quick_answer_setup_nav_title, "https://www.wikipedia.org/", "CC BY-SA 4.0"))
        add(OpenApiCredit("Open Library", R.string.extension_books_title, "https://openlibrary.org/"))
        add(OpenApiCredit("Cinemeta (Stremio)", R.string.extension_movies_tv_title, "https://www.stremio.com/"))
        add(OpenApiCredit("Steam", R.string.app_category_games, "https://store.steampowered.com/"))
        add(OpenApiCredit("GitHub", R.string.settings_extensions_title, "https://github.com/"))
        if (BuildConfig.INTERNET_SPEED_TEST) {
            add(OpenApiCredit("Measurement Lab (M-Lab)", R.string.speed_test_toggle_title, "https://www.measurementlab.net/"))
        }
        if (BuildConfig.DEVICE_LOCATION && FeatureFlag.ROUTINES.isEnabled) {
            add(OpenApiCredit("Photon (komoot)", R.string.routines_title, "https://photon.komoot.io/"))
            add(
                OpenApiCredit(
                    "© OpenStreetMap contributors",
                    R.string.routines_title,
                    "https://www.openstreetmap.org/copyright",
                    "ODbL",
                ),
            )
        }
    }

/** The developer's note, the open APIs the app uses, and the license of every bundled library. */
@Composable
internal fun AboutPage(
    onOpenLicense: (OpenSourceLicenseEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val note by
        produceState(initialValue = cachedFeaturesMarkdown?.let(::extractDeveloperNote), context) {
            if (value != null) return@produceState
            value = preloadFeaturesMarkdown(context)?.let(::extractDeveloperNote)
        }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(DesignTokens.SectionTopPadding)) {
        note?.let { developerNote ->
            SegmentedGroup {
                SegmentedTile(index = 0, count = 1) {
                    SegmentedTileContent {
                        RenderMarkdownDocument(markdown = developerNote.body)
                        developerNote.signature?.let { DeveloperSignature(it) }
                    }
                }
            }
        }

        val credits = openApiCredits()
        SegmentedGroup(title = stringResource(R.string.settings_about_apis_title)) {
            credits.forEachIndexed { index, credit ->
                SegmentedTile(index = index, count = credits.size, onClick = { openUrl(context, credit.url) }) {
                    SegmentedTileRow(
                        title = credit.name,
                        description = listOfNotNull(stringResource(credit.usedForRes), credit.license).joinToString(" · "),
                        trailing = {
                            Icon(
                                imageVector = MaterialSymbols.OpenInNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                    )
                }
            }
        }

        OpenSourceLicensesList(onOpen = onOpenLicense)
    }
}

/** Opens [url] in the In-App Browser, in the style the user picked for it. */
internal fun openUrl(
    context: Context,
    url: String,
) {
    SearchIntents.openInAppBrowser(context.applicationContext as Application, url)
}

private const val DEVELOPER_NOTE_HEADING = "### Note from the Developer"

/** The name that ends the note: a hyphen, then the name with a link icon below it. */
@Composable
private fun DeveloperSignature(signature: DeveloperNote.Signature) {
    val context = LocalContext.current
    Column {
        Text(
            text = "-",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
            modifier =
                Modifier
                    .clip(AppShapes.full)
                    .clickable(role = Role.Button) { openUrl(context, signature.url) }
                    .heightIn(min = DesignTokens.Spacing48),
        ) {
            Text(
                text = signature.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            ExternalLinkCookie()
        }
    }
}

internal data class DeveloperNote(
    val body: String,
    val signature: Signature?,
) {
    data class Signature(
        val name: String,
        val url: String,
    )
}

/** The linked name on the note's last line. */
private val SIGNATURE_REGEX = Regex("""\n\[([^\]\n]+)]\(([^)\n]+)\)$""")

/** The text under [DEVELOPER_NOTE_HEADING] in FEATURES.md, or null if the heading is gone. */
internal fun extractDeveloperNote(featuresMarkdown: String): DeveloperNote? {
    val note =
        featuresMarkdown
            .substringAfter(DEVELOPER_NOTE_HEADING, missingDelimiterValue = "")
            .substringBefore("\n#")
            .trim()
    if (note.isEmpty()) return null
    val signature = SIGNATURE_REGEX.find(note) ?: return DeveloperNote(body = note, signature = null)
    val (name, url) = signature.destructured
    return DeveloperNote(
        body = note.substring(0, signature.range.first).trim(),
        signature = DeveloperNote.Signature(name = name, url = url),
    )
}
