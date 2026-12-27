package org.futo.inputmethod.latin.uix.actions.clipboard

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.ActionTextEditController
import org.futo.inputmethod.latin.uix.BackupImportProgressScreen
import org.futo.inputmethod.latin.uix.SettingsTextEdit
import org.futo.inputmethod.latin.uix.settings.ScrollableList
import org.futo.inputmethod.latin.uix.settings.pages.ParagraphText
import org.futo.inputmethod.latin.uix.settings.pages.PaymentSurface
import org.futo.inputmethod.latin.uix.settings.pages.PaymentSurfaceHeading
import org.futo.inputmethod.latin.uix.settings.useDataStore
import org.futo.inputmethod.latin.uix.settings.useDataStoreValue

private data class ClipPreview(val entryKey: String, val page: Int)

private data class ClipboardArchiveColorAnalysis(
    val fileKeys: List<String> = emptyList(),
    val colorsByArchiveKey: Map<String, Set<ClipboardArchiveColorFilter>> = emptyMap()
)

@Composable
fun ClipboardHistoryScreen(navController: NavHostController = rememberNavController()) {
    val manager = rememberClipboardHistoryManager()
    // Drop old searches, selections, dialogs and gallery pages on both transitions.
    key(manager.freshSince) {
        ClipboardBrowser(navController, manager, clipsOnly = !manager.showFullHistory)
    }
}

