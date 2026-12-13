package org.futo.inputmethod.latin.uix.actions.clipboard

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import org.futo.inputmethod.latin.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClipboardArchiveStorageSheet(
    inventory: ClipboardStorageInventory,
    downloadsActive: Boolean,
    loading: Boolean,
    busy: Boolean,
    message: String?,
    error: Boolean,
    onDelete: (Set<String>) -> Unit,
    onKeep: (String) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    sheetState: SheetState? = null
) {
    val context = LocalContext.current
    var selectedPaths by remember { mutableStateOf(emptySet<String>()) }
    var pendingDelete by remember { mutableStateOf<List<ClipboardStorageFile>?>(null) }
    var previewFile by remember { mutableStateOf<ClipboardStorageFile?>(null) }
    val files = inventory.unreferencedMediaFiles
    val selected = files.filter { it.relativePath in selectedPaths }
    LaunchedEffect(files) {
        selectedPaths = selectedPaths.intersect(files.map { it.relativePath }.toSet())
    }
    val canChange = !busy && !loading
    val canDelete = canChange && !downloadsActive
    val toggle: (ClipboardStorageFile) -> Unit = { file ->
        selectedPaths = if(file.relativePath in selectedPaths) selectedPaths - file.relativePath
        else selectedPaths + file.relativePath
    }

    val canDismiss by rememberUpdatedState(!busy)
    ModalBottomSheet(
        onDismissRequest = { if(canDismiss) onDismiss() },
        sheetState = sheetState ?: rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { canDismiss }
        )
    ) {
        ClipboardArchiveStorageContent(
            files = files,
            selectedPaths = selected.map { it.relativePath }.toSet(),
            loading = loading,
            busy = busy,
            downloadsActive = downloadsActive,
            message = message,
            error = error,
            onToggle = toggle,
            onSelectAll = {
                selectedPaths = if(selected.size == files.size) emptySet()
                else files.map { it.relativePath }.toSet()
            },
            onPreview = { previewFile = it },
            onDelete = { pendingDelete = selected },
            onRetry = onRetry,
            onDismiss = onDismiss,
            modifier = Modifier.fillMaxHeight(0.92f)
        )
    }

    pendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(pluralStringResource(R.plurals.clipboard_cleanup_confirm_title, pending.size, pending.size)) },
            text = {
                Text(stringResource(R.string.clipboard_cleanup_confirm_body, formatClipboardStorageBytes(pending.sumOf { it.bytes })))
            },
            confirmButton = {
                ClipboardDeleteButton({
                    pendingDelete = null
                    onDelete(pending.map { it.relativePath }.toSet())
                }, enabled = canDelete)
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_clipboard_manager_cancel_action_button))
                }
            }
        )
    }

    previewFile?.let { item ->
        val file = remember(item) { File(context.filesDir, item.relativePath) }
        val selectedForDeletion = item.relativePath in selectedPaths
        val media = ClipboardMediaPreviewItem(file, "1")
        Dialog(
            onDismissRequest = { previewFile = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            ClipboardMediaViewer(
                pager = rememberPagerState { 1 },
                title = clipboardCleanupItemLabel(item, files.indexOf(item) + 1),
                subtitle = formatClipboardStorageBytes(item.bytes),
                thumbnails = listOf(media),
                video = file.takeIf { it.isClipboardVideoFile() },
                onDismiss = { previewFile = null },
                itemAt = { media },
                placeholder = { _, _ ->
                    Text(stringResource(R.string.clipboard_history_image_preview_unavailable), color = Color.White)
                }
            ) {
                if(item.fileName.guessedClipboardMimeType() != null) {
                    GalleryAction(R.drawable.push_pin, R.string.clipboard_cleanup_keep, canDelete) {
                        previewFile = null
                        selectedPaths = selectedPaths - item.relativePath
                        onKeep(item.relativePath)
                    }
                }
                GalleryAction(R.drawable.check,
                    if(selectedForDeletion) R.string.clipboard_cleanup_deselect else R.string.clipboard_cleanup_select_delete,
                    canChange
                ) {
                    toggle(item)
                    previewFile = null
                }
            }
        }
    }
}

