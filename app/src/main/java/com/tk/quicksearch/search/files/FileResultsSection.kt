package com.tk.quicksearch.search.files

import androidx.compose.ui.semantics.Role
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.search.searchScreen.shared.ResultRowDivider
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.AnimatedResultRows
import com.tk.quicksearch.search.searchScreen.shared.ResultSegment
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerPadding
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerVerticalPadding
import com.tk.quicksearch.search.searchScreen.shared.segmentedRowsActive
import com.tk.quicksearch.search.searchScreen.components.ExpandButtonSegment
import com.tk.quicksearch.search.searchScreen.shared.compactEdgeToEdge
import android.os.Build
import android.util.Size
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.intentHelpers.FileIntents
import com.tk.quicksearch.search.core.LocalItemCustomizationRemover
import com.tk.quicksearch.search.contacts.components.ContactUiConstants
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.FileTypeUtils
import com.tk.quicksearch.search.searchScreen.LocalOverlayDividerColor
import com.tk.quicksearch.search.searchScreen.LocalOverlayResultCardColor
import com.tk.quicksearch.search.searchScreen.PredictedSubmitTarget
import com.tk.quicksearch.search.searchScreen.SearchScreenConstants
import com.tk.quicksearch.search.searchScreen.components.ExpandableResultsCard
import com.tk.quicksearch.search.searchScreen.components.ExpandButtonDivider
import com.tk.quicksearch.search.searchScreen.shared.LocalSearchCardLayoutEnabled
import com.tk.quicksearch.search.searchScreen.components.topPredictedRowContainer
import com.tk.quicksearch.search.searchScreen.components.resultRowVerticalPadding
import com.tk.quicksearch.search.searchScreen.components.rememberQueryHighlightedText
import com.tk.quicksearch.search.utils.FileUtils
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm
import kotlinx.coroutines.async

// ============================================================================
// Constants
// ============================================================================

private const val FILE_ICON_SIZE = 24
private const val CUSTOM_FILE_ICON_SIZE = 20
private const val THUMBNAIL_SIZE_DP = 60
private const val THUMBNAIL_LOAD_SIZE_PX = 160
private const val APK_ICON_SIZE_DP = FILE_ICON_SIZE
internal const val THUMBNAIL_CACHE_MAX_SIZE = 60
internal const val THUMBNAIL_FAILURE_RETRY_DELAY_MS = 30_000L
private const val THUMBNAIL_FADE_IN_DURATION_MS = AppMotion.DurationQuick
private const val EXPAND_BUTTON_TOP_PADDING = 2

/** Card sections squeeze the More button; flat ones keep the standard size other sections use. */
private fun Modifier.compactExpandButtonSize(cardLayoutEnabled: Boolean): Modifier =
        if (cardLayoutEnabled) {
            height(ContactUiConstants.EXPAND_BUTTON_HEIGHT.dp).padding(top = EXPAND_BUTTON_TOP_PADDING.dp)
        } else {
            this
        }
private val FILE_CARD_CONTENT_VERTICAL_PADDING = 4.dp
private val WORD_EXTENSIONS = setOf("doc", "docx")
private val SHEET_EXTENSIONS = setOf("xls", "xlsx")
private val SLIDES_EXTENSIONS = setOf("ppt", "pptx")
private val TEXT_EXTENSIONS = setOf("txt")
private val EPUB_EXTENSIONS = setOf("epub")
private val ZIP_EXTENSIONS = setOf("zip")

private data class CustomFileIconSpec(
        val drawableRes: Int,
        val aspectRatio: Float,
)