@Composable
private fun ClipboardBrowser(navController: NavHostController, manager: ClipboardHistoryManager, clipsOnly: Boolean) {
    val context = LocalContext.current
    val clipboardHistoryEnabled = useDataStore(ClipboardHistoryEnabled, blocking = true)
    val uiState = rememberClipboardUiState(manager)
    val showPinnedOnTop = useDataStoreValue(ClipboardShowPinnedOnTop)
    val useSingleColumn = useDataStoreValue(ClipboardSingleColumn)
    val compactGrid = useDataStore(ClipboardArchiveCompact)
    val offlineMode = useDataStoreValue(ClipboardOfflineMode)
    val skipDeleteConfirmation = useDataStoreValue(ClipboardSkipDeleteConfirmation)
    val imageTaggingEnabled = useDataStoreValue(ClipboardImageTaggingEnabled)
    val archiveSortModeSetting = useDataStore(ClipboardArchiveSortModeSetting)
    val archiveSortMode = ClipboardArchiveSortMode.fromStoredValue(archiveSortModeSetting.value)
    val archiveSortDirectionSetting = useDataStore(ClipboardArchiveSortDirectionSetting)
    val archiveSortDirection = ClipboardArchiveSortDirection.fromStoredValue(archiveSortDirectionSetting.value)

    val query = remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var debouncedQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(ClipboardHistoryFilter.All) }
    var activeMode by remember {
        mutableStateOf(if(clipsOnly) ClipboardHistoryContentMode.Clips else ClipboardHistoryContentMode.Archives)
    }
    var archiveProviderFilter by remember { mutableStateOf(ClipboardArchiveProviderFilter.All) }
    var archiveStatusFilter by remember { mutableStateOf(ClipboardArchiveStatusFilter.All) }
    var archiveMediaFilter by remember { mutableStateOf(ClipboardMediaFilter.All) }
    var archiveColorFilter by remember { mutableStateOf(ClipboardArchiveColorFilter.All) }
    var archiveColorAnalysis by remember { mutableStateOf(ClipboardArchiveColorAnalysis()) }
    var archiveDownloadProviderFilter by remember { mutableStateOf(ClipboardArchiveProviderFilter.All) }
    var archiveFiltersVisible by remember { mutableStateOf(false) }
    var archiveStorageVisible by remember { mutableStateOf(false) }
    var archiveStorageBusy by remember { mutableStateOf(false) }
    var archiveStorageCleanupError by remember { mutableStateOf(false) }
    var archiveStorageLoading by remember { mutableStateOf(false) }
    var archiveStorageMessage by remember { mutableStateOf<String?>(null) }
    var archiveStorageRefresh by remember { mutableIntStateOf(0) }
    val selectedKeys = remember { mutableStateListOf<String>() }
    val selectionMode by remember { derivedStateOf { selectedKeys.isNotEmpty() } }
    var clipPreview by remember { mutableStateOf<ClipPreview?>(null) }
    var gallery by remember { mutableStateOf<ArchiveGallerySession?>(null) }
    var deleteRequest by remember { mutableStateOf<DeleteRequest?>(null) }
    var archiveDeleteRequest by remember { mutableStateOf<ArchiveDeleteRequest?>(null) }
    var downloadsVisible by remember { mutableStateOf(false) }
    var clipboardControlsVisible by remember { mutableStateOf(true) }
    val searchEditor = remember { ActionTextEditController() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var appliedCompletionVersion by remember { mutableIntStateOf(0) }
    var contentHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val clipsGridState = rememberLazyStaggeredGridState()
    val archivesGridState = rememberLazyStaggeredGridState()
    val archiveBackfillInProgress by manager.archiveBackfillInProgress
    val archiveBackfillRemainingCount by manager.archiveBackfillRemainingCount
    val storageInventory by manager.clipboardStorageInventory
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(archiveStorageVisible, archiveStorageRefresh) {
        if(archiveStorageVisible) {
            archiveStorageLoading = true
            archiveStorageCleanupError = false
            archiveStorageMessage = null
            try {
                manager.refreshClipboardStorageInventory()
            } catch(e: CancellationException) {
                throw e
            } catch(e: Exception) {
                archiveStorageCleanupError = true
                archiveStorageMessage = context.getString(R.string.clipboard_cleanup_load_error)
            } finally {
                archiveStorageLoading = false
            }
        }
    }

    val currentShowPinnedOnTop by rememberUpdatedState(showPinnedOnTop)
    val currentArchiveSortMode by rememberUpdatedState(archiveSortMode)
    val currentArchiveSortDirection by rememberUpdatedState(archiveSortDirection)
    val allEntries by remember(manager) {
        derivedStateOf {
            sortedClipboardEntries(
                entries = manager.visibleHistory,
                showPinnedOnTop = currentShowPinnedOnTop
            ).filter { it != DefaultClipboardEntry }
        }
    }
    val archiveUiSnapshot by remember {
        derivedStateOf {
            if(clipsOnly) ClipboardArchiveUiSnapshot(emptyList(), emptyMap(), 0, 0)
            else manager.archiveUiSnapshot()
        }
    }
    val archiveActivitySnapshot by remember {
        derivedStateOf { manager.archiveActivitySnapshot() }
    }
    val allArchives by remember(manager) {
        derivedStateOf {
            sortedClipboardArchives(
                archives = archiveUiSnapshot.archives,
                entries = manager.visibleHistory,
                sortMode = currentArchiveSortMode,
                sortDirection = currentArchiveSortDirection
            )
        }
    }
    val archiveColorFileKeys by remember {
        derivedStateOf {
            if(archiveColorFilter == ClipboardArchiveColorFilter.All) return@derivedStateOf emptyList()
            archiveUiSnapshot.previewFilesByArchiveKey
                .toSortedMap()
                .flatMap { (archiveKey, files) ->
                    files.map { file ->
                        "$archiveKey|${file.absolutePath}"
                    }
                }
        }
    }
    val archiveColorAnalysisInProgress by remember {
        derivedStateOf {
            archiveColorFilter != ClipboardArchiveColorFilter.All &&
                archiveColorAnalysis.fileKeys != archiveColorFileKeys
        }
    }

    LaunchedEffect(archiveColorFilter, archiveColorFileKeys) {
        if(archiveColorFilter != ClipboardArchiveColorFilter.All &&
            archiveColorAnalysis.fileKeys != archiveColorFileKeys
        ) {
            val filesByArchiveKey = archiveUiSnapshot.previewFilesByArchiveKey
            val colorsByArchiveKey = withContext(Dispatchers.IO) {
                filesByArchiveKey.mapValues { (_, files) -> detectClipboardArchiveColors(files) }
            }
            archiveColorAnalysis = ClipboardArchiveColorAnalysis(
                fileKeys = archiveColorFileKeys,
                colorsByArchiveKey = colorsByArchiveKey
            )
        }
    }
    val hasHistoryEntries by remember {
        derivedStateOf { allEntries.isNotEmpty() }
    }
    val hasArchiveRecords by remember {
        derivedStateOf { allArchives.isNotEmpty() }
    }
    val searchIndex by rememberUpdatedState(manager.searchIndex)
    val filteredEntries by remember {
        derivedStateOf { allEntries.filter { activeFilter.matches(it) } }
    }
    val filteredArchives by remember {
        derivedStateOf {
            allArchives.filter {
                it.matchesProviderFilter(archiveProviderFilter) &&
                    it.matchesStatusFilter(archiveStatusFilter) &&
                    it.matchesMediaFilter(archiveMediaFilter) &&
                    it.matchesColorFilter(
                        archiveColorFilter,
                        archiveColorAnalysis.colorsByArchiveKey[it.key].orEmpty()
                    )
            }
        }
    }
    val tagSearch = rememberClipboardTagSearch(
        text = query.value,
        controller = searchEditor,
        index = searchIndex,
        enabled = searching && uiState.historyVisible && !selectionMode,
        candidateArchiveKeys = { suggestionQuery ->
            if(activeMode == ClipboardHistoryContentMode.Archives) {
                filteredArchives.filter { searchIndex.matches(it, suggestionQuery) }.map { it.key }
            } else {
                filteredEntries.filter { searchIndex.matches(it, suggestionQuery) }
                    .mapNotNull { searchIndex.archiveByEntry[it.selectionKey()] }
            }
        }
    )
    LaunchedEffect(tagSearch.queryText, searchEditor.completionVersion) {
        if(tagSearch.queryText.isNotEmpty() && appliedCompletionVersion == searchEditor.completionVersion) delay(150L)
        appliedCompletionVersion = searchEditor.completionVersion
        val normalizedQuery = tagSearch.queryText.trim().lowercase()
        if(debouncedQuery != normalizedQuery) {
            val grid = if(activeMode == ClipboardHistoryContentMode.Archives) archivesGridState else clipsGridState
            grid.requestScrollToItem(0)
            debouncedQuery = normalizedQuery
        }
    }
    val parsedQuery = remember(debouncedQuery) { parseClipboardSearch(debouncedQuery) }
    val currentQuery by rememberUpdatedState(parsedQuery)
    val clipResults by remember {
        derivedStateOf { ClipboardClipResults(allEntries, searchIndex, currentQuery) }
    }
    val visibleEntries by remember {
        derivedStateOf { clipResults.entriesFor(activeFilter) }
    }
    val visibleArchives by remember {
        derivedStateOf { filteredArchives.filter { searchIndex.matches(it, currentQuery) } }
    }
    val hasImagesForOcr by remember {
        derivedStateOf { allArchives.any { it.mediaNeedingOcr().isNotEmpty() } }
    }
    val archiveDownloadItems by remember {
        derivedStateOf {
            if(downloadsVisible) {
                manager.archiveDownloadItemsForUi()
            } else {
                emptyList()
            }
        }
    }
    val archiveFiltersActive by remember {
        derivedStateOf {
            archiveProviderFilter != ClipboardArchiveProviderFilter.All ||
                archiveStatusFilter != ClipboardArchiveStatusFilter.All ||
                archiveMediaFilter != ClipboardMediaFilter.All ||
                archiveColorFilter != ClipboardArchiveColorFilter.All
        }
    }
    val visibleKeySet by remember {
        derivedStateOf {
            if(activeMode == ClipboardHistoryContentMode.Archives) visibleArchives.mapTo(mutableSetOf()) { it.key }
            else visibleEntries.mapTo(mutableSetOf()) { it.selectionKey() }
        }
    }
    val selectedKeySet by remember {
        derivedStateOf { selectedKeys.toSet() }
    }
    val selectedEntries by remember {
        derivedStateOf { visibleEntries.filter { it.selectionKey() in selectedKeySet } }
    }
    val allVisibleSelected by remember {
        derivedStateOf { visibleEntries.isNotEmpty() && selectedEntries.size == visibleEntries.size }
    }
    val hasPinnedSelection by remember {
        derivedStateOf { selectedEntries.any { it.pinned } }
    }
    val hasUnpinnedSelection by remember {
        derivedStateOf { selectedEntries.any { !it.pinned } }
    }
    val canBrowseHistory = uiState.historyVisible && !manager.backupImportInProgress

    LaunchedEffect(hasHistoryEntries, hasArchiveRecords) {
        if(!hasHistoryEntries && hasArchiveRecords) {
            activeMode = ClipboardHistoryContentMode.Archives
        } else if(hasHistoryEntries && !hasArchiveRecords) {
            activeMode = ClipboardHistoryContentMode.Clips
        }
    }

    LaunchedEffect(activeMode, visibleKeySet, canBrowseHistory) {
        if(canBrowseHistory) selectedKeys.retainAll { it in visibleKeySet } else selectedKeys.clear()
        if(activeMode != ClipboardHistoryContentMode.Clips || !canBrowseHistory) clipPreview = null
    }

    LaunchedEffect(
        activeMode,
        activeFilter,
        archiveProviderFilter,
        archiveStatusFilter,
        archiveMediaFilter,
        archiveColorFilter,
        archiveSortMode,
        archiveSortDirection,
        selectionMode,
        debouncedQuery,
        downloadsVisible
    ) {
        clipboardControlsVisible = true
    }

    LaunchedEffect(activeFilter, showPinnedOnTop) {
        clipsGridState.requestScrollToItem(0)
    }
    LaunchedEffect(
        archiveProviderFilter,
        archiveStatusFilter,
        archiveMediaFilter,
        archiveColorFilter,
        archiveSortMode,
        archiveSortDirection
    ) {
        archivesGridState.requestScrollToItem(0)
    }

    val keepControlsVisible = searching || selectionMode
    val scrollControlsConnection = rememberScrollControlsConnection(
        state = clipsGridState,
        controlsVisible = clipboardControlsVisible,
        keepVisible = keepControlsVisible,
        onControlsVisibleChanged = { clipboardControlsVisible = it }
    )

    val previewEntry = clipPreview?.entryKey?.let { key ->
        allEntries.firstOrNull { it.selectionKey() == key }
    }
    fun clearArchiveFilters() {
        archiveProviderFilter = ClipboardArchiveProviderFilter.All
        archiveStatusFilter = ClipboardArchiveStatusFilter.All
        archiveMediaFilter = ClipboardMediaFilter.All
        archiveColorFilter = ClipboardArchiveColorFilter.All
    }

    fun clearSelection() {
        selectedKeys.clear()
    }

    fun handleBack() {
        when {
            downloadsVisible -> downloadsVisible = false
            selectionMode -> clearSelection()
            searching -> {
                query.value = ""
                searching = false
                clipboardControlsVisible = true
            }
            else -> navController.navigateUp()
        }
    }

    fun toggleSelection(key: String) {
        if(key in selectedKeys) selectedKeys.remove(key) else selectedKeys.add(key)
    }

    fun requestDelete(entries: List<ClipboardEntry>) {
        if(entries.isEmpty()) return

        if(shouldSkipDeleteConfirmation(skipDeleteConfirmation, entries)) {
            manager.removeAll(entries)
            selectedKeys.removeAll(entries.map { it.selectionKey() }.toSet())
            if(clipPreview != null && entries.any { it.selectionKey() == clipPreview?.entryKey }) {
                clipPreview = null
            }
        } else {
            deleteRequest = if(entries.size == 1) {
                DeleteRequest.Single(entries.first())
            } else {
                DeleteRequest.Bulk(entries)
            }
        }
    }

    BackHandler(enabled = selectionMode || downloadsVisible || searching) {
        handleBack()
    }
    BackHandler(enabled = tagSearch.visible) {
        tagSearch.dismiss(query.value)
        keyboardController?.hide()
    }

    Column(modifier = Modifier.fillMaxSize().onSizeChanged { contentHeight = it.height }) {
        when {
            !canBrowseHistory -> ClipboardHistoryTitle(stringResource(R.string.clipboard_browser_title), ::handleBack)
            downloadsVisible -> ClipboardHistoryTitle(
                stringResource(R.string.clipboard_history_downloads_title), ::handleBack, archiveDownloadItems.size
            )
            selectionMode -> ClipboardHistoryTitle(
                stringResource(R.string.clipboard_history_selected_count, selectedKeys.size), ::handleBack
            )
            searching -> ClipboardSearchBar(
                mode = activeMode, query = query, controller = searchEditor,
                count = if(activeMode == ClipboardHistoryContentMode.Archives) visibleArchives.size else visibleEntries.size,
                onBack = ::handleBack, archiveFiltersActive = archiveFiltersActive,
                onShowFilters = { archiveFiltersVisible = true }
            )
            clipsOnly -> Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ClipboardBackButton(::handleBack)
                Text(stringResource(R.string.clipboard_history_mode_clips), Modifier.weight(1f).padding(start = 6.dp),
                    style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { searching = true }) {
                    Icon(Icons.Default.Search, stringResource(R.string.clipboard_search_clips))
                }
            }
            else -> ClipboardBrowserTitle(
                mode = activeMode,
                onModeSelected = { activeMode = it },
                onSearch = { searching = true },
                archiveDownloadActionCount = archiveUiSnapshot.downloadActionCount,
                archiveFiltersActive = archiveFiltersActive,
                onShowFilters = { archiveFiltersVisible = true },
                compact = compactGrid.value,
                onToggleGrid = if(useSingleColumn) null else {
                    {
                        archivesGridState.requestScrollToItem(archivesGridState.firstVisibleItemIndex)
                        compactGrid.setValue(!compactGrid.value)
                    }
                },
                onExtract = if(manager.ocrRequests.value.isEmpty() && hasImagesForOcr) {
                    manager::extractExistingArchiveText
                } else null,
                tagCount = if(imageTaggingEnabled && archiveActivitySnapshot.imageTaggingState.remainingCount == 0) {
                    archiveUiSnapshot.imageTagEligibleCount
                } else 0,
                onTag = manager::tagExistingArchiveImages,
                onBack = ::handleBack,
                onCleanup = {
                    archiveStorageMessage = null
                    archiveStorageCleanupError = false
                    archiveStorageVisible = true
                },
                onDownloads = { downloadsVisible = true }
            )
        }

        when {
            manager.backupImportInProgress -> {
                BackupImportProgressScreen(onClose = ::handleBack)
            }

            downloadsVisible && uiState.historyEnabled && uiState.historyVisible -> {
                ClipboardArchiveDownloadsScreen(
                    items = archiveDownloadItems, previews = archiveUiSnapshot.previewFilesByArchiveKey,
                    providerFilter = archiveDownloadProviderFilter,
                    modifier = Modifier.weight(1f),
                    onProviderFilterSelected = { archiveDownloadProviderFilter = it },
                    onRetry = if(offlineMode) null else { item -> manager.retryArchiveMedia(item) },
                    onDelete = { item ->
                        if(item.mediaCount > 1) manager.deleteArchiveDownload(item)
                        else manager.linkArchives[item.archiveKey]?.let { post ->
                            archiveDeleteRequest = ArchiveDeleteRequest(listOf(post))
                        }
                    },
                    onRetryAll = if(offlineMode) null else { items -> manager.retryAllArchiveDownloads(items) },
                    onStop = { manager.stopArchiveDownload(it) },
                    onStopAll = { items -> items.forEach { manager.stopArchiveDownload(it) } }
                )
            }

            uiState.ioFailure -> {
                ScrollableList(modifier = Modifier.weight(1f)) {
                    PaymentSurface(isPrimary = true) {
                        PaymentSurfaceHeading(title = stringResource(R.string.action_clipboard_manager_error_general_title))
                        ParagraphText(
                            stringResource(
                                R.string.action_clipboard_manager_error_general_text,
                                manager.clipboardIOFailureReason
                            )
                        )
                        Button(
                            onClick = { manager.saveClipboard() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.action_clipboard_manager_retry_saving_loading))
                        }
                        Button(
                            onClick = {
                                manager.clipboardIOFailure.value = false
                                clipboardHistoryEnabled.setValue(false)
                                manager.deleteClipboard()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.action_clipboard_manager_delete_corrupted_clipboard_button))
                        }
                    }
                }
            }

            !uiState.historyEnabled -> {
                ScrollableList(modifier = Modifier.weight(1f)) {
                    PaymentSurface(isPrimary = true) {
                        PaymentSurfaceHeading(title = stringResource(R.string.action_clipboard_manager_error_clipboard_history_disabled_title))
                        ParagraphText(stringResource(R.string.action_clipboard_manager_error_clipboard_history_disabled_text_v2))
                        Button(
                            onClick = { clipboardHistoryEnabled.setValue(true) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.action_clipboard_manager_enable_clipboard_history_button))
                        }
                    }
                }
            }

            uiState.incognitoMode -> {
                ScrollableList(modifier = Modifier.weight(1f)) {
                    PaymentSurface(isPrimary = true) {
                        PaymentSurfaceHeading(title = stringResource(R.string.action_clipboard_manager_incognito_title))
                        ParagraphText(stringResource(R.string.action_clipboard_manager_incognito_text))
                        Button(
                            onClick = {
                                navController.navigate(
                                    ClipboardHistoryAction.settingsMenu?.navPath ?: "actions/clipboard_history"
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.clipboard_history_open_settings))
                        }
                    }
                }
            }

            !manager.clipboardLoaded -> {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator()
                    Text(
                        stringResource(R.string.clipboard_history_loading),
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            activeMode == ClipboardHistoryContentMode.Clips && !hasHistoryEntries && !hasArchiveRecords -> {
                ClipboardEmptyHistory(Modifier.weight(1f))
            }

            else -> {
                ClipboardBrowserControls(
                    visible = clipboardControlsVisible || keepControlsVisible,
                    selectionMode = selectionMode,
                    activeMode = activeMode,
                    activeFilter = activeFilter,
                    filterCounts = clipResults.counts,
                    onFilterSelected = { activeFilter = it },
                    suggestions = {
                        if(searching) ClipboardTagSuggestions(
                            search = tagSearch,
                            controller = searchEditor,
                            height = with(density) { (contentHeight / 3).toDp() }.coerceAtMost(192.dp),
                            onFinish = { keyboardController?.hide() }
                        )
                    }
                ) {
                    if(!clipsOnly && archiveBackfillInProgress) {
                        ClipboardArchiveBackfillStatus(remainingCount = archiveBackfillRemainingCount)
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if(!clipsOnly && uiState.fetchMissingVisible && !selectionMode) {
                        ClipboardFetchMissingBar(manager = manager)
                    }
                    if(activeMode == ClipboardHistoryContentMode.Archives) {
                        ClipboardImageTaggingStatus(
                            state = archiveActivitySnapshot.imageTaggingState,
                            onDownloadModel = manager::downloadImageTagModel
                        )
                    }
                    if(activeMode == ClipboardHistoryContentMode.Archives) {
                        ClipboardOcrStatus(
                            remaining = manager.ocrRequests.value.size,
                            onCancel = manager::cancelTextExtraction
                        )
                    }
                }

                when (activeMode) {
                    ClipboardHistoryContentMode.Clips -> ClipboardClipsContent(
                        modifier = Modifier.weight(1f).nestedScroll(scrollControlsConnection),
                        gridState = clipsGridState,
                        visibleEntries = visibleEntries,
                        activeFilter = activeFilter,
                        useSingleColumn = useSingleColumn,
                        selectionMode = selectionMode,
                        selectedKeys = selectedKeySet,
                        previewLoadingByText = manager.previewLoadingByText,
                        expectedPreviewMediaCount = manager::expectedPreviewMediaCount,
                        canRetryPreview = manager::canRetryPreview,
                        canRearchive = manager::canRearchive,
                        onPin = manager::onTogglePin,
                        onRetryPreview = manager::retryPreviewForEntry,
                        onRearchive = manager::rearchiveEntry,
                        previewState = uiState.previewState,
                        onClearSearch = if(query.value.isBlank()) null else { { query.value = "" } },
                        onResetFilter = { activeFilter = ClipboardHistoryFilter.All },
                        onToggleSelection = { toggleSelection(it.selectionKey()) },
                        onOpenPreview = { entry, page -> clipPreview = ClipPreview(entry.selectionKey(), page) },
                        onDelete = { requestDelete(listOf(it)) },
                        onCopy = { copyTextClip(context, it) }
                    )

                    ClipboardHistoryContentMode.Archives -> ClipboardArchivesContent(
                        modifier = Modifier.weight(1f),
                        gridState = archivesGridState,
                        visibleArchives = visibleArchives,
                        previewFilesByKey = archiveUiSnapshot.previewFilesByArchiveKey,
                        colorAnalysisInProgress = archiveColorAnalysisInProgress,
                        archiveBackfillInProgress = archiveBackfillInProgress,
                        archiveBackfillRemainingCount = archiveBackfillRemainingCount,
                        useSingleColumn = useSingleColumn,
                        loadingArchiveKeys = archiveActivitySnapshot.loadingArchiveKeys,
                        progressByArchiveKey = archiveActivitySnapshot.progressByArchiveKey,
                        compact = compactGrid.value && !useSingleColumn,
                        onClearSearch = if(query.value.isBlank()) null else { { query.value = "" } },
                        onResetFilters = if(archiveFiltersActive) ::clearArchiveFilters else null,
                        onOpen = { archive, page ->
                            gallery = ArchiveGallerySession(visibleArchives.map { it.key }, archive.key, page)
                        },
                        onRetry = if(offlineMode) null else { archive -> manager.retryArchive(archive) },
                        selectedKeys = selectedKeySet,
                        onSelect = { toggleSelection(it.key) }
                    )
                }
            }
        }

        if(selectionMode && activeMode == ClipboardHistoryContentMode.Clips) {
            ClipboardHistorySelectionBottomBar(
                allVisibleSelected = allVisibleSelected,
                hasPinnedSelection = hasPinnedSelection,
                hasUnpinnedSelection = hasUnpinnedSelection,
                onSelectAll = {
                    if(allVisibleSelected) clearSelection()
                    else {
                        selectedKeys.clear()
                        selectedKeys.addAll(visibleKeySet)
                    }
                },
                onDeleteSelected = { requestDelete(selectedEntries) },
                onPinSelected = {
                    manager.setPinned(selectedEntries, true)
                    clearSelection()
                },
                onUnpinSelected = {
                    manager.setPinned(selectedEntries, false)
                    clearSelection()
                }
            )
        } else if(selectionMode && activeMode == ClipboardHistoryContentMode.Archives) {
            val selection = remember(visibleArchives, selectedKeySet) {
                ArchiveSelection(visibleArchives, selectedKeySet)
            }
            val retryable by remember(selection, offlineMode) {
                derivedStateOf {
                    if(offlineMode) emptyList() else selection.retryable(manager.archiveDownloadItemsForUi())
                }
            }
            if(selection.posts.isNotEmpty()) ClipboardArchiveSelectionBar(
                selectedCount = selection.posts.size,
                allSelected = selection.posts.size == visibleArchives.size,
                onSelectAll = {
                    selectedKeys.clear()
                    if(selection.posts.size < visibleArchives.size) selectedKeys.addAll(visibleKeySet)
                },
                onCopy = {
                    copyArchiveLink(context, selection.links())
                    clearSelection()
                },
                onRetry = if(retryable.isEmpty()) null else {
                    {
                        manager.retryAllArchiveDownloads(retryable)
                        clearSelection()
                    }
                },
                onDelete = { archiveDeleteRequest = ArchiveDeleteRequest(selection.posts) }
            )
        }
    }

    previewEntry?.let { entry ->
        ClipboardHistoryImagePreviewDialog(
            entry = entry,
            page = clipPreview?.page ?: 0,
            previewState = uiState.previewState,
            previewLoading = entry.text?.let { manager.previewLoadingByText[it] == true } == true,
            onDismiss = { clipPreview = null },
            onTogglePin = { manager.onTogglePin(entry) },
            onDelete = { requestDelete(listOf(entry)) },
            onShare = { file, mimeType -> shareMediaFile(context, file, mimeType) }
        )
    }

    gallery?.let { session ->
        val posts = remember(session, allArchives) {
            val byKey = allArchives.associateBy { it.key }
            session.keys.mapNotNull(byKey::get)
        }
        if(posts.isEmpty()) {
            LaunchedEffect(session) { gallery = null }
        } else {
            Dialog(
                onDismissRequest = { gallery = null },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                ClipboardArchiveGallery(
                    session = session,
                    posts = posts,
                    activity = archiveActivitySnapshot,
                    itemsFor = manager::archiveGalleryItems,
                    onDismiss = { gallery = null },
                    onRetry = if(offlineMode) null else { archive -> manager.retryArchive(archive) },
                    onTagImage = manager::tagArchiveMedia,
                    extracting = manager.ocrRequests.value,
                    onExtractText = manager::extractArchiveText,
                    onDelete = { archiveDeleteRequest = ArchiveDeleteRequest(it) },
                    onShare = { shareArchiveMedia(context, it) }
                )
            }
        }
    }

    deleteRequest?.let { request ->
        ClipboardDeleteConfirmationDialog(
            deleteRequest = request,
            onDismiss = { deleteRequest = null },
            onConfirm = {
                val entries = when(request) {
                    is DeleteRequest.Single -> listOf(request.entry)
                    is DeleteRequest.Bulk -> request.entries
                }
                manager.removeAll(entries)
                selectedKeys.removeAll(entries.map { it.selectionKey() }.toSet())
                if(clipPreview != null && entries.any { it.selectionKey() == clipPreview?.entryKey }) {
                    clipPreview = null
                }
                deleteRequest = null
            }
        )
    }

    archiveDeleteRequest?.let { request ->
        ClipboardArchiveDeleteConfirmationDialog(
            request = request,
            storedBytes = request.keys.sumOf { storageInventory.archiveBytesByKey[it] ?: 0L },
            hasClip = remember(request, manager.clipboardHistory.toList()) {
                manager.clipboardHistory.any { it.resolvedArchiveKey() in request.keys }
            },
            onDismiss = { archiveDeleteRequest = null },
            onConfirm = { deleteClips ->
                manager.deleteArchives(request.keys, deleteClips = deleteClips)
                clearSelection()
                gallery = null
                archiveDeleteRequest = null
            }
        )
    }

    if(archiveFiltersVisible) {
        @OptIn(ExperimentalMaterial3Api::class)
        ClipboardArchiveFilterSheet(
            resultCount = if(archiveColorAnalysisInProgress) null else visibleArchives.size,
            providerFilter = archiveProviderFilter,
            statusFilter = archiveStatusFilter,
            mediaFilter = archiveMediaFilter,
            colorFilter = archiveColorFilter,
            sortMode = archiveSortMode,
            sortDirection = archiveSortDirection,
            onProviderFilterSelected = { archiveProviderFilter = it },
            onStatusFilterSelected = { archiveStatusFilter = it },
            onMediaFilterSelected = { archiveMediaFilter = it },
            onColorFilterSelected = { archiveColorFilter = it },
            onSortModeSelected = { archiveSortModeSetting.setValue(it.storedValue) },
            onSortDirectionSelected = { archiveSortDirectionSetting.setValue(it.storedValue) },
            onResetFilters = ::clearArchiveFilters,
            onDismiss = { archiveFiltersVisible = false }
        )
    }

    if(archiveStorageVisible) {
        @OptIn(ExperimentalMaterial3Api::class)
        ClipboardArchiveStorageSheet(
            inventory = storageInventory,
            downloadsActive = manager.hasActiveArchiveDownloads(),
            loading = archiveStorageLoading,
            busy = archiveStorageBusy,
            message = archiveStorageMessage,
            error = archiveStorageCleanupError,
            onDelete = { paths ->
                coroutineScope.launch {
                    archiveStorageBusy = true
                    archiveStorageCleanupError = false
                    archiveStorageMessage = null
                    try {
                        val result = manager.deleteUnreferencedClipboardMedia(paths)
                        archiveStorageCleanupError = result == null || result.failedCount > 0
                        archiveStorageMessage = when {
                            result == null -> context.getString(R.string.clipboard_cleanup_changed)
                            result.failedCount > 0 -> context.resources.getQuantityString(
                                R.plurals.clipboard_cleanup_partial,
                                result.failedCount,
                                android.text.format.Formatter.formatShortFileSize(context, result.deletedBytes),
                                result.failedCount
                            )
                            result.deletedCount == 0 -> context.getString(R.string.clipboard_cleanup_changed)
                            else -> context.resources.getQuantityString(
                                R.plurals.clipboard_cleanup_deleted,
                                result.deletedCount,
                                result.deletedCount,
                                android.text.format.Formatter.formatShortFileSize(context, result.deletedBytes)
                            )
                        }
                    } catch(e: CancellationException) {
                        throw e
                    } catch(e: Exception) {
                        archiveStorageCleanupError = true
                        archiveStorageMessage = context.getString(R.string.clipboard_cleanup_error)
                    } finally {
                        archiveStorageBusy = false
                    }
                }
            },
            onKeep = { path ->
                coroutineScope.launch {
                    archiveStorageBusy = true
                    archiveStorageCleanupError = false
                    archiveStorageMessage = null
                    try {
                        val kept = manager.recoverUnreferencedClipboardMedia(setOf(path))
                        archiveStorageMessage = context.getString(
                            if(kept > 0) R.string.clipboard_cleanup_kept else R.string.clipboard_cleanup_changed
                        )
                    } catch(e: CancellationException) {
                        throw e
                    } catch(e: Exception) {
                        archiveStorageCleanupError = true
                        archiveStorageMessage = context.getString(R.string.clipboard_cleanup_keep_error)
                    } finally {
                        archiveStorageBusy = false
                    }
                }
            },
            onRetry = { archiveStorageRefresh++ },
            onDismiss = { archiveStorageVisible = false }
        )
    }
}

