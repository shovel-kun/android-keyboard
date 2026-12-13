package org.futo.inputmethod.latin.uix.actions.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.widget.ImageView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.futo.inputmethod.latin.BuildConfig
import org.futo.inputmethod.latin.R

private const val ClipboardHistoryPreviewZoomedThreshold = 1.01f
private const val ClipboardHistoryPreviewEdgeEpsilonPx = 0.5f
private val ClipboardHistoryPreviewEdgeSwipeThreshold = 48.dp
internal enum class ClipboardHistoryPreviewEdgeSwipe {
    Previous,
    Next
}

internal data class ClipboardHistoryPreviewEdgeSwipeProgress(
    val direction: ClipboardHistoryPreviewEdgeSwipe?,
    val accumulatedPx: Float
)

internal data class ClipboardMediaPreviewItem(
    val file: File?,
    val thumbnailLabel: String
)

internal data class ClipboardPreviewShareTarget(
    val file: File,
    val mimeType: String
)

internal fun isClipboardHistoryPreviewZoomed(zoom: Float): Boolean =
    zoom > ClipboardHistoryPreviewZoomedThreshold

internal fun clampClipboardHistoryPreviewOffset(
    offset: Offset,
    zoom: Float,
    baseImageWidthPx: Float,
    baseImageHeightPx: Float,
    containerWidthPx: Float,
    containerHeightPx: Float
): Offset {
    val maxX = ((baseImageWidthPx * zoom) - containerWidthPx).coerceAtLeast(0f) / 2f
    val maxY = ((baseImageHeightPx * zoom) - containerHeightPx).coerceAtLeast(0f) / 2f
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY)
    )
}

internal fun clipboardHistoryPreviewEdgeSwipeProgress(
    offsetX: Float,
    panX: Float,
    maxOffsetX: Float,
    accumulatedPx: Float,
    thresholdPx: Float
): ClipboardHistoryPreviewEdgeSwipeProgress {
    if(maxOffsetX <= 0f) return ClipboardHistoryPreviewEdgeSwipeProgress(null, 0f)
    val direction = when {
        panX > 0f && offsetX >= maxOffsetX - ClipboardHistoryPreviewEdgeEpsilonPx ->
            ClipboardHistoryPreviewEdgeSwipe.Previous
        panX < 0f && offsetX <= -maxOffsetX + ClipboardHistoryPreviewEdgeEpsilonPx ->
            ClipboardHistoryPreviewEdgeSwipe.Next
        else -> null
    }
    if(direction == null) return ClipboardHistoryPreviewEdgeSwipeProgress(null, 0f)

    val nextAccumulated = accumulatedPx + kotlin.math.abs(panX)
    return ClipboardHistoryPreviewEdgeSwipeProgress(
        direction = direction.takeIf { nextAccumulated >= thresholdPx },
        accumulatedPx = if(nextAccumulated >= thresholdPx) 0f else nextAccumulated
    )
}

internal fun clipboardPreviewShareTarget(
    context: Context,
    entry: ClipboardEntry,
    previewState: ClipboardPreviewState,
    page: Int = 0
): ClipboardPreviewShareTarget? {
    val mediaFiles = when {
        entry.text == null -> listOfNotNull(entry.getFile(context))
        previewState.showsEmbed -> entry.getPreviewFiles(context)
        else -> emptyList()
    }
    return clipboardPreviewShareTarget(
        entry = entry,
        previewState = previewState,
        mediaFiles = mediaFiles,
        page = page
    )
}

internal fun clipboardPreviewShareTarget(
    entry: ClipboardEntry,
    previewState: ClipboardPreviewState,
    mediaFiles: List<File>,
    page: Int
): ClipboardPreviewShareTarget? {
    val file = mediaFiles.getOrNull(page)?.takeIf { it.isFile } ?: return null
    val mimeType = when {
        entry.backingFile != null -> entry.mimeTypes.firstOrNull()
        previewState.showsEmbed -> entry.previewMedia().getOrNull(page)?.mimeType
        else -> null
    } ?: file.guessedClipboardMimeType()
        ?: if(file.isClipboardVideoFile()) "video/*" else "image/*"

    return ClipboardPreviewShareTarget(file = file, mimeType = mimeType)
}