@Composable
fun FileResultsSection(
        modifier: Modifier = Modifier,
        hasPermission: Boolean,
        files: List<DeviceFile>,
        isExpanded: Boolean,
        onFileClick: (DeviceFile) -> Unit,
        onOpenFolder: (DeviceFile) -> Unit = {},
        onRequestPermission: () -> Unit,
        pinnedFileUris: Set<String> = emptySet(),
        onTogglePin: (DeviceFile) -> Unit = {},
        onMovePinned: (DeviceFile, Boolean) -> Unit = { _, _ -> },
        onExclude: (DeviceFile) -> Unit = {},
        onExcludeExtension: (DeviceFile) -> Unit = {},
        onNicknameClick: (DeviceFile) -> Unit = {},
        onTriggerClick: (DeviceFile) -> Unit = {},
        getFileNickname: (String) -> String? = { null },
        getFileTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger? = { null },
        showAllResults: Boolean = false,
        showExpandControls: Boolean = false,
        onExpandClick: () -> Unit,
        expandedCardMaxHeight: Dp = SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
        permissionDisabledCard: @Composable (String, String, String, () -> Unit) -> Unit,
        showWallpaperBackground: Boolean = false,
        predictedTarget: PredictedSubmitTarget? = null,
        fillExpandedHeight: Boolean = false,
        showPinnedItemMenu: Boolean = false,
) {
    val hasVisibleContent = (hasPermission && files.isNotEmpty()) || !hasPermission
    if (!hasVisibleContent) return

    Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        when {
            hasPermission && files.isNotEmpty() -> {
                FilesResultCard(
                        files = files,
                        isExpanded = isExpanded,
                        showAllResults = showAllResults,
                        showExpandControls = showExpandControls,
                        onFileClick = onFileClick,
                        onOpenFolder = onOpenFolder,
                        pinnedFileUris = pinnedFileUris,
                        onTogglePin = onTogglePin,
                        onMovePinned = onMovePinned,
                        onExclude = onExclude,
                        onExcludeExtension = onExcludeExtension,
                        onNicknameClick = onNicknameClick,
                        onTriggerClick = onTriggerClick,
                        getFileNickname = getFileNickname,
                        getFileTrigger = getFileTrigger,
                        onExpandClick = onExpandClick,
                        expandedCardMaxHeight = expandedCardMaxHeight,
                        showWallpaperBackground = showWallpaperBackground,
                        predictedTarget = predictedTarget,
                        fillExpandedHeight = fillExpandedHeight,
                        showPinnedItemMenu = showPinnedItemMenu,
                )
            }
            !hasPermission -> {
                permissionDisabledCard(
                        stringResource(R.string.permission_required_title),
                        stringResource(R.string.files_section_permission_subtitle),
                        stringResource(R.string.permission_action_manage_android),
                        onRequestPermission,
                )
            }
        }
    }
}

// ============================================================================
// Result Card
// ============================================================================