@Composable
internal fun ClipboardBrowserTitle(
    mode: ClipboardHistoryContentMode,
    onModeSelected: (ClipboardHistoryContentMode) -> Unit,
    onSearch: () -> Unit,
    archiveDownloadActionCount: Int,
    archiveFiltersActive: Boolean,
    onShowFilters: () -> Unit,
    compact: Boolean,
    onToggleGrid: (() -> Unit)?,
    onExtract: (() -> Unit)?,
    tagCount: Int,
    onTag: () -> Unit,
    onBack: () -> Unit,
    onCleanup: () -> Unit,
    onDownloads: () -> Unit
) {
    val archive = mode == ClipboardHistoryContentMode.Archives
    val clips = stringResource(R.string.clipboard_history_mode_clips)
    val archives = stringResource(R.string.clipboard_history_mode_archives)
    val gridLabel = stringResource(if(compact) R.string.clipboard_archive_captions else R.string.clipboard_archive_compact)
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.titleMedium
    var menuOpen by remember(mode) { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Reserve Back, Search, More and both tab labels before fitting optional 48 dp actions.
        val tabsWidth = with(LocalDensity.current) {
            listOf(clips, archives).sumOf { label ->
                (measurer.measure(label, style).size.width + 12.dp.roundToPx()).coerceAtLeast(48.dp.roundToPx())
            }.toDp()
        }
        val (filtersVisible, gridVisible, downloadsVisible) = clipboardHeaderActions(
            slots = ((maxWidth - tabsWidth - 48.dp * 3) / 48.dp).toInt(),
            archive = archive,
            canToggleGrid = onToggleGrid != null,
            downloadCount = archiveDownloadActionCount
        )
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ClipboardBackButton(onBack)
            Row(Modifier.weight(1f).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                ClipboardModeTab(clips, !archive) { onModeSelected(ClipboardHistoryContentMode.Clips) }
                ClipboardModeTab(archives, archive) { onModeSelected(ClipboardHistoryContentMode.Archives) }
            }
            IconButton(onClick = onSearch) {
                Icon(Icons.Default.Search, stringResource(if(archive) R.string.clipboard_search_archive else R.string.clipboard_search_clips))
            }
            if(gridVisible && onToggleGrid != null) {
                IconButton(onClick = onToggleGrid) {
                    Icon(painterResource(if(compact) R.drawable.clipboard_captions else R.drawable.clipboard_compact), gridLabel)
                }
            }
            if(filtersVisible) ClipboardArchiveFilterButton(archiveFiltersActive, onShowFilters)
            if(downloadsVisible) {
                IconButton(onClick = onDownloads) {
                    BadgedBox(badge = {
                        Badge { Text(if(archiveDownloadActionCount > 99) "99+" else archiveDownloadActionCount.toString()) }
                    }) {
                        Icon(painterResource(R.drawable.clipboard_download), stringResource(R.string.clipboard_history_downloads_open))
                    }
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    BadgedBox(badge = {
                        if(!downloadsVisible && archiveDownloadActionCount > 0) Badge()
                    }) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.clipboard_archive_more))
                    }
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    @Composable
                    fun Action(label: String, run: () -> Unit) {
                        DropdownMenuItem(text = { Text(label) }, onClick = {
                            menuOpen = false
                            run()
                        })
                    }
                    if(!downloadsVisible) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.clipboard_history_downloads_title)) },
                            trailingIcon = {
                                if(archiveDownloadActionCount > 0) Badge { Text(archiveDownloadActionCount.toString()) }
                            },
                            onClick = { menuOpen = false; onDownloads() }
                        )
                    }
                    if(archive) {
                        if(!filtersVisible) Action(stringResource(R.string.clipboard_history_archive_filter_open), onShowFilters)
                        if(!gridVisible && onToggleGrid != null) Action(gridLabel, onToggleGrid)
                        if(onExtract != null) Action(stringResource(R.string.clipboard_ocr_extract_existing), onExtract)
                        if(tagCount > 0) Action(stringResource(R.string.clipboard_history_tag_existing_images, tagCount), onTag)
                    }
                    Action(stringResource(R.string.clipboard_cleanup_open), onCleanup)
                }
            }
        }
    }
}

