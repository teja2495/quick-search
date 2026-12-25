# Layout modes of Home and Search

Read this before changing the search bar, the area above the keyboard, or how results are placed.

## The modes

These are separate settings, and any combination is possible.

| Setting (Appearance) | State | Changes |
|---|---|---|
| Overlay Mode | `isOverlayPresentation` | Bar and results float as separate cards over other apps (`OverlaySplitLayout`) |
| Bottom Searchbar | `bottomSearchBarEnabled` | Puts the bar above the keyboard; the Open Keyboard button goes away |
| One-Handed Mode | `oneHandedMode` | Anchors results to the bottom in reverse order. It does not move the bar |
| Search Engines Style | `isSearchEngineCompactMode` | Compact: a strip above the keyboard (`searchEngines/engineStrip/`). Inline: cards in the results (`searchEngines/engineCards/`) |
| Compact Layout | `cardLayoutEnabled` (false when on), `LocalCompactLayoutEnabled` (true when on) | Drops the cards around results. Unrelated to compact engines |

Pinned glance mode (`PinnedGlanceMode.kt`) is an overlay with no search bar at all.

## Who decides what

- **`SearchLayoutSpec.kt`** holds every decision that depends on these modes, as a named property
  (`barAtBottom`, `resultsAnchoredToBottom`, `allowsOpenKeyboardButton`, …). `bottomArea(...)`
  resolves the area above the keyboard. `SearchScreenContent` builds it once and passes it down.
- **`ToolResultVisibility`** says which tool results show. `hidesRegularResults` says whether
  something takes over the results.
- **`SearchScreenContent.kt`** places the bar, the results, and the bottom area.
- **`SearchScreenBottomChrome.kt`** draws the bottom area: engine strip, tool action (Ask follow up,
  …), quick-action pills (Number Keyboard, Call, …), Open Keyboard, and the number pad.
- **`SearchBarGeometry.kt`** owns the bar's spacing and the shared card's animation.
- **`OverlaySplitLayout.kt`** arranges the overlay's cards.

## Surfaces to reuse

- `BottomChromeBand`: full-width strip above the keyboard.
- `HeldKeyboardBand`: carries that strip or card down through the keyboard's space while a popup has it closed.
- `InsetSearchCard`: the card a bottom search bar shares with what is below it.
- `Modifier.overlayCard`: any floating overlay card.
- `SearchResultCard`, `ExpandableResultsCard`, `ResultSegment`: results. They handle Compact Layout.

## Rules

- Don't combine mode flags in a composable. Add a named property to `SearchLayoutSpec`, and a test
  in `SearchLayoutSpecTest`, which runs each rule over all 32 combinations.
- Use `resultsAnchoredToBottom`, not `oneHandedMode`, for how results sit now. Expanded lists, tool
  results, and AI answers read from the top even in One-Handed Mode.
- A new tool result goes in `ToolResultVisibility` (and its `any`), so every layout accounts for it.

## Check by hand

The tests check decisions, not looks. For a change to the bottom area, look at full screen and
overlay, each with the bar at the top and bottom, each with compact and inline engines. In each, try:

- keyboard open, keyboard closed, and the number pad
- a query with pills (`5551234`), and an AI answer with Ask follow up
- an engine alias, an expanded section, and expanded search history

For a change to results, also try One-Handed Mode and Compact Layout on and off.