@Composable
private fun FilesResultCard(
        files: List<DeviceFile>,
        isExpanded: Boolean,
        showAllResults: Boolean,
        showExpandControls: Boolean,
        onFileClick: (DeviceFile) -> Unit,
        onOpenFolder: (DeviceFile) -> Unit,
        pinnedFileUris: Set<String>,
        onTogglePin: (DeviceFile) -> Unit,
        onMovePinned: (DeviceFile, Boolean) -> Unit,
        onExclude: (DeviceFile) -> Unit,
        onExcludeExtension: (DeviceFile) -> Unit,
        onNicknameClick: (DeviceFile) -> Unit,
        onTriggerClick: (DeviceFile) -> Unit,
        getFileNickname: (String) -> String?,
        getFileTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
        onExpandClick: () -> Unit,
        expandedCardMaxHeight: Dp,
        showWallpaperBackground: Boolean = false,
        predictedTarget: PredictedSubmitTarget?,
        fillExpandedHeight: Boolean,
        showPinnedItemMenu: Boolean,
) {
    val overlayCardColor = LocalOverlayResultCardColor.current
    val overlayDividerColor = LocalOverlayDividerColor.current
    val lazyListState = rememberLazyListState()
    val hasLazyListOverflow = lazyListState.canScrollForward || lazyListState.canScrollBackward
    val predictedFileUri = (predictedTarget as? PredictedSubmitTarget.File)?.uri
    val hasPredictedFile =
            predictedFileUri != null && files.any { it.uri.toString() == predictedFileUri }
    val displayAsExpanded = isExpanded || showAllResults
    val useCardLevelPrediction =
            hasPredictedFile && (!displayAsExpanded || files.size == 1)
    val shouldUseLazyList = isExpanded && files.size > SearchScreenConstants.INITIAL_RESULT_COUNT

    Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        ExpandableResultsCard(
                resultCount = files.size,
                isExpanded = isExpanded,
                showAllResults = showAllResults,
                isTopPredicted = useCardLevelPrediction,
                showExpandControls = showExpandControls,
                expandedCardMaxHeight = expandedCardMaxHeight,
                hasScrollableContent = shouldUseLazyList && hasLazyListOverflow,
                fillExpandedHeight = fillExpandedHeight,
                showWallpaperBackground = showWallpaperBackground,
                overlayCardColor = overlayCardColor,
                segmented = true,
        ) { contentModifier, cardState ->
            val displayFiles =
                    if (cardState.displayAsExpanded) {
                        files
                    } else {
                        files.take(SearchScreenConstants.INITIAL_RESULT_COUNT)
                    }
            FileCardContent(
                    displayFiles = displayFiles,
                    isStillListed = { key -> files.any { it.uri.toString() == key } },
                    overlayDividerColor = overlayDividerColor,
                    showWallpaperBackground = showWallpaperBackground,
                    shouldShowExpandButton = cardState.shouldShowExpandButton,
                    onFileClick = onFileClick,
                    onOpenFolder = onOpenFolder,
                    pinnedFileUris = pinnedFileUris,
                    onTogglePin = onTogglePin,
                    onMovePinned = onMovePinned,
                    onExclude = onExclude,
                    onExcludeExtension = onExcludeExtension,
                    onNicknameClick = onNicknameClick,
                    onTriggerClick = onTriggerClick,
                    getFileNickname = getFileNickname,
                    getFileTrigger = getFileTrigger,
                    onExpandClick = onExpandClick,
                    modifier = contentModifier,
                    useLazyList = shouldUseLazyList,
                    lazyListState = lazyListState,
                    predictedFileUri = predictedFileUri,
                    useCardLevelPrediction = useCardLevelPrediction,
                    bottomContentPadding =
                            if (cardState.shouldFillExpandedHeight) {
                                    DesignTokens.SpacingSmall
                            } else {
                                    0.dp
                            },
                    showPinnedItemMenu = showPinnedItemMenu,
            )
        }
    }
}

// ============================================================================
// Card Content
// ============================================================================

