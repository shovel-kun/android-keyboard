package org.futo.inputmethod.latin.uix.actions.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.io.File
import org.futo.inputmethod.latin.R

private val ClipboardArchiveCardSingleImageMaxHeight = 420.dp

internal class ArchiveDeleteRequest(val posts: List<ClipboardLinkArchive>) {
    constructor(post: ClipboardLinkArchive) : this(listOf(post))
    val keys = posts.mapTo(mutableSetOf()) { it.key }
}

@Composable
internal fun ClipboardArchiveDownloadsScreen(
    items: List<ClipboardArchiveDownloadListItem>,
    previews: Map<String, List<File>>,
    providerFilter: ClipboardArchiveProviderFilter,
    modifier: Modifier = Modifier,
    onProviderFilterSelected: (ClipboardArchiveProviderFilter) -> Unit,
    /** Null hides every retry button (offline mode). */
    onRetry: ((ClipboardArchiveDownloadListItem) -> Unit)?,
    onDelete: (ClipboardArchiveDownloadListItem) -> Unit,
    onRetryAll: ((List<ClipboardArchiveDownloadListItem>) -> Unit)?,
    onStop: (ClipboardArchiveDownloadListItem) -> Unit,
    onStopAll: (List<ClipboardArchiveDownloadListItem>) -> Unit
) {
    var removal by remember { mutableStateOf<ClipboardArchiveDownloadListItem?>(null) }
    removal?.let { item ->
        AlertDialog(
            onDismissRequest = { removal = null },
            title = { Text(stringResource(R.string.clipboard_download_remove_title)) },
            text = { Text(stringResource(R.string.clipboard_download_remove_body, item.position, item.mediaCount, item.title)) },
            confirmButton = {
                ClipboardDeleteButton({ removal = null; onDelete(item) }, enabled = item in items)
            },
            dismissButton = {
                TextButton(onClick = { removal = null }) {
                    Text(stringResource(R.string.action_clipboard_manager_cancel_action_button))
                }
            }
        )
    }
    val filteredItems = items.filter { it.matchesProviderFilter(providerFilter) }
    if(items.isEmpty()) {
        ClipboardEmptyState(
            modifier = modifier, title = stringResource(R.string.clipboard_downloads_empty_title),
            body = stringResource(R.string.clipboard_history_downloads_empty), icon = R.drawable.clipboard_download
        )
        return
    }
    val presentation = archiveDownloadPresentation(filteredItems)

    Column(modifier.padding(horizontal = 12.dp)) {
        ClipboardArchiveDownloadProviderFilterRow(providerFilter, onProviderFilterSelected)
        if(filteredItems.isEmpty()) {
            ClipboardEmptyState(Modifier.weight(1f), stringResource(R.string.clipboard_downloads_no_matches)) {
                ClipboardEmptyActions(null) { onProviderFilterSelected(ClipboardArchiveProviderFilter.All) }
            }
        } else {
            val activeTitle = stringResource(R.string.clipboard_history_downloads_section_active)
            val waitingTitle = stringResource(R.string.clipboard_history_downloads_section_waiting)
            val attentionTitle = stringResource(R.string.clipboard_history_downloads_section_attention)
            key(providerFilter) {
                LazyColumn(Modifier.fillMaxSize()) {
                    fun section(title: String, group: List<ClipboardArchiveDownloadListItem>) {
                        if(group.isEmpty()) return
                        val active = group.filter { it.canStop }
                        val retryable = group.filter { it.canRetry }
                        item(key = "section:$title") {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if(group.size == 1) title else "$title · ${group.size}", Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium)
                                if(active.size > 1) TextButton(onClick = { onStopAll(active) }) {
                                    Text(stringResource(R.string.clipboard_history_downloads_stop_all))
                                }
                                if(onRetryAll != null && retryable.size > 1) TextButton(onClick = { onRetryAll(retryable) }) {
                                    Text(stringResource(R.string.clipboard_history_downloads_retry_all))
                                }
                            }
                        }
                        items(group, key = { "${it.archiveKey}:${it.sourceIndex}:${it.sourceUrl}" }) { item ->
                            ClipboardArchiveDownloadRow(
                                item = item, preview = previews[item.archiveKey]?.firstOrNull(),
                                onRetry = onRetry?.let { retry -> { retry(item) } },
                                onDelete = { if(item.mediaCount == 1) onDelete(item) else removal = item },
                                onStop = { onStop(item) }
                            )
                        }
                    }
                    section(activeTitle, presentation.groups.active)
                    section(waitingTitle, presentation.groups.waiting)
                    section(attentionTitle, presentation.groups.needsAttention)
                }
            }
        }
    }
}

