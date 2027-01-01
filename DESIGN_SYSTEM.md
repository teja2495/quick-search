# Quick Search Design System

How Quick Search applies Material 3 and where the shared UI values and components live. The code
is the source of truth: check the files named here for exact values rather than copying them from
this page.

- Theme: `app/src/main/java/com/tk/quicksearch/shared/ui/theme/`
- Shared components: `app/src/main/java/com/tk/quicksearch/shared/ui/components/` (app-wide) and
  `settings/shared/` (settings-only rows built on them)
- Icons: `shared/ui/icons/MaterialSymbols.kt`

## Material 3 first

Quick Search follows [Material 3](https://m3.material.io/), including the Material 3 Expressive
updates (shape morphs, connected button groups, segmented lists, expressive springs). Every new
feature, screen, or component starts from the Material 3 guideline for that pattern.

1. **Find the Material 3 pattern.** Before designing, look up the matching component or pattern in
   the Material 3 guidelines (list, card, dialog, bottom sheet, menu, button group, snackbar,
   navigation, and so on). Use its anatomy, roles, and behavior.
2. **Use the shared wrapper for it.** Most Material components already have a Quick Search wrapper
   that applies the theme, background modes, and expressive shapes (see
   [Shared components](#shared-components)). Use the wrapper rather than the raw Material
   component.
3. **Use Material roles, not values.** Use color roles (`primary`, `onSurfaceVariant`,
   `surfaceContainerHigh`, and so on, through `AppColors` where a token exists), the type scale
   (`MaterialTheme.typography.*`), the shape scale (`AppShapes`), and motion springs (`AppMotion`).
   Don't use hex colors, ad hoc `TextStyle`s, raw corner radii, or inline springs.
4. **Keep Material's accessibility baselines.** That means 48dp minimum touch targets, 4.5:1
   contrast for text, a content description or tooltip for every icon-only action, headings
   marked for accessibility, and icons that mirror in RTL.
5. **Deviate only on purpose.** If Material 3 has no pattern for something, or the app needs to
   break one (for example, frosted cards over the wallpaper), build it from Material primitives and
   tokens and record the decision in this file.

## Rules

- **Spacing and sizes:** `DesignTokens`, on the 4dp grid. Use `MinTouchTarget` for a 48dp
  interactive area and `TextColumnSpacing` between primary and supporting text.
- **Colors:** `AppColors` when a token exists, otherwise `MaterialTheme.colorScheme`. Fade colors
  with the alpha scale (`Content*Alpha`, `Tint*Alpha`, `DisabledContentAlpha`), not literals, and
  tint with the accent tint scale, not `Accent.copy(alpha = …)`.
- **Shapes:** `AppShapes` only. Don't build a `RoundedCornerShape` or read `MaterialTheme.shapes`
  in feature code, except for radii the user configures or that animate.
- **Motion:** `AppMotion` for every spring, duration, and easing curve; don't write `spring(...)`
  inline or use Material 2's `FastOutSlowInEasing`, `LinearOutSlowInEasing`, or
  `FastOutLinearInEasing`. Every `tween(...)` passes an `AppMotion` easing; a bare `tween()`
  defaults to `FastOutSlowInEasing`.
- **Press feedback:** every tappable element shows Material's state layer. Don't pass
  `indication = null` unless the tap has other immediate visual feedback, and say why in a comment.
- **Components:** reuse a shared component before building a new dialog, sheet, popup, menu,
  button, or settings row. Never call Material `Button`, `FilledTonalButton`, `OutlinedButton`,
  `TextButton`, `IconButton`, `FilledIconButton`, `FilledTonalIconButton`, `DatePickerDialog`,
  `InputChip`, or `DropdownMenu` directly.
- **Icon buttons:** use `AppIconButton` with a `tooltip`, normally the icon's content description,
  and pick the filled or tonal variant with `style`. Material 3 labels every icon-only action with
  a tooltip.
- **Messages:** show brief feedback with `AppMessages.show(context, …)`, which appears as a
  snackbar on the visible screen. Keep `Toast` only where no app UI is on screen (widgets, Quick
  Settings tiles, trampoline activities, the accessibility service) or where a full-window dialog
  would cover the snackbar (`SpeedBumpOverlay`).
- **Touch targets:** keep Material's 48dp minimum. Don't provide
  `LocalMinimumInteractiveComponentSize provides Dp.Unspecified` unless the layout already
  reserves the touch area (`SettingsNestedCheckbox`), and say so in a comment.
- **Type weight:** take weight from the type scale. Override `fontWeight` only to emphasize text
  one step above its style (a featured value, a bold name in a sentence), never to restate the
  style's own weight. Don't override `letterSpacing` or `lineHeight`.
- **Menus:** in action menus, never leave placeholder gaps between options. Reflow so any gap is
  only at the end of the last row.
- **Every mode:** shared surfaces must work over the theme gradient, system wallpaper, custom
  image, and AMOLED black, in light and dark, with Material You colors on and off, and in overlay,
  bottom search bar, One-Handed Mode, Compact Layout, and tablet layouts.

### Checklist for new UI

- [ ] Named the Material 3 component or pattern it follows, or recorded why it deviates.
- [ ] Built from shared components and tokens, with no raw colors, radii, springs, or text styles.
- [ ] Checked in light and dark, over wallpaper or a custom image, with AMOLED and Material You,
      and in overlay, bottom search bar, One-Handed Mode, Compact Layout, and tablet where it appears.
- [ ] Meets the 48dp touch target, contrast, content description, and RTL baselines.
- [ ] Updated this file if a token, theme mode, or shared component was added or renamed.

## Theme (`Theme.kt`)

`QuickSearchTheme` wraps every surface. It resolves:

- **App theme** (`AppTheme`): `MONOCHROME` (shown as "Default") or one of the colorful palettes in
  `CUSTOM_APP_THEME_PALETTES` (picked from `ThemePaletteDrawer`). `ThemeColorRegistry` holds each
  theme's accents, gradients, and themed icon colors. Most are hand-tuned; newer ones are generated
  from a hue and chroma by `generateBundle`. AMOLED black applies to any theme in dark mode: on the
  search and Home surfaces only when the background is the theme gradient, and always on settings
  pages. It is off while Material You colors are on.
  Under AMOLED, dialogs, drawers, and popups (`AppColors.DialogBackground`) are black too, whatever
  the background (theme, wallpaper, or custom image; `LocalAmoledPopupsActive`), and the shared
  wrappers (`AppDialogSurface`, `AppAlertDialog`, `AppBottomPopup`, `AppBottomSheet`) add a soft
  accent glow just inside their edge (`Modifier.dialogEdgeGlow`) so they stay distinct from the
  screen. It is drawn inside because dialog windows and sheets clip anything past their bounds;
  drawers leave it off their bottom edge.
- **Mode** (`AppThemeMode`): light, dark, or system.
- **Background** (`BackgroundSource`): `THEME` gradient, `SYSTEM_WALLPAPER`, or `CUSTOM_IMAGE`.
- **Accent** (`AccentColorMode`): `NONE`, `FROM_WALLPAPER`, or `CUSTOM`. The last two apply only over
  a wallpaper or custom image; on the theme gradient the accent is always the theme's own. Device
  dynamic colors (Material You, Android 12+) override these when enabled.
- **Font:** font scale multiplier and system-font toggle.

It exposes composition locals in `AppColorPalette.kt` (`LocalAppIsDarkTheme`, `LocalAppTheme`,
`LocalIsSystemWallpaperActive`, `LocalImageBackgroundIsDark`, `LocalDeviceDynamicColorsActive`,
`LocalAmoledThemeActive`, `LocalAmoledPopupsActive`, `LocalSearchColorTheme`). Prefer an existing `AppColors` token over
branching on these directly.

`HomeTextContrastTheme` (also in `Theme.kt`) wraps the search content area in Compact Layout (not
the overlay). Over a wallpaper or image, when `homeBackgroundIsDark()` doesn't match the app theme,
it swaps in the other theme's text, surface, and outline roles, and trades `primary` with
`primaryContainer` so accents stay legible.

## Colors

| File | Contents |
|---|---|
| `AppColors.kt` | Semantic, theme-aware tokens. Use these in composables |
| `AppColorPalette.kt` | Light/dark palette backing `AppColors`, scrim and alpha constants, composition locals |
| `Color.kt` | Default accent (`AppAccentLight`/`AppAccentDark`) and base Material 3 schemes |
| `ThemeColorRegistry.kt` | Per-`AppTheme` accents, gradients, themed icon colors, Material You tone slots |
| `HomeTextColor.kt` | `homeTextColor()` (the user's Home text override, or a wallpaper-derived foreground) and `homeBackgroundIsDark()` (the same choice as a flag, null without an image background) |
| `ItemMenuAccent.kt` | `contrastingItemMenuAccent(...)`, which strengthens the accent until it reaches 4.5:1 on popup surfaces (backs `ItemMenuActiveIconTint`) |

Main `AppColors` groups:

- **Accent:** `Accent`, `OnAccent`, `LinkColor` (stays blue in monochrome so links read as
  tappable), `ItemMenuActiveIconTint` (the accent, strengthened toward `onSurface` until it
  reaches 4.5:1 on popup surfaces), `IconTintSecondary`, `SecondaryIconTint`, `CallIconTint`.
- **Accent tints:** the accent at a fixed alpha for tonal fills. `AccentTintFaint` 5%,
  `AccentTintSubtle` 8%, `AccentTintLight` 12%, `AccentTintTonal` 14% (tonal buttons, badges,
  unselected choices), `AccentTintStrong` 24%, `AccentTintEmphasis` 30%. Use
  `TintFaintAlpha`…`TintEmphasisAlpha` to tint another color, such as error, the same way.
  `FloatingTonalContainer` is the strong tint flattened onto `surfaceContainerHigh` for buttons
  that float over content.
- **Alpha scale:** `ContentFaintAlpha` 0.4, `ContentMutedAlpha` 0.5, `ContentSecondaryAlpha` 0.6,
  `ContentHighAlpha` 0.7, `ContentStrongAlpha` 0.8, `ContentNearOpaqueAlpha` 0.9, and
  `DisabledContentAlpha` 0.38 (Material's disabled value). Snap to the nearest step rather than
  adding a one-off alpha.
- **Search bar and chrome:** `getSearchBarBackground(...)`, `getSearchBarTextAndIconColor(...)`,
  `InlineEngineHighlight*`, `InlineEngineDivider`.
- **Wallpaper surfaces:** `ResultCardWallpaperBackground`, `WallpaperText*`, `WallpaperDivider`,
  `WallpaperDarkCardBorder`, `wallpaperAwareMutedSearchForeground(...)`, `FolderWallpaperBackdrop`
  (folder tile scrim over an image background), `FolderTileBorder`.
- **Indicators and trust:** `indicatorBase(lightFill)` (the neutral that grid indicators blend
  the primary color into), `TrustAccent` (open-source and permission reassurance green, tuned per
  surface luminance; also the success check on the auto-backup status line).
- **Settings and dialogs:** `getSettingsCardContainerColor()`, `SettingsDivider`,
  `getDialogContainerColor()`, `DialogBackground`, `DialogText`, `Overlay*`.
- **Drawers and sheets:** `DrawerTileBackground` (`AccentTintSubtle`) fills tiles and fields on a
  `DialogBackground` sheet. `AppBottomSheet` provides it through `LocalSegmentedTileContainerColor`,
  so `SegmentedTile`s inside a drawer pick it up by default; use `segmentedTileContainerColor()` when
  composing your own tile color. Never use `getSettingsCardContainerColor()` inside a drawer.
- **Contact actions:** `ActionPhone`, `ActionSms`, `ActionSignal`, `ActionCustom`, `ActionView`.
- **Widgets:** `Widget*` (RemoteViews, so not theme-aware). Widgets that follow light and dark mode
  give Glance a day and night color, and `WidgetMaterialYou` (`widgets/utils/`) supplies the
  Material You background as a color resource, so the launcher switches them without a redraw.
- **Celebration:** `CelebrationFlame` and `CelebrationFlameCore`, the candle flame on the
  anniversary popup's cake. Fixed amber in every theme, since a flame has one color; the cake itself
  uses `colorScheme` roles.
- **AI aurora:** `AiAuroraOnDark` and `AiAuroraOnLight`, the blue, indigo, lavender, and cyan of the Quick
  Answer loading animation. Fixed in every theme, so the effect reads the same everywhere.
- **Blocking waits:** `BlockingScrim` (black at `ContentHighAlpha`, both themes) and
  `OnBlockingScrim` (white) for the full-screen Refresh Data overlay.

To change the default brand accent, edit `AppAccentLight`/`AppAccentDark` in `Color.kt`.

### Result and Home card colors

Resolve card colors only through `SearchResultCardDefaults` (`searchScreen/shared/SearchResultCard.kt`):
`colors(...)`/`containerColor(...)` for card and segment-tile containers, `border(...)`, and
`dividerColor(...)` for row, section, and Compact Layout dividers. They apply the overlay tint
(`LocalOverlayResultCardColor`, `LocalOverlayDividerColor`), then the wallpaper surface, then the
Material default, so don't re-derive these per component. Content inside a card stays transparent.

### Frosted surfaces (a deliberate Material deviation)

Over a wallpaper or custom image on Android 12+ (not on low-RAM devices), result cards, segment
tiles, permission cards, and the widgets panel cards show a blurred copy of the wallpaper behind
them (`searchScreen/FrostedCardBackdrop.kt`). The search background bakes one small blurred bitmap
when the wallpaper or blur setting changes. `Modifier.frostedCardBackground(shape)` draws the
matching region under the card, and `SearchResultCardDefaults.containerColor` lowers the scrim by
`FrostedResultCardScrimFactor` while frost is active. It strengthens the scrim when needed for
4.5:1 supporting-text contrast over the lightest or darkest possible tinted image. A new Home
or result surface that draws its own container adds the modifier before its background. There
is no frost over the system wallpaper, because Android draws it and the app has no copy.

The search bar and bottom chrome (`insetCardBackdrop` / `insetCardBackground`) are frosted by
default too: they use the result cards' scrim over a blurred wallpaper, and on Android 12+ the results
scrolling beneath them show through blurred. Turning off "Blurred Background" under Appearance >
Search Bar (`LocalSearchChromeBlurEnabled`) makes them solid, flattened onto `surfaceContainer` (black
for AMOLED). Result cards have their own blur setting. While the number pad is up, the chrome fades
to solid (`LocalInsetCardSolidFraction`) so the card and the pad read as one surface.

### Other deliberate deviations

- **Reminder form Save.** The New/Edit Reminder and Custom Info date dialog
  (`settings/remindersSettings/ReminderFormDialog.kt`) confirms with a filled `AppButton` instead of
  a text button, so the main action stands out in a form with several fields. Its All day, Repeat,
  and Play ringtone options are 48dp list rows (`ReminderFormRows.kt`), not segmented tiles, to
  keep the dialog short.
- **App suggestion tabs.** These scrollable Material tabs are transparent over the Home
  background. The selected label uses heavier type in place of a bottom indicator. Labels use
  the Home foreground color, dimmed to `ContentHighAlpha` when unselected. The tabs are 36dp tall, below the 48dp touch target,
  because users mostly switch categories by swiping the pager rather than tapping a tab.
  Three tabs show at a time, each at least a third of the strip wide (a longer title widens its
  tab rather than being cut off), and
  the selected tab is always scrolled to the center; one empty slot pads each end so the first
  and last tabs can reach it.
- **Search-style fields.** The search bar (`SearchBar.kt`), `SettingsManagementSearchBar`, and the
  icon search in `IconPackPickerDrawer` build on Material text fields directly, and the All Apps
  search (`AllAppsSearchRow.kt`) on `BasicTextField`, so they can own their container, shape, and
  focus behavior.
- **Full-window dialogs.** `HomeAddWidgetSheet`, `SpeedBumpOverlay`, and the onboarding
  `PermissionsScreen` use a raw Compose `Dialog` as a full-window host for custom layouts, not as
  a Material dialog, so they don't use `AppDialogSurface`.
- **Full-screen blocking wait.** Refresh Data (`RefreshDataSettings.kt`) has no Material 3
  pattern for "block the app until this finishes", so it covers the whole window with a raw
  full-window `Dialog`: a `BlockingScrim` fading in, and a centered `AppLoadingIndicator` in a
  `primaryContainer` circle with "Refreshing Data" below in `OnBlockingScrim`. Back and taps do nothing; it closes itself when the refresh ends.
- **Filter chips are pills.** `AppFilterChip` uses `AppShapes.full` instead of Material's 8dp chip
  corners, to match the app's pill buttons.
- **Inline editors.** The note editor (`NoteEditor.kt`), the Home quick note
  (`WidgetPanelQuickNote.kt`), the folder title rename (`FolderContentsPopup.kt`), the AI personal
  context and notification summary prompt cards (`SettingsInlineTextCard.kt`), and the notification reply box
  (`AppNotificationActionsFooter.kt`) use `BasicTextField`. The text is edited in place on its own
  surface, so a form field's container and label would be wrong.
- **Ripple-free taps.** The theme palette drawer and the theme tiles in Appearance apply the choice
  live and show the selection, so they skip the ripple. The long-press easter eggs (version
  footer, contact number copy) have no tap action to give feedback for. In the overlay, tapping the
  scrim dismisses it (the exit animation is the feedback) and a vertical swipe on it runs the swipe
  up or down action (`overlayScrimGestures`). Each card swallows taps on its empty space so they
  don't reach the scrim.
- **Split overlay cards.** The overlay floats its search bar and results as separate cards over the
  app behind it, with its own surface tones instead of the theme gradient. See
  [Overlay surfaces](#overlay-surfaces).
- **Background picker bento.** Appearance > Background (`BackgroundSourceTile.kt`) lays out the
  sources as a bento grid instead of equal tiles: the wallpaper preview is the large tile, Custom
  sits above a short Theme bar, and Custom takes the large slot when there is no wallpaper source.
  Each label sits below its tile, and the selection check is centered on the preview.
- **Contact row actions.** A tap opens the current contact action and a long press opens its
  action chooser. The two icon buttons use `combinedClickable` with a 48dp target and label
  because `AppIconButton` uses long press for its tooltip.
- **PDF paper.** `FilePreviewDialog` draws PDF pages on `Color.White` in every theme. Pages render
  with a transparent background, and the white is the page itself, not an app surface.
- **Icon shadows.** App icons and search engine icons over a light wallpaper cast a shadow at a
  Material elevation level. A tonal surface can't separate a bare icon from an arbitrary wallpaper.
- **All Apps alphabet index.** Material 3 has no fast-scroller pattern. With the name sort, the All
  Apps drawer shows a `#`, A–Z column (`AllAppsAlphabetIndex`) in the drawer's end padding instead
  of a scrollbar, with no container behind it. It fades in while the grid scrolls and out 3 seconds
  after the last scroll or touch. Its touch strip stays active while hidden, so a vertical swipe
  along the edge starts scrubbing at once; taps there do nothing until it shows. The first visible app's letter is `primary` and bold; the rest
  use `onSurface` at `ContentMutedAlpha`. A tap or drag on a letter scrolls to it. While the index
  is touched, a 64dp `primaryContainer` teardrop bubble beside the finger shows the letter in
  `displaySmall`, pointing at it, with a level-3 shadow. Letter rows are shorter than 48dp, which a
  dense index needs; dragging along the column covers the gap. Other sorts and search results keep
  `LazyGridVerticalScrollbar`.
- **Folder shape.** Folder tiles take the shape of the app icons beside them
  (`rememberAppIconContainerShape`): the user's corner radius when Circular App Icons is on, a circle
  for themed icons, otherwise the device's icon shape.
- **Voice Assistant.** Material 3 has no voice assistant pattern. `VoiceAssistantLayer`
  (`search/voiceAssistant/`) covers the search surface with an opaque `surface` (black for AMOLED)
  tinted by `AiAurora`, in every background and layout mode. The spoken text is the heading at the
  top (`headlineSmall`, no container, lined up with the card text), with the matches (normal
  segmented result rows) or the answer card below it and the blob at the bottom, above the close
  button, and the search underneath is held and not drawn. The blob (`VoiceBlob`) is one AGSL square
  on Android 13+ and layered gradient paths below. Its movement is integrated per frame from the
  microphone level, not a spring, is read only while drawing, stops when it rests, and holds a still
  pose when system animations are off. The search bar shows its button only while TinyASR is on.
  Tools, extensions, and answers use the search screen's own cards. A call first shows the contact's photo in
  a `CircularWavyProgressIndicator` that runs out over 3 seconds (longer when accessibility settings ask for
  it), with "Calling …", the number or the kind of app call, and a tonal Cancel button; other actions run at once and
  leave a confirmation card (icon, `titleMedium`, `bodyMedium`). Something that can't be done, such as calling
  a contact who isn't on WhatsApp, says so on the same card with an `onSurfaceVariant` info icon
  (`VoiceAssistantCards.kt`).
- **All Apps page.** A left or right swipe set to All Apps opens it as a full screen (`AllAppsPage`)
  that follows the finger beside Home, like the Widgets panel and Settings; the opposite swipe or back
  returns. The Apps row in Search Results settings opens the same page with a back arrow. Every other
  trigger opens the drawer. The page uses the settings background and `AppTopAppBar`. Because that
  background is a gradient, the list fades out behind the uninstall toolbar with a mask
  (`fadeOutBottom`) instead of a fade to the sheet color.
- **All Apps folders.** Material 3 has no launcher folder pattern. The All Apps drawer groups apps the
  way the Pinned tab does, with the same shared pieces (`FolderMergeState`, `FolderGridItem`,
  `AppFolderPopup`): hold an app and rest it on another to make a folder. The drawer's folders are its own
  (`AllAppsFoldersState`) and don't affect Home. They show only under the name and
  category sorts, before the sorted apps in either direction; other sorts, searching, and selecting apps to
  uninstall list every app individually. The drawer always opens sorted by name.
- **All Apps category sort.** The Category order groups apps by their Android app category
  (`AppCategory.kt`) under `titleSmall` `Accent` headings (`AppCategorySections.kt`), with no background
  behind the apps. Tapping a heading collapses the category into a rounded `DrawerTileBackground` card
  (`largeIncreased` corners) holding only the heading. The motion follows Home's collapsible sections
  (`AppMotion.containerTransform`, `AppCategorySectionLayout`), except that the card stays on the heading
  and shows only while the apps are hidden, never behind them. The collapsed set lives in memory only.
  Searching shows every match and hides the chevrons. Each app stays its own grid item, for drag and drop.
  The user's folders stay on top. Categories go by name, and apps by name within each; Other, for apps
  that declare no category, is last in both directions.
- **Loading.** Every indeterminate wait uses `AppLoadingIndicator`, Material 3 Expressive's
  `LoadingIndicator`, which is still experimental in material3 1.5 (the wrapper holds the opt-in).
  Quick Answer is the exception: blurred words in soft color drift in and out of focus across the card
  (`AnswerAurora.kt`, `AnswerSoftFocus.kt`), then fade as the real answer sharpens in their place. Ask
  follow up enters when the text reveal begins. Material 3 has no pattern for this transition. The words
  use an AGSL shader on Android 13+, are drawn sharp below that, and hold still when system animations
  are off. The answer's blur needs Android 12; older versions only fade it in. The other information
  cards (multi-model answers, weather, dictionary, currency, world clock) pair `AppLoadingIndicator`
  with shimmering placeholder lines in `InformationCardLoadingAnimation`. Determinate progress bars keep
  `LinearProgressIndicator` / `LinearWavyProgressIndicator`.
- **Segmented tiles.** `SegmentedTile` stays a custom container rather than Material's
  `SegmentedListItem`: tiles hold free-form content, frosted backdrops, and caller-animated shapes
  that the slot-based list item can't take. It follows the same segmented-list spec.
- **Small badges.** Edit/remove badges on wallpaper thumbnails (20dp) and the notification history
  chevron are smaller than 48dp. They are clickable with a button role, and Compose extends their
  hit area to the 48dp minimum touch target where space allows.

### Overlay surfaces

The overlay (`OverlaySplitLayout`, `OverlayCardSurfaces.kt`) always uses the theme: wallpaper and
custom image backgrounds are for Home only, so Appearance's Background card is disabled in overlay
mode.

**Layout**

- The search bar and the results card float at the same width with the same gap between them. The
  results card wraps its content up to the space left, and is left out while Home has nothing to show.
- With compact engines and the bar at the top, the engine strip floats as a pill at the cards' width.
  Its corners ease to the bottom search bar card's fixed radius
  (`SearchBarStyle.DEFAULT_CORNER_RADIUS_DP`) when quick-action pills or a tool action show below the
  engines, and a second engine row keeps the one-row pill's corners.
- With inline engines and the bar at the top, a tool action (Get weather, Ask follow up, …), the
  quick-action pills (Number Keyboard, Call, …), and Open Keyboard are each an overlay card of their
  own (`Modifier.overlayCard`), straight on the dimmed backdrop. Only an engine alias card or the AI
  follow-up input puts a square-cornered, full-width band behind the bottom chrome.
- A bottom search bar floats as its own card. It shares that card (`InsetSearchCard`) with the compact
  engine row, a tool action (Ask follow up, …), or the quick-action pills (Number Keyboard, Call, …)
  when any of them show. The regular search screen shares the card for the engine row and tool
  action too.
- While the number pad is up, a bottom search bar always takes that card, which goes full bleed,
  opaque, and without its outline to dock onto the pad.
- Open Keyboard looks like a tool action (`ToolActionButton`) at the cards' width, with either engine
  style. Only when that full-width band shows does it sit inside it, in the row tone.

**Color**

- `OverlaySurfaceTones` (`LocalOverlaySurfaceTones`) holds two Material 3 surface levels, because a
  gradient behind rows left too little separation between card and row. The card tone fills the cards,
  search bar, and engine strip. The row tone, one step lighter in dark mode and near white in light
  mode, fills the result rows.
- Both are neutrals tinted by the theme accent (none for Mono, scaled by theme intensity). Material You
  uses `surfaceContainer` with `surfaceContainerHighest`/`surfaceContainerLowest`, and AMOLED uses black
  with the AMOLED card color.
- Every surface is see-through by the same amount, Appearance > Theme > Overlay Transparency (5% by
  default, shown only in overlay mode). AMOLED stays opaque and hides the slider. Where nothing
  can blur behind the overlay (`rememberMaxOverlayTransparency()`), it is capped at 50%, in the overlay
  and on the sliders, without changing the saved value.
- Paint `cardFill` on cards, `rowFill` on surfaces on a card, and `fill(tone)` on anything else straight
  on the backdrop. `rowFill` is the lightest tint that turns the card tone into the row tone, because a
  see-through row tone would stack with the card into a nearly solid fill. `card` and `row` are opaque:
  use them for contrast checks and for surfaces that must be solid, such as the number pad.

**Finish**

- `Modifier.overlayCard` paints a card's fill, outline, and shadow, so they follow the results card's
  size animation frame by frame. The pinned glance bubble uses `overlayCardFinish`.
- Each card has an outline in light and dark mode: 1dp of the accent at `TintStrongAlpha` by default.
  The user sets its color and width (0 to 4dp, 0 for none). `LocalOverlayCardBorders` carries the search
  bar's border (`chrome`: the search bar, engine pill, and shared bottom card) and the result cards'
  border (`results`: the results card and pinned glance bubble).
- Light mode adds a soft, wide black shadow. The search bar drops its accent glow and tinted shadow.
- The app behind is blurred (Android 12+) and dimmed, more heavily where blur is off. Android's window
  blur is used first, then Samsung's own (`SamsungWindowBlur`), since One UI keeps Android's off. The
  pinned glance bubble has neither blur nor dim.
- Appearance hides the search bar's and result cards' transparency and blur options in overlay mode.
  The result cards' border options show only there.

## Layout modes

Overlay, bottom search bar, One-Handed Mode, engine style, and Compact Layout are separate settings
that combine freely. `SearchLayoutSpec` (`searchScreen/SearchLayoutSpec.kt`) resolves them into named
decisions such as `barAtBottom` and `resultsAnchoredToBottom`. Read those in UI code instead of
combining the settings, and add a new property (with a `SearchLayoutSpecTest` case) for a new decision.
Before changing the bar, the area above the keyboard, or result placement, read
`searchScreen/layout-modes.md`.

## Tokens (`DesignTokens.kt`)

- **Spacing (4dp grid):** `SpacingXSmall` 4, `SpacingSmall` 8, `SpacingMedium` 12,
  `SpacingLarge` 16, `SpacingXLarge` 20, `SpacingXXLarge` 24, `Spacing28`, `SpacingHuge` 32,
  `Spacing40`, `Spacing48`.
- **Semantic spacing:** `ScreenHorizontalPadding` 16 (side inset of cards on the search page
  and every Settings page, so they share one width), `ContentHorizontalPadding` 20 (sheets,
  drawers, and other content), `Header*`, `Section*Padding`,
  `Card*Padding`, `ItemRowSpacing`, `TextColumnSpacing`, `Chip*`, `Onboarding*`, and the helpers
  `cardItemTopPadding(isFirstItem)` / `cardItemBottomPadding(isLastItem)`.
- **Corner scale (Material 3 shape scale):** `CornerNone` 0, `CornerExtraSmall` 4, `CornerSmall`
  8, `CornerMedium` 12, `CornerLarge` 16, `CornerLargeIncreased` 20, `CornerExtraLarge` 28. Role
  corners: `CornerIconTile` 10, `CornerIconFrame` 14, `CornerEngineHighlight`
  18, `CornerInlineInput` 24. Every other corner token and `AppShapes` derive from these. Use them
  through `AppShapes`.
- **Press morphs and connected groups:** `ButtonPressedCornerSmall` 8, `ButtonPressedCornerMedium`
  16, `SegmentPressedInnerCorner` 16, `ConnectedGroupGap` 2, `ConnectedGroupInnerCorner` 8 (both
  match Material's connected button group tokens; the groups themselves read
  `ButtonGroupDefaults`).
- **Buttons:** `ButtonHeightExtraSmall` 32, `ButtonHeightSmall` 40, `FloatingActionHeight` 56,
  `TonalSettingsButtonHeight` 48, `ButtonIconSizeExtraSmall` 16, `ButtonIconSizeSmall` 18. Callers
  pick an `AppButtonSize` instead of reading these.
- **Segmented lists:** `SegmentedListOuterCorner` 28, `SegmentedListInnerCorner` 4,
  `SegmentedListGap` 2, `SegmentedListTile*Padding`.
- **Action menus:** `ItemMenuMaxWidth` 640, `ItemMenuRowHeight` 56.
- **Sizes:** `IconSizeSmall` 20, `IconSize` 24, `LargeIconSize` 28, `IconSizeXLarge` 52,
  `ListItemMinHeight` 56 (one-line list row), `AppIconSize` 64, `BorderWidth` 1, `DividerThickness` 0.5,
  `EditBadgeIconSize` 12 (pencil in an edit badge), `InlineProgressSize` 24 (a small loading
  indicator standing in for an icon or icon button).
- **At a Glance rows:** `GlanceRowMinHeight` 52, `GlanceRowHorizontalPadding` 7. The inset is off
  the 4dp grid; every glance row shares it so they line up. `ResultIconStartInset` gives the 24dp
  leading glyph in notes, reminders, calendar, and bookmark rows the same inset.
- **Elevation (Material levels):** `ElevationLevel0` 0, `ElevationLevel2` 3, `ElevationLevel3` 6,
  `ElevationLevel4` 8, `ElevationLevel5` 12. Prefer tonal surface roles over shadows.
- **Other:** `DragAlpha`, `SearchField*`, `WidgetPanelCornerRadius`.

## Shapes (`AppShapes.kt`, `AppPolygons.kt`)

`AppShapes` is the only source of shapes:

- **Scale:** `none`, `extraSmall`, `small`, `medium`, `large`, `largeIncreased`, `extraLarge`,
  `full`, and `material` (the `Shapes` passed to `MaterialTheme`, so stock components use the same
  scale).
- **Roles:** `card`, `drawerSheet` (rounded top corners only), `resultCard`, `widgetPanelCard`, `segmentGroup`, `iconTile`, `iconFrame`,
  `faviconScaled` (corner is 20% of the icon, for every favicon),
  `engineHighlight`, `inlineInput`, `field`. Use `full` rather than `CircleShape`.
- **User card style:** Appearance → Home and Result Cards sets the outer corner radius, background
  transparency and wallpaper blur of result and home cards (`ResultCardStyle`, provided as
  `LocalResultCardStyle`), or the corner radius and outline in overlay mode.
  `SearchResultCardDefaults.shape`, `SearchResultCardDefaults.containerColor`, and `ResultSegment`
  apply it; read those (or `resultCardOuterCorner()`) instead of `resultCard` or
  `SegmentedListOuterCorner` for anything drawn as a result card. Hosted widgets and the Quick Note
  card follow the same radius through `widgetCardShape()`, on Home and in the widgets panel.
  `frostedCardBackground` skips the blur when it is off; search chrome passes
  `followCardBlurSetting = false` because its own Blurred Background setting controls it.
- **Builders:** `corners(...)`, `segment(...)`, `connected(...)`, `stacked(...)`.
- **Press morphs:** buttons and icon buttons use Material's own morph (`ButtonDefaults.shapes`,
  `IconButtonDefaults.shapes`) inside their wrappers. Surfaces Material doesn't cover use
  `pressMorphShape`, `pressMorphButtonShape`, `floatingActionShape` (FABs have no `shapes` API), and
  `pressMorphSegmentShape`. Connected button groups use Material's `ButtonGroupDefaults` connected
  shapes.
- **Animated segments:** `animatedSegmentShape(index, count)` morphs a tile's outer corners when it
  becomes or stops being the first or last tile, without a press morph. Home result rows reach it
  through `ResultSegment(cornerIndex, cornerCount)` (At a Glance), so a dismissed row's neighbors
  round while it collapses instead of snapping afterward.
- **Expressive polygons:** `AppPolygons` points at Material's `MaterialShapes` (`cookie4`,
  `cookie6`, `cookie9`, `cookie12`), plus `PolygonShape`. `AppShapes.cookie9`/`cookie4` use them.
  The floating voice typing icon morphs and turns through all four while it listens
  (`FloatingButtonShape`).

## Motion (`AppMotion.kt`)

The theme (`MaterialExpressiveTheme` in `Theme.kt`) runs stock components on
`MotionScheme.expressive()`. App-owned springs mirror that scheme: `fastSpatial()` (small shape
changes), `defaultSpatial()` (moves, rotations), `containerTransform()` (a card growing into a larger one), `settle()` (no-bounce settle such as page snaps),
`dragFeedback()` (grid drag and merge), and
`placement(visibilityThreshold)` (items settling into a new grid slot), and `playfulBounce()`
(celebrations only, such as the anniversary cake landing). Durations follow the
Material 3 duration scale: `DurationMicro` 50, `DurationQuick` 100 (short2), `DurationExit` 150
(short3, exits and fades out), `DurationShort` 200, `DurationStandard` 250 (medium1),
`DurationMedium` 300, `DurationLarge` 400 (medium4, large enter transitions), `DurationGlowFade`
500, `DurationExtraLong` 700 (long2). Point file-local duration constants at
these rather than raw numbers; snap to the nearest step. Looping animation periods (the AI loading
morph and shimmer) are not transition durations and stay local.

Tweens use the Material 3 easing curves: `EmphasizedEasing` for moves, resizes, and crossfades that
stay on screen, `EmphasizedDecelerateEasing` for enters, and `EmphasizedAccelerateEasing` for exits. `SmoothInOutEasing` is an even ease in and out for a glide that must read as one smooth motion
(the anniversary popup growing to show its button).

## Typography (`Type.kt`)

`quickSearchTypography(useSystemFont)` returns the app `Typography`. Use the Material 3 type scale
(`MaterialTheme.typography.*`) rather than ad hoc `TextStyle`s. The font depends on the flavor
(`DistributionTypography.kt`): `app/src/standard/` (shared by `googlePlay`, `github`, and `personal`) bundles Google Sans and `fdroid` uses the system font.

Common roles, following the Material 3 list and dialog specs:

- **List rows** (every search result row, Home pinned item, and At a Glance row): `bodyLarge`
  headline and `bodyMedium` supporting text, in both layouts. Glances that feature a value (an OTP
  code, workout stats) keep their larger display style.
- **Section headers:** sentence-case `titleSmall` (Home), or accent `titleSmall` as an
  accessibility heading (`SegmentedGroup`).
- **Dialogs:** `headlineSmall` title, `bodyMedium` `onSurfaceVariant` text.
- **Drawers:** `titleLarge` header. **Buttons and actions:** `labelLarge`.

## Icons (`shared/ui/icons/MaterialSymbols.kt`)

UI icons are Material Symbols Rounded (weight 400, grade 0, 24dp), filled by default; a name
ending in `Outlined` is the unfilled variant. In Material 3, a filled icon signals a selected
state, so use outlined icons for unselected actions such as card footer actions. Use
`MaterialSymbols.<Name>` wherever an `ImageVector` is expected, and don't add `material-icons-*`
back. Directional icons (arrows, send, label, missed call) set `autoMirror`. To add an icon, copy
its path data from [fonts.google.com/icons](https://fonts.google.com/icons) with the same style
settings and add a property in sorted order.

Exception: the search bar's idle leading icon is the app logo (`R.drawable.ic_quick_search_logo`), not
the search symbol, tinted with `getSearchBarSecondaryIconTint(...)` like the bar's other icons. The
Appearance preview, the onboarding bar, and the search widget (in its own text and icon color) use it
too. Other search fields keep `MaterialSymbols.Search`.

## Shared components

| Component | Material 3 pattern | Use for |
|---|---|---|
| `AppButton`, `AppTonalButton`, `AppOutlinedButton`, `AppTextButton`, `TonalButton` (`AppButtons.kt`) | Buttons | Every button. Pick a `tone` (`AppButtonTone.Accent` default, `Secondary` inside result cards, `Error` for destructive, `Neutral` for de-emphasized, `Custom(color)` over wallpaper), a `size` (`AppButtonSize.ExtraSmall` 32dp, `Small` 40dp default, `Medium` 56dp), and an optional `icon`. The wrappers own shape (a pill that squares on press, via Material's `ButtonDefaults.shapes`; `AppTonalButton` takes `shapes` for a split-button half), colors, and padding. `TonalButton` is the 48dp tonal action inside a tile (Reset, Edit, Delete) |
| `StackedTonalButton` (`AppButtons.kt`) | Tonal button (icon above label) | Three or more equal-width actions in one row, where an icon beside the label leaves no room for longer languages: 56dp, `AppShapes.large` corners squaring on press, and a one-line `labelLarge` label that shrinks to fit. Used by Place Finder's Call, Directions, and Website. With two actions, use `TonalButton` |
| `ConnectedButtonRow` (`ConnectedButtonGroup.kt`) | Connected button group (Material `FilledTonalButton` + `ButtonGroupDefaults` shapes) | A row of related actions (not a choice). Declare buttons with `button(onClick, width, weight) { … }`; the row works out first and last, so conditional buttons need no position flags |
| `ConnectedChoiceGroup`, `ChoiceOption`, `ChoiceTile` (`ConnectedChoiceGroup.kt`) | Connected button group (single select), Material `ToggleButton` | Single choices in settings and app-setting results. The selected option fills with `Accent` and morphs fully round. Labels use the Material type scale. Options stack vertically when they cannot fit side by side. `ChoiceTile` is a segmented tile with a `titleMedium` heading over a full-width group |
| `SegmentedGroup`, `SegmentedTile`, `SegmentedTileRow`, `SegmentedToggleTile`, `SegmentedTileContent`, `AppSwitch`, `TonalIconBadge`, `TonalIconBadgeContainer` (`SegmentedList.kt`) | Segmented list | The default layout for settings pages, dialogs that list items, widget config screens, onboarding, and drawers. Each row is its own tile, with 28dp outer corners, 4dp inner corners, and 2dp gaps; inner corners round to 16dp while pressed. Rows lead with a 40dp `TonalIconBadge`. Inside a tile, `LocalSegmentedItemModifier` and `LocalInSegmentedTile` adjust nested rows |
| `AnimatedSegmentedTiles`, `SettingsRevealVisibility` (`AnimatedSegmentedTiles.kt`) | Segmented list | Tiles or groups that show only while another setting allows them. Declare every tile with `tile(visible = …)` or `item(visible = …) { index, count -> … }` instead of leaving it out; the list works out positions, a tile expands and fades in or shrinks out on the default spatial spring, and neighbors morph their outer corners (`pressMorphSegmentShape`). `SettingsRevealVisibility` does the same for a whole group or a nested option inside a tile. Put the gap above a revealed group inside it, not in the parent's `spacedBy`, so it doesn't jump |
| `ExpandableSegmentedGroup` | Expandable list | A `SegmentedGroup` that collapses to its title row (optional leading `TonalIconBadge` `icon` and a two-line `description` listing a few of its settings, ending in "etc.", both shown only while collapsed; `titleMedium` heading; chevron in a 32dp tonal circle that turns on the spatial spring). The header is always its own tile, so every expanded card has the list gap under its title; `firstTileContent` becomes the next tile. With `enabled = false` the header shows at `DisabledContentAlpha` and a tap calls `onDisabledClick` (show why with `AppMessages`) instead of expanding |
| `ExpandableCardStack` | Connected list (Expressive) | A run of `ExpandableSegmentedGroup` cards, each added with `card(expanded)`. Collapsed neighbours join as one list (`SegmentedListGap`, small inner corners); an expanded card detaches with outer corners and `SpacingLarge` around it, on the default spatial spring. Use it for any page of two or more adjacent collapsible cards. Appearance keeps one card open at a time and passes its scroll state as `scrollOpenedCardToTopIn`, so each opened card glides to the top of the page (with empty space under the last cards while one is open, so they can reach it); other pages let several stay open |
| `PermissionsPageContent` (`shared/permissions/`) | Segmented list | The shared trust card (checklist with a footer: Privacy Policy opens in the app with a chevron, View Code opens the browser) and icon-free permission tiles for onboarding and Settings. Each page shows its applicable rows. |
| `SettingsToggleRow`, `SettingsNavigationToggleRow`, `SettingsSegmentNavigationRow`, `SettingsIconBadge`, `BooleanSettingTile`, `SettingsNestedCheckbox`, `SettingsToggleWithCheckbox`, `SettingsRemoveButton` (`settings/shared/`) | List items | Settings toggle, navigation, and sub-option rows. `BooleanSettingTile` binds a registered boolean preference to the same command that searchable Settings uses. `SettingsToggleWithCheckbox` is a toggle row with one nested checkbox that shows only while the toggle is on; use it instead of combining the two by hand. Several `SettingsNestedCheckbox` rows stack into one connected group with `shape = AppShapes.segment(index, count, outer = CornerLarge)` and a `SegmentedListGap` between them (App Suggestions tabs) |
| `ExternalLinkCookie` (`settings/shared/`) | Tonal icon | Decorative external link icon on a `cookie4` shape, for a developer or credit row that opens the browser. The row handles the tap |
| `ToolToggleRows`, `ToolToggleRow` (`settings/shared/`) | Segmented list | A group of tools or features, each with a switch, an optional detail page, and an optional alias, built from `ToolToggleCardModel`s |
| `ModelFeatureSettingsCard` (`settings/shared/`) | Segmented list | AI model choice with its thinking and web search switches, shared by every feature that picks a model. Pass `decisionModel` to add the decision model row (AI provider settings only) |
| `BetaTagChip` (`settings/shared/`) | — | Small `tertiaryContainer` pill after a setting's title, "Beta" or a custom tag. `SettingsNavigationToggleRow` shows it with `isBeta` or `tagLabel` |
| `SettingsManagementSearchBar` (`settings/shared/`) | Search | The search field on settings pages that manage a long list |
| `SettingsScreenBackground`, `ProvideSettingsColors`, `Modifier.settingsContentWidth()`, `Modifier.settingsScrollClip(...)` (`settings/shared/`) | — | Page scaffolding for settings: the themed background with its card colors (or the colors alone), the narrower content column on tablets, and a scroll viewport whose edges round only as cards scroll under them |
| `AppTopAppBar` | Top app bar (small) | Full-screen page headers (Settings and its detail pages, widget config screens): back button, `titleLarge` heading, and `actions`. `navigationIcon` and `navigationContentDescription` swap the back arrow (a close icon for config screens that cancel); `windowInsets` is zero by default, and screens that draw under the status bar pass `TopAppBarDefaults.windowInsets`. The container is transparent over the page background, and there is no on-scroll fill because the page clips its scrolling content below the bar. `titleContent` replaces the title text. Tools & Extensions uses it to put its primary tabs beside the back button, a deliberate deviation from Material 3 (tabs below the bar) because the tab labels already name the page |
| `AppIconButton`, `AppIconButtonStyle` | Icon button (standard, filled, tonal) with plain tooltip | Every icon-only action. `style` picks `Standard` (default), `Filled`, or `Tonal`; `colors` overrides the style's colors. `tooltip` is shown on long-press or hover. Buttons round-to-square on press (`IconButtonDefaults.shapes`). `modifier` goes on the button; parent-data modifiers (`align`, `weight`) go in `anchorModifier`, because the tooltip anchor wraps the button |
| `AppPlainTooltip` | Plain tooltip | Custom icon-only actions that need to own their click or long press. Pass `preserveLongPress = true` when the gesture already runs an action. The tooltip appears on hover and the action keeps its accessible name. |
| `AppAlertDialog` | Dialog | Alerts and confirmations on `surfaceContainerHigh`. Pass `confirmLabel`/`onConfirm` and an optional `dismissLabel`; set `destructive = true` for an error-tinted confirm |
| `AppDialogSurface` | Dialog (custom content) | Custom centered content (File Preview, Pinned Notification Items). The feature owns sizing and actions. Opens with its own fade and scale from 0.9 instead of the platform window animation (`rememberPopupWindowEnterProgress`) |
| `AppBottomSheet` | Modal bottom sheet | Bottom sheets with 28dp top corners. `scrimColor = Color.Transparent` keeps the screen behind undimmed for live previews |
| `AppPickerDrawer`, `AppPickerDrawerRow`, `AppPickerDrawerSearch` | Bottom sheet with list | Pick one item from a list, with an optional search field, header, and footer. With a search field, the drawer stays still while the keyboard opens over it (the list shortens only once the keyboard has settled, unless a footer has to ride up with it), and the focused field shows a stronger tint and the cursor without an outline. A search hint too long for the field scrolls as a marquee. Prefer it over a dialog with a radio list. For picking several, pass `checked` to each `AppPickerDrawerRow` (a checkbox row) and confirm with a filled button in the footer, as the multi-model Quick Answer picker does. The search bar section picker uses it with a scrollable grid |
| `AppDrawerHeader` | Sheet header | `titleLarge` drawer header with optional leading content, optional trailing icon-button actions (`AppPickerDrawer`'s `titleActions`, such as the All Apps sort toggle), and a 48dp close button |
| `AppBottomPopup` | Bottom sheet (floating) | Bottom-anchored floating popup with the drawer header, 28dp corners, and a 640dp max width. Opens by sliding up from the bottom (`rememberPopupWindowEnterProgress`) instead of the platform window animation, so it doesn't jump while the host's keyboard closes. With the host's keyboard open, the slide waits (at most 350ms) until that keyboard is mostly closed, so it doesn't cover the popup. `animateSizeChanges` animates height changes with the bottom anchored. `belowCardContent` pins actions below the scrolling content so they never scroll away; `showContentScrollbar` shows a scrollbar near the popup's edge while the content overflows (a primary-tinted 3dp thumb on a 1dp hairline rail). `backgroundContent` draws a decoration behind the whole popup (pair it with a transparent `contentCardColor`); `dismissible = false` turns off tap outside, swipe down and back, so only the popup's own action closes it (reserved for the one-time celebration popups, anniversary and New Year) |
| `ItemMenuPopup` | Menu (expressive) | Long-press action menus: tonal quick-action tiles, segmented option rows, and pill buttons on `surfaceContainerHighest`. Contact action popups reuse its tiles, and the file conversion and reduce size popup its tiles (with an optional quieter `detail` line) and buttons. Reflow options so gaps fall only at the end of the last row |
| `AppDropdownMenu`, `AppDropdownMenuItem`, `AppSelectableDropdownMenuItem`, `AppCheckboxDropdownMenuItem`, `AppDropdownMenuDivider`, `AppOverflowMenu` | Expressive vertical menu | All anchored menus use Material 3’s `DropdownMenuPopup` and `DropdownMenuGroup` with rounded surfaces and scrollable, inset rows. Deviation: the surface is `surfaceContainerHighest` in dark mode and `surfaceContainerLowest` (white) in light mode, with a level-3 shadow (`AppDropdownMenuDefaults.containerColor`), not Material's `surfaceContainerLow`, which blends into the drawers and sheets menus open over. Light mode avoids the highest container because the light scheme keeps Material's baseline lavender-grey containers, which clash with the accent pill. Single-choice rows (sort) are transparent until selected, then a `secondaryContainer` pill (matching the tonal sort button) with a trailing check. On/off options (the In-App Browser's Desktop mode) use a trailing Material checkbox with checkbox semantics; `leadingCheckbox` puts it in the icon's place instead (All Apps' Private Space Apps). Destructive actions use the error role and retain their confirmation flow. |
| `AppSortControls` (`AppSortControls.kt`) | Split button + menu | Full-width row: a split button whose "Sort by" half stretches across the free space and opens the criteria menu (as wide as the split button) and whose trailing half toggles the direction (`connectedButtonShapes`), followed by optional `trailingActions` sized with `SortRowIconButtonSize` and colored with `sortRowIconButtonColors()`, since `secondaryContainer` can match the sheet (All Apps adds the uninstall-selection toggle). Used by Manage Apps and the All Apps drawer. |
| `AppUndoSnackbarHost`, `AppUndoSnackbarPopup`, `rememberUndoSnackbarController()` | Snackbar | Undo after a removal. Put the host in a screen's root overlay; settings pages without one use the popup. It lifts above `Modifier.undoSnackbarAvoidArea()` so it never covers the bottom search bar. `showMessage` shows a message with no action |
| `AppMessages`, `AppMessageSnackbarHost` (`AppMessages.kt`) | Snackbar | Brief feedback in place of a `Toast`. `AppMessages.show(context, text or @StringRes, long)` works from any thread and goes to the highest-priority host registered by a resumed screen, falling back to a `Toast` when none is. An optional `AppMessages.Action` adds a button to the snackbar; a `Toast` can't show it, so offer that action elsewhere too. The search route and overlay register their undo snackbar with `AppMessages.HostEffect(controller, ScreenHostPriority)`; navigation's root and `WidgetConfigScaffold` (with `inScaffold = true`) hold an `AppMessageSnackbarHost` at fallback priority |
| `AppDatePickerDialog` | Date picker dialog | Picking a date. Wraps Material's `DatePickerDialog` and `DatePicker` with `AppTextButton` confirm and cancel actions. Create its state with `rememberAppDatePickerState`, so weeks start on the phone's first day |
| `AppInputChip` | Input chip | A removable entry the user added (excluded file extensions): pill shape, trailing close icon, and a `SettingsDivider` outline |
| `AliasPill` (`settings/shared/`) | Input chip | A tonal alias chip. The label opens the editor and the trailing close button clears the alias. Both actions keep independent 48dp touch targets. `fillWidth` lines pills up in a grid. |
| `AppOutlinedTextField`, `AppOutlinedSecureTextField` (passwords, always fully hidden), `dialogTextFieldColors()`, `CardTextField`, `cardTextFieldColors()` | Text fields | Every form input: outlined fields in dialogs, sheets, and settings forms (`String`, `TextFieldValue`, and `TextFieldState` overloads take an optional label, placeholder, supporting text, icons, keyboard options, and a `shape`, `AppShapes.extraSmall` by default for strings; filter input with an `InputTransformation` such as `maxLengthTrim` and style it with an `OutputTransformation`, both on the `TextFieldState` overload, rather than a `VisualTransformation`); transparent fields with a visible focus indicator stacked as rows on a settings surface. Don't call Material `TextField` or `OutlinedTextField` directly; search-style fields are the exception below |
| `AppLoadingIndicator` | Loading indicator (expressive) | Every indeterminate wait: Material's morphing `LoadingIndicator` in `Accent`, 48dp by default, `InlineProgressSize` inline. Don't use `CircularProgressIndicator` |
| `AppFloatingActionButton`, `AppExtendedFloatingActionButton`, `AppFabTone` (`AppFloatingActionButton.kt`) | FAB, extended FAB | 56dp page-bottom actions with a 24dp icon, fully round and squaring on press. `AppFabTone.Primary` (`Accent`) for the main action, `Tonal` (`FloatingTonalContainer`) for a secondary one, `Error` for destructive. The extended FAB takes a label and an `enabled` flag (fades to `DisabledContentAlpha`); the caller sets its width. Don't call Material FABs directly |
| `AppFloatingToolbar` (`AppFloatingActionButton.kt`) | Floating toolbar (expressive) | A fully round `surfaceContainerHighest` pill with a level-3 shadow that groups a few floating actions in one place, such as All Apps' Uninstall (an `Error` `AppButton` at `AppButtonSize.Medium`) and Cancel (a 56dp standard `AppIconButton`). The pill resizes as actions appear or leave. An optional `border` separates it from busy content beneath, `shadowElevation` can drop the shadow when the pill is docked rather than floating, and `drawBehindContent` draws inside the pill's shape under its actions (both used by the In-App Browser's address bar) |
| `AppFilterChip`, `AppFilterChipStyle` (`AppFilterChip.kt`) | Filter chip | Filter and multi-select chips. Selected fills with `Accent`; `Outlined` (default) has a `SettingsDivider` outline, `Tonal` uses `AccentTintTonal` for chips on a tonal surface. `showSelectedCheck` adds the multi-select check. `icon` makes a 40dp `AppShapes.medium` option box whose icon swaps to the check while selected, with icon and label centered, for equal-width chips (`Modifier.weight(1f)`) that fill a row, such as Search Bar Buttons. Over a wallpaper, pass the wallpaper-aware label and border colors |
| `PickerFieldButton` | Text field (read-only) | Outlined field that opens a date, time, or repeat picker. The value stays on one line; pass a smaller `contentPadding` when two share a row |
| `AppSlider`, `SliderWithValue` | Slider | `AppSlider` is the app's slider, built on Material's `SliderState` overload. The caller owns the value and saves it from `onValueChange`, and colors default to `AppColors.sliderColors()` so the inactive track stays visible in Monochrome. Don't call Material `Slider` directly. `SliderWithValue` puts a value beside or above a slider, with an optional leading label for endpoint scales; the caller owns range, ticks, and saving |
| `SliderSetting`, `TransparencySliderSetting` (`SearchBarStyleCard.kt`) | Slider | A titled slider with its value at the end, as used in Appearance. The transparency version snaps to its steps, shows a percentage, and saves when the drag ends |
| `WidgetColorPickerDialog` (`widgets/widgetConfigScreen/`) | Dialog | The app's custom color picker, for widgets, accents, borders, and folders: a color area, a hue track, and a hex field |
| `TipBanner` | Card | Dismissible tips with optional links and an action |
| `PredictiveBackPreviewHandler`, `PredictiveBackSlideHandler`, `PreserveHostKeyboardStateEffect` | Predictive back | Predictive back animations for nested pages, and keeping the host's keyboard state while a popup is open |
| `ReportOpenPopupEffect`, `LocalOpenPopupTracker` (`OpenPopupTracker.kt`) | — | Tells the surface behind that a popup is open, so its chrome steps aside and its keyboard layout holds still. The shared popup wrappers report themselves; call it only for a popup built without them |
| `Modifier.verticalScrollbar` (`VerticalScrollbar.kt`) | — | Scrollbar for a `ScrollState` container, drawn only while the content overflows |
| `AppVoiceCallIcon` | — | App logo plus phone icon for call actions |
| `MarkdownText` (`shared/util/MarkdownRenderer.kt`) | — | Short Markdown, such as AI answers, rendered as body text |

### Search surface components

| Component | Use for |
|---|---|
| `SearchResultCard`, `SearchResultCardDefaults` (`searchScreen/shared/`) | Every Home and result card. In Compact Layout (`LocalCompactLayoutEnabled` true) it drops its container and border and draws a full-width divider under each card; a bottom-anchored list instead has one above its top item (below any Home widgets; none in the overlay or above a Home app grid) and none under its bottom item. A stack with a gap other than `SpacingMedium` provides `LocalCardlessStackSpacing` |
| `ResultSegment`, `ResultRowDivider`, `ExpandButtonSegment` (`SegmentedResultRows.kt`) | Segmented result rows: each row is its own tile when cards are on, with dividers on one card otherwise. In Compact Layout, pinned and result rows (Top Matches and Search History included) keep `CompactResultRowInset` between content and dividers, so they share one height. In Top Matches the app grid is one of the tiles. Sections opt in with `segmented = true` on `ExpandableResultsCard` |
| `ExpandButton`, `CollapseButton` | A section's More and Collapse actions: chevron and `labelLarge` in `primary` |
| `SectionActionPill` | The Collapse button's frosted pill, reused by other section actions that should match it; `compact` gives a 36dp size with a 16dp icon (All Apps) |
| `InformationCard`, `InformationCardFooter` | Tool and AI answer cards. The footer is the Material card action area: source at the start, outlined 20dp `IconButton`s with tooltips at the end |
| `QuickActionButton` and pills (`searchScreen/components/Pills.kt`) | Search quick actions: 32dp tonal extra-small buttons that share one line and shrink labels instead of wrapping, all to the same size. In a row of three or more, Number Keyboard shortens to "123" and every button keeps its icon. Their fill is a raised step above what they sit on, not `secondaryContainer`, which can match the engine strip: a white lift in dark mode, `AccentTintTonal` in light mode, and in the overlay a step above its row tone (white in light mode), or `overlayCard` when they float on the backdrop. Light mode uses an `onSurface` label with an `Accent` icon |
| `BottomChromeBand` | The full-bleed surface docked above the keyboard, with a hairline on top: the compact engine strip, the AI follow-up input, and the quick-action pills when they are on their own |
| `InsetSearchCard` (`searchEngines/engineStrip/`) | The rounded card a bottom search bar shares with the compact engine row, tool action, AI follow-up input, or quick-action pills below it. Its border width and corner radius are fixed outside the overlay. While the keyboard or number pad is open (only the number pad in the overlay) it goes full bleed and squares its bottom corners |
| `Modifier.overlayCard` (`overlay/OverlayCardSurfaces.kt`) | Any floating overlay card (see [Overlay surfaces](#overlay-surfaces)). Does nothing outside the overlay |
| `OpenKeyboardAction` | Home's bottom keyboard strip, as a `ConnectedButtonRow`. On the overlay's backdrop, `FloatingOpenKeyboardAction` replaces it with floating `ToolActionButton` cards |
| `SearchNumberPad` (`searchScreen/numberPad/`) | The in-app number pad that stands in for the system keyboard after the Number Keyboard pill or in calculator mode. Material 3 has no keypad component, so it is built from filled tonal `Surface` keys that are pills at rest and morph to rounded squares while pressed (`pressMorphShape`): digits on `surfaceContainerHighest`, symbols on `secondaryContainer`, ABC on `tertiaryContainer`, delete on `primaryContainer`. It sits on an opaque surface matching the compact engine card, which goes full bleed and fades to opaque above it as it does over the keyboard, and keeps left-to-right digit order in RTL, as dialers do |
| `HomeSectionHeaderRow`, `GlanceStatusRow`, `GlanceActionChip` (`searchScreenLayout/`, `searchScreenLayout/glance/`) | Home section titles, At a Glance rows, and their pill actions. `HomeCollapsibleSection` is a home section that collapses to its `HomeSectionHeaderRow` (Pinned, and At a Glance with its item count in brackets while collapsed); collapsed in the card layout, the header sits in a card of its own, and expanding is one container transform (`HomeExpandingCardSection`): the card grows into the content while the title rises out of its top, on `AppMotion.containerTransform`. With Compact Layout's Show Section Titles in Home off (`LocalHomeSectionTitlesVisible` false), every Home section title is dropped and its content is always expanded. `GlanceStatusRow`'s `footer` sits below the row and outside its tap target, lined up with the text, for controls that need their own semantics (a text field). `titleTrailing` puts a small control right after the title text, centered on its first line, such as the app notification row's expand chevron, so the top corner keeps only the dismiss ✕. Its buttons use `glanceCompactSlot`, which lays them out at their visual size so their 48dp touch targets overflow instead of making the title line or row taller |
| `InAppBrowserHost` (`inAppBrowser/`) | The In-App Browser, a Material 3 modal bottom sheet: search engines, bookmarks, and links set to open in the In-App Browser load in a WebView inside an `AppBottomSheet` that takes up 95% of the screen height. The drawer's content has 12dp horizontal padding, and the page is clipped to `AppShapes.large` corners. Until the first page draws, the page area shows a centered `AppLoadingIndicator` on `DialogBackground`, which fades out once the page commits; it covers both the wait for the sheet to settle and the blank WebView, whose own background is black in dark mode. The address bar is an `AppFloatingToolbar` pill with no shadow, docked below the page (outside the WebView) in thumb reach: a back button (shown only once there's a page to go back to), the site with a lock for HTTPS and the domain without `www.` in `onSurfaceVariant`, a ⋮ button anchoring an `AppDropdownMenu` (Open in browser, Copy link, Share), like the calendar event menu, and close as a tonal `AppIconButton` in an `AccentTintTonal` circle with an `Accent` icon. It stays on screen while the page scrolls, and collapses while the keyboard is open unless its menu is open. While the page loads, the pill itself fills with `AccentTintSubtle` from the start edge in step with the page's progress (like a browser's address bar), runs to the end and fades out when the page finishes, and starts over on each new page; it reports the progress to TalkBack. This stands in for a `LinearProgressIndicator`, which would add a second loading surface above the page. It closes from the drag handle, the close button, or a pull down that starts while the page is at its top, which moves the drawer through the sheet's nested scrolling so it follows the finger and closes past the sheet's threshold. Back steps through the page's history and a tap outside does nothing; the WebView otherwise keeps its own drags so the drawer doesn't take them. Hosted by the main and overlay activities; with neither on screen (shortcut trampolines), or with In-App Browser set to Full Screen in More Options, links open in a Custom Tab |
| `AppNotificationActionsFooter`, `AppNotificationReplySheet`, `AppNotificationReplyComposer` (`searchScreenLayout/glance/`) | A notification's own buttons, as on the shade's action row: wrapping filled pill buttons (`GlanceActionChip` with `glanceNeutralPillColors()`). Reply opens a bottom sheet with just that notification, so the keyboard doesn't push Home up: a Reply title, the notification as a quoted `DrawerTileBackground` card, the app's suggested replies as filled pills, then an `AccentTintTonal` box with a borderless field that starts one line tall and grows as the reply wraps, and a round filled send `AppIconButton` at its bottom end. Used by App notifications on Home, Recent matches, and the widget's reply activity |
| `WidgetConfigScaffold`, `WidgetSettingTile`, `WidgetColorChoiceGroup`, `WidgetSaveButton` | Widget configuration screens, built on segmented tiles and connected choices |

## Moving to a new Material version

The design language is concentrated in a few places, so a redesign or a Material update changes
these rather than every screen:

1. **Colors:** `Color.kt`, `ThemeColorRegistry.kt`, `AppColorPalette.kt`, and the `AppColors` tokens.
2. **Shape:** the corner scale in `DesignTokens`, `AppShapes.kt`, and `AppPolygons.kt` (backed by
   `MaterialShapes`).
3. **Motion:** the `motionScheme` passed to `MaterialExpressiveTheme` in `Theme.kt`, and
   `AppMotion.kt`, which mirrors it for app-owned animations.
4. **Typography:** `Type.kt` and both flavors' `DistributionTypography.kt`.
5. **Components:** the wrappers in `shared/ui/components/`. `ConnectedButtonGroup.kt` and
   `ConnectedChoiceGroup.kt` are built on Material's `FilledTonalButton`/`ToggleButton` with
   `ButtonGroupDefaults` connected shapes.

## Keeping this file current

Update this file in the same change that adds, renames, or removes a token, theme mode, or shared
component, or that makes a deliberate Material 3 deviation. Keep feature-specific layout details
(exact paddings of one popup, one screen's tile order) in code comments, not here.