internal enum class ClipboardHistoryContentMode {
    Clips,
    Archives
}

internal enum class ClipboardHistoryFilter(
    val labelRes: Int,
    val iconRes: Int?,
    val matches: (ClipboardEntry) -> Boolean
) {
    All(
        labelRes = R.string.clipboard_history_filter_all,
        iconRes = null,
        matches = { true }
    ),
    Text(
        labelRes = R.string.clipboard_history_filter_text,
        iconRes = R.drawable.text_prediction,
        matches = { it.text != null }
    ),
    Images(
        labelRes = R.string.clipboard_history_filter_images,
        iconRes = R.drawable.image,
        matches = { it.matchesMediaFilter(ClipboardMediaFilter.Images) }
    ),
    Videos(
        labelRes = R.string.clipboard_history_filter_videos,
        iconRes = null,
        matches = { it.matchesMediaFilter(ClipboardMediaFilter.Videos) }
    ),
    Gifs(
        labelRes = R.string.clipboard_history_filter_gifs,
        iconRes = null,
        matches = { it.matchesMediaFilter(ClipboardMediaFilter.Gifs) }
    ),
    Pinned(
        labelRes = R.string.clipboard_history_filter_pinned,
        iconRes = R.drawable.push_pin,
        matches = { it.pinned }
    );
}

internal class ClipboardClipResults(
    entries: List<ClipboardEntry>,
    index: ClipboardSearchIndex,
    query: ClipboardSearchQuery
) {
    private val matches = entries.filter { index.matches(it, query) }
    val counts = ClipboardHistoryFilter.entries.associateWith { filter -> matches.count(filter.matches) }

    fun entriesFor(filter: ClipboardHistoryFilter): List<ClipboardEntry> =
        if(filter == ClipboardHistoryFilter.All) matches else matches.filter(filter.matches)
}

internal sealed interface DeleteRequest {
    data class Single(val entry: ClipboardEntry) : DeleteRequest
    data class Bulk(val entries: List<ClipboardEntry>) : DeleteRequest
}

@Composable
internal fun rememberClipboardHistoryManager(): ClipboardHistoryManager {
    val context = LocalContext.current
    // Shares the same process-wide singleton as the keyboard. Intentionally no
    // DisposableEffect teardown here: leaving the settings screen must not close or
    // clean up the instance the live keyboard is still using.
    return remember(context) {
        ClipboardHistoryManager.getInstance(context)
    }
}

internal fun copyTextClip(context: Context, entry: ClipboardEntry) {
    val text = entry.text?.let(ClipboardLinkPreviewFetcher::normalizedTextForClipboardImport) ?: return
    copyClipboardText(context, text)
}

internal fun copyClipboardText(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Clipboard", text))
    Toast.makeText(context, context.getString(R.string.clipboard_history_copied_text), Toast.LENGTH_SHORT).show()
}

internal fun copyArchiveLink(context: Context, link: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Link", link))
    Toast.makeText(context, R.string.clipboard_history_copied_link, Toast.LENGTH_SHORT).show()
}

internal fun copyMediaFile(context: Context, file: File, mimeType: String) {
    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.clipboard-media", file)
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData(ClipDescription(file.name, arrayOf(mimeType)), ClipData.Item(uri)))
    Toast.makeText(context, R.string.clipboard_history_copied_media, Toast.LENGTH_SHORT).show()
}

internal fun shareClipboardMedia(
    context: Context,
    entry: ClipboardEntry,
    previewState: ClipboardPreviewState
) {
    val target = clipboardPreviewShareTarget(context, entry, previewState) ?: return
    shareMediaFile(context, target.file, target.mimeType)
}

