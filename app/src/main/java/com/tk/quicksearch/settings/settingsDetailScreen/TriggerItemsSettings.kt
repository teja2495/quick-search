package com.tk.quicksearch.settings.settingsDetailScreen

import androidx.compose.foundation.lazy.rememberLazyListState
import com.tk.quicksearch.settings.shared.settingsScrollClip
import com.tk.quicksearch.shared.ui.components.TonalIconBadgeContainer
import com.tk.quicksearch.shared.ui.theme.AppShapes
import android.provider.ContactsContract
import android.provider.OpenableColumns
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.rememberAppIcon
import com.tk.quicksearch.search.data.FileSearchRepository
import com.tk.quicksearch.search.data.appShortcutRepository.AppShortcutCache
import com.tk.quicksearch.search.data.NotesRepository
import com.tk.quicksearch.search.contacts.models.ContactCardAction
import com.tk.quicksearch.search.data.preferences.TriggerPreferences
import com.tk.quicksearch.search.deviceSettings.DeviceSettingsRepository
import com.tk.quicksearch.settings.shared.SettingsRemoveButton
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TriggerItemsScreen(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var allItems by remember { mutableStateOf<List<TriggerItem>>(emptyList()) }

    LaunchedEffect(Unit) {
        val items = withContext(Dispatchers.IO) {
            val prefs = TriggerPreferences(context)
            val pm = context.packageManager
            val appTriggers = prefs.getAllAppTriggers()
            val shortcutTriggers = prefs.getAllAppShortcutTriggers()
            val contactTriggers = prefs.getAllContactTriggers()
            val contactActionTriggers = prefs.getAllContactActionTriggers()
            val fileTriggers = prefs.getAllFileTriggers()
            val settingTriggers = prefs.getAllSettingTriggers()
            val noteTriggers = prefs.getAllNoteTriggers()

            val settingsById =
                if (settingTriggers.isNotEmpty()) {
                    try {
                        DeviceSettingsRepository(context).loadShortcuts().associateBy { it.id }
                    } catch (e: Exception) {
                        emptyMap()
                    }
                } else {
                    emptyMap()
                }
            val shortcutsById =
                if (shortcutTriggers.isNotEmpty()) {
                    try {
                        val cache = AppShortcutCache(context)
                        val all = (cache.loadCachedShortcuts() ?: emptyList()) +
                            (cache.loadCustomShortcuts() ?: emptyList())
                        all.associateBy { "${it.packageName}:${it.id}" }
                    } catch (e: Exception) {
                        emptyMap()
                    }
                } else {
                    emptyMap()
                }
            val notesById =
                if (noteTriggers.isNotEmpty()) {
                    try {
                        NotesRepository(context).getAllNotes().associateBy { it.noteId }
                    } catch (e: Exception) {
                        emptyMap()
                    }
                } else {
                    emptyMap()
                }

            val allContactIds =
                buildSet(contactTriggers.size + contactActionTriggers.size) {
                    addAll(contactTriggers.keys)
                    contactActionTriggers.keys.forEach { add(it.contactId) }
                }
            val contactNames =
                queryNamesById(
                    context = context,
                    uri = ContactsContract.Contacts.CONTENT_URI,
                    idColumn = ContactsContract.Contacts._ID,
                    nameColumn = ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                    ids = allContactIds,
                )

            val batchedFileNames =
                if (fileTriggers.isNotEmpty()) {
                    try {
                        FileSearchRepository(context).getMediaStoreDisplayNames(fileTriggers.keys)
                    } catch (e: Exception) {
                        emptyMap()
                    }
                } else {
                    emptyMap()
                }

            buildList {
                appTriggers.forEach { (triggerKey, trigger) ->
                    val packageName = triggerKey.substringBefore(':')
                    val appName = try {
                        pm.getApplicationInfo(packageName, 0).loadLabel(pm).toString()
                    } catch (e: Exception) {
                        packageName
                    }
                    add(TriggerItem.App(triggerKey = triggerKey, packageName = packageName, word = trigger.word, triggerAfterSpace = trigger.triggerAfterSpace, itemName = appName))
                }
                shortcutTriggers.forEach { (shortcutId, trigger) ->
                    val shortcut = shortcutsById[shortcutId]
                    val shortcutName = shortcut?.shortLabel?.takeIf { it.isNotBlank() }
                        ?: shortcut?.longLabel?.takeIf { it.isNotBlank() }
                        ?: shortcut?.appLabel?.takeIf { it.isNotBlank() }
                        ?: try { pm.getApplicationInfo(shortcutId.substringBefore(':'), 0).loadLabel(pm).toString() } catch (e: Exception) { shortcutId.substringBefore(':') }
                    add(TriggerItem.AppShortcut(shortcutId = shortcutId, word = trigger.word, triggerAfterSpace = trigger.triggerAfterSpace, itemName = shortcutName, iconBase64 = shortcut?.iconBase64))
                }
                contactTriggers.forEach { (contactId, trigger) ->
                    val contactName = contactNames[contactId] ?: contactId.toString()
                    add(TriggerItem.Contact(contactId = contactId, word = trigger.word, triggerAfterSpace = trigger.triggerAfterSpace, itemName = contactName))
                }
                contactActionTriggers.forEach { (key, trigger) ->
                    val contactName = contactNames[key.contactId] ?: key.contactId.toString()
                    val actionName = contactActionLabel(context, key.action)
                    add(
                        TriggerItem.ContactAction(
                            contactId = key.contactId,
                            action = key.action,
                            word = trigger.word,
                            triggerAfterSpace = trigger.triggerAfterSpace,
                            itemName = "$contactName - $actionName",
                        ),
                    )
                }
                fileTriggers.forEach { (uri, trigger) ->
                    val fileName = batchedFileNames[uri] ?: try {
                        context.contentResolver.query(
                            android.net.Uri.parse(uri),
                            arrayOf(OpenableColumns.DISPLAY_NAME),
                            null, null, null,
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }
                    } catch (e: Exception) {
                        null
                    } ?: android.net.Uri.parse(uri).lastPathSegment ?: uri
                    add(TriggerItem.File(uri = uri, word = trigger.word, triggerAfterSpace = trigger.triggerAfterSpace, itemName = fileName))
                }
                settingTriggers.forEach { (settingId, trigger) ->
                    val settingName = settingsById[settingId]?.title ?: settingId
                    add(TriggerItem.Setting(settingId = settingId, word = trigger.word, triggerAfterSpace = trigger.triggerAfterSpace, itemName = settingName))
                }
                noteTriggers.forEach { (noteId, trigger) ->
                    val noteTitle = notesById[noteId]?.title?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.notes_untitled)
                    add(TriggerItem.Note(noteId = noteId, word = trigger.word, triggerAfterSpace = trigger.triggerAfterSpace, itemName = noteTitle))
                }
            }.sortedBy { it.word.lowercase() }
        }
        allItems = items
    }

    if (allItems.isEmpty()) {
        Text(
            text = stringResource(R.string.settings_triggers_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = modifier
                .fillMaxWidth()
                .padding(DesignTokens.ContentHorizontalPadding),
        )
        return
    }

    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.settings_triggers_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = DesignTokens.SectionDescriptionBottomPadding),
        )

        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f).settingsScrollClip(listState),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SegmentedListGap),
        ) {
            itemsIndexed(
                items = allItems,
                key = { _, item -> item.stableKey },
            ) { index, item ->
                SegmentedTile(index = index, count = allItems.size) {
                    TriggerItemRow(
                        item = item,
                        onRemove = {
                            allItems = allItems.filterNot { it == item }
                            scope.launch(Dispatchers.IO) {
                                val prefs = TriggerPreferences(context)
                                when (item) {
                                    is TriggerItem.App -> prefs.setAppTrigger(item.triggerKey, null)
                                    is TriggerItem.AppShortcut -> prefs.setAppShortcutTrigger(item.shortcutId, null)
                                    is TriggerItem.Contact -> prefs.setContactTrigger(item.contactId, null)
                                    is TriggerItem.ContactAction -> prefs.setContactActionTrigger(item.contactId, item.action, null)
                                    is TriggerItem.File -> prefs.setFileTrigger(item.uri, null)
                                    is TriggerItem.Setting -> prefs.setSettingTrigger(item.settingId, null)
                                    is TriggerItem.Note -> prefs.setNoteTrigger(item.noteId, null)
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TriggerItemRow(
    item: TriggerItem,
    onRemove: () -> Unit,
) {
    SegmentedTileRow(
        title = com.tk.quicksearch.searchEngines.AliasValidator.splitAliasCodes(item.word).joinToString(", "),
        description = item.itemName.takeIf { it.isNotBlank() },
        leading = {
            TonalIconBadgeContainer { TriggerItemIcon(item) }
        },
        trailing = {
            SettingsRemoveButton(onClick = onRemove)
        },
    )
}

@Composable
private fun TriggerItemIcon(item: TriggerItem) {
    when (item) {
        is TriggerItem.App -> {
            val iconResult = rememberAppIcon(packageName = item.packageName)
            if (iconResult.bitmap != null) {
                Image(
                    bitmap = iconResult.bitmap,
                    contentDescription = null,
                    modifier = Modifier.size(DesignTokens.IconSize),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Icon(
                    imageVector = MaterialSymbols.Apps,
                    contentDescription = null,
                    tint = AppColors.Accent,
                    modifier = Modifier.size(DesignTokens.IconSize),
                )
            }
        }
        is TriggerItem.AppShortcut -> {
            val decodedIcon = remember(item.iconBase64) {
                item.iconBase64?.let { base64 ->
                    runCatching {
                        val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
                        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }.getOrNull()
                }
            }
            if (decodedIcon != null) {
                Image(
                    bitmap = decodedIcon,
                    contentDescription = null,
                    modifier = Modifier.size(DesignTokens.IconSize),
                    contentScale = ContentScale.Fit,
                )
            } else {
                val packageName = item.shortcutId.substringBefore(':')
                val iconResult = rememberAppIcon(packageName = packageName)
                if (iconResult.bitmap != null) {
                    Image(
                        bitmap = iconResult.bitmap,
                        contentDescription = null,
                        modifier = Modifier.size(DesignTokens.IconSize),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Icon(
                        imageVector = MaterialSymbols.Apps,
                        contentDescription = null,
                        tint = AppColors.Accent,
                        modifier = Modifier.size(DesignTokens.IconSize),
                    )
                }
            }
        }
        is TriggerItem.Contact -> Icon(
            imageVector = MaterialSymbols.Person,
            contentDescription = null,
            tint = AppColors.Accent,
            modifier = Modifier.size(DesignTokens.IconSize),
        )
        is TriggerItem.ContactAction -> Icon(
            imageVector = MaterialSymbols.Person,
            contentDescription = null,
            tint = AppColors.Accent,
            modifier = Modifier.size(DesignTokens.IconSize),
        )
        is TriggerItem.File -> Icon(
            imageVector = MaterialSymbols.InsertDriveFile,
            contentDescription = null,
            tint = AppColors.Accent,
            modifier = Modifier.size(DesignTokens.IconSize),
        )
        is TriggerItem.Setting -> Icon(
            imageVector = MaterialSymbols.Settings,
            contentDescription = null,
            tint = AppColors.Accent,
            modifier = Modifier.size(DesignTokens.IconSize),
        )
        is TriggerItem.Note -> Icon(
            imageVector = MaterialSymbols.Description,
            contentDescription = null,
            tint = AppColors.Accent,
            modifier = Modifier.size(DesignTokens.IconSize),
        )
    }
}

private sealed class TriggerItem {
    abstract val word: String
    abstract val triggerAfterSpace: Boolean
    abstract val itemName: String
    abstract val stableKey: String

    data class App(
        val triggerKey: String,
        val packageName: String,
        override val word: String,
        override val triggerAfterSpace: Boolean,
        override val itemName: String,
    ) : TriggerItem() {
        override val stableKey: String = "app:$triggerKey"
    }

    data class AppShortcut(
        val shortcutId: String,
        override val word: String,
        override val triggerAfterSpace: Boolean,
        override val itemName: String,
        val iconBase64: String?,
    ) : TriggerItem() {
        override val stableKey: String = "shortcut:$shortcutId"
    }

    data class Contact(
        val contactId: Long,
        override val word: String,
        override val triggerAfterSpace: Boolean,
        override val itemName: String,
    ) : TriggerItem() {
        override val stableKey: String = "contact:$contactId"
    }

    data class ContactAction(
        val contactId: Long,
        val action: ContactCardAction,
        override val word: String,
        override val triggerAfterSpace: Boolean,
        override val itemName: String,
    ) : TriggerItem() {
        override val stableKey: String = "contact_action:$contactId:${action.toSerializedString()}"
    }

    data class File(
        val uri: String,
        override val word: String,
        override val triggerAfterSpace: Boolean,
        override val itemName: String,
    ) : TriggerItem() {
        override val stableKey: String = "file:$uri"
    }

    data class Setting(
        val settingId: String,
        override val word: String,
        override val triggerAfterSpace: Boolean,
        override val itemName: String,
    ) : TriggerItem() {
        override val stableKey: String = "setting:$settingId"
    }

    data class Note(
        val noteId: Long,
        override val word: String,
        override val triggerAfterSpace: Boolean,
        override val itemName: String,
    ) : TriggerItem() {
        override val stableKey: String = "note:$noteId"
    }
}

private fun contactActionLabel(
    context: android.content.Context,
    action: ContactCardAction,
): String =
    when (action) {
        is ContactCardAction.Phone -> context.getString(R.string.contact_method_call_label)
        is ContactCardAction.Sms -> context.getString(R.string.contact_method_message_label)
        is ContactCardAction.WhatsAppCall -> context.getString(R.string.contact_method_whatsapp_voice_call_label)
        is ContactCardAction.WhatsAppMessage -> context.getString(R.string.contact_method_whatsapp_message_label)
        is ContactCardAction.WhatsAppVideoCall -> context.getString(R.string.contact_method_whatsapp_video_call_label)
        is ContactCardAction.TelegramMessage -> context.getString(R.string.contact_method_telegram_message_label)
        is ContactCardAction.TelegramCall -> context.getString(R.string.contact_method_telegram_voice_call_label)
        is ContactCardAction.TelegramVideoCall -> context.getString(R.string.contact_method_telegram_video_call_label)
        is ContactCardAction.SignalMessage -> context.getString(R.string.contact_method_signal_message_label)
        is ContactCardAction.SignalCall -> context.getString(R.string.contact_method_signal_voice_call_label)
        is ContactCardAction.SignalVideoCall -> context.getString(R.string.contact_method_signal_video_call_label)
        is ContactCardAction.GoogleMeet -> context.getString(R.string.contact_method_google_meet_label)
        is ContactCardAction.Email -> context.getString(R.string.contact_method_email_label)
        is ContactCardAction.VideoCall -> context.getString(R.string.contacts_action_button_video_call)
        is ContactCardAction.CustomApp -> action.displayLabel
        is ContactCardAction.ViewInContactsApp -> context.getString(R.string.contacts_action_button_contacts)
    }
