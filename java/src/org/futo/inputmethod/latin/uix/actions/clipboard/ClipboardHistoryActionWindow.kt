package org.futo.inputmethod.latin.uix.actions.clipboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.common.Constants
import org.futo.inputmethod.latin.uix.ActionHeaderSearch
import org.futo.inputmethod.latin.uix.DialogRequestItem
import org.futo.inputmethod.latin.uix.actions.BugViewerAction
import org.futo.inputmethod.latin.uix.settings.useDataStore
import org.futo.inputmethod.latin.uix.settings.useDataStoreValue

@Composable
internal fun RowScope.ClipboardHistoryActionToolbarControls(
    unlocked: Boolean,
    clipboardHistoryManager: ClipboardHistoryManager
) {
    if(!unlocked) return

    val uiState = rememberClipboardUiState(clipboardHistoryManager)
    val storedEmbedDisplayMode = useDataStore(ClipboardEmbedDisplayModeSetting, blocking = true)
    if(!uiState.previewControlsVisible) return

    ClipboardKeyboardPreviewToggle(uiState.previewState.embedDisplayMode) {
        storedEmbedDisplayMode.setValue(it.storedValue)
    }
}

@Composable
internal fun ClipboardKeyboardPreviewToggle(
    currentMode: ClipboardEmbedDisplayMode,
    onChange: (ClipboardEmbedDisplayMode) -> Unit
) {
    IconButton(onClick = { onChange(currentMode.next()) }) {
        Icon(
            painter = painterResource(id = currentMode.icon),
            contentDescription = stringResource(currentMode.contentDescription)
        )
    }
}

@Composable
internal fun RowScope.ClipboardHistoryActionTitleBar(session: ClipboardKeyboardSession, unlocked: Boolean) {
    val history = session.history
    val ui = rememberClipboardUiState(history)
    if(!unlocked || !ui.historyVisible) {
        ClipboardKeyboardTitle(Modifier.weight(1f).align(Alignment.CenterVertically))
        return
    }

    when {
        session.searching -> {
            ActionHeaderSearch(
                session.searchText, Modifier.weight(1f),
                placeholder = stringResource(if(session.pinnedOnly) R.string.clipboard_keyboard_search_pinned
                    else R.string.clipboard_search_clips),
                controller = session.searchEditor
            )
            IconButton(onClick = {
                if(session.searchText.value.isEmpty()) session.closeSearch() else session.searchText.value = ""
            }) {
                Icon(painterResource(R.drawable.close), stringResource(R.string.clipboard_history_clear_search))
            }
        }
        session.selection.active -> ClipboardKeyboardSelectionActions(session, Modifier.weight(1f))
        else -> {
            val missing = if(history.showFullHistory && ui.fetchMissingVisible && !useDataStoreValue(ClipboardOfflineMode)) {
                remember(history) { derivedStateOf { history.missingLinkPreviewCount() } }.value
            } else 0
            val hasPins by remember(history) {
                derivedStateOf { history.visibleHistory.any { it.pinned && it != DefaultClipboardEntry } }
            }
            ClipboardKeyboardHeader(
                hasPins, session.pinnedOnly, missing, history::fetchMissingLinkPreviews,
                onToggle = { session.pinnedOnly = it }, onSearch = { session.searching = true }
            )
        }
    }
}

@Composable
internal fun RowScope.ClipboardKeyboardHeader(
    hasPins: Boolean,
    pinnedOnly: Boolean,
    missing: Int,
    onFetch: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onSearch: () -> Unit
) {
    ClipboardKeyboardTitle(Modifier.weight(1f).align(Alignment.CenterVertically))
    if(missing > 0) {
        IconButton(onClick = onFetch) {
            BadgedBox(badge = { Badge { Text(if(missing > 99) "99+" else missing.toString()) } }) {
                val fetch = stringResource(R.string.clipboard_history_fetch_missing)
                val count = pluralStringResource(R.plurals.clipboard_history_missing_previews, missing, missing)
                Icon(painterResource(R.drawable.refresh_cw), "$fetch $count")
            }
        }
    }
    if(hasPins || pinnedOnly) ClipboardKeyboardPinFilter(pinnedOnly, onToggle)
    IconButton(onClick = onSearch) {
        Icon(Icons.Default.Search, stringResource(R.string.clipboard_search_clips))
    }
}

