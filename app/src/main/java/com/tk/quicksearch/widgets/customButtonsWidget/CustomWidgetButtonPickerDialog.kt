package com.tk.quicksearch.widgets.customButtonsWidget

import com.tk.quicksearch.search.folders.isFolderResult
import com.tk.quicksearch.shared.ui.components.AppFilterChip
import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyRow
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRowSpacing
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerMessage
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRow
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerSearch
import com.tk.quicksearch.shared.ui.components.TipBanner
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.WATCH_LATER_SHORTCUT_ID
import com.tk.quicksearch.search.data.appShortcutRepository.loadHardcodedShortcuts
import com.tk.quicksearch.search.data.appShortcutRepository.rememberShortcutIcon
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutDisplayName
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.widgets.utils.WidgetConfigConstants
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CustomWidgetButtonPickerDialog(
    currentAction: CustomWidgetButtonAction?,
    searchState: SearchUiState,
    iconPackPackage: String?,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSelect: (CustomWidgetButtonAction) -> Unit,
    title: String? = null,
    tipText: String? = null,
    // Shown inside the search field in place of the default list of what can be searched.
    searchPlaceholder: String? = null,
    // When set and an action is assigned, the tip is replaced by the current action and a Reset button.
    // Reset leaves the picker open; pass the updated (null) [currentAction] to bring the tip back.
    onReset: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf(TextFieldValue("")) }
    // One page per filter chip, so swiping the list moves between chips.
    val pagerState = rememberPagerState { CustomWidgetResultFilter.entries.size }
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) { onQueryChange("") }

    // Set once a result is picked or the sheet starts closing. The keyboard can still commit its
    // in-progress text as the field goes away, which would otherwise re-apply the old query.
    var isClosing by remember { mutableStateOf(false) }

    val clearQueryForClose = {
        isClosing = true
        keyboardController?.hide()
        query = TextFieldValue("")
        onQueryChange("")
    }

    val results =
        remember(searchState, query.text) {
            if (query.text.trim().isEmpty()) {
                emptyList()
            } else {
                buildCustomWidgetSearchResults(searchState, query.text, context)
            }
        }

    // Listed before anything is typed, so they can be picked without knowing what to search for.
    val builtInResults by
        produceState(initialValue = allCommandResults(context), context) {
            value = allCommandResults(context) + withContext(Dispatchers.IO) { builtInShortcutResults(context) }
        }

    // Each tab's full list, loaded the first time that tab is opened.
    val sectionResults = remember { mutableStateMapOf<SearchSection, List<CustomWidgetSearchResult>>() }

    val resultRow: @Composable (CustomWidgetSearchResult) -> Unit = { result ->
        CustomWidgetSearchResultRow(
            result = result,
            iconPackPackage = iconPackPackage,
            isSelected = currentAction?.matchesResult(result) == true,
            onClick = {
                val action = result.toPersistedAction(context)
                clearQueryForClose()
                onSelect(action)
            },
        )
    }

    AppPickerDrawer(
        title = title ?: stringResource(R.string.widget_custom_buttons_dialog_title),
        onDismiss = onDismiss,
        search =
            AppPickerDrawerSearch(
                query = query,
                onQueryChange = {
                    if (!isClosing) {
                        query = it
                        onQueryChange(it.text)
                    }
                },
                placeholder = searchPlaceholder ?: stringResource(R.string.widget_custom_buttons_dialog_hint),
                autoFocus = true,
            ),
        dismissOnClickOutside = false,
        onDismissStarted = clearQueryForClose,
        header = {
            CustomWidgetResultFilterChips(
                selectedIndex = pagerState.targetPage,
                onFilterSelected = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
            )
        },
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = DesignTokens.ContentHorizontalPadding,
            key = { CustomWidgetResultFilter.entries[it].id },
        ) { page ->
            val filter = CustomWidgetResultFilter.entries[page]
            val isQueryEmpty = query.text.trim().isEmpty()
            val section = filter.section
            if (section != null) {
                // Apps come from the search state, which can still be loading when the drawer opens.
                val loadedApps = if (section == SearchSection.APPS) searchState.allApps else null
                LaunchedEffect(section, loadedApps) {
                    if (loadedApps?.isEmpty() == true) return@LaunchedEffect
                    if (loadedApps != null || section !in sectionResults) {
                        sectionResults[section] = loadCustomWidgetSectionResults(section, searchState, context)
                    }
                }
            }
            val listedResults = section?.let { sectionResults[it] }
            val pageResults =
                remember(filter, isQueryEmpty, results, builtInResults, listedResults) {
                    when {
                        !isQueryEmpty -> results.filter(filter.matches)
                        section == null -> builtInResults.filterNot { it.isSearchOnlyInAll() }
                        else -> listedResults.orEmpty()
                    }
                }
            val isLoaded = !isQueryEmpty || section == null || listedResults != null
            Box(modifier = Modifier.fillMaxSize()) {
                if (isLoaded && pageResults.isEmpty()) {
                    AppPickerDrawerMessage(stringResource(R.string.widget_custom_buttons_no_results), centered = true)
                } else {
                    // Typing after scrolling down the full list starts the results at the top.
                    key(isQueryEmpty) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(AppPickerDrawerRowSpacing),
                        ) {
                            if (isQueryEmpty && ((currentAction != null && onReset != null) || tipText != null)) {
                                item(key = "intro") {
                                    CustomWidgetPickerIntro(
                                        currentAction = currentAction,
                                        iconPackPackage = iconPackPackage,
                                        tipText = tipText,
                                        onReset = onReset,
                                    )
                                }
                            }
                            // Unkeyed while searching, so new results start at the top instead of
                            // following the row that was first before.
                            items(pageResults, key = if (isQueryEmpty) ({ it.stableKey }) else null) { resultRow(it) }
                        }
                    }
                }
            }
        }
    }
}