@Composable
internal fun ClipboardArchiveStorageContent(
    files: List<ClipboardStorageFile>,
    selectedPaths: Set<String>,
    loading: Boolean,
    busy: Boolean,
    downloadsActive: Boolean,
    message: String?,
    error: Boolean,
    onToggle: (ClipboardStorageFile) -> Unit,
    onSelectAll: () -> Unit,
    onPreview: (ClipboardStorageFile) -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = files.filter { it.relativePath in selectedPaths }
    val canChange = !loading && !busy
    Column(modifier.navigationBarsPadding()) {
        ClipboardSheetHeader(
            title = stringResource(R.string.clipboard_cleanup_title),
            closeLabel = stringResource(R.string.clipboard_cleanup_close),
            onDismiss = onDismiss,
            enabled = !busy
        )
        when {
            loading -> ClipboardEmptyState(
                Modifier.weight(1f), stringResource(R.string.clipboard_cleanup_loading), loading = true
            )
            files.isEmpty() && error -> ClipboardEmptyState(
                Modifier.weight(1f),
                title = message ?: stringResource(R.string.clipboard_cleanup_load_error),
                icon = R.drawable.clipboard_manager
            ) {
                TextButton(onClick = onRetry, enabled = canChange) {
                    Text(stringResource(R.string.clipboard_cleanup_refresh))
                }
            }
            files.isEmpty() -> ClipboardEmptyState(
                Modifier.weight(1f), stringResource(R.string.clipboard_cleanup_empty),
                body = message ?: stringResource(R.string.clipboard_cleanup_empty_body),
                icon = R.drawable.check_circle
            )
            else -> {
                val largeText = LocalDensity.current.fontScale > 1.3f
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(if(largeText) 144.dp else 104.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(
                                stringResource(R.string.clipboard_cleanup_explanation),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    pluralStringResource(
                                        R.plurals.clipboard_cleanup_found, files.size, files.size,
                                        formatClipboardStorageBytes(files.sumOf { it.bytes })
                                    ),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                TextButton(onClick = onSelectAll, enabled = canChange) {
                                    Text(stringResource(
                                        if(selected.size == files.size) R.string.clipboard_cleanup_deselect_all
                                        else R.string.clipboard_cleanup_select_all
                                    ))
                                }
                            }
                        }
                    }
                    itemsIndexed(files, key = { _, file -> file.relativePath }) { index, file ->
                        ClipboardCleanupTile(
                            file = file,
                            position = index + 1,
                            checked = file.relativePath in selectedPaths,
                            enabled = canChange,
                            onToggle = { onToggle(file) },
                            onPreview = { onPreview(file) }
                        )
                    }
                }
                if(message != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                            color = if(error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if(error) {
                            TextButton(onClick = onRetry, enabled = canChange) {
                                Text(stringResource(R.string.clipboard_cleanup_refresh))
                            }
                        }
                    }
                }
                if(downloadsActive) {
                    Text(
                        stringResource(R.string.clipboard_cleanup_downloads),
                        Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if(selected.isNotEmpty() || busy) {
                    ClipboardSheetFooter {
                        if(busy) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.clipboard_cleanup_working))
                        } else {
                            Text(
                                pluralStringResource(R.plurals.clipboard_cleanup_selected, selected.size, selected.size),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = onDelete,
                                enabled = !downloadsActive,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                )
                            ) {
                                Text(stringResource(
                                    R.string.clipboard_cleanup_delete_size,
                                    formatClipboardStorageBytes(selected.sumOf { it.bytes })
                                ))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClipboardCleanupTile(
    file: ClipboardStorageFile,
    position: Int,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    onPreview: () -> Unit
) {
    val shape = ClipboardTileShape
    val label = clipboardCleanupItemLabel(file, position)
    val size = formatClipboardStorageBytes(file.bytes)
    val primary = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)
            .clickable(enabled = enabled, onClick = onPreview)
            .then(if(checked) Modifier.border(2.dp, primary, shape) else Modifier)
    ) {
        ClipboardCleanupThumbnail(file, label)
        Box(
            Modifier.align(Alignment.TopEnd).size(48.dp)
                .semantics { contentDescription = label }
                .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
                .padding(8.dp),
            contentAlignment = Alignment.TopEnd
        ) {
            ClipboardSelectionIndicator(checked, overMedia = true)
        }
        Row(
            Modifier.align(Alignment.BottomStart).padding(6.dp)
                .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if(file.fileName.isClipboardVideoFileName()) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(14.dp), tint = Color.White)
            } else if(file.fileName.isClipboardGifFileName()) {
                Text(stringResource(R.string.clipboard_cleanup_gif), style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
            Text(size, style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

@Composable
private fun ClipboardCleanupThumbnail(item: ClipboardStorageFile, label: String) {
    val context = LocalContext.current
    val file = remember(item.relativePath) { File(context.filesDir, item.relativePath) }
    val bitmap = rememberClipboardBitmapLoadState(imageFile = file, bitmapOverride = null)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        when(bitmap) {
            is ClipboardBitmapLoadState.Loaded -> Image(
                bitmap.bitmap, contentDescription = label, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop
            )
            ClipboardBitmapLoadState.Loading -> CircularProgressIndicator(Modifier.size(24.dp))
            ClipboardBitmapLoadState.Unavailable -> Text(
                stringResource(R.string.clipboard_history_image_preview_unavailable),
                modifier = Modifier.padding(8.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun clipboardCleanupItemLabel(file: ClipboardStorageFile, position: Int): String = stringResource(
    when {
        file.fileName.isClipboardVideoFileName() -> R.string.clipboard_cleanup_video_number
        file.fileName.isClipboardGifFileName() -> R.string.clipboard_cleanup_gif_number
        file.fileName.isClipboardImageFileName() -> R.string.clipboard_cleanup_image_number
        else -> R.string.clipboard_cleanup_file_number
    }, position
)

@Composable
internal fun formatClipboardStorageBytes(bytes: Long): String =
    Formatter.formatShortFileSize(LocalContext.current, bytes)