@Composable
private fun ClipboardModeTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 52.dp).widthIn(min = 48.dp)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        val color = if(selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        Column(Modifier.width(IntrinsicSize.Max)) {
            Text(
                label, color = color, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 14.dp, bottom = 11.dp)
            )
            Box(Modifier.fillMaxWidth().height(3.dp).background(if(selected) color else Color.Transparent, CircleShape))
        }
    }
}

@Composable
internal fun ClipboardSearchBar(
    mode: ClipboardHistoryContentMode,
    query: MutableState<String>,
    controller: ActionTextEditController,
    count: Int,
    onBack: () -> Unit,
    archiveFiltersActive: Boolean,
    onShowFilters: () -> Unit
) {
    val archive = mode == ClipboardHistoryContentMode.Archives
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        ClipboardBackButton(onBack)
        Box(Modifier.weight(1f)) {
            SettingsTextEdit(
                searchField = true, text = query,
                icon = { Icon(Icons.Default.Search, null) },
                trailingContent = if(query.value.isEmpty()) null else {
                    {
                        IconButton(onClick = { query.value = "" }) {
                            Icon(Icons.Default.Clear, stringResource(R.string.clipboard_history_clear_search))
                        }
                    }
                },
                placeholder = stringResource(if(archive) R.string.clipboard_search_archive else R.string.clipboard_search_clips),
                controller = controller, autocorrect = false, forceQwerty = true,
                autofocus = !LocalInspectionMode.current && remember { query.value.isEmpty() }
            )
        }
        Text(count.toString(), Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelLarge)
        if(archive) ClipboardArchiveFilterButton(archiveFiltersActive, onShowFilters)
    }
}