internal fun shareMediaFile(
    context: Context,
    targetFile: File,
    mimeType: String
) {
    val uri = createClipboardContentUri(
        file = targetFile,
        mimeType = mimeType,
        expirationMillis = 30L * 60L * 1000L
    )

    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, targetFile.name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    val chooser = Intent.createChooser(
        intent,
        context.getString(R.string.clipboard_history_share_image)
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    context.startActivity(chooser)
}

internal fun shouldSkipDeleteConfirmation(
    skipDeleteConfirmation: Boolean,
    entries: List<ClipboardEntry>
): Boolean = skipDeleteConfirmation && entries.isNotEmpty() && entries.all { !it.pinned }

@Composable
internal fun ClipboardBackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_keyboard_modes_go_back))
    }
}

@Composable
internal fun ClipboardHistoryTitle(
    title: String,
    onBack: () -> Unit,
    badgeCount: Int? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ClipboardBackButton(onBack)
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).padding(start = 6.dp)
        )
        if(badgeCount != null && badgeCount > 0) {
            Spacer(modifier = Modifier.width(10.dp))
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = CircleShape) {
                Text(
                    text = badgeCount.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
internal fun ClipboardHistoryFilterRow(
    activeFilter: ClipboardHistoryFilter,
    counts: Map<ClipboardHistoryFilter, Int>,
    onFilterSelected: (ClipboardHistoryFilter) -> Unit
) {
    ClipboardFilterStrip(
        ClipboardHistoryFilter.entries, activeFilter, PaddingValues(horizontal = 12.dp)
    ) { filter ->
        ClipboardFilterChip(
            label = "${stringResource(filter.labelRes)} ${counts[filter] ?: 0}",
            selected = activeFilter == filter,
            onClick = { onFilterSelected(filter) }
        ) {
            filter.iconRes?.let { Icon(painterResource(it), null, Modifier.size(16.dp)) }
        }
    }
}

@Composable
internal fun ClipboardHistorySelectionBottomBar(
    allVisibleSelected: Boolean,
    hasPinnedSelection: Boolean,
    hasUnpinnedSelection: Boolean,
    onSelectAll: () -> Unit,
    onDeleteSelected: () -> Unit,
    onPinSelected: () -> Unit,
    onUnpinSelected: () -> Unit,
) {
    ClipboardSelectionBar(allVisibleSelected, onSelectAll, onDeleteSelected) {
        if(hasUnpinnedSelection) ClipboardSelectionAction(
            R.drawable.push_pin, R.string.clipboard_history_action_pin, onPinSelected, rotation = 45f
        )
        if(hasPinnedSelection) ClipboardSelectionAction(
            R.drawable.push_pin, R.string.clipboard_history_action_unpin, onUnpinSelected
        )
    }
}

@Composable
internal fun ClipboardDeleteConfirmationDialog(
    deleteRequest: DeleteRequest,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val title = when(deleteRequest) {
        is DeleteRequest.Single -> stringResource(R.string.clipboard_delete_clip)
        is DeleteRequest.Bulk -> stringResource(
            R.string.clipboard_history_remove_selected_confirm_dialog,
            deleteRequest.entries.size
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = (deleteRequest as? DeleteRequest.Single)?.entry?.text?.let { clip ->
            { Text(sanitizeClipboardText(clip, 120), maxLines = 4, overflow = TextOverflow.Ellipsis) }
        },
        confirmButton = {
            ClipboardDeleteButton(onConfirm)
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_clipboard_manager_cancel_action_button))
            }
        }
    )
}

