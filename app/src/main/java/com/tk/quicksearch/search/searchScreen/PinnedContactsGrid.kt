package com.tk.quicksearch.search.searchScreen

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.zIndex
import com.tk.quicksearch.pinnedNotifications.PinnedNotifications
import com.tk.quicksearch.search.apps.AppGridPressedScale
import com.tk.quicksearch.search.apps.AppGridRowSpacing
import com.tk.quicksearch.search.apps.AppGridWidthRoundingSlack
import com.tk.quicksearch.search.apps.DraggedPinnedAppAlpha
import com.tk.quicksearch.search.apps.DraggedPinnedAppScale
import com.tk.quicksearch.search.apps.animatePinnedGridPlacement
import com.tk.quicksearch.search.apps.rememberPinnedGridDragModifier
import com.tk.quicksearch.search.common.AddToHomeHandler
import com.tk.quicksearch.search.contacts.components.ContactAvatar
import com.tk.quicksearch.search.contacts.components.ContactDropdownMenu
import com.tk.quicksearch.search.contacts.components.ContactResultRow
import com.tk.quicksearch.search.contacts.models.ContactButtonAction
import com.tk.quicksearch.search.contacts.utils.ContactButtonResolver
import com.tk.quicksearch.search.core.LocalItemCustomizationRemover
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCard
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCardStyleOverrides
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import kotlin.math.floor

private const val PinnedContactsMaxColumns = 4

private val PinnedContactAvatarSize = DesignTokens.IconSizeXLarge - DesignTokens.SpacingMedium

/** The pinned contact being dragged, offset from its current slot in physical pixels. */
private data class PinnedContactDragState(
    val contactId: Long,
    val offsetX: Float,
    val offsetY: Float,
)

/**
 * Pinned contacts on Home as a grid of avatar and name tiles, laid out like the pinned apps grid
 * and wrapping onto more rows as contacts are pinned. Tapping a tile opens the contact as its row
 * did; holding one picks it up to drag into a new place, or opens its pinned item menu when
 * released without moving.
 */
@Composable
internal fun PinnedContactsGrid(
    contacts: List<ContactInfo>,
    contactsParams: ContactsSectionParams,
    modifier: Modifier = Modifier,
    showPinnedItemMenu: Boolean = true,
) {
    var displayedContacts by remember { mutableStateOf(contacts) }
    var displayedSourceContacts by remember { mutableStateOf(contacts) }
    var dragState by remember { mutableStateOf<PinnedContactDragState?>(null) }
    // Takes new contacts except mid-drag, so a refresh doesn't drop the reorder under the finger.
    if (dragState == null && contacts != displayedSourceContacts) {
        displayedSourceContacts = contacts
        displayedContacts = contacts
    }
    var itemHeightPx by remember { mutableFloatStateOf(0f) }
    // At most four per row; fewer contacts split the row evenly.
    val columns = displayedContacts.size.coerceIn(1, PinnedContactsMaxColumns)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(top = DesignTokens.SpacingSmall)) {
        val horizontalSpacing = DesignTokens.SpacingMedium
        val itemWidth =
            if (columns <= 1) {
                maxWidth
            } else {
                ((maxWidth - horizontalSpacing * (columns - 1)) / columns - AppGridWidthRoundingSlack)
                    .coerceAtLeast(0.dp)
            }
        val avatarSize = min(PinnedContactAvatarSize, itemWidth - DesignTokens.SpacingSmall).coerceAtLeast(0.dp)
        val density = LocalDensity.current
        val itemWidthPx = with(density) { itemWidth.toPx() }
        val cellWidthPx = itemWidthPx + with(density) { horizontalSpacing.toPx() }
        val rowSpacingPx = with(density) { AppGridRowSpacing.toPx() }

        // Left edge of the slot at [index], counted from the left in either layout direction.
        fun slotLeft(index: Int): Float {
            val column = index % columns
            val physicalColumn = if (isRtl) columns - 1 - column else column
            return physicalColumn * cellWidthPx
        }

        // Tiles share one height; until one is measured, a square tile is close enough.
        fun tileHeightPx(): Float = itemHeightPx.takeIf { it > 0f } ?: itemWidthPx

        fun slotTop(index: Int): Float = (index / columns) * (tileHeightPx() + rowSpacingPx)

        fun targetIndexFor(state: PinnedContactDragState, currentIndex: Int): Int {
            val cellHeightPx = tileHeightPx() + rowSpacingPx
            val centerX = slotLeft(currentIndex) + itemWidthPx / 2f + state.offsetX
            val centerY = slotTop(currentIndex) + tileHeightPx() / 2f + state.offsetY
            val physicalColumn = floor(centerX / cellWidthPx).toInt().coerceIn(0, columns - 1)
            val column = if (isRtl) columns - 1 - physicalColumn else physicalColumn
            val lastIndex = displayedContacts.lastIndex
            val row = floor(centerY / cellHeightPx).toInt().coerceIn(0, lastIndex / columns)
            return (row * columns + column).coerceIn(0, lastIndex)
        }

        val handleDragStart: (ContactInfo) -> Unit = { contact ->
            dragState = PinnedContactDragState(contact.contactId, 0f, 0f)
        }
        val handleDrag: (Float, Float) -> Unit = handleDrag@{ dragX, dragY ->
            val state = dragState ?: return@handleDrag
            val moved = state.copy(offsetX = state.offsetX + dragX, offsetY = state.offsetY + dragY)
            val currentIndex = displayedContacts.indexOfFirst { it.contactId == state.contactId }
            if (currentIndex < 0) {
                dragState = moved
                return@handleDrag
            }
            val targetIndex = targetIndexFor(moved, currentIndex)
            if (targetIndex == currentIndex) {
                dragState = moved
                return@handleDrag
            }
            displayedContacts =
                displayedContacts.toMutableList().apply { add(targetIndex, removeAt(currentIndex)) }
            // Keeps the tile under the finger now that its slot has moved.
            dragState =
                moved.copy(
                    offsetX = moved.offsetX - (slotLeft(targetIndex) - slotLeft(currentIndex)),
                    offsetY = moved.offsetY - (slotTop(targetIndex) - slotTop(currentIndex)),
                )
        }
        val handleDragEnd: (Boolean) -> Unit = {
            dragState = null
            if (displayedContacts.map { it.contactId } != displayedSourceContacts.map { it.contactId }) {
                contactsParams.onReorderPinned(displayedContacts)
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
            verticalArrangement = Arrangement.spacedBy(AppGridRowSpacing),
            maxItemsInEachRow = columns,
        ) {
            displayedContacts.forEach { contact ->
                key(contact.contactId) {
                    val isThisDragging = contact.contactId == dragState?.contactId
                    val dragOffset =
                        dragState
                            ?.takeIf { isThisDragging }
                            ?.let { IntOffset(it.offsetX.toInt(), it.offsetY.toInt()) }
                    PinnedContactTile(
                        contact = contact,
                        contactsParams = contactsParams,
                        avatarSize = avatarSize,
                        showPinnedItemMenu = showPinnedItemMenu,
                        isDragging = isThisDragging,
                        dragOffset = dragOffset,
                        onDragStart = { handleDragStart(contact) },
                        onDrag = handleDrag,
                        onDragEnd = handleDragEnd,
                        modifier =
                            Modifier
                                .width(itemWidth)
                                .onSizeChanged { size ->
                                    if (size.height > 0) itemHeightPx = size.height.toFloat()
                                }
                                .animatePinnedGridPlacement(
                                    enabled = true,
                                    isDragging = isThisDragging,
                                    dragOffset = dragOffset,
                                ),
                    )
                }
            }
        }
    }
}