/** The current action with its Reset button, or the tip when there is none. */
@Composable
private fun CustomWidgetPickerIntro(
    currentAction: CustomWidgetButtonAction?,
    iconPackPackage: String?,
    tipText: String?,
    onReset: (() -> Unit)?,
) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = DesignTokens.SpacingSmall)) {
        if (currentAction != null && onReset != null) {
            CustomWidgetCurrentActionCard(
                action = currentAction,
                iconPackPackage = iconPackPackage,
                onReset = onReset,
            )
        } else if (tipText != null) {
            TipBanner(
                text = tipText,
                icon = MaterialSymbols.Info,
                showDismissButton = false,
            )
        }
    }
}

@Composable
private fun CustomWidgetSearchResultRow(
    result: CustomWidgetSearchResult,
    iconPackPackage: String?,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    AppPickerDrawerRow(
        title = result.displayLabel(),
        subtitle = result.appLabel(),
        selected = isSelected,
        onClick = onClick,
        leading = { CustomWidgetSearchResultIcon(result = result, iconPackPackage = iconPackPackage) },
    )
}

private data class CustomWidgetResultFilter(
    val id: String,
    @StringRes val labelRes: Int,
    /** The section whose items the tab lists before a query is typed; null for All. */
    val section: SearchSection?,
    val matches: (CustomWidgetSearchResult) -> Boolean,
) {
    companion object {
        val ALL = CustomWidgetResultFilter("all", R.string.widget_custom_buttons_filter_all, null) { true }
        val entries = listOf(
            ALL,
            CustomWidgetResultFilter("app", R.string.section_apps, SearchSection.APPS) { it is CustomWidgetSearchResult.App },
            CustomWidgetResultFilter("shortcut", R.string.section_app_shortcuts, SearchSection.APP_SHORTCUTS) { it is CustomWidgetSearchResult.AppShortcut },
            CustomWidgetResultFilter("contact", R.string.contacts_action_button_contacts, SearchSection.CONTACTS) { it is CustomWidgetSearchResult.Contact },
            CustomWidgetResultFilter("file", R.string.section_files, SearchSection.FILES) { it is CustomWidgetSearchResult.File },
            CustomWidgetResultFilter("setting", R.string.section_settings, SearchSection.SETTINGS) { it is CustomWidgetSearchResult.Setting },
            CustomWidgetResultFilter("note", R.string.section_notes, SearchSection.NOTES) { it is CustomWidgetSearchResult.Note },
        )
    }
}