@Composable
internal fun ClipboardEmptyHistory(modifier: Modifier) {
    ClipboardEmptyState(
        modifier = modifier, title = stringResource(R.string.clipboard_empty_title),
        body = stringResource(R.string.clipboard_history_empty), icon = R.drawable.clipboard_manager
    )
}

@Composable
internal fun ClipboardBrowserControls(
    visible: Boolean,
    selectionMode: Boolean,
    activeMode: ClipboardHistoryContentMode,
    activeFilter: ClipboardHistoryFilter,
    filterCounts: Map<ClipboardHistoryFilter, Int>,
    onFilterSelected: (ClipboardHistoryFilter) -> Unit,
    suggestions: @Composable () -> Unit,
    status: @Composable () -> Unit
) {
    if(selectionMode) return
    suggestions()
    status()
    if(activeMode == ClipboardHistoryContentMode.Clips) {
        ClipboardScrollControlsVisibility(visible) {
            Box(Modifier.padding(vertical = 6.dp)) {
                ClipboardHistoryFilterRow(activeFilter, filterCounts, onFilterSelected)
            }
        }
    }
}

@Composable
private fun ClipboardScrollControlsVisibility(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(expandFrom = Alignment.Top) + slideInVertically { -it } + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + slideOutVertically { -it } + fadeOut()
    ) {
        Column {
            content()
        }
    }
}

