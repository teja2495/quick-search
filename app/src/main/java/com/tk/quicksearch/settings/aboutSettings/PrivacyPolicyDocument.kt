package com.tk.quicksearch.settings.aboutSettings

import android.content.Context
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.util.RenderMarkdownDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Copied from the repo root at build time, so it always matches the published policy of that version. */
private const val PRIVACY_POLICY_ASSET_FILE_NAME = "PRIVACY_POLICY.md"

@Volatile
private var cachedPrivacyPolicy: String? = null

/** Reads the policy once per process, so the page can show it on its first frame. Null if it can't be read. */
internal suspend fun preloadPrivacyPolicy(context: Context): String? {
    cachedPrivacyPolicy?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            context.assets.open(PRIVACY_POLICY_ASSET_FILE_NAME).bufferedReader().use { it.readText() }
        }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.also { cachedPrivacyPolicy = it }
    }
}

@Composable
internal fun PrivacyPolicyDocument(
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val unavailable =
        stringResource(R.string.common_error_unable_to_open, stringResource(R.string.common_privacy_policy))
    // Null only while the first read is running.
    val policy by produceState<Result<String>?>(cachedPrivacyPolicy?.let { Result.success(it) }, context) {
        if (value == null) value = runCatching { checkNotNull(preloadPrivacyPolicy(context)) }
    }
    policy?.fold(
        onSuccess = { RenderMarkdownDocument(markdown = it, scrollState = scrollState, modifier = modifier) },
        onFailure = {
            Text(
                text = unavailable,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = modifier,
            )
        },
    )
}