@Composable
private fun FileCardContent(
        modifier: Modifier = Modifier,
        displayFiles: List<DeviceFile>,
        isStillListed: (String) -> Boolean = { false },
        overlayDividerColor: Color?,
        showWallpaperBackground: Boolean = false,
        shouldShowExpandButton: Boolean,
        onFileClick: (DeviceFile) -> Unit,
        onOpenFolder: (DeviceFile) -> Unit,
        pinnedFileUris: Set<String>,
        onTogglePin: (DeviceFile) -> Unit,
        onMovePinned: (DeviceFile, Boolean) -> Unit,
        onExclude: (DeviceFile) -> Unit,
        onExcludeExtension: (DeviceFile) -> Unit,
        onNicknameClick: (DeviceFile) -> Unit,
        onTriggerClick: (DeviceFile) -> Unit,
        getFileNickname: (String) -> String?,
        getFileTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
        onExpandClick: () -> Unit,
        useLazyList: Boolean = false,
        lazyListState: androidx.compose.foundation.lazy.LazyListState,
        predictedFileUri: String?,
        useCardLevelPrediction: Boolean,
        bottomContentPadding: Dp,
        showPinnedItemMenu: Boolean,
) {
    val segmentCount = displayFiles.size + if (shouldShowExpandButton) 1 else 0
    val segmented = segmentedRowsActive()
    if (useLazyList) {
        LazyColumn(
                modifier = modifier,
                state = lazyListState,
                contentPadding =
                        PaddingValues(
                                start = resultRowsContainerPadding(DesignTokens.SpacingMedium),
                                top = resultRowsContainerVerticalPadding(FILE_CARD_CONTENT_VERTICAL_PADDING),
                                end = resultRowsContainerPadding(DesignTokens.SpacingMedium),
                                bottom = bottomContentPadding,
                        ),
        ) {
            itemsIndexed(
                    items = displayFiles,
                    key = { _, file -> file.uri.toString() },
            ) { index, file ->
                val isPredictedFile =
                        predictedFileUri != null &&
                                file.uri.toString() == predictedFileUri
                val showPredictedOnRow = isPredictedFile && !useCardLevelPrediction
                ResultSegment(index = index, count = segmentCount) {
                FileResultRow(
                        deviceFile = file,
                        onClick = onFileClick,
                        onOpenFolder = onOpenFolder,
                        isPinned = pinnedFileUris.contains(file.uri.toString()),
                        onTogglePin = onTogglePin,
                        onMovePinned = onMovePinned,
                        onExclude = onExclude,
                        onExcludeExtension = onExcludeExtension,
                        onNicknameClick = onNicknameClick,
                        onTriggerClick = onTriggerClick,
                        hasNickname = !getFileNickname(file.uri.toString()).isNullOrBlank(),
                        hasTrigger = getFileTrigger(file.uri.toString())?.word?.isNotBlank() == true,
                        isPredicted = showPredictedOnRow,
                        showPinnedItemMenu = showPinnedItemMenu,
                )
                }
                if (index != displayFiles.lastIndex && !showPredictedOnRow) {
                    ResultRowDivider(showWallpaperBackground, color = overlayDividerColor)
                }
            }

            if (shouldShowExpandButton && segmented) {
                item {
                    ExpandButtonSegment(index = segmentCount - 1, count = segmentCount, onClick = onExpandClick)
                }
            } else if (shouldShowExpandButton) {
                item {
                    ExpandButtonDivider(showWallpaperBackground)
                }
                item {
                    val cardLayoutEnabled = LocalSearchCardLayoutEnabled.current
                    Box(
                            modifier =
                                    Modifier.fillMaxWidth()
                                            .padding(bottom = if (cardLayoutEnabled) DesignTokens.SpacingSmall else 0.dp),
                    ) {
                        ExpandButton(
                                onClick = onExpandClick,
                                modifier =
                                        Modifier.align(Alignment.Center)
                                                .compactExpandButtonSize(cardLayoutEnabled),
                        )
                    }
                }
            }
        }
    } else {
        Column(
                modifier =
                        modifier
                                .padding(
                                        horizontal = resultRowsContainerPadding(DesignTokens.SpacingMedium),
                                        vertical = resultRowsContainerVerticalPadding(FILE_CARD_CONTENT_VERTICAL_PADDING),
                                )
                                .padding(bottom = bottomContentPadding)
        ) {
            val trailingSegments = segmentCount - displayFiles.size
            AnimatedResultRows(
                    items = displayFiles,
                    keyOf = { it.uri.toString() },
                    isStillListed = isStillListed,
            ) { file, slot ->
                val isPredictedFile =
                        predictedFileUri != null &&
                                file.uri.toString() == predictedFileUri
                val showPredictedOnRow = isPredictedFile && !useCardLevelPrediction
                ResultSegment(
                        index = slot.index,
                        count = slot.count + trailingSegments,
                        cornerIndex = slot.cornerIndex,
                        cornerCount = slot.cornerCount?.plus(trailingSegments),
                ) {
                FileResultRow(
                        deviceFile = file,
                        onClick = onFileClick,
                        onOpenFolder = onOpenFolder,
                        isPinned = pinnedFileUris.contains(file.uri.toString()),
                        onTogglePin = onTogglePin,
                        onMovePinned = onMovePinned,
                        onExclude = onExclude,
                        onExcludeExtension = onExcludeExtension,
                        onNicknameClick = onNicknameClick,
                        onTriggerClick = onTriggerClick,
                        hasNickname = !getFileNickname(file.uri.toString()).isNullOrBlank(),
                        hasTrigger = getFileTrigger(file.uri.toString())?.word?.isNotBlank() == true,
                        isPredicted = showPredictedOnRow,
                        showPinnedItemMenu = showPinnedItemMenu,
                )
                }
                if (slot.dividerBelow && !showPredictedOnRow) {
                    ResultRowDivider(showWallpaperBackground, color = overlayDividerColor)
                }
            }

            if (shouldShowExpandButton && segmented) {
                ExpandButtonSegment(index = segmentCount - 1, count = segmentCount, onClick = onExpandClick)
            } else if (shouldShowExpandButton) {
                ExpandButtonDivider(showWallpaperBackground)
                val cardLayoutEnabled = LocalSearchCardLayoutEnabled.current
                ExpandButton(
                        onClick = onExpandClick,
                        modifier =
                                Modifier.align(Alignment.CenterHorizontally)
                                        .compactExpandButtonSize(cardLayoutEnabled),
                )
                if (cardLayoutEnabled) Spacer(modifier = Modifier.height(DesignTokens.SpacingSmall))
            }
        }
    }
}