@Composable
private fun ClipboardArchiveDownloadProviderFilterRow(
    providerFilter: ClipboardArchiveProviderFilter,
    onProviderFilterSelected: (ClipboardArchiveProviderFilter) -> Unit
) {
    ClipboardFilterStrip(ClipboardArchiveProviderFilter.entries, providerFilter) { filter ->
        ClipboardFilterChip(filter.labelText(), filter == providerFilter, { onProviderFilterSelected(filter) })
    }
}

@Composable
private fun ClipboardArchiveDownloadRow(
    item: ClipboardArchiveDownloadListItem,
    preview: File?,
    onRetry: (() -> Unit)?,
    onDelete: () -> Unit,
    onStop: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.padding(end = 12.dp).size(56.dp).clip(ClipboardTileShape).background(colors.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            val bitmap = preview?.let { key(it) { rememberClipboardBitmapLoadState(it, null) } }
            if(bitmap is ClipboardBitmapLoadState.Loaded) {
                Image(bitmap.bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                val icon = item.provider.providerIconRes()
                if(icon == R.drawable.link) {
                    Icon(painterResource(icon), item.providerLabel, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
                } else {
                    Image(painterResource(icon), item.providerLabel, Modifier.size(28.dp))
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            val position = if(item.mediaCount > 1) stringResource(
                R.string.clipboard_archive_media_position, item.position, item.mediaCount
            ) else null
            Text(
                listOfNotNull(item.subtitle?.takeIf { it != item.title }, item.providerLabel).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if(position != null) Text(position, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            item.progress?.let {
                Text(archiveDownloadProgressLabel(it), style = MaterialTheme.typography.bodySmall)
                ClipboardArchiveDownloadProgressIndicator(it)
            }
            if(item.status != ClipboardArchiveDownloadRowStatus.Active) {
                item.failureSummaryLabelRes?.let {
                    Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = colors.error)
                }
                item.lastAttemptAtEpochMs?.let {
                    Text(stringResource(R.string.clipboard_history_downloads_last_attempt, it.archiveReadableDateTime()),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                item.retryAvailableAtEpochMs?.let {
                    Text(stringResource(R.string.clipboard_history_downloads_retry_available, it.archiveReadableDateTime()),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
        if(item.canStop) {
            IconButton(onClick = onStop) {
                Icon(painterResource(R.drawable.close), stringResource(R.string.clipboard_history_downloads_stop))
            }
        } else if(item.canRetry && onRetry != null) {
            IconButton(onClick = onRetry) {
                Icon(painterResource(R.drawable.refresh_cw), stringResource(R.string.clipboard_archive_retry), tint = colors.primary)
            }
        }
        if(item.status == ClipboardArchiveDownloadRowStatus.Failed) {
            IconButton(onClick = onDelete) {
                Icon(painterResource(R.drawable.trash), stringResource(
                    if(item.mediaCount == 1) R.string.clipboard_archive_delete_post else R.string.action_clipboard_manager_remove_item
                ),
                    tint = colors.error)
            }
        }
    }
}

@Composable
private fun archiveDownloadProgressLabel(progress: ClipboardArchiveDownloadProgress): String {
    val percent = progress.progressPercent()
    val completed = formatClipboardStorageBytes(progress.completedBytes)
    val total = progress.totalBytes?.let { formatClipboardStorageBytes(it) }
    return when {
        percent != null && total != null -> stringResource(
            R.string.clipboard_history_downloads_progress_known,
            completed,
            total,
            percent
        )
        total != null -> stringResource(
            R.string.clipboard_history_downloads_progress_unknown_percent,
            completed,
            total
        )
        else -> stringResource(R.string.clipboard_history_downloads_progress_bytes, completed)
    }
}

internal fun shareArchiveMedia(
    context: Context,
    item: ClipboardArchiveGalleryItem
) {
    val targetFile = item.file?.takeIf { it.isFile } ?: return
    shareMediaFile(context, targetFile, archiveMediaShareMimeType(item.media, targetFile))
}

@Composable
internal fun ClipboardArchiveBackfillStatus(
    remainingCount: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.clipboard_history_archive_backfill_saving),
                    style = MaterialTheme.typography.labelMedium
                )
                if(remainingCount > 0) {
                    Text(
                        text = stringResource(
                            R.string.clipboard_history_archive_backfill_remaining,
                            remainingCount
                        ),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun ClipboardImageTaggingStatus(
    state: ClipboardImageTaggingState,
    onDownloadModel: () -> Unit,
    modifier: Modifier = Modifier
) {
    if(state.remainingCount == 0) return
    val model = state.model
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        when(model) {
            ClipboardImageTagModelState.Ready -> ClipboardImageTaggingProgress(
                title = stringResource(R.string.clipboard_history_image_tagging),
                detail = stringResource(
                    R.string.clipboard_history_image_tagging_remaining,
                    state.remainingCount
                ),
                progress = null
            )
            is ClipboardImageTagModelState.Downloading -> ClipboardImageTaggingProgress(
                title = stringResource(R.string.clipboard_tag_model_downloading),
                detail = stringResource(
                    R.string.clipboard_tag_model_progress,
                    formatClipboardStorageBytes(model.completedBytes),
                    formatClipboardStorageBytes(model.totalBytes)
                ),
                progress = model.completedBytes.toFloat() / model.totalBytes
            )
            ClipboardImageTagModelState.WaitingForWifi -> ClipboardImageTagModelNotice(
                text = stringResource(R.string.clipboard_tag_model_waiting_for_wifi),
                action = stringResource(R.string.clipboard_tag_model_download_now),
                onAction = onDownloadModel
            )
            ClipboardImageTagModelState.Offline -> ClipboardImageTagModelNotice(
                text = stringResource(R.string.clipboard_tag_model_offline)
            )
            ClipboardImageTagModelState.Failed -> ClipboardImageTagModelNotice(
                text = stringResource(R.string.clipboard_tag_model_failed),
                action = stringResource(R.string.clipboard_history_archive_status_retry),
                onAction = onDownloadModel
            )
        }
    }
}

@Composable
private fun ClipboardImageTaggingProgress(title: String, detail: String, progress: Float?) {
    Column(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            Text(text = detail, style = MaterialTheme.typography.labelSmall)
        }
        if(progress == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ClipboardImageTagModelNotice(
    text: String,
    action: String? = null,
    onAction: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = 12.dp, end = if(action == null) 12.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.weight(1f)
        )
        if(action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
internal fun ClipboardArchiveFilterButton(
    filtersActive: Boolean,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick) {
        BadgedBox(
            badge = {
                if(filtersActive) {
                    Badge(containerColor = MaterialTheme.colorScheme.primary)
                }
            }
        ) {
            Icon(
                painter = painterResource(R.drawable.clipboard_filter),
                tint = if(filtersActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                contentDescription = stringResource(R.string.clipboard_history_archive_filter_open)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClipboardArchiveFilterSheet(
    providerFilter: ClipboardArchiveProviderFilter,
    statusFilter: ClipboardArchiveStatusFilter,
    mediaFilter: ClipboardMediaFilter,
    colorFilter: ClipboardArchiveColorFilter,
    sortMode: ClipboardArchiveSortMode,
    sortDirection: ClipboardArchiveSortDirection,
    onProviderFilterSelected: (ClipboardArchiveProviderFilter) -> Unit,
    onStatusFilterSelected: (ClipboardArchiveStatusFilter) -> Unit,
    onMediaFilterSelected: (ClipboardMediaFilter) -> Unit,
    onColorFilterSelected: (ClipboardArchiveColorFilter) -> Unit,
    onSortModeSelected: (ClipboardArchiveSortMode) -> Unit,
    onSortDirectionSelected: (ClipboardArchiveSortDirection) -> Unit,
    onResetFilters: () -> Unit,
    onDismiss: () -> Unit,
    resultCount: Int?,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
) {
    val filtersActive = providerFilter != ClipboardArchiveProviderFilter.All ||
        statusFilter != ClipboardArchiveStatusFilter.All ||
        mediaFilter != ClipboardMediaFilter.All ||
        colorFilter != ClipboardArchiveColorFilter.All

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            ClipboardSheetHeader(
                title = stringResource(R.string.clipboard_history_archive_filters_title),
                closeLabel = stringResource(R.string.clipboard_filters_close),
                onDismiss = onDismiss
            )
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                ClipboardArchiveFilterGroup(
                    title = stringResource(R.string.clipboard_history_archive_filter_provider),
                    labels = ClipboardArchiveProviderFilter.entries.map { it to it.labelText() },
                    selected = providerFilter,
                    initiallyExpanded = true,
                    onSelected = onProviderFilterSelected
                )
                ClipboardArchiveFilterGroup(
                    title = stringResource(R.string.clipboard_history_archive_filter_status),
                    labels = ClipboardArchiveStatusFilter.entries.map { it to it.labelText() },
                    selected = statusFilter,
                    onSelected = onStatusFilterSelected
                )
                ClipboardArchiveFilterGroup(
                    title = stringResource(R.string.clipboard_history_archive_filter_media),
                    labels = ClipboardMediaFilter.entries.map { it to stringResource(it.labelRes) },
                    selected = mediaFilter,
                    onSelected = onMediaFilterSelected
                )
                ClipboardArchiveFilterGroup(
                    title = stringResource(R.string.clipboard_history_archive_filter_color),
                    labels = ClipboardArchiveColorFilter.entries.map { it to stringResource(it.labelRes) },
                    selected = colorFilter,
                    onSelected = onColorFilterSelected,
                    swatchColor = { it.swatchArgb?.let(::Color) }
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                ClipboardArchiveFilterGroup(
                    title = stringResource(R.string.clipboard_history_archive_filter_sort),
                    labels = ClipboardArchiveSortMode.entries.map { it to it.labelText() },
                    selected = sortMode,
                    onSelected = onSortModeSelected
                )
                ClipboardArchiveFilterGroup(
                    title = stringResource(R.string.clipboard_history_archive_filter_order),
                    labels = ClipboardArchiveSortDirection.entries.map { it to it.labelText() },
                    selected = sortDirection,
                    onSelected = onSortDirectionSelected
                )
            }
            ClipboardSheetFooter {
                TextButton(onClick = onResetFilters, enabled = filtersActive) {
                    Text(stringResource(
                        if(LocalDensity.current.fontScale > 1.3f) R.string.clipboard_filters_clear_short
                        else R.string.clipboard_history_archive_reset_filters
                    ))
                }
                Button(
                    onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        if(resultCount != null && resultCount > 0) {
                            pluralStringResource(R.plurals.clipboard_show_posts, resultCount, resultCount)
                        } else stringResource(R.string.clipboard_history_archive_filter_done),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ClipboardArchiveFilterGroup(
    title: String,
    labels: List<Pair<T, String>>,
    selected: T,
    onSelected: (T) -> Unit,
    initiallyExpanded: Boolean = false,
    swatchColor: (T) -> Color? = { null }
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val value = labels.first { it.first == selected }.second
    val state = stringResource(if(expanded) R.string.clipboard_filters_expanded else R.string.clipboard_filters_collapsed)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .semantics { stateDescription = state }
            .clickable(role = Role.Button) { expanded = !expanded }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if(!expanded) {
            Row(
                Modifier.weight(1.3f),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                swatchColor(selected)?.let { FilterSwatch(it) }
                Text(value, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
            }
        }
        Icon(
            painterResource(if(expanded) R.drawable.chevron_up else R.drawable.chevron_down),
            contentDescription = null, modifier = Modifier.size(20.dp)
        )
    }
    if(expanded) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(if(LocalDensity.current.fontScale > 1.2f) 8.dp else 0.dp)
        ) {
            labels.forEach { (option, label) ->
                ClipboardFilterChip(label, selected == option, { onSelected(option) }) {
                    swatchColor(option)?.let { FilterSwatch(it) }
                }
            }
        }
    }
}

@Composable
private fun FilterSwatch(color: Color) {
    Box(Modifier.size(16.dp).background(color, CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
}

@Composable
private fun ClipboardArchiveProviderFilter.labelText(): String = stringResource(labelRes())

@Composable
private fun ClipboardArchiveStatusFilter.labelText(): String = when (this) {
    ClipboardArchiveStatusFilter.All -> stringResource(R.string.clipboard_history_archive_filter_all)
    ClipboardArchiveStatusFilter.Complete -> stringResource(R.string.clipboard_history_archive_filter_complete)
    ClipboardArchiveStatusFilter.Partial -> stringResource(R.string.clipboard_history_archive_filter_partial)
    ClipboardArchiveStatusFilter.FailedInProgress -> stringResource(R.string.clipboard_history_archive_filter_attention)
}

@Composable
private fun ClipboardArchiveSortMode.labelText(): String = when (this) {
    ClipboardArchiveSortMode.ClipDate -> stringResource(R.string.clipboard_history_archive_sort_clip_date)
    ClipboardArchiveSortMode.ArchiveAdded -> stringResource(R.string.clipboard_history_archive_sort_archive_added)
    ClipboardArchiveSortMode.LastUpdated -> stringResource(R.string.clipboard_history_archive_sort_last_updated)
    ClipboardArchiveSortMode.PostDate -> stringResource(R.string.clipboard_history_archive_sort_post_date)
    ClipboardArchiveSortMode.Status -> stringResource(R.string.clipboard_history_archive_sort_status)
}

@Composable
private fun ClipboardArchiveSortDirection.labelText(): String = when (this) {
    ClipboardArchiveSortDirection.Descending -> stringResource(R.string.clipboard_history_archive_sort_descending)
    ClipboardArchiveSortDirection.Ascending -> stringResource(R.string.clipboard_history_archive_sort_ascending)
}

@Composable
private fun ClipboardArchiveDisplayStatus.labelText(): String = when (this) {
    ClipboardArchiveDisplayStatus.Complete -> stringResource(R.string.clipboard_history_archive_status_complete)
    ClipboardArchiveDisplayStatus.Saving -> stringResource(R.string.clipboard_history_archive_status_saving)
    ClipboardArchiveDisplayStatus.Waiting -> stringResource(R.string.clipboard_history_archive_status_waiting)
    ClipboardArchiveDisplayStatus.Partial -> stringResource(R.string.clipboard_history_archive_status_partial)
    ClipboardArchiveDisplayStatus.Failed -> stringResource(R.string.clipboard_history_archive_status_failed)
    ClipboardArchiveDisplayStatus.Retry -> stringResource(R.string.clipboard_history_archive_status_retry)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ClipboardArchiveCard(
    archive: ClipboardLinkArchive,
    previewFiles: List<File>,
    loading: Boolean,
    progress: ClipboardArchiveDownloadProgress?,
    compact: Boolean,
    onOpen: (Int) -> Unit,
    onRetry: (() -> Unit)?,
    selected: Boolean?,
    onSelect: () -> Unit
) {
    val tiles = remember(archive, previewFiles) { archive.previewTiles(previewFiles) }
    val tweet = archive.textOnlyTweet()
    val status = archive.displayStatus(loading)
    val selectLabel = stringResource(R.string.clipboard_history_select)
    val shape = if(compact) RoundedCornerShape(4.dp) else ClipboardTileShape
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .then(if(selected != null) Modifier.semantics { this.selected = selected } else Modifier)
            .combinedClickable(
                onClick = {
                    if(selected != null) onSelect()
                    else onOpen(tiles.firstOrNull { it.file != null }?.page ?: 0)
                },
                onLongClickLabel = selectLabel, onLongClick = onSelect
            )
    ) {
        Box(Modifier.fillMaxWidth().clip(shape)
            .then(if(selected == true) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)) {
            val hasPreview = tiles.any { it.file != null }
            val statusTile = if(status == ClipboardArchiveDisplayStatus.Complete) null
                else tiles.statusTileIndex(archive.media.size)
            if(tweet != null) {
                Text(
                    tweet,
                    modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(if(compact) 8.dp else 12.dp)
                        .padding(end = if(selected != null) 28.dp else 0.dp),
                    style = if(compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    maxLines = if(compact) 5 else 8, overflow = TextOverflow.Ellipsis
                )
            } else if(!hasPreview) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1.8f).background(MaterialTheme.colorScheme.surfaceContainer),
                    contentAlignment = Alignment.Center
                ) {
                    ArchiveMediaStatus(archive, status, progress, compact, onRetry)
                }
            } else if(tiles.size == 1) {
                val file = tiles.single().file
                val state = key(file) { rememberClipboardBitmapLoadState(file, null) }
                if(state is ClipboardBitmapLoadState.Loaded) {
                    val bitmap = state.bitmap
                    Image(
                        bitmap, archive.displayTitle(), contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = ClipboardArchiveCardSingleImageMaxHeight)
                            .aspectRatio(bitmap.width.toFloat() / bitmap.height)
                    )
                    if(file?.isClipboardVideoFile() == true) ArchiveVideoBadge(Modifier.align(Alignment.BottomStart))
                } else {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(1.8f).background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        if(state == ClipboardBitmapLoadState.Unavailable) {
                            ArchivePreviewPlaceholder(file, R.string.clipboard_history_archive_unavailable)
                        }
                    }
                }
            } else {
                ClipboardPreviewMediaCollage(itemCount = tiles.size, totalMediaCount = archive.media.size) { index ->
                    val tile = tiles[index]
                    val label = stringResource(R.string.clipboard_archive_media_position, tile.page + 1, archive.media.size)
                    val state = key(tile.file) { rememberClipboardBitmapLoadState(tile.file, null) }
                    Box(
                        modifier = if(selected != null) Modifier.fillMaxSize() else Modifier.fillMaxSize().combinedClickable(
                            onClick = { onOpen(tile.page) }, onClickLabel = label,
                            onLongClickLabel = selectLabel, onLongClick = onSelect
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        if(state is ClipboardBitmapLoadState.Loaded) {
                            Image(state.bitmap, label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            if(tile.file?.isClipboardVideoFile() == true) ArchiveVideoBadge(Modifier.align(Alignment.BottomStart))
                        } else if(index == statusTile) {
                            ArchiveMediaStatus(archive, status, progress, compact, onRetry)
                        } else if(state == ClipboardBitmapLoadState.Unavailable && (index != 3 || archive.media.size <= 4)) {
                            ArchivePreviewPlaceholder(tile.file, archiveCardMediaPlaceholderLabelRes(status))
                        }
                    }
                }
            }
            if(selected != null) {
                Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                    ClipboardSelectionIndicator(selected, overMedia = true)
                }
            } else if(hasPreview && statusTile == null && status != ClipboardArchiveDisplayStatus.Complete) {
                Box(Modifier.align(Alignment.TopEnd)) {
                    ArchiveMediaStatus(archive, status, progress, compact, onRetry, overlay = true)
                }
            }
        }
        if(!compact) {
            Column(Modifier.padding(start = 3.dp, end = 3.dp, top = 5.dp)) {
                if(tweet == null) Text(
                    archive.displayTitle(), style = MaterialTheme.typography.titleSmall,
                    maxLines = if(LocalDensity.current.fontScale > 1.25f) 3 else 2, overflow = TextOverflow.Ellipsis
                )
                Text(
                    archive.byline(), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if(LocalDensity.current.fontScale > 1.25f) 2 else 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ArchivePreviewPlaceholder(file: File?, @StringRes label: Int) {
    // A saved video can still play even when neither decoder can produce a poster.
    if(file?.isClipboardVideoFile() == true) {
        ArchiveVideoBadge(Modifier)
    } else {
        Text(stringResource(label), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ArchiveMediaStatus(
    archive: ClipboardLinkArchive,
    status: ClipboardArchiveDisplayStatus,
    progress: ClipboardArchiveDownloadProgress?,
    compact: Boolean,
    onRetry: (() -> Unit)?,
    overlay: Boolean = false
) {
    val saving = status == ClipboardArchiveDisplayStatus.Saving
    val waiting = status == ClipboardArchiveDisplayStatus.Waiting
    val retry = onRetry?.takeIf {
        !saving && !waiting && (archive.hasRetryableMedia() || archive.canRefetchManifest())
    }
    val tint = when {
        overlay -> Color.White
        retry != null || saving -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val savedLabel = archiveSavedCountLabel(archive.savedMediaCount(), archive.expectedMediaCount(), progress)
    val description = when {
        retry != null -> stringResource(R.string.clipboard_archive_retry) +
            if(archive.media.isEmpty()) "" else ", " + savedLabel
        saving -> savedLabel
        waiting -> status.labelText()
        archive.media.isEmpty() -> stringResource(R.string.clipboard_history_archive_no_media)
        else -> archive.failureSummaryLabelRes()?.let { stringResource(it) } ?: status.labelText()
    }
    val target = Modifier
        .then(if(overlay) Modifier.size(48.dp) else Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp))
        .semantics { contentDescription = description }
        .then(if(retry != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = retry) else Modifier)
    Box(target, contentAlignment = Alignment.Center) {
        Column(
            modifier = if(overlay) Modifier.background(Color.Black.copy(alpha = 0.72f), CircleShape).padding(6.dp) else Modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            val icon = Modifier.size(20.dp)
            when {
                saving -> {
                    val fraction = progress?.progressFraction
                    if(fraction == null) CircularProgressIndicator(icon, color = tint, strokeWidth = 2.dp)
                    else CircularProgressIndicator({ fraction }, icon, color = tint, strokeWidth = 2.dp)
                }
                retry != null -> Icon(painterResource(R.drawable.refresh_cw), null, icon, tint)
                waiting -> Icon(painterResource(R.drawable.clipboard_waiting), null, icon, tint)
                else -> Icon(Icons.Default.Warning, null, icon, tint)
            }
            if(!overlay && !compact) {
                val caption = when {
                    saving -> progress?.progressPercent()?.let { "$it%" } ?: status.labelText()
                    retry != null -> stringResource(R.string.clipboard_archive_retry_short)
                    archive.media.isEmpty() -> description
                    else -> stringResource(archiveCardMediaPlaceholderLabelRes(status))
                }
                Text(caption, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun ArchiveVideoBadge(modifier: Modifier) {
    Icon(
        Icons.Default.PlayArrow, stringResource(R.string.clipboard_archive_video),
        tint = Color.White,
        modifier = modifier.padding(5.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape)
            .padding(3.dp).size(16.dp)
    )
}

@Composable
internal fun archiveSavedCountLabel(
    savedCount: Int,
    expectedCount: Int,
    progress: ClipboardArchiveDownloadProgress?
): String {
    val savedText = stringResource(
        R.string.clipboard_history_archive_saved_count,
        progress?.savedCount ?: savedCount,
        progress?.expectedCount ?: expectedCount
    )
    return progress?.progressPercent()?.let { "$savedText · $it%" } ?: savedText
}

@Composable
private fun ClipboardArchiveDownloadProgressIndicator(
    progress: ClipboardArchiveDownloadProgress?
) {
    val fraction = progress?.progressFraction
    if(fraction != null) {
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth()
        )
    } else {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

internal fun archiveCardMediaPlaceholderLabelRes(status: ClipboardArchiveDisplayStatus): Int =
    if(status == ClipboardArchiveDisplayStatus.Waiting || status == ClipboardArchiveDisplayStatus.Saving) {
        R.string.clipboard_history_archive_waiting
    } else {
        R.string.clipboard_history_archive_missing
    }

@Composable
internal fun ClipboardArchiveDeleteConfirmationDialog(
    request: ArchiveDeleteRequest,
    storedBytes: Long,
    hasClip: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Boolean) -> Unit
) {
    val post = request.posts.singleOrNull()
    var deleteClips by remember(request.keys, hasClip) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if(post != null) stringResource(R.string.clipboard_history_archive_delete_title)
                else stringResource(R.string.clipboard_archive_delete_multiple, request.keys.size))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    when {
                        post == null && storedBytes > 0 -> stringResource(
                            R.string.clipboard_archive_delete_multiple_size, formatClipboardStorageBytes(storedBytes)
                        )
                        post == null -> stringResource(R.string.clipboard_archive_delete_multiple_body)
                        storedBytes > 0 -> stringResource(
                            R.string.clipboard_history_archive_delete_text_with_size,
                            formatClipboardStorageBytes(storedBytes), post.displayTitle()
                        )
                        else -> stringResource(R.string.clipboard_history_archive_delete_text, post.displayTitle())
                    }
                )
                if(hasClip) {
                    Row(
                        modifier = Modifier.fillMaxWidth().toggleable(
                            value = deleteClips,
                            role = Role.Checkbox,
                            onValueChange = { deleteClips = it }
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(checked = deleteClips, onCheckedChange = null)
                        Text(stringResource(R.string.clipboard_history_archive_delete_clip))
                    }
                }
            }
        },
        confirmButton = {
            ClipboardDeleteButton({ onConfirm(hasClip && deleteClips) })
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_clipboard_manager_cancel_action_button))
            }
        }
    )
}

@Preview(widthDp = 390)
@Composable
private fun ClipboardArchiveDeleteWithClipPreview() {
    ClipboardArchiveDeletePreview(hasClip = true)
}

@Preview(widthDp = 390)
@Composable
private fun ClipboardArchiveDeleteWithoutClipPreview() {
    ClipboardArchiveDeletePreview(hasClip = false)
}

@Composable
private fun ClipboardArchiveDeletePreview(hasClip: Boolean) {
    MaterialTheme {
        ClipboardArchiveDeleteConfirmationDialog(
            request = ArchiveDeleteRequest(
                ClipboardLinkArchive(
                    key = "pixiv:123",
                    provider = ClipboardPreviewProvider.PIXIV,
                    sourceUrl = "https://www.pixiv.net/artworks/123",
                    createdAtEpochMs = 0L,
                    updatedAtEpochMs = 0L
                )
            ),
            storedBytes = 2_500_000L,
            hasClip = hasClip,
            onDismiss = {},
            onConfirm = {}
        )
    }
}

@Preview(widthDp = 390)
@Composable
private fun ClipboardImageTaggingStatusPreview() {
    MaterialTheme {
        Column {
            listOf(
                ClipboardImageTagModelState.Ready,
                ClipboardImageTagModelState.Downloading(45_000_000L, 110_600_268L),
                ClipboardImageTagModelState.WaitingForWifi,
                ClipboardImageTagModelState.Offline,
                ClipboardImageTagModelState.Failed
            ).forEach { model ->
                ClipboardImageTaggingStatus(
                    state = ClipboardImageTaggingState(remainingCount = 12, model = model),
                    onDownloadModel = {}
                )
            }
        }
    }
}

@Composable
internal fun ClipboardArchiveGalleryPlaceholder(item: ClipboardArchiveGalleryItem) {
    val label = item.media.failureSummaryLabelRes()?.let { stringResource(it) }
        ?: item.displayStatus.labelText()
    ClipboardArchiveGalleryPlaceholder(label)
}

@Composable
internal fun ClipboardArchiveGalleryPlaceholder(label: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 220.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = Color.White.copy(alpha = 0.82f),
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClipboardArchiveMetadataDetailsSheet(
    archive: ClipboardLinkArchive,
    onDismiss: () -> Unit
) {
    val sections = remember(archive) { archive.archiveMetadataDetailSections() }
    val details = remember(archive) { archive.archiveMetadataDetailsText() }
    val context = LocalContext.current
    val title = stringResource(R.string.clipboard_history_archive_metadata_details_title)
    ClipboardReadingSheet(title, onDismiss, actions = {
        Button(onClick = { copyArchiveDetails(context, title, details) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.clipboard_history_archive_metadata_copy_details))
        }
    }) {
        sections.forEachIndexed { index, section ->
            if(index != 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ClipboardArchiveDetailSectionView(section)
        }
    }
}

@Composable
internal fun ClipboardArchiveFailureDetailsSheet(
    item: ClipboardArchiveGalleryItem,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val title = stringResource(R.string.clipboard_history_archive_failure_details_title)
    ClipboardReadingSheet(title, onDismiss, actions = {
        Button(
            onClick = { copyArchiveDetails(context, title, item.media.failureDetailsText()) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.clipboard_history_archive_failure_copy_details)) }
    }) {
        ClipboardArchiveFailureDetailSection(item)
        item.media.failureDetail?.takeIf { it.isNotBlank() }?.let { details ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(stringResource(R.string.clipboard_error_response), style = MaterialTheme.typography.titleMedium)
            SelectionContainer {
                Text(details, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
            }
        }
    }
}

@Composable
private fun ClipboardArchiveDetailSectionView(section: ClipboardArchiveDetailSection) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(section.title, style = MaterialTheme.typography.titleMedium)
        section.rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(row.label, Modifier.weight(0.38f), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                SelectionContainer(Modifier.weight(0.62f)) {
                    Text(row.value, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun ClipboardArchiveFailureDetailSection(item: ClipboardArchiveGalleryItem) {
    ClipboardArchiveDetailSectionView(
        ClipboardArchiveDetailSection(
            title = "Source",
            rows = listOfNotNull(
                ClipboardArchiveDetailRow("Summary", item.media.failureSummaryText() ?: item.displayStatus.labelText()),
                ClipboardArchiveDetailRow("Source URL", item.media.sourceUrl),
                ClipboardArchiveDetailRow("Source index", (item.media.sourceIndex + 1).toString()),
                item.media.mimeType?.let { ClipboardArchiveDetailRow("MIME type", it) },
                item.media.fileName?.let { ClipboardArchiveDetailRow("File name", it) },
                item.media.lastAttemptAtEpochMs?.let {
                    ClipboardArchiveDetailRow("Last attempted", it.archiveReadableDateTime())
                }
            )
        )
    )
}

private fun copyArchiveDetails(
    context: Context,
    label: String,
    details: String
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(
        ClipData.newPlainText(
            label,
            details
        )
    )
}

@Preview(widthDp = 390)
@Preview(widthDp = 600)
@Composable
private fun ClipboardMediaFiltersPreview() {
    MaterialTheme {
        Surface {
            Column {
                ClipboardHistoryFilterRow(
                    activeFilter = ClipboardHistoryFilter.Videos,
                    counts = mapOf(
                        ClipboardHistoryFilter.All to 42,
                        ClipboardHistoryFilter.Text to 30,
                        ClipboardHistoryFilter.Images to 18,
                        ClipboardHistoryFilter.Videos to 7,
                        ClipboardHistoryFilter.Gifs to 3,
                        ClipboardHistoryFilter.Pinned to 4
                    ),
                    onFilterSelected = {}
                )
                Column(Modifier.padding(horizontal = 12.dp)) {
                    ClipboardArchiveFilterGroup(
                        title = stringResource(R.string.clipboard_history_archive_filter_media),
                        labels = ClipboardMediaFilter.entries.map { it to stringResource(it.labelRes) },
                        selected = ClipboardMediaFilter.Videos,
                        initiallyExpanded = true,
                        onSelected = {}
                    )
                }
            }
        }
    }
}