@Composable
private fun rememberScrollControlsConnection(
    state: LazyStaggeredGridState,
    controlsVisible: Boolean,
    keepVisible: Boolean,
    onControlsVisibleChanged: (Boolean) -> Unit
): NestedScrollConnection {
    val onVisibilityChanged by rememberUpdatedState(onControlsVisibleChanged)
    val thresholdPx = with(LocalDensity.current) { 48.dp.toPx() }
    val atTop by remember(state) { derivedStateOf { !state.canScrollBackward } }
    LaunchedEffect(state) {
        snapshotFlow { !state.canScrollBackward }.collect { atTop ->
            if(atTop) onVisibilityChanged(true)
        }
    }
    // Discard accumulated movement when visibility, interaction mode, or the top boundary changes.
    return remember(state, thresholdPx, controlsVisible, keepVisible, atTop) {
        val tracker = ClipboardControlsScrollTracker(thresholdPx)
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if(source == NestedScrollSource.UserInput && !keepVisible) {
                    val visible = tracker.onScroll(consumed.y, controlsVisible)
                    if(visible != controlsVisible) onVisibilityChanged(visible)
                }
                return Offset.Zero
            }
        }
    }
}

@Composable
internal fun ClipboardClipsContent(
    modifier: Modifier,
    gridState: LazyStaggeredGridState,
    visibleEntries: List<ClipboardEntry>,
    activeFilter: ClipboardHistoryFilter,
    useSingleColumn: Boolean,
    selectionMode: Boolean,
    selectedKeys: Collection<String>,
    previewLoadingByText: Map<String, Boolean>,
    expectedPreviewMediaCount: (ClipboardEntry) -> Int?,
    canRetryPreview: (ClipboardEntry) -> Boolean,
    canRearchive: (ClipboardEntry) -> Boolean,
    onPin: (ClipboardEntry) -> Unit,
    onRetryPreview: (ClipboardEntry) -> Unit,
    onRearchive: (ClipboardEntry) -> Unit,
    previewState: ClipboardPreviewState,
    onClearSearch: (() -> Unit)?,
    onResetFilter: () -> Unit,
    onToggleSelection: (ClipboardEntry) -> Unit,
    onOpenPreview: (ClipboardEntry, Int) -> Unit,
    onDelete: (ClipboardEntry) -> Unit,
    onCopy: (ClipboardEntry) -> Unit
) {
    if(visibleEntries.isEmpty()) {
        val onClearFilters = onResetFilter.takeIf { activeFilter != ClipboardHistoryFilter.All }
        if(onClearSearch == null && onClearFilters == null) {
            ClipboardEmptyHistory(modifier)
        } else {
            ClipboardEmptyState(modifier, stringResource(R.string.clipboard_history_no_results_title)) {
                ClipboardEmptyActions(onClearSearch, onClearFilters)
            }
        }
        return
    }

    LazyVerticalStaggeredGrid(
        modifier = modifier.fillMaxWidth(),
        state = gridState,
        columns = if(useSingleColumn || LocalDensity.current.fontScale > 1.3f) {
            StaggeredGridCells.Fixed(1)
        } else {
            StaggeredGridCells.Adaptive(160.dp)
        },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        verticalItemSpacing = ClipboardGridGap,
        horizontalArrangement = Arrangement.spacedBy(ClipboardGridGap)
    ) {
        items(visibleEntries, key = { it.lazyListKey() }) { entry ->
            val isSelected = entry.selectionKey() in selectedKeys
            val loading = previewState.showsEmbed && entry.text?.let { previewLoadingByText[it] == true } == true
            ClipboardClipTile(
                entry = entry, state = previewState, loading = loading,
                totalCount = expectedPreviewMediaCount(entry),
                selection = if(selectionMode) isSelected else null,
                onSelect = { onToggleSelection(entry) }, onOpen = { onOpenPreview(entry, it) },
                onCopy = { onCopy(entry) }, onPin = { onPin(entry) }, onDelete = { onDelete(entry) },
                onRetry = if(previewState.linkPreviewsEnabled && entry.shouldShowManualPreviewRetry() &&
                    entry.text != null && previewLoadingByText[entry.text] != true) {
                    { onRetryPreview(entry) }
                } else null,
                retryEnabled = canRetryPreview(entry),
                onRearchive = if(previewState.linkPreviewsEnabled && canRearchive(entry)) {
                    { onRearchive(entry) }
                } else null
            )
        }
    }
}

