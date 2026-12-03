package com.tk.quicksearch.search.core

// Home shows pinned contacts as one grid, placed where the first contact falls in the mixed pinned
// order. These helpers keep the saved mixed order in step with that: contacts move as one block
// among the other pinned items, and reorder only among themselves.

internal const val PINNED_CONTACT_ITEM_KEY_PREFIX = "contact:"

private const val PINNED_CONTACTS_BLOCK_KEY = "\u0000pinned-contacts-grid"

internal fun isPinnedContactItemKey(key: String): Boolean = key.startsWith(PINNED_CONTACT_ITEM_KEY_PREFIX)

/**
 * [order] with every contact key replaced by [contactKeys], kept together where the first contact
 * key was, or at the end when [order] has none.
 */
internal fun pinnedOrderWithContactsGrouped(
    order: List<String>,
    contactKeys: List<String> = order.filter(::isPinnedContactItemKey),
): List<String> {
    val firstContactIndex = order.indexOfFirst(::isPinnedContactItemKey)
    val others = order.filterNot(::isPinnedContactItemKey)
    // Everything before the first contact key is a non-contact item.
    val insertAt = if (firstContactIndex < 0) others.size else firstContactIndex
    return others.take(insertAt) + contactKeys + others.drop(insertAt)
}

/**
 * Moves [key] one place up or down in [order], treating all contact keys as one block, so moving
 * a contact moves the whole contacts grid and moving another item steps over the grid at once.
 * When [groupContacts] is false, every key moves on its own. Returns [order] unchanged when the
 * move isn't possible.
 */
internal fun movePinnedOrderKey(
    order: List<String>,
    key: String,
    moveUp: Boolean,
    groupContacts: Boolean = true,
): List<String> {
    if (!groupContacts) {
        val index = order.indexOf(key)
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (index < 0 || targetIndex !in order.indices) return order
        return order.toMutableList().apply { add(targetIndex, removeAt(index)) }
    }
    val contactKeys = order.filter(::isPinnedContactItemKey)
    val blockKeys = if (contactKeys.isEmpty()) emptyList() else listOf(PINNED_CONTACTS_BLOCK_KEY)
    val collapsed = pinnedOrderWithContactsGrouped(order, blockKeys)
    val target = if (isPinnedContactItemKey(key)) PINNED_CONTACTS_BLOCK_KEY else key
    val index = collapsed.indexOf(target)
    val targetIndex = if (moveUp) index - 1 else index + 1
    if (index < 0 || targetIndex !in collapsed.indices) return order
    val moved = collapsed.toMutableList().apply { add(targetIndex, removeAt(index)) }
    return moved.flatMap { if (it == PINNED_CONTACTS_BLOCK_KEY) contactKeys else listOf(it) }
}
