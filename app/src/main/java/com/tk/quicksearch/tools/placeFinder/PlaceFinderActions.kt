package com.tk.quicksearch.tools.placeFinder

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.search.contacts.actions.CallSmsActions
import com.tk.quicksearch.search.core.intentHelpers.SearchIntents
import com.tk.quicksearch.shared.util.PackageConstants

/** What the Place Finder's button and result card can do. */
class PlaceFinderActions(
    val find: () -> Unit = {},
    /** Calls right away with the phone permission, else opens the dialer. */
    val call: (String) -> Unit = {},
    val startNavigation: (PlaceDetails) -> Unit = {},
    val openWebsite: (String) -> Unit = {},
)

/** Provided by the search route, so the button and the card don't pass callbacks through every layout. */
val LocalPlaceFinderActions = staticCompositionLocalOf { PlaceFinderActions() }

@Composable
fun rememberPlaceFinderActions(find: () -> Unit): PlaceFinderActions {
    val application = LocalContext.current.applicationContext as Application
    return remember(application, find) {
        PlaceFinderActions(
            find = find,
            call = { number -> CallSmsActions.performCall(application, number) },
            startNavigation = { place -> startNavigation(application, place) },
            openWebsite = { url -> openWebsite(application, url) },
        )
    }
}

/** Opens in the browser picked for search results. */
private fun openWebsite(
    context: Application,
    url: String,
) = SearchIntents.openInSelectedBrowser(
    context,
    url,
    onShowToast = { messageRes, label ->
        Toast.makeText(context, context.getString(messageRes, label.orEmpty()), Toast.LENGTH_SHORT).show()
    },
)

/** Starts turn-by-turn navigation in Google Maps, or opens the route in any maps app or browser. */
private fun startNavigation(
    context: Context,
    place: PlaceDetails,
) {
    val destination = Uri.encode(listOfNotNull(place.name, place.address).distinct().joinToString(", "))
    val intents =
        listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$destination"))
                .setPackage(PackageConstants.GOOGLE_MAPS_PACKAGE),
            Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$destination")),
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$destination&dir_action=navigate"),
            ),
        )
    intents.firstOrNull { intent ->
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}