@Composable
private fun CustomWidgetResultFilterChips(
    selectedIndex: Int,
    onFilterSelected: (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    // Bring the selected chip into view, after the chip before it, when a swipe picks one off screen.
    LaunchedEffect(selectedIndex) {
        val layoutInfo = listState.layoutInfo
        val chip = layoutInfo.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
        val isFullyVisible =
            chip != null &&
                chip.offset >= layoutInfo.viewportStartOffset &&
                chip.offset + chip.size <= layoutInfo.viewportEndOffset
        if (!isFullyVisible) listState.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0))
    }
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        itemsIndexed(CustomWidgetResultFilter.entries) { index, filter ->
            AppFilterChip(
                selected = index == selectedIndex,
                onClick = { onFilterSelected(index) },
                label = stringResource(filter.labelRes),
                unselectedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CustomWidgetSearchResultIcon(
    result: CustomWidgetSearchResult,
    iconPackPackage: String?,
) {
    if (result is CustomWidgetSearchResult.AppShortcut) {
        val iconSize = WidgetConfigConstants.CUSTOM_BUTTON_RESULT_ICON_SIZE
        val iconSizePx = with(LocalDensity.current) { iconSize.roundToPx() }
        val iconBitmap = rememberShortcutIcon(shortcut = result.shortcut, iconSizePx = iconSizePx)
        if (iconBitmap != null) {
            Image(
                bitmap = iconBitmap,
                contentDescription = result.displayLabel(),
                modifier = Modifier.size(iconSize),
            )
            return
        }
    }

    CustomWidgetButtonIcon(
        action = result.toAction(),
        iconSize = WidgetConfigConstants.CUSTOM_BUTTON_RESULT_ICON_SIZE,
        iconPackPackage = iconPackPackage,
        tintColor = MaterialTheme.colorScheme.secondary,
    )
}

internal sealed class CustomWidgetSearchResult {
    /** Identifies the row in a list. */
    val stableKey: String
        get() =
            when (this) {
                is App -> "app:${app.launchCountKey()}"
                is AppShortcut -> "shortcut:${shortcutKey(shortcut)}"
                is Contact -> "contact:${contact.contactId}"
                is File -> "file:${file.uri}"
                is Setting -> "setting:${setting.id}"
                is Note -> "note:${note.noteId}"
                is Command -> "command:${action.type}:${action.commandId}"
            }

    data class App(
        val app: AppInfo,
    ) : CustomWidgetSearchResult()

    data class AppShortcut(
        val shortcut: StaticShortcut,
    ) : CustomWidgetSearchResult()

    data class Contact(
        val contact: ContactInfo,
    ) : CustomWidgetSearchResult()

    data class File(
        val file: DeviceFile,
    ) : CustomWidgetSearchResult()

    data class Setting(
        val setting: DeviceSetting,
    ) : CustomWidgetSearchResult()

    data class Note(
        val note: NoteInfo,
    ) : CustomWidgetSearchResult()

    data class Command(val action: CustomWidgetButtonAction.Command) : CustomWidgetSearchResult()

    fun displayLabel(): String =
        when (this) {
            is App -> {
                app.appName
            }

            is AppShortcut -> {
                shortcutDisplayName(shortcut)
            }

            is Contact -> {
                contact.displayName
            }

            is File -> {
                file.displayName
            }

            is Setting -> {
                setting.title
            }

            is Note -> {
                note.title
            }

            is Command -> action.displayLabel()
        }

    /** The app a shortcut belongs to, shown under its name. */
    fun appLabel(): String? = (this as? AppShortcut)?.shortcut?.appLabel?.takeIf { it.isNotBlank() }

    fun toAction(): CustomWidgetButtonAction =
        when (this) {
            is App -> {
                CustomWidgetButtonAction.App(
                    packageName = app.packageName,
                    appName = app.appName,
                    userHandleId = app.userHandleId,
                )
            }

            is AppShortcut -> {
                CustomWidgetButtonAction.AppShortcut(
                    packageName = shortcut.packageName,
                    appLabel = shortcut.appLabel,
                    id = shortcut.id,
                    shortLabel = shortcut.shortLabel,
                    longLabel = shortcut.longLabel,
                    iconResId = shortcut.iconResId,
                    iconBase64 = shortcut.iconBase64,
                    enabled = shortcut.enabled,
                    intents = shortcut.intents,
                )
            }

            is Contact -> {
                CustomWidgetButtonAction.Contact(
                    contactId = contact.contactId,
                    lookupKey = contact.lookupKey,
                    displayName = contact.displayName,
                    photoUri = contact.photoUri,
                )
            }

            is File -> {
                CustomWidgetButtonAction.File(
                    uri = file.uri.toString(),
                    displayName = file.displayName,
                    mimeType = file.mimeType,
                    lastModified = file.lastModified,
                    isDirectory = file.isDirectory,
                    relativePath = file.relativePath,
                    volumeName = file.volumeName,
                )
            }

            is Setting -> {
                CustomWidgetButtonAction.Setting(
                    id = setting.id,
                    title = setting.title,
                    description = setting.description,
                    keywords = setting.keywords,
                    action = setting.action,
                    data = setting.data,
                    categories = setting.categories,
                    extras =
                        setting.extras.entries.map { (key, value) ->
                            when (value) {
                                is Boolean -> {
                                    SettingExtra(
                                        key,
                                        SettingExtraType.BOOLEAN,
                                        value.toString(),
                                    )
                                }

                                is Int -> {
                                    SettingExtra(
                                        key,
                                        SettingExtraType.INT,
                                        value.toString(),
                                    )
                                }

                                is Long -> {
                                    SettingExtra(
                                        key,
                                        SettingExtraType.LONG,
                                        value.toString(),
                                    )
                                }

                                else -> {
                                    SettingExtra(
                                        key,
                                        SettingExtraType.STRING,
                                        value.toString(),
                                    )
                                }
                            }
                        },
                    minSdk = setting.minSdk,
                    maxSdk = setting.maxSdk,
                )
            }

            is Note -> {
                CustomWidgetButtonAction.Note(
                    noteId = note.noteId,
                    title = note.title,
                )
            }

            is Command -> action
        }

    fun toPersistedAction(context: Context): CustomWidgetButtonAction =
        when (this) {
            is AppShortcut -> {
                // No app-icon fallback here: the icon loaders fall back at render time, and a
                // persisted app icon would be badged with a second copy of itself.
                val iconBase64 =
                    shortcut.iconBase64
                        ?: loadShortcutIconBase64(
                            context = context,
                            packageName = shortcut.packageName,
                            iconResId = shortcut.iconResId,
                        )

                CustomWidgetButtonAction.AppShortcut(
                    packageName = shortcut.packageName,
                    appLabel = shortcut.appLabel,
                    id = shortcut.id,
                    shortLabel = shortcut.shortLabel,
                    longLabel = shortcut.longLabel,
                    iconResId = shortcut.iconResId,
                    iconBase64 = iconBase64,
                    enabled = shortcut.enabled,
                    intents = shortcut.intents,
                )
            }

            // App icons load live, so they follow the icon pack, icon overrides and profile badge.
            else -> toAction()
        }
}

private fun loadShortcutIconBase64(
    context: Context,
    packageName: String,
    iconResId: Int?,
): String? {
    val resId = iconResId ?: return null
    val targetContext = runCatching { context.createPackageContext(packageName, 0) }.getOrNull() ?: return null
    val drawable =
        runCatching {
            targetContext.resources.getDrawable(resId, targetContext.theme)
        }.getOrNull() ?: return null
    val bitmap = runCatching { drawable.toBitmap(width = 96, height = 96) }.getOrNull() ?: return null
    return bitmap.toBase64Png()
}

private fun Bitmap.toBase64Png(): String? =
    runCatching {
        ByteArrayOutputStream().use { output ->
            if (!compress(Bitmap.CompressFormat.PNG, 100, output)) return null
            Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        }
    }.getOrNull()

private fun buildCustomWidgetSearchResults(
    state: SearchUiState,
    query: String,
    context: Context,
): List<CustomWidgetSearchResult> =
    buildList {
        matchingCommandResults(context, query).forEach { add(it) }
        state.searchResults.filterNot { it.isFolderResult() }.forEach { add(CustomWidgetSearchResult.App(it)) }
        state.appShortcutResults.forEach { add(CustomWidgetSearchResult.AppShortcut(it)) }
        state.contactResults.forEach { add(CustomWidgetSearchResult.Contact(it)) }
        state.fileResults.forEach { add(CustomWidgetSearchResult.File(it)) }
        state.settingResults.forEach { add(CustomWidgetSearchResult.Setting(it)) }
        state.noteResults.forEach { add(CustomWidgetSearchResult.Note(it)) }
    }

private fun matchingCommandResults(context: Context, query: String): List<CustomWidgetSearchResult.Command> {
    val normalizedQuery = query.trim().lowercase()
    if (normalizedQuery.isEmpty()) return emptyList()
    return commandResults(context) { choice, label ->
        (choice.keywords + label.lowercase()).joinToString(" ").contains(normalizedQuery)
    }
}

private fun allCommandResults(context: Context): List<CustomWidgetSearchResult> = commandResults(context) { _, _ -> true }

private fun commandResults(
    context: Context,
    matches: (WidgetCommandChoice, String) -> Boolean,
): List<CustomWidgetSearchResult.Command> =
    buildList {
        for (type in CustomWidgetButtonType.entries) {
            for (choice in type.command?.choices.orEmpty()) {
                val label = context.getString(choice.labelRes)
                if (matches(choice, label)) {
                    add(CustomWidgetSearchResult.Command(CustomWidgetButtonAction.Command(type, choice.id, label)))
                }
            }
        }
    }

/** Built-in shortcuts the All tab leaves out until the user searches for them. */
private fun CustomWidgetSearchResult.isSearchOnlyInAll(): Boolean =
    this is CustomWidgetSearchResult.AppShortcut && shortcut.id == WATCH_LATER_SHORTCUT_ID

/** Shortcuts Quick Search defines itself, such as Google Lens, for the apps that are installed. */
private fun builtInShortcutResults(context: Context): List<CustomWidgetSearchResult> =
    loadHardcodedShortcuts(
        existingStaticShortcuts = emptyList(),
        context = context,
        packageManager = context.packageManager,
    ).map { CustomWidgetSearchResult.AppShortcut(it) }

private fun CustomWidgetButtonAction.matchesResult(result: CustomWidgetSearchResult): Boolean =
    when (result) {
        is CustomWidgetSearchResult.App -> {
            this is CustomWidgetButtonAction.App &&
                packageName == result.app.packageName &&
                userHandleId == result.app.userHandleId
        }

        is CustomWidgetSearchResult.AppShortcut -> {
            this is CustomWidgetButtonAction.AppShortcut &&
                packageName == result.shortcut.packageName &&
                id == result.shortcut.id
        }

        is CustomWidgetSearchResult.Contact -> {
            this is CustomWidgetButtonAction.Contact && contactId == result.contact.contactId
        }

        is CustomWidgetSearchResult.File -> {
            this is CustomWidgetButtonAction.File && uri == result.file.uri.toString()
        }

        is CustomWidgetSearchResult.Setting -> {
            this is CustomWidgetButtonAction.Setting && id == result.setting.id
        }

        is CustomWidgetSearchResult.Note -> {
            this is CustomWidgetButtonAction.Note && noteId == result.note.noteId
        }

        is CustomWidgetSearchResult.Command ->
            this is CustomWidgetButtonAction.Command && type == result.action.type && commandId == result.action.commandId
    }

internal fun List<CustomWidgetButtonAction?>.normalizedSlots(maxSlots: Int): List<CustomWidgetButtonAction?> {
    val normalized = take(maxSlots).toMutableList()
    while (normalized.size < maxSlots) {
        normalized.add(null)
    }
    return normalized
}