// ============================================================================
// File Row
// ============================================================================

private fun customFileIconSpec(deviceFile: DeviceFile): CustomFileIconSpec? {
    if (deviceFile.isDirectory) return null

    val extension = deviceFile.displayName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
    if (extension.isBlank()) return null

    return when {
        FileTypeUtils.isPdf(deviceFile) -> CustomFileIconSpec(R.drawable.ic_pdf, 1f)
        extension in WORD_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_doc, 3800f / 4800f)
        extension in SHEET_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_sheet, 47.333332f / 65.083336f)
        extension in SLIDES_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_slides, 421f / 511.605f)
        extension in TEXT_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_txt, 1f)
        extension in EPUB_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_epub, 508.893f / 471.466f)
        extension in ZIP_EXTENSIONS -> CustomFileIconSpec(R.drawable.ic_zip, 500f / 511.56f)
        else -> null
    }
}

@Composable
private fun fileResultIcon(deviceFile: DeviceFile): ImageVector {
    val customIcon = customFileIconSpec(deviceFile)
    return when {
        deviceFile.isDirectory -> MaterialSymbols.Folder
        customIcon != null -> ImageVector.vectorResource(customIcon.drawableRes)
        else ->
                when (FileTypeUtils.getFileType(deviceFile)) {
                    FileType.AUDIO -> MaterialSymbols.AudioFile
                    FileType.PICTURES -> MaterialSymbols.Image
                    FileType.VIDEOS -> MaterialSymbols.VideoLibrary
                    FileType.APKS -> MaterialSymbols.Android
                    else -> MaterialSymbols.InsertDriveFile
                }
    }
}

