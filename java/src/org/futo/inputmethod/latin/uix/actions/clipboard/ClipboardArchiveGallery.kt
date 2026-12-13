package org.futo.inputmethod.latin.uix.actions.clipboard

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.launch
import org.futo.inputmethod.latin.R

private fun ClipboardArchiveGalleryItem.preview() = ClipboardMediaPreviewItem(file, position.toString())

@Composable
internal fun ClipboardArchiveGallery(
    session: ArchiveGallerySession,
    posts: List<ClipboardLinkArchive>,
    activity: ClipboardArchiveActivitySnapshot,
    itemsFor: (ClipboardLinkArchive) -> List<ClipboardArchiveGalleryItem>,
    onDismiss: () -> Unit,
    onRetry: ((ClipboardLinkArchive) -> Unit)?,
    onTagImage: (String, Int) -> Unit,
    extracting: Set<ClipboardOcrRequest>,
    onExtractText: (String, Int) -> Unit,
    onDelete: (ClipboardLinkArchive) -> Unit,
    onShare: (ClipboardArchiveGalleryItem) -> Unit
) {
    val index = remember(posts) { ArchiveGalleryIndex(posts) }
    val initial = remember(session) { index.startPage(session) }
    val pager = rememberPagerState(initial) { index.size }
    val current = index.page(pager.currentPage.coerceAtMost(index.size - 1))
    val archive = current.archive
    val items = remember(archive) { itemsFor(archive) }
    val item = items.getOrNull(current.offset)
    val tweet = archive.textOnlyTweet()
    val loading = archive.key in activity.loadingArchiveKeys
    val progress = activity.progressByArchiveKey[archive.key]
    val retry = onRetry?.takeIf { archive.hasRetryableMedia() || archive.canRefetchManifest() }
    var menu by remember(archive.key, current.offset) { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var showOcr by remember { mutableStateOf(false) }
    val running = extracting.any { it.archiveKey == archive.key && it.sourceIndex == item?.media?.sourceIndex }

    @Composable
    fun mediaAt(page: Int): ClipboardArchiveGalleryItem? {
        val target = index.page(page)
        val pages = if(target.archive.key == archive.key) items else remember(target.archive) { itemsFor(target.archive) }
        return pages.getOrNull(target.offset)
    }

    ClipboardMediaViewer(
        pager = pager,
        title = if(tweet != null) archive.byline() else archive.displayTitle(),
        subtitle = if(tweet != null) null else archive.byline(),
        status = if(items.isNotEmpty() && (loading || archive.displayStatus() != ClipboardArchiveDisplayStatus.Complete)) {
            archiveSavedCountLabel(archive.savedMediaCount(), archive.expectedMediaCount(), progress)
        } else null,
        thumbnails = remember(items) { items.map { it.preview() } },
        start = current.start,
        video = item?.file?.takeIf { it.isClipboardVideoFile() },
        onDismiss = onDismiss,
        pageKey = { page -> index.page(page).let { it.archive.key + ":" + it.offset } },
        itemAt = { mediaAt(it)?.preview() },
        placeholder = { page, _ ->
            val missing = mediaAt(page)
            val text = index.page(page).archive.textOnlyTweet()
            when {
                text != null -> SelectionContainer(
                    Modifier.widthIn(max = 600.dp).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    Text(text, color = Color.White, style = MaterialTheme.typography.bodyLarge)
                }
                missing == null -> ClipboardArchiveGalleryPlaceholder(stringResource(R.string.clipboard_history_archive_no_media))
                missing.file != null -> ClipboardArchiveGalleryPlaceholder(stringResource(R.string.clipboard_history_archive_unavailable))
                else -> ClipboardArchiveGalleryPlaceholder(missing)
            }
        },
        headerActions = {
            IconButton(onClick = { details = true }) {
                Icon(Icons.Default.Info, stringResource(R.string.clipboard_history_archive_details_action), tint = Color.White)
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Default.MoreVert, stringResource(R.string.clipboard_archive_more), tint = Color.White)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if(retry != null && item?.file != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.clipboard_archive_retry)) },
                            enabled = !loading,
                            onClick = {
                                menu = false
                                retry(archive)
                            }
                        )
                    }
                    if(item?.media?.status == ClipboardArchiveMediaStatus.Saved) {
                        val tagged = item.media.imageTagging?.let { it.failure == null } == true
                        DropdownMenuItem(
                            text = {
                                val video = item.file?.isClipboardVideoFile() == true
                                Text(stringResource(when {
                                    video && tagged -> R.string.clipboard_retag_thumbnail
                                    video -> R.string.clipboard_tag_thumbnail
                                    tagged -> R.string.clipboard_history_retag_image
                                    else -> R.string.clipboard_history_tag_image
                                }))
                            },
                            enabled = !loading,
                            onClick = {
                                menu = false
                                onTagImage(archive.key, item.media.sourceIndex)
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.clipboard_archive_delete_post), color = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menu = false
                            onDelete(archive)
                        }
                    )
                }
            }
        },
        actions = {
            if(tweet != null) {
                val context = LocalContext.current
                GalleryAction(R.drawable.copy, R.string.clipboard_history_copy_text) { copyClipboardText(context, tweet) }
            }
            if(item?.file == null && !loading && retry != null) {
                GalleryAction(R.drawable.refresh_cw, R.string.clipboard_archive_retry) { retry(archive) }
            }
            ClipboardViewerCopyActions(
                item?.file?.let { ClipboardPreviewShareTarget(it, archiveMediaShareMimeType(item.media, it)) },
                archive.sourceUrl
            )
            if(item?.isShareable == true) {
                GalleryAction(R.drawable.clipboard_share, R.string.clipboard_archive_share) { onShare(item) }
            }
            if(item != null && item.media.canExtractText()) {
                GalleryAction(R.drawable.file_text, R.string.clipboard_archive_ocr) {
                    showOcr = true
                    if(!running && item.media.ocr == null) onExtractText(archive.key, item.media.sourceIndex)
                }
            }
        }
    )

    if(showOcr && item != null) {
        ClipboardOcrSheet(item.media.ocr, running,
            onExtract = { onExtractText(archive.key, item.media.sourceIndex) },
            onDismiss = { showOcr = false })
    }
    if(details) {
        if(item?.hasFailureDetails == true) {
            ClipboardArchiveFailureDetailsSheet(item, onDismiss = { details = false })
        } else {
            ClipboardArchiveMetadataDetailsSheet(archive, onDismiss = { details = false })
        }
    }

}