@Composable
internal fun ClipboardHistoryImagePreviewDialog(
    entry: ClipboardEntry,
    previewState: ClipboardPreviewState,
    previewLoading: Boolean,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onShare: (File, String) -> Unit,
    page: Int = entry.previewMetadata?.selectedImageIndex ?: 0
) {
    val context = LocalContext.current
    val mediaFiles = remember(entry, previewState, context) {
        when {
            entry.text == null -> listOfNotNull(entry.getFile(context))
            previewState.showsEmbed -> entry.getPreviewFiles(context)
            else -> emptyList()
        }
    }
    val initialPage = page.coerceIn(0, mediaFiles.lastIndex.coerceAtLeast(0))
    val mediaItems = remember(mediaFiles) {
        mediaFiles.mapIndexed { index, file ->
            ClipboardMediaPreviewItem(file = file, thumbnailLabel = (index + 1).toString())
        }
    }
    val pager = key(mediaItems) { rememberPagerState(initialPage) { mediaItems.size.coerceAtLeast(1) } }
    val target = remember(mediaFiles, pager.currentPage, entry) {
        clipboardPreviewShareTarget(entry, previewState, mediaFiles, pager.currentPage)
    }
    val link = entry.previewMetadata?.sourceUrl ?: entry.text
    var menu by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        ClipboardMediaViewer(
            pager = pager,
            title = entry.previewMetadata?.title ?: entry.previewText ?: stringResource(R.string.clipboard_history_preview_title),
            subtitle = entry.previewMetadata?.authorName,
            thumbnails = mediaItems,
            video = target?.file?.takeIf { it.isClipboardVideoFile() },
            onDismiss = onDismiss,
            itemAt = { mediaItems.getOrNull(it) },
            placeholder = { _, _ ->
                Text(stringResource(if(previewLoading) R.string.action_clipboard_manager_loading_preview
                    else R.string.clipboard_history_image_preview_unavailable), color = Color.White)
            },
            headerActions = {
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.clipboard_archive_more), tint = Color.White)
                    }
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(if(entry.pinned) R.string.clipboard_history_action_unpin
                                else R.string.clipboard_history_action_pin)) },
                            onClick = { menu = false; onTogglePin() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.clipboard_history_action_delete), color = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; onDelete() }
                        )
                    }
                }
            }
        ) {
            ClipboardViewerCopyActions(target, link)
            if(target != null) GalleryAction(R.drawable.clipboard_share, R.string.clipboard_archive_share) {
                onShare(target.file, target.mimeType)
            }
        }
    }
}

@Composable
internal fun RowScope.ClipboardViewerCopyActions(media: ClipboardPreviewShareTarget?, link: String?) {
    val context = LocalContext.current
    if(media != null) {
        val label = if(media.file.isClipboardVideoFile()) R.string.clipboard_archive_copy_video
            else R.string.clipboard_archive_copy_image
        GalleryAction(R.drawable.copy, label) { copyMediaFile(context, media.file, media.mimeType) }
    }
    if(!link.isNullOrBlank()) GalleryAction(R.drawable.link, R.string.clipboard_history_copy_link) {
        copyArchiveLink(context, link)
    }
}

@Composable
@OptIn(UnstableApi::class)
internal fun ClipboardHistoryVideoPreview(
    mediaFile: File,
    modifier: Modifier = Modifier,
    paused: Boolean = false
) {
    val context = LocalContext.current
    val mediaUri = remember(mediaFile) { mediaFile.toUri() }
    val player = remember(mediaUri) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            setMediaItem(MediaItem.fromUri(mediaUri))
            prepare()
        }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    LaunchedEffect(player, paused) {
        player.playWhenReady = !paused
    }

    AndroidView(
        modifier = modifier,
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                this.player = player
                useController = true
            }
        },
        update = { it.player = player },
        onRelease = { it.player = null }
    )
}