@Composable
private fun PinnedContactTile(
    contact: ContactInfo,
    contactsParams: ContactsSectionParams,
    avatarSize: Dp,
    showPinnedItemMenu: Boolean,
    isDragging: Boolean,
    dragOffset: IntOffset?,
    onDragStart: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val customizationRemover = LocalItemCustomizationRemover.current
    val addToHomeHandler = remember(context) { AddToHomeHandler(context) }
    var showOptions by remember { mutableStateOf(false) }
    var isLocalDragging by remember { mutableStateOf(false) }
    var isHeld by remember { mutableStateOf(false) }
    val showDragged = isDragging || isLocalDragging
    val scale by animateFloatAsState(
        targetValue =
            when {
                showDragged -> DraggedPinnedAppScale
                isHeld -> AppGridPressedScale
                else -> 1f
            },
        animationSpec = AppMotion.dragFeedback(),
        label = "pinnedContactDragScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (showDragged) DraggedPinnedAppAlpha else 1f,
        animationSpec = AppMotion.dragFeedback(),
        label = "pinnedContactDragAlpha",
    )
    val dragModifier =
        rememberPinnedGridDragModifier(
            key = contact.contactId,
            onClick = {
                if (contact.hasContactMethods) {
                    contactsParams.onShowContactMethods(contact)
                } else {
                    contactsParams.onContactClick(contact)
                }
            },
            onShowOptions = { showOptions = true },
            onLocalDraggingChange = { isLocalDragging = it },
            onPinnedDragStart = onDragStart,
            onPinnedDrag = onDrag,
            onPinnedDragEnd = onDragEnd,
            onHoldChange = { isHeld = it },
        )

    Box(
        modifier =
            modifier
                .zIndex(if (showDragged) 1f else 0f)
                .graphicsLayer {
                    if (showDragged && dragOffset != null) {
                        translationX = dragOffset.x.toFloat()
                        translationY = dragOffset.y.toFloat()
                    }
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                },
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(dragModifier)
                    // Without a visible name, the tile still announces whose it is.
                    .then(
                        if (contactsParams.compactPinnedGridLabels) {
                            Modifier
                        } else {
                            Modifier.semantics { contentDescription = contact.displayName }
                        },
                    )
                    .padding(bottom = DesignTokens.SpacingSmall),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ContactAvatar(
                photoUri = contact.photoUri,
                displayName = contact.displayName,
                modifier = Modifier.size(avatarSize),
                textStyle = MaterialTheme.typography.titleMedium,
            )
            if (contactsParams.compactPinnedGridLabels) {
                Spacer(modifier = Modifier.height(DesignTokens.SpacingXSmall))
                Text(
                    text = contact.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        val notificationAction =
            remember(contact) {
                CustomWidgetButtonAction.Contact(
                    contactId = contact.contactId,
                    lookupKey = contact.lookupKey,
                    displayName = contact.displayName,
                    photoUri = contact.photoUri,
                )
            }
        ContactDropdownMenu(
            expanded = showOptions,
            onDismissRequest = { showOptions = false },
            displayName = contact.displayName,
            photoUri = contact.photoUri,
            isPinned = contactsParams.pinnedContactIds.contains(contact.contactId),
            hasNickname = !contactsParams.getContactNickname(contact.contactId).isNullOrBlank(),
            hasTrigger = contactsParams.getContactTrigger(contact.contactId)?.word?.isNotBlank() == true,
            onTogglePin = { contactsParams.onTogglePin(contact) },
            onMoveUp = { contactsParams.onMovePinned(contact, true) },
            onMoveDown = { contactsParams.onMovePinned(contact, false) },
            onExclude = { contactsParams.onExclude(contact) },
            onNicknameClick = { contactsParams.onNicknameClick(contact) },
            onTriggerClick = { contactsParams.onTriggerClick(contact) },
            onRemoveNickname = customizationRemover?.let { remover -> { remover.removeContactNickname(contact) } },
            onRemoveTrigger = customizationRemover?.let { remover -> { remover.removeContactTrigger(contact) } },
            onAddToHome = { addToHomeHandler.addContactToHome(contact) },
            onPinToNotifications = { PinnedNotifications.toggle(context, notificationAction) },
            isPinnedToNotifications =
                showOptions && PinnedNotifications.isPinned(context, notificationAction),
            showPinnedItemMenu = showPinnedItemMenu,
        )
    }
}

/**
 * The Home Contacts section as a pinned contacts grid, used when pinned items are shown in
 * separate sections. Reordering is by drag, so the tiles use the full contact menu.
 */
@Composable
internal fun PinnedContactsGridCard(
    contactsParams: ContactsSectionParams,
    modifier: Modifier = Modifier,
) {
    SearchResultCard(
        modifier = modifier.fillMaxWidth(),
        showWallpaperBackground = contactsParams.showWallpaperBackground,
        // Matches the other pinned sections, whose tiles have no wallpaper outline.
        styleOverrides = SearchResultCardStyleOverrides(showBorder = false),
    ) {
        PinnedContactsGrid(
            contacts = contactsParams.contacts,
            contactsParams = contactsParams,
            modifier =
                // With the grid's own top inset and the tiles' bottom inset, this leaves an even
                // 12dp above and below the tiles.
                Modifier.padding(
                    start = DesignTokens.SpacingMedium,
                    end = DesignTokens.SpacingMedium,
                    top = DesignTokens.SpacingXSmall,
                    bottom = DesignTokens.SpacingXSmall,
                ),
            showPinnedItemMenu = false,
        )
    }
}

/** A pinned contact as a full row with its action buttons, used when Compact Pinned Contacts is off. */
@Composable
internal fun PinnedContactRow(
    contact: ContactInfo,
    contactsParams: ContactsSectionParams,
) {
    ContactResultRow(
        contactInfo = contact,
        primaryContactButton =
            ContactButtonResolver.resolveForContact(
                contact,
                contactsParams.primaryContactButton ?: ContactButtonAction.CALL,
                isPrimary = true,
            ),
        secondaryContactButton =
            ContactButtonResolver.resolveForContact(
                contact,
                contactsParams.secondaryContactButton ?: ContactButtonAction.SMS,
                isPrimary = false,
            ),
        primaryAction = contactsParams.getPrimaryContactCardAction(contact.contactId),
        secondaryAction = contactsParams.getSecondaryContactCardAction(contact.contactId),
        onContactClick = contactsParams.onContactClick,
        onShowContactMethods = contactsParams.onShowContactMethods,
        onCallContact = contactsParams.onCallContact,
        onSmsContact = contactsParams.onSmsContact,
        onContactMethodClick = { method -> contactsParams.onContactMethodClick(contact, method) },
        isPinned = contactsParams.pinnedContactIds.contains(contact.contactId),
        onTogglePin = contactsParams.onTogglePin,
        onMovePinned = contactsParams.onMovePinned,
        onExclude = contactsParams.onExclude,
        onNicknameClick = contactsParams.onNicknameClick,
        hasNickname = !contactsParams.getContactNickname(contact.contactId).isNullOrBlank(),
        onTriggerClick = contactsParams.onTriggerClick,
        hasTrigger = contactsParams.getContactTrigger(contact.contactId)?.word?.isNotBlank() == true,
        onPrimaryActionLongPress = contactsParams.onPrimaryActionLongPress,
        onSecondaryActionLongPress = contactsParams.onSecondaryActionLongPress,
        onCustomAction = contactsParams.onCustomAction,
        showPinnedItemMenu = true,
    )
}
