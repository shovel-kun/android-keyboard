package org.futo.inputmethod.latin.uix.actions.clipboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.futo.inputmethod.latin.R

@Composable
internal fun <T> ClipboardFilterStrip(
    filters: List<T>,
    selected: T,
    padding: PaddingValues = PaddingValues(),
    chip: @Composable (T) -> Unit
) {
    val index = filters.indexOf(selected)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = index)
    LaunchedEffect(index) {
        // A filter can also change from the empty state's Clear filters action.
        val layout = state.layoutInfo
        if(layout.visibleItemsInfo.none {
                it.index == index && it.offset >= 0 && it.offset + it.size <= layout.viewportEndOffset
            }) {
            state.scrollToItem(index)
        }
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth(), state = state, contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(filters) { chip(it) }
    }
}

@Composable
internal fun ClipboardFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        shape = CircleShape,
        color = if(selected) colors.primary else colors.surface,
        contentColor = if(selected) colors.onPrimary else colors.onSurface,
        border = if(selected) null else BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Row(
            Modifier.heightIn(min = 36.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leading?.invoke()
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun ClipboardSheetHeader(
    title: String,
    closeLabel: String,
    onDismiss: () -> Unit,
    enabled: Boolean = true
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss, enabled = enabled) {
            Icon(painterResource(R.drawable.close), closeLabel)
        }
    }
}

@Composable
internal fun ClipboardEmptyState(
    modifier: Modifier,
    title: String,
    body: String? = null,
    icon: Int? = null,
    loading: Boolean = false,
    actions: @Composable ColumnScope.() -> Unit = {}
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        val graphic = Modifier.padding(bottom = 6.dp).size(40.dp)
        when {
            loading -> CircularProgressIndicator(graphic, strokeWidth = 3.dp)
            icon != null -> Icon(painterResource(icon), null, graphic, tint = muted)
            else -> Icon(Icons.Default.Search, null, graphic, tint = muted)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if(body != null) {
            Text(
                body, modifier = Modifier.widthIn(max = 300.dp), style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center, color = muted
            )
        }
        actions()
    }
}

@Composable
internal fun ClipboardEmptyActions(onClearSearch: (() -> Unit)?, onClearFilters: (() -> Unit)?) {
    if(onClearSearch != null) {
        TextButton(onClick = onClearSearch) { Text(stringResource(R.string.clipboard_history_clear_search)) }
    }
    if(onClearFilters != null) {
        TextButton(onClick = onClearFilters) { Text(stringResource(R.string.clipboard_history_archive_reset_filters)) }
    }
}

internal val ClipboardTileShape = RoundedCornerShape(10.dp)
internal val ClipboardGridGap = 8.dp

@Composable
internal fun ClipboardSelectionIndicator(checked: Boolean, overMedia: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val background = when {
        checked -> colors.primary
        overMedia -> Color.Black.copy(alpha = 0.34f)
        else -> colors.surface
    }
    Box(
        Modifier.size(24.dp).background(background, CircleShape)
            .border(1.5.dp, if(overMedia) Color.White else if(checked) colors.primary else colors.outline, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if(checked) Icon(painterResource(R.drawable.check), null, Modifier.size(16.dp), tint = colors.onPrimary)
    }
}

@Composable
internal fun ClipboardDeleteButton(onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(
        onClick = onClick, enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
    ) { Text(stringResource(R.string.clipboard_history_action_delete)) }
}

@Composable
internal fun ClipboardActionBar(content: @Composable RowScope.() -> Unit) {
    Surface {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = content
            )
        }
    }
}

