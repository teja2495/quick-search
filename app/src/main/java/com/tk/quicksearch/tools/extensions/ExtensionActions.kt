package com.tk.quicksearch.tools.extensions

import android.app.Application
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.search.core.intentHelpers.SearchIntents

/** What the search bar and the result cards can do while an extension's alias is active. */
class ExtensionActions(
    val search: () -> Unit = {},
    /** Moves a result from the list into the card. */
    val select: (ExtensionResult) -> Unit = {},
    val openPage: (String) -> Unit = {},
)

/** Provided by the search route, so the cards don't pass callbacks through every layout. */
val LocalExtensionActions = staticCompositionLocalOf { ExtensionActions() }

@Composable
fun rememberExtensionActions(
    search: () -> Unit,
    select: (ExtensionResult) -> Unit,
): ExtensionActions {
    val application = LocalContext.current.applicationContext as Application
    return remember(application, search, select) {
        ExtensionActions(
            search = search,
            select = select,
            openPage = { url ->
                SearchIntents.openInSelectedBrowser(
                    application,
                    url,
                    onShowToast = { messageRes, label ->
                        Toast
                            .makeText(application, application.getString(messageRes, label.orEmpty()), Toast.LENGTH_SHORT)
                            .show()
                    },
                )
            },
        )
    }
}
