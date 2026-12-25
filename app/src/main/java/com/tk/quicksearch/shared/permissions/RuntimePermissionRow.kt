package com.tk.quicksearch.shared.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import com.tk.quicksearch.R
import com.tk.quicksearch.search.utils.PermissionUtils
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols

/** The ordinary runtime permissions shown in the shared Settings and onboarding card. */
internal enum class RuntimePermissionRow(
    val permission: String,
    val position: Position,
    val title: (Context, PermissionCardTexts) -> String,
    val description: (Context, PermissionCardTexts) -> String,
    val icon: () -> ImageVector,
    val refreshRevocations: Boolean = false,
    /** Asked for together with [permission], whose answer decides the row's state. */
    val companionPermission: String? = null,
    val isVisible: (
        showCalling: Boolean,
        showCalendar: Boolean,
        showMicrophone: Boolean,
        showLocation: Boolean,
    ) -> Boolean = { _, _, _, _ -> true },
    private val check: ((Context) -> Boolean)? = null,
) {
    CONTACTS(
        Manifest.permission.READ_CONTACTS,
        Position.FIRST,
        { _, texts -> texts.contactsTitle },
        { _, texts -> texts.contactsDescription },
        { MaterialSymbols.Contacts },
        check = PermissionUtils::hasContactsPermission,
    ),
    CALLING(
        Manifest.permission.CALL_PHONE,
        Position.AFTER_ACCESSIBILITY,
        { _, texts -> texts.callingTitle },
        { _, texts -> texts.callingDescription },
        { MaterialSymbols.Call },
        refreshRevocations = true,
        isVisible = { showCalling, _, _, _ -> showCalling },
    ),
    CALENDAR(
        Manifest.permission.READ_CALENDAR,
        Position.AFTER_FILES,
        { _, texts -> texts.calendarTitle },
        { _, texts -> texts.calendarDescription },
        { MaterialSymbols.CalendarMonth },
        isVisible = { _, showCalendar, _, _ -> showCalendar },
    ),
    MICROPHONE(
        Manifest.permission.RECORD_AUDIO,
        Position.LAST,
        { _, texts -> texts.microphoneTitle },
        { _, texts -> texts.microphoneDescription },
        { MaterialSymbols.Mic },
        refreshRevocations = true,
        isVisible = { _, _, showMicrophone, _ -> showMicrophone },
    ),
    // Approximate location is enough, so it decides the state; precise is offered in the same prompt.
    LOCATION(
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Position.LAST,
        { context, _ -> context.getString(R.string.settings_shortcut_location) },
        { context, _ -> context.getString(R.string.permissions_location_desc) },
        { MaterialSymbols.MyLocation },
        refreshRevocations = true,
        companionPermission = Manifest.permission.ACCESS_FINE_LOCATION,
        isVisible = { _, _, _, showLocation -> showLocation },
    ),
    ;

    enum class Position { FIRST, AFTER_FILES, AFTER_ACCESSIBILITY, LAST }

    fun isGranted(context: Context): Boolean =
        check?.invoke(context) ?: (
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        )
}