@Composable
internal fun RowScope.GalleryAction(icon: Int, label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    val foreground = if(enabled) Color.White else Color.Gray
    if(LocalConfiguration.current.screenHeightDp < 480) {
        IconButton(onClick = onClick, enabled = enabled) {
            Icon(painterResource(icon), stringResource(label), tint = foreground)
        }
        return
    }
    Column(
        modifier = Modifier.weight(1f, fill = false).widthIn(max = 112.dp).fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            painterResource(icon), contentDescription = null, tint = foreground,
            modifier = Modifier.size(44.dp).background(Color.White.copy(alpha = 0.12f), CircleShape).padding(11.dp)
        )
        Text(stringResource(label), color = foreground, style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center)
    }
}

@Composable
internal fun ClipboardMediaViewer(
    pager: PagerState,
    title: String,
    thumbnails: List<ClipboardMediaPreviewItem>,
    video: File?,
    onDismiss: () -> Unit,
    itemAt: @Composable (Int) -> ClipboardMediaPreviewItem?,
    placeholder: @Composable (Int, ClipboardMediaPreviewItem?) -> Unit,
    subtitle: String? = null,
    status: String? = null,
    start: Int = 0,
    pageKey: ((Int) -> Any)? = null,
    headerActions: @Composable RowScope.() -> Unit = {},
    actions: @Composable RowScope.() -> Unit
) {
    var chrome by remember { mutableStateOf(true) }
    var expandedVideo by remember(video) { mutableStateOf(false) }
    var headerHeight by remember { mutableIntStateOf(0) }
    var footerHeight by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val showActions = chrome && !expandedVideo
    val shortWindow = LocalConfiguration.current.screenHeightDp < 480
    val offset = if(thumbnails.isEmpty()) 0 else (pager.currentPage - start).coerceIn(thumbnails.indices)
    val position = if(thumbnails.size > 1) {
        stringResource(R.string.clipboard_archive_media_position, offset + 1, thumbnails.size)
    } else null
    val strip: @Composable () -> Unit = {
        ClipboardMediaPreviewThumbnailStrip(
            items = thumbnails, selectedIndex = offset,
            onSelected = { scope.launch { pager.animateScrollToPage(start + it) } }
        )
    }
    BackHandler(enabled = expandedVideo) { expandedVideo = false }
    val shade = Color.Black.copy(alpha = 0.86f)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        ClipboardMediaPreviewPager(
            pagerState = pager, pageKey = pageKey, itemAt = itemAt,
            modifier = Modifier.fillMaxSize(),
            videoModifier = if(showActions) {
                Modifier.padding(bottom = with(LocalDensity.current) { footerHeight.toDp() })
            } else Modifier.safeDrawingPadding(),
            onMediaTap = { chrome = !chrome },
            placeholder = { page, item ->
                val inset = when {
                    item != null -> Modifier
                    !showActions -> Modifier.safeDrawingPadding()
                    else -> with(LocalDensity.current) {
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .padding(top = headerHeight.toDp(), bottom = footerHeight.toDp())
                    }
                }
                Box(inset, contentAlignment = Alignment.Center) { placeholder(page, item) }
            }
        )
        AnimatedVisibility(showActions, enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier.fillMaxWidth().onSizeChanged { headerHeight = it.height }
                    .background(Brush.verticalGradient(listOf(shade, Color.Transparent)))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(top = 6.dp, bottom = if(shortWindow) 14.dp else 32.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.clipboard_ocr_close), tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White,
                        maxLines = if(shortWindow) 1 else 2, overflow = TextOverflow.Ellipsis)
                    if(!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.82f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if(status != null) Text(status, style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
                if(video != null) IconButton(onClick = { expandedVideo = true }) {
                    Icon(painterResource(R.drawable.maximize),
                        stringResource(R.string.clipboard_history_video_fullscreen), tint = Color.White)
                }
                headerActions()
            }
        }
        AnimatedVisibility(showActions, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Column(
                Modifier.fillMaxWidth()
                    .onSizeChanged { footerHeight = it.height }
                    .background(Brush.verticalGradient(listOf(Color.Transparent, shade, Color.Black)))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(top = if(shortWindow) 14.dp else 36.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if(shortWindow && position != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(position, color = Color.White, style = MaterialTheme.typography.labelMedium)
                        Box(Modifier.weight(1f)) { strip() }
                        Row(content = actions)
                    }
                } else {
                    if(position != null) {
                        Text(position, color = Color.White, style = MaterialTheme.typography.labelMedium)
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { strip() }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, content = actions)
                }
            }
        }
        if(video != null && !showActions) {
            IconButton(
                modifier = Modifier.safeDrawingPadding().padding(8.dp).background(shade, CircleShape),
                onClick = { expandedVideo = false; chrome = true }
            ) {
                Icon(painterResource(R.drawable.close), stringResource(R.string.clipboard_ocr_close), tint = Color.White)
            }
        }
    }
}