@Composable
internal fun ClipboardArchivesContent(
    modifier: Modifier,
    gridState: LazyStaggeredGridState,
    visibleArchives: List<ClipboardLinkArchive>,
    previewFilesByKey: Map<String, List<java.io.File>>,
    colorAnalysisInProgress: Boolean,
    archiveBackfillInProgress: Boolean,
    archiveBackfillRemainingCount: Int,
    useSingleColumn: Boolean,
    loadingArchiveKeys: Set<String>,
    progressByArchiveKey: Map<String, ClipboardArchiveDownloadProgress>,
    compact: Boolean,
    onClearSearch: (() -> Unit)?,
    onResetFilters: (() -> Unit)?,
    onOpen: (ClipboardLinkArchive, Int) -> Unit,
    onRetry: ((ClipboardLinkArchive) -> Unit)?,
    selectedKeys: Set<String>,
    onSelect: (ClipboardLinkArchive) -> Unit
) {
    if(colorAnalysisInProgress) {
        ClipboardEmptyState(
            modifier, stringResource(R.string.clipboard_history_archive_analyzing_colors), loading = true
        )
        return
    }

    if(visibleArchives.isEmpty()) {
        when {
            archiveBackfillInProgress -> ClipboardEmptyState(
                modifier,
                title = stringResource(R.string.clipboard_history_archive_backfill_saving),
                body = stringResource(R.string.clipboard_history_archive_backfill_remaining, archiveBackfillRemainingCount),
                loading = true
            ) { ClipboardEmptyActions(onClearSearch, onResetFilters) }
            onClearSearch != null || onResetFilters != null -> {
                ClipboardEmptyState(modifier, stringResource(R.string.clipboard_archive_no_matches)) {
                    ClipboardEmptyActions(onClearSearch, onResetFilters)
                }
            }
            else -> ClipboardEmptyState(
                modifier, title = stringResource(R.string.clipboard_archive_empty),
                body = stringResource(R.string.clipboard_archive_empty_hint), icon = R.drawable.image
            )
        }
        return
    }

    LaunchedEffect(gridState, visibleArchives, previewFilesByKey) {
        snapshotFlow {
            // Don't compete with visible cards for decode time during a fling.
            if(gridState.isScrollInProgress) return@snapshotFlow null
            val items = gridState.layoutInfo.visibleItemsInfo
            if(gridState.lastScrolledBackward) items.firstOrNull()?.let { it.index - 1 downTo it.index - 4 }
            else items.lastOrNull()?.let { it.index + 1..it.index + 4 }
        }.collectLatest { ahead ->
            if(ahead == null) return@collectLatest
            for(index in ahead) {
                val archive = visibleArchives.getOrNull(index) ?: break
                val files = previewFilesByKey[archive.key] ?: continue
                for(file in files.take(4)) prefetchClipboardBitmap(file)
            }
        }
    }

    LazyVerticalStaggeredGrid(
        modifier = modifier.fillMaxWidth(),
        state = gridState,
        columns = when {
            useSingleColumn -> StaggeredGridCells.Fixed(1)
            compact -> StaggeredGridCells.Adaptive(104.dp)
            else -> StaggeredGridCells.Adaptive(148.dp)
        },
        contentPadding = PaddingValues(horizontal = if(compact) 3.dp else 10.dp, vertical = 4.dp),
        verticalItemSpacing = if(compact) 3.dp else 12.dp,
        horizontalArrangement = Arrangement.spacedBy(if(compact) 3.dp else ClipboardGridGap)
    ) {
        items(
            items = visibleArchives,
            key = { it.key }
        ) { archive ->
            ClipboardArchiveCard(
                archive = archive,
                previewFiles = previewFilesByKey[archive.key].orEmpty(),
                loading = archive.key in loadingArchiveKeys,
                progress = progressByArchiveKey[archive.key],
                compact = compact,
                onOpen = { onOpen(archive, it) },
                onRetry = if(selectedKeys.isEmpty()) onRetry?.let { retry -> { retry(archive) } } else null,
                selected = if(selectedKeys.isEmpty()) null else archive.key in selectedKeys,
                onSelect = { onSelect(archive) }
            )
        }
    }
}