@Composable
private fun ClipboardKeyboardTitle(modifier: Modifier) {
    Text(stringResource(R.string.clipboard_history_mode_clips),
        modifier, style = MaterialTheme.typography.titleMedium,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun ClipboardKeyboardPinFilter(pinnedOnly: Boolean, onToggle: (Boolean) -> Unit) {
    IconToggleButton(checked = pinnedOnly, onCheckedChange = onToggle) {
        val colors = MaterialTheme.colorScheme
        Icon(
            painterResource(R.drawable.push_pin), stringResource(R.string.clipboard_history_filter_pinned),
            Modifier.background(if(pinnedOnly) colors.primary else Color.Transparent, CircleShape)
                .padding(6.dp).size(20.dp).rotate(if(pinnedOnly) 0f else 45f),
            tint = if(pinnedOnly) colors.onPrimary else LocalContentColor.current
        )
    }
}

@Composable
internal fun ClipboardHistoryActionWindowContents(
    session: ClipboardKeyboardSession,
    unlocked: Boolean,
    keyboardShown: Boolean
) {
    val keyboard = session.keyboard
    val history = session.history
    val context = LocalContext.current
    val clipboardHistory = useDataStore(ClipboardHistoryEnabled, blocking = true)
    val uiState = rememberClipboardUiState(history)

    when {
        !unlocked -> ClipboardKeyboardMessage(
            stringResource(R.string.action_clipboard_manager_error_device_locked_title),
            stringResource(R.string.action_clipboard_manager_error_device_locked_text)
        )
        uiState.ioFailure -> ClipboardKeyboardMessage(
            stringResource(R.string.action_clipboard_manager_error_general_title),
            stringResource(R.string.action_clipboard_manager_error_general_text, history.clipboardIOFailureReason)
        ) {
            TextButton(
                onClick = { keyboard.activateAction(BugViewerAction) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.action_clipboard_manager_inspect_error_via_bugs_action))
            }
            Button(
                onClick = { history.saveClipboard() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.action_clipboard_manager_retry_saving_loading))
            }
            TextButton(
                onClick = {
                    keyboard.requestDialog(
                        context.getString(R.string.action_clipboard_manager_delete_corrupted_clipboard_text),
                        listOf(
                            DialogRequestItem(context.getString(R.string.action_clipboard_manager_cancel_action_button)) {},
                            DialogRequestItem(context.getString(R.string.action_clipboard_manager_delete_corrupted_clipboard_button)) {
                                history.clipboardIOFailure.value = false
                                clipboardHistory.setValue(false)
                                history.deleteClipboard()
                            },
                        ),
                        {}
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(context.getString(R.string.action_clipboard_manager_delete_corrupted_clipboard_button))
            }
        }
        !uiState.historyEnabled -> ClipboardKeyboardMessage(
            stringResource(R.string.action_clipboard_manager_error_clipboard_history_disabled_title),
            stringResource(R.string.action_clipboard_manager_error_clipboard_history_disabled_text_v2)
        ) {
            Button(onClick = { clipboardHistory.setValue(true) }) {
                Text(stringResource(R.string.action_clipboard_manager_enable_clipboard_history_button))
            }
        }
        uiState.incognitoMode -> ClipboardKeyboardMessage(
            stringResource(R.string.action_clipboard_manager_incognito_title),
            stringResource(R.string.action_clipboard_manager_incognito_text)
        )

        else -> ClipboardKeyboardClips(session, uiState.previewState, keyboardShown)
    }
}

@Composable
private fun ClipboardKeyboardClips(
    session: ClipboardKeyboardSession,
    previews: ClipboardPreviewState,
    keyboardShown: Boolean
) {
    val history = session.history
    val grid = rememberLazyStaggeredGridState()
    val selection = session.selection
    val search = rememberClipboardTagSearch(
        text = session.searchText.value,
        controller = session.searchEditor,
        index = history.searchIndex,
        enabled = session.searching && !selection.active,
        candidateArchiveKeys = { query ->
            val index = history.searchIndex
            session.clips.filter { index.matches(it, query) }
                .mapNotNull { index.archiveByEntry[it.selectionKey()] }
        }
    )
    var appliedVersion by remember { mutableIntStateOf(session.searchEditor.completionVersion) }
    LaunchedEffect(search.queryText, session.searchEditor.completionVersion) {
        if(search.queryText.isNotBlank() && appliedVersion == session.searchEditor.completionVersion) delay(150)
        appliedVersion = session.searchEditor.completionVersion
        session.query = parseClipboardSearch(search.queryText.trim().lowercase())
    }
    LaunchedEffect(session.pinnedOnly, session.query) { grid.requestScrollToItem(0) }
    val clips = session.visible
    LaunchedEffect(clips) { selection.retainVisible(clips) }

    var contentHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    Column(Modifier.fillMaxSize().onSizeChanged { contentHeight = it.height }) {
        // Docked windows have a suggestion strip instead of the action title bar.
        if(selection.active && (keyboardShown || session.searching)) {
            ClipboardKeyboardSelectionActions(session, Modifier.fillMaxWidth(), showCancel = true)
        }
        ClipboardTagSuggestions(
            search = search,
            controller = session.searchEditor,
            height = with(density) { (contentHeight / 2).toDp() }.coerceAtMost(120.dp)
        )
        val singleColumn = useDataStoreValue(ClipboardSingleColumn)
        when {
            !history.clipboardLoaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
            clips.isEmpty() -> ClipboardKeyboardEmpty(
                searching = session.searchText.value.isNotBlank(),
                pinnedOnly = session.pinnedOnly,
                onReset = { session.pinnedOnly = false }
            )
            else -> ClipboardKeyboardGrid(clips, grid, singleColumn) { entry ->
                ClipboardKeyboardEntry(entry, session, previews)
            }
        }
    }
}

@Composable
private fun ClipboardKeyboardEntry(
    entry: ClipboardEntry,
    session: ClipboardKeyboardSession,
    previews: ClipboardPreviewState
) {
    val view = LocalView.current
    val history = session.history
    val selection = session.selection
    val loading = entry.text?.let { history.previewLoadingByText[it] } == true
    val showRetry = previews.linkPreviewsEnabled && !loading && entry.shouldShowManualPreviewRetry()
    val showRearchive = previews.linkPreviewsEnabled && history.canRearchive(entry)

    fun action(block: (ClipboardEntry) -> Unit): () -> Unit = {
        block(entry)
        session.keyboard.performHapticAndAudioFeedback(Constants.CODE_TAB, view)
    }

    ClipboardEntryView(
        entry = entry,
        embedDisplayMode = previews.embedDisplayMode,
        totalMediaCount = if(previews.showsEmbed && entry.previewMedia().isNotEmpty()) {
            history.expectedPreviewMediaCount(entry)
        } else null,
        previewLoading = previews.showsEmbed && loading,
        selection = if(selection.active) selection.contains(entry) else null,
        onSelect = action(selection::toggle),
        onPaste = { spoiler -> session.paste(listOf(entry), spoiler, view) },
        onRetry = if(showRetry) action(history::retryPreviewForEntry) else null,
        retryEnabled = showRetry && history.canRetryPreview(entry),
        onRearchive = if(showRearchive) action(history::rearchiveEntry) else null
    )
}

@Composable
internal fun ClipboardKeyboardGrid(
    clips: List<ClipboardEntry>,
    state: LazyStaggeredGridState,
    singleColumn: Boolean,
    content: @Composable (ClipboardEntry) -> Unit
) {
    val columns = if(singleColumn || LocalDensity.current.fontScale > 1.3f) {
        StaggeredGridCells.Fixed(1)
    } else {
        StaggeredGridCells.Adaptive(140.dp)
    }
    LazyVerticalStaggeredGrid(
        modifier = Modifier.fillMaxSize(),
        columns = columns,
        state = state,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        verticalItemSpacing = ClipboardGridGap,
        horizontalArrangement = Arrangement.spacedBy(ClipboardGridGap)
    ) {
        items(clips, key = { it.lazyListKey() }) { content(it) }
    }
}

@Composable
internal fun ClipboardKeyboardEmpty(searching: Boolean, pinnedOnly: Boolean, onReset: () -> Unit) {
    val title = when {
        searching -> R.string.clipboard_history_no_results_title
        pinnedOnly -> R.string.clipboard_keyboard_no_pins
        else -> R.string.clipboard_empty_title
    }
    ClipboardKeyboardMessage(
        title = stringResource(title),
        body = if(!pinnedOnly && !searching) stringResource(R.string.clipboard_history_empty) else null,
        icon = {
            if(searching) Icon(Icons.Default.Search, null, Modifier.size(26.dp))
            else Icon(painterResource(if(pinnedOnly) R.drawable.push_pin else R.drawable.clipboard_manager),
                null, Modifier.size(26.dp))
        }
    ) {
        if(pinnedOnly) TextButton(onClick = onReset) { Text(stringResource(R.string.clipboard_keyboard_show_all)) }
    }
}

@Composable
private fun ClipboardKeyboardMessage(
    title: String,
    body: String?,
    icon: @Composable () -> Unit = {},
    actions: @Composable () -> Unit = {}
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        icon()
        Text(title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        if(body != null) Text(body, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        actions()
    }
}