@Composable
internal fun FileResultThumbnailOrIcon(
        deviceFile: DeviceFile,
        iconOverride: ImageVector?,
        iconTint: Color,
        modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val fileType = FileTypeUtils.getFileType(deviceFile)
    val customIconSpec = if (iconOverride == null) customFileIconSpec(deviceFile) else null
    val customIcon = customIconSpec?.let { ImageVector.vectorResource(it.drawableRes) }
    val isApk = !deviceFile.isDirectory && fileType == FileType.APKS
    val showThumbnail =
            !deviceFile.isDirectory &&
                    (fileType == FileType.PICTURES || fileType == FileType.VIDEOS || isApk)
    val uriString = deviceFile.uri.toString()
    val cachedThumbnail = remember(uriString) { FileThumbnailCache.get(uriString) }
    var thumbnailBitmap by
            remember(uriString) { mutableStateOf<ImageBitmap?>(cachedThumbnail) }
    val canShowThumbnail =
            showThumbnail && iconOverride == null &&
                    (isApk || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)

    if (canShowThumbnail) {
        LaunchedEffect(uriString) {
            if (thumbnailBitmap != null) return@LaunchedEffect
            val imageBitmap =
                    FileThumbnailCache.getOrLoad(uriString) {
                        if (isApk) {
                            return@getOrLoad ApkIconLoader.load(context, deviceFile, THUMBNAIL_LOAD_SIZE_PX)
                        }
                        try {
                            context.contentResolver
                                    .loadThumbnail(
                                            deviceFile.uri,
                                            Size(THUMBNAIL_LOAD_SIZE_PX, THUMBNAIL_LOAD_SIZE_PX),
                                            null,
                                    )
                                    .asImageBitmap()
                        } catch (_: Exception) {
                            null
                        }
                    }
            if (imageBitmap != null) {
                thumbnailBitmap = imageBitmap
            }
        }
    }

    if (canShowThumbnail) {
        val thumbnailAlpha =
                remember(uriString) { Animatable(if (cachedThumbnail != null) 1f else 0f) }
        LaunchedEffect(uriString, thumbnailBitmap) {
            if (thumbnailBitmap != null && thumbnailAlpha.value < 1f) {
                thumbnailAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = THUMBNAIL_FADE_IN_DURATION_MS, easing = AppMotion.EmphasizedEasing),
                )
            }
        }
        Box(
                modifier = modifier.size(if (isApk) APK_ICON_SIZE_DP.dp else THUMBNAIL_SIZE_DP.dp),
                contentAlignment = Alignment.Center,
        ) {
            Icon(
                    imageVector = fileResultIcon(deviceFile),
                    contentDescription = null,
                    tint = iconTint,
                    modifier =
                            Modifier.size(FILE_ICON_SIZE.dp)
                                    .alpha(
                                            if (thumbnailBitmap == null) {
                                                1f
                                            } else {
                                                1f - thumbnailAlpha.value
                                            },
                                    ),
            )
            thumbnailBitmap?.let { bitmap ->
                // App icons already carry their own shape, so draw them whole and unclipped.
                Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        modifier =
                                if (isApk) {
                                    Modifier.size(APK_ICON_SIZE_DP.dp).alpha(thumbnailAlpha.value)
                                } else {
                                    Modifier.size(THUMBNAIL_SIZE_DP.dp)
                                            .clip(AppShapes.card)
                                            .alpha(thumbnailAlpha.value)
                                },
                        contentScale = if (isApk) ContentScale.Fit else ContentScale.Crop,
                )
            }
        }
        return
    }

    val hasCustomFileIcon = customIconSpec != null && customIcon != null
    val iconSize =
            when {
                iconOverride != null -> 32.dp
                hasCustomFileIcon -> CUSTOM_FILE_ICON_SIZE.dp
                else -> FILE_ICON_SIZE.dp
            }

    if (hasCustomFileIcon) {
        val ratio = customIconSpec.aspectRatio
        val (iconWidth, iconHeight) =
                if (ratio >= 1f) {
                    Pair(iconSize, iconSize / ratio)
                } else {
                    Pair(iconSize * ratio, iconSize)
                }
        Box(
                modifier = modifier.size(iconSize),
                contentAlignment = Alignment.Center,
        ) {
            Icon(
                    imageVector = customIcon,
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(width = iconWidth, height = iconHeight),
            )
        }
    } else {
        Icon(
                imageVector = iconOverride ?: fileResultIcon(deviceFile),
                contentDescription = null,
                tint = iconTint,
                modifier = modifier.size(iconSize),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileResultRow(
        deviceFile: DeviceFile,
        onClick: (DeviceFile) -> Unit,
        onOpenFolder: (DeviceFile) -> Unit = {},
        isPinned: Boolean = false,
        onTogglePin: (DeviceFile) -> Unit = {},
        onMovePinned: (DeviceFile, Boolean) -> Unit = { _, _ -> },
        onExclude: (DeviceFile) -> Unit = {},
        onExcludeExtension: (DeviceFile) -> Unit = {},
        onNicknameClick: (DeviceFile) -> Unit = {},
        hasNickname: Boolean = false,
        onTriggerClick: (DeviceFile) -> Unit = {},
        hasTrigger: Boolean = false,
        enableLongPress: Boolean = true,
        onLongPressOverride: (() -> Unit)? = null,
        icon: ImageVector? = null,
        iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
        isPredicted: Boolean = false,
        showPinnedItemMenu: Boolean = false,
) {
    val context = LocalContext.current
    val customizationRemover = LocalItemCustomizationRemover.current
    val addToHomeHandler =
            remember(context) { com.tk.quicksearch.search.common.AddToHomeHandler(context) }
    var showOptions by remember { mutableStateOf(false) }
    var showFileInfoDialog by remember { mutableStateOf(false) }
    val view = LocalView.current
    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
                modifier =
                        Modifier.fillMaxWidth()
                                .topPredictedRowContainer(isTopPredicted = isPredicted)
                                .combinedClickable(
                                        role = Role.Button,
                                        onClick = {
                                            hapticConfirm(view)()
                                            onClick(deviceFile)
                                        },
                                        onLongClickLabel = stringResource(R.string.desc_show_options),
                                        onLongClick = onLongPressOverride
                                                        ?: if (enableLongPress) {
                                                            { showOptions = true }
                                                        } else {
                                                            null
                                                        },
                                )
                                .padding(vertical = resultRowVerticalPadding(DesignTokens.SpacingMedium)),
        ) {
            Row(
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
                    verticalAlignment = Alignment.CenterVertically,
            ) {
                FileResultThumbnailOrIcon(
                        deviceFile = deviceFile,
                        iconOverride = icon,
                        iconTint = iconTint,
                        modifier = Modifier.padding(start = DesignTokens.SpacingSmall),
                )

                val extension = FileUtils.getFileExtension(deviceFile.displayName)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                            text =
                                    rememberQueryHighlightedText(
                                            FileUtils.getFileNameWithoutExtension(
                                                    deviceFile.displayName,
                                            ),
                                    ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                    )
                    val sdCardLabel = stringResource(R.string.file_path_sd_card)
                    val folderLabel =
                            remember(deviceFile, sdCardLabel) {
                                FileFolderPathFormatter.folderLabel(
                                        folderPath = FileFolderPathFormatter.format(deviceFile),
                                        secondaryVolumeLabel = sdCardLabel,
                                )
                            }
                    if (extension != null || folderLabel != null) {
                        Spacer(modifier = Modifier.height(DesignTokens.SpacingXSmall / 2))
                        Text(
                                text = listOfNotNull(extension?.uppercase(), folderLabel)
                                        .joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                AppIconButton(onClick = { showFileInfoDialog = true }, tooltip = stringResource(
                                            if (deviceFile.isDirectory) {
                                                R.string.action_folder_info
                                            } else {
                                                R.string.action_file_info
                                            },
                                    )) {
                    Icon(
                            imageVector = MaterialSymbols.InfoOutlined,
                            contentDescription =
                                    stringResource(
                                            if (deviceFile.isDirectory) {
                                                R.string.action_folder_info
                                            } else {
                                                R.string.action_file_info
                                            },
                                    ),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (enableLongPress && onLongPressOverride == null) {
            FileDropdownMenu(
                    expanded = showOptions,
                    onDismissRequest = { showOptions = false },
                    deviceFile = deviceFile,
                    isPinned = isPinned,
                    hasNickname = hasNickname,
                    hasTrigger = hasTrigger,
                    onTogglePin = { onTogglePin(deviceFile) },
                    onMoveUp = { onMovePinned(deviceFile, true) },
                    onMoveDown = { onMovePinned(deviceFile, false) },
                    onExclude = { onExclude(deviceFile) },
                    onExcludeExtension = { onExcludeExtension(deviceFile) },
                    onNicknameClick = { onNicknameClick(deviceFile) },
                    onTriggerClick = { onTriggerClick(deviceFile) },
                    onRemoveNickname = customizationRemover?.let { remover -> { remover.removeFileNickname(deviceFile) } },
                    onRemoveTrigger = customizationRemover?.let { remover -> { remover.removeFileTrigger(deviceFile) } },
                    onOpenFolderClick = { onOpenFolder(deviceFile) },
                    onFileInfoClick = { showFileInfoDialog = true },
                    onShareClick = { FileIntents.shareFile(context, deviceFile) },
                    onAddToHome = { addToHomeHandler.addFileToHome(deviceFile) },
                    showPinnedItemMenu = showPinnedItemMenu,
            )
        }
        if (showFileInfoDialog) {
            FileInfoDialog(
                    deviceFile = deviceFile,
                    onDismiss = { showFileInfoDialog = false },
            )
        }
    }
}

// ============================================================================
// Expand/Collapse Buttons
// ============================================================================

@Composable
private fun ExpandButton(
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
) {
    com.tk.quicksearch.search.searchScreen.components.ExpandButton(
            onClick = onClick,
            modifier = modifier,
            textResId = R.string.action_expand_more_files,
    )
}