@Composable
internal fun ClipboardSelectionBar(
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onDelete: () -> Unit,
    actions: @Composable RowScope.() -> Unit
) {
    ClipboardActionBar {
        ClipboardSelectionAction(
            R.drawable.check,
            if(allSelected) R.string.clipboard_cleanup_deselect_all else R.string.clipboard_cleanup_select_all,
            onSelectAll
        )
        actions()
        ClipboardSelectionAction(R.drawable.trash, R.string.clipboard_history_action_delete, onDelete,
            color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun RowScope.ClipboardSelectionAction(
    icon: Int, label: Int, onClick: () -> Unit,
    rotation: Float = 0f, color: Color = MaterialTheme.colorScheme.primary
) {
    TextButton(
        onClick, Modifier.weight(1f), contentPadding = PaddingValues(vertical = 6.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = color)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(painterResource(icon), null, Modifier.size(22.dp).rotate(rotation))
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun ClipboardClipTile(
    entry: ClipboardEntry,
    state: ClipboardPreviewState,
    loading: Boolean,
    totalCount: Int?,
    selection: Boolean?,
    onSelect: () -> Unit,
    onOpen: (Int) -> Unit,
    onCopy: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit,
    onRetry: (() -> Unit)?,
    retryEnabled: Boolean,
    onRearchive: (() -> Unit)?
) {
    val context = LocalContext.current
    val files = remember(entry, state.showsEmbed) {
        when {
            entry.text == null -> listOfNotNull(entry.getFile(context))
            state.showsEmbed -> entry.getPreviewFiles(context)
            else -> emptyList()
        }
    }
    val previews = files.take(4).mapIndexedNotNull { page, file ->
        val thumbnail = key(page, file, entry.previewFetchLastAttemptAt) { rememberClipboardBitmapLoadState(file, null) }
        (thumbnail as? ClipboardBitmapLoadState.Loaded)?.let { page to it.bitmap }
    }
    val hasMedia = previews.isNotEmpty()
    val colors = MaterialTheme.colorScheme
    val title = if(state.showsEmbed) entry.previewText else null
    val canPreview = entry.backingFile != null || (state.showsEmbed && entry.previewMedia().isNotEmpty())
    var menu by remember(selection != null) { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth().clip(ClipboardTileShape)
            .then(if(selection != null) Modifier.semantics { selected = selection } else Modifier)
            .combinedClickable(
                onClick = when {
                    selection != null -> onSelect
                    canPreview -> {
                        { onOpen(entry.previewMetadata?.selectedImageIndex ?: previews.firstOrNull()?.first ?: 0) }
                    }
                    else -> onCopy
                },
                onLongClickLabel = stringResource(R.string.clipboard_history_select),
                onLongClick = onSelect
            ),
        shape = ClipboardTileShape,
        color = colors.surfaceContainer,
        border = if(selection == true) BorderStroke(2.dp, colors.primary) else null
    ) {
        Box {
            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                if(hasMedia) {
                    val blur = entry.text != null && state.embedDisplayMode == ClipboardEmbedDisplayMode.ShowEmbedBlurred
                    val image = if(blur) Modifier.blur(24.dp) else Modifier
                    val label = stringResource(R.string.clipboard_history_preview_title)
                    if(previews.size == 1) {
                        val (page, bitmap) = previews.single()
                        Box {
                            Image(
                                bitmap, label, contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)
                                    .aspectRatio(bitmap.width.toFloat() / bitmap.height).then(image)
                            )
                            if(files[page].isClipboardVideoFile()) ArchiveVideoBadge(Modifier.align(Alignment.BottomStart))
                        }
                    } else {
                        ClipboardPreviewMediaCollage(previews.size, totalCount ?: files.size) { index ->
                            val (page, bitmap) = previews[index]
                            val position = stringResource(R.string.clipboard_archive_media_position, page + 1, files.size)
                            Box(
                                if(selection != null) Modifier.fillMaxSize() else Modifier.fillMaxSize().combinedClickable(
                                    onClick = { onOpen(page) }, onClickLabel = position,
                                    onLongClickLabel = stringResource(R.string.clipboard_history_select), onLongClick = onSelect
                                )
                            ) {
                                Image(bitmap, position, Modifier.fillMaxSize().then(image), contentScale = ContentScale.Crop)
                                if(files[page].isClipboardVideoFile()) ArchiveVideoBadge(Modifier.align(Alignment.BottomStart))
                            }
                        }
                    }
                } else if(loading) {
                    Box(Modifier.fillMaxWidth().heightIn(min = 100.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                }
                val text = title ?: entry.text?.takeUnless { hasMedia }
                if(!text.isNullOrBlank() && !loading) {
                    Text(
                        sanitizeClipboardText(text, 160),
                        modifier = Modifier.padding(
                            start = 12.dp, top = if(!hasMedia && entry.pinned) 34.dp else 10.dp,
                            end = if(hasMedia) 12.dp else 40.dp, bottom = if(title == null) 12.dp else 0.dp
                        ),
                        style = if(title != null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                        maxLines = if(title != null) 3 else 8, overflow = TextOverflow.Ellipsis
                    )
                } else if(entry.text == null && !loading && !hasMedia) {
                    Icon(painterResource(R.drawable.image), stringResource(R.string.clipboard_history_preview_title),
                        Modifier.padding(12.dp), tint = colors.onSurfaceVariant)
                }
                if(entry.text != null && (title != null || hasMedia)) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            entry.text, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                        )
                        if(canPreview && selection == null) {
                            IconButton(onClick = onCopy) {
                                Icon(painterResource(R.drawable.copy), stringResource(R.string.clipboard_history_copy_text),
                                    Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            val overlay = if(hasMedia) Modifier.background(Color.Black.copy(alpha = 0.60f), CircleShape) else Modifier
            if(entry.pinned) {
                Icon(painterResource(R.drawable.push_pin), stringResource(R.string.clipboard_history_filter_pinned),
                    Modifier.padding(7.dp).then(overlay).padding(5.dp).size(16.dp),
                    tint = if(hasMedia) Color.White else colors.primary)
            }
            Box(Modifier.align(Alignment.TopEnd)) {
                if(selection != null) {
                    Box(Modifier.padding(8.dp)) { ClipboardSelectionIndicator(selection, hasMedia) }
                } else {
                    IconButton(onClick = { menu = true }) {
                        Icon(painterResource(R.drawable.more_horizontal), stringResource(R.string.clipboard_archive_more),
                            overlay.padding(5.dp).size(18.dp), tint = if(hasMedia) Color.White else colors.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(if(entry.pinned) R.string.clipboard_history_action_unpin else R.string.clipboard_history_action_pin)) },
                            onClick = { menu = false; onPin() }
                        )
                        if(onRetry != null) DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_clipboard_manager_retry_preview)) },
                            enabled = retryEnabled, onClick = { menu = false; onRetry() }
                        )
                        if(onRearchive != null) DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_clipboard_manager_rearchive)) },
                            onClick = { menu = false; onRearchive() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.clipboard_history_action_delete), color = colors.error) },
                            onClick = { menu = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ClipboardArchiveSelectionBar(
    selectedCount: Int,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onCopy: () -> Unit,
    onRetry: (() -> Unit)?,
    onDelete: () -> Unit
) {
    ClipboardSelectionBar(allSelected, onSelectAll, onDelete) {
        ClipboardSelectionAction(R.drawable.link,
            if(selectedCount == 1) R.string.clipboard_history_copy_link else R.string.clipboard_archive_copy_links, onCopy)
        if(onRetry != null) ClipboardSelectionAction(R.drawable.refresh_cw, R.string.clipboard_archive_retry_short, onRetry)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClipboardReadingSheet(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val density = LocalDensity.current
    val state = if(LocalInspectionMode.current) remember(density) {
        SheetState(skipPartiallyExpanded = true, density = density, initialValue = SheetValue.Expanded)
    } else rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            ClipboardSheetHeader(title, stringResource(R.string.clipboard_ocr_close), onDismiss)
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                content = content
            )
            ClipboardSheetFooter(actions)
        }
    }
}

@Composable
internal fun ClipboardSheetFooter(actions: @Composable RowScope.() -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically, content = actions
    )
}