@Composable
internal fun ClipboardMediaPreviewPager(
    pagerState: PagerState,
    itemAt: @Composable (Int) -> ClipboardMediaPreviewItem?,
    modifier: Modifier = Modifier,
    pageKey: ((Int) -> Any)? = null,
    videoModifier: Modifier = Modifier,
    onMediaTap: () -> Unit = {},
    placeholder: @Composable (Int, ClipboardMediaPreviewItem?) -> Unit
) {
    val scope = rememberCoroutineScope()
    var currentPageZoomed by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(pagerState.currentPage) {
        currentPageZoomed = false
    }

    Box(modifier = modifier) {
        HorizontalPager(
            state = pagerState,
            key = pageKey,
            userScrollEnabled = !currentPageZoomed,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = itemAt(page)
            val mediaFile = item?.file
            val isVideo = mediaFile?.isClipboardVideoFile() == true
            val bitmapState = key(mediaFile) {
                rememberClipboardBitmapLoadState(
                    imageFile = mediaFile?.takeUnless { isVideo },
                    bitmapOverride = null,
                    preferThumbnail = false
                )
            }
            val bitmap = (bitmapState as? ClipboardBitmapLoadState.Loaded)?.bitmap

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if(bitmap == null) {
                            Modifier.pointerInput(onMediaTap) {
                                detectTapGestures(onTap = { onMediaTap() })
                            }
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                when {
                    mediaFile != null && isVideo -> ClipboardHistoryVideoPreview(
                        mediaFile = mediaFile,
                        modifier = Modifier.fillMaxSize().then(videoModifier),
                        paused = page != pagerState.currentPage
                    )
                    bitmap != null -> ClipboardHistoryZoomablePreviewImage(
                        bitmap = bitmap,
                        gif = mediaFile?.takeIf { it.isClipboardGifFile() && page == pagerState.currentPage },
                        onTap = onMediaTap,
                        onZoomedChange = { zoomed ->
                            if(page == pagerState.currentPage) {
                                currentPageZoomed = zoomed
                            }
                        },
                        onRequestPrevious = {
                            if(pagerState.currentPage > 0) {
                                scope.launch {
                                    currentPageZoomed = false
                                    pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                }
                            }
                        },
                        onRequestNext = {
                            if(pagerState.currentPage < pagerState.pageCount - 1) {
                                scope.launch {
                                    currentPageZoomed = false
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            }
                        }
                    )
                    bitmapState == ClipboardBitmapLoadState.Loading -> Text(
                        text = stringResource(R.string.action_clipboard_manager_loading_preview),
                        color = Color.White
                    )
                    else -> placeholder(page, item)
                }
            }
        }
    }
}

@Composable
internal fun ClipboardMediaPreviewThumbnailStrip(
    items: List<ClipboardMediaPreviewItem>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit
) {
    val strip = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    androidx.compose.runtime.LaunchedEffect(selectedIndex) {
        val visible = strip.layoutInfo.visibleItemsInfo
        if(visible.none { it.index == selectedIndex && it.offset >= 0 && it.offset + it.size <= strip.layoutInfo.viewportEndOffset }) {
            strip.scrollToItem((selectedIndex - visible.size / 2).coerceAtLeast(0))
        }
    }
    LazyRow(
        state = strip,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(items) { index, item ->
            val bitmap = key(item.file) {
                rememberClipboardBitmap(item.file, bitmapOverride = null)
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.White.copy(alpha = 0.10f),
                border = androidx.compose.foundation.BorderStroke(
                    width = if(index == selectedIndex) 2.dp else 1.dp,
                    color = if(index == selectedIndex) Color.White else Color.White.copy(alpha = 0.25f)
                ),
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .selectable(index == selectedIndex) { onSelected(index) }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if(bitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = bitmap,
                            contentDescription = item.thumbnailLabel,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = item.thumbnailLabel,
                            color = Color.White.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ClipboardHistoryZoomablePreviewImage(
    bitmap: ImageBitmap,
    gif: File? = null,
    onTap: () -> Unit = {},
    onZoomedChange: (Boolean) -> Unit = {},
    onRequestPrevious: () -> Unit = {},
    onRequestNext: () -> Unit = {}
) {
    val imageAspectRatio = bitmap.width.toFloat() / bitmap.height.toFloat()
    var zoom by remember(bitmap) { mutableStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }
    var zoomed by remember(bitmap) { mutableStateOf(false) }
    var edgeSwipeAccumulatedPx by remember(bitmap) { mutableStateOf(0f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val containerWidthPx = with(density) { maxWidth.toPx() }
        val containerHeightPx = with(density) { maxHeight.toPx() }
        val widthConstrained = containerWidthPx / imageAspectRatio <= containerHeightPx
        val baseImageWidthPx = if(widthConstrained) containerWidthPx else containerHeightPx * imageAspectRatio
        val baseImageHeightPx = if(widthConstrained) containerWidthPx / imageAspectRatio else containerHeightPx
        val edgeSwipeThresholdPx = with(density) { ClipboardHistoryPreviewEdgeSwipeThreshold.toPx() }

        val baseImageWidth = with(density) { baseImageWidthPx.toDp() }
        val baseImageHeight = with(density) { baseImageHeightPx.toDp() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bitmap, containerWidthPx, containerHeightPx) {
                awaitPointerEventScope {
                    while(true) {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        val shouldHandleGesture = zoomed || pressedCount > 1

                        if(shouldHandleGesture) {
                            val zoomChange = event.calculateZoom()
                            val nextZoom = (zoom * zoomChange).coerceIn(1f, 4f)
                            val nextZoomed = isClipboardHistoryPreviewZoomed(nextZoom)
                            zoom = nextZoom

                            if(zoomed != nextZoomed) {
                                zoomed = nextZoomed
                                onZoomedChange(nextZoomed)
                            }

                            offset = if(!nextZoomed) {
                                edgeSwipeAccumulatedPx = 0f
                                Offset.Zero
                            } else {
                                val pan = event.calculatePan()
                                val maxOffsetX = ((baseImageWidthPx * nextZoom) - containerWidthPx).coerceAtLeast(0f) / 2f
                                val edgeSwipeProgress = clipboardHistoryPreviewEdgeSwipeProgress(
                                    offsetX = offset.x,
                                    panX = pan.x,
                                    maxOffsetX = maxOffsetX,
                                    accumulatedPx = edgeSwipeAccumulatedPx,
                                    thresholdPx = edgeSwipeThresholdPx
                                )
                                edgeSwipeAccumulatedPx = edgeSwipeProgress.accumulatedPx
                                when(edgeSwipeProgress.direction) {
                                    ClipboardHistoryPreviewEdgeSwipe.Previous -> onRequestPrevious()
                                    ClipboardHistoryPreviewEdgeSwipe.Next -> onRequestNext()
                                    null -> {}
                                }
                                clampClipboardHistoryPreviewOffset(
                                    offset = offset + pan,
                                    zoom = nextZoom,
                                    baseImageWidthPx = baseImageWidthPx,
                                    baseImageHeightPx = baseImageHeightPx,
                                    containerWidthPx = containerWidthPx,
                                    containerHeightPx = containerHeightPx
                                )
                            }

                            event.changes
                                .filter { it.positionChanged() }
                                .forEach { it.consume() }
                        }
                    }
                }
            }
                .pointerInput(bitmap) {
                    detectTapGestures(
                        onTap = { onTap() },
                        onDoubleTap = { tap ->
                            zoom = if(zoomed) 1f else 2f
                            zoomed = zoom > 1f
                            edgeSwipeAccumulatedPx = 0f
                            offset = clampClipboardHistoryPreviewOffset(
                                Offset(containerWidthPx / 2f, containerHeightPx / 2f) - tap,
                                zoom, baseImageWidthPx, baseImageHeightPx, containerWidthPx, containerHeightPx
                            )
                            onZoomedChange(zoomed)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val imageModifier = Modifier
                .size(width = baseImageWidth, height = baseImageHeight)
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = offset.x
                    translationY = offset.y
                }
            val animation = gif?.let { key(it) { rememberGif(it) } }
            if(animation == null) {
                androidx.compose.foundation.Image(bitmap, null, imageModifier, contentScale = ContentScale.Fit)
            } else {
                AndroidView(
                    modifier = imageModifier,
                    factory = { ImageView(it) },
                    update = { it.setImageDrawable(animation) },
                    onRelease = { it.setImageDrawable(null) }
                )
                DisposableEffect(animation) {
                    animation.start()
                    onDispose { animation.stop() }
                }
            }
        }
    }
}

@Composable
private fun rememberGif(file: File): AnimatedImageDrawable? {
    val animation by produceState<AnimatedImageDrawable?>(null, file) {
        value = withContext(Dispatchers.IO) {
            try {
                ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) as? AnimatedImageDrawable
            } catch (_: IOException) {
                // Keep the decoded still when the animation is incomplete.
                null
            }
        }
    }
    return animation
}
