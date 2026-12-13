package org.futo.inputmethod.latin.uix.actions.clipboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import java.io.File
import org.futo.inputmethod.latin.R
import org.futo.inputmethod.latin.uix.ActionTextEditController

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserHistory() = BrowserPreview()

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserHistoryCollapsed() = BrowserPreview(collapsed = true)

@Preview(widthDp = 360, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveNarrow() = BrowserPreview(archive = true)

@Preview(widthDp = 480, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveWide() = BrowserPreview(archive = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserHistoryEmpty() = BrowserPreview(empty = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserDownloadsEmpty() = DownloadsPreview(empty = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserDownloads() = DownloadsPreview()

@Preview(widthDp = 360, heightDp = 780, fontScale = 1.5f)
@Composable
private fun ClipboardBrowserDownloadsLargeText() = DownloadsPreview()

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserDownloadsBatch() = DownloadsPreview(batch = true)

@Composable
private fun DownloadsPreview(empty: Boolean = false, batch: Boolean = false) {
    val context = LocalContext.current
    val samples = remember { BrowserSamples(context.clipboardDir) }
    val active = samples.archives[1]
    val media = active.media.last()
    val waiting = samples.archives[7].let { post ->
        post.copy(media = post.media.map {
            if(it.sourceIndex == 5) it.copy(status = ClipboardArchiveMediaStatus.Pending, fileName = null) else it
        })
    }
    val queue = if(empty) emptyList() else archiveDownloadItems(
        listOf(active, waiting, samples.archives[4]),
        mapOf(active.key to ClipboardArchiveDownloadProgress(
            active.key, media.sourceUrl, media.sourceIndex, 3100000, 5200000, 2, 3
        )),
        loadingArchiveKeys = setOf(active.key),
        queuedSourceUrlsByArchiveKey = mapOf(waiting.key to setOf(waiting.media.last().sourceUrl))
    )
    val items = if(batch) {
        val second = samples.archives[3]
        val failed = samples.archives[6]
        queue + queue.first().copy(
            archiveKey = second.key, title = second.displayTitle(), subtitle = second.displaySubtitle(),
            provider = second.provider, providerLabel = second.providerLabel(), sourceUrl = second.media.last().sourceUrl,
            progress = queue.first().progress?.copy(archiveKey = second.key, completedBytes = 960000)
        ) + queue.last().copy(
            archiveKey = failed.key, title = failed.displayTitle(), subtitle = failed.displaySubtitle(),
            provider = failed.provider, providerLabel = failed.providerLabel(), sourceUrl = failed.media.first().sourceUrl
        )
    } else queue
    MaterialTheme(colorScheme = if(batch) darkColorScheme() else lightColorScheme()) {
        Surface {
            Column(Modifier.fillMaxSize()) {
                ClipboardHistoryTitle(stringResource(R.string.clipboard_history_downloads_title), {}, items.size)
                ClipboardArchiveDownloadsScreen(
                    items = items, previews = samples.files, providerFilter = ClipboardArchiveProviderFilter.All,
                    onProviderFilterSelected = {}, onRetry = {}, onDelete = {}, onRetryAll = {},
                    onStop = {}, onStopAll = {}
                )
            }
        }
    }
}

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserHistorySearch() = BrowserPreview(search = "weekend")

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserHistoryFiltered() = BrowserPreview(filter = ClipboardHistoryFilter.Images)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserHistorySelection() = BrowserPreview(select = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserHistoryDark() = BrowserPreview(dark = true)

@Preview(widthDp = 360, heightDp = 780, fontScale = 1.5f)
@Composable
private fun ClipboardBrowserHistoryLargeText() = BrowserPreview()

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchive() = BrowserPreview(archive = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveEmpty() = BrowserPreview(archive = true, empty = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveNoResults() = BrowserPreview(archive = true, search = "snowfall")

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveFilters() = BrowserPreview(
    archive = true, provider = ClipboardArchiveProviderFilter.Pixiv, showFilters = true
)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveFiltersDark() = BrowserPreview(archive = true, dark = true, showFilters = true)

@Preview(widthDp = 360, heightDp = 780, fontScale = 1.5f)
@Composable
private fun ClipboardBrowserArchiveFiltersLargeText() = BrowserPreview(archive = true, showFilters = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserHistoryNoResults() = BrowserPreview(search = "snowfall")

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveSearch() = BrowserPreview(archive = true, search = "weekend")

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveFiltered() = BrowserPreview(archive = true, provider = ClipboardArchiveProviderFilter.Pixiv)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveDark() = BrowserPreview(archive = true, dark = true)

@Preview(widthDp = 360, heightDp = 780, fontScale = 1.5f)
@Composable
private fun ClipboardBrowserArchiveLargeText() = BrowserPreview(archive = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveCompact() = BrowserPreview(archive = true, compact = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveTransfers() = BrowserPreview(archive = true, compact = true, transfers = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveOffline() = BrowserPreview(archive = true, offline = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveViewer() = ViewerPreview(3, 0)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveViewerPortrait() = ViewerPreview(5, 0)

@Preview(widthDp = 360, heightDp = 780, fontScale = 1.5f)
@Composable
private fun ClipboardBrowserArchiveViewerLargeText() = ViewerPreview(3, 0)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveViewerFailure() = ViewerPreview(1, 2)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveTweet() = ViewerPreview(14, 0)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveTweets() = BrowserPreview(archive = true, provider = ClipboardArchiveProviderFilter.Twitter)

@Composable
private fun ViewerPreview(post: Int, page: Int) {
    val context = LocalContext.current
    val samples = remember { BrowserSamples(context.clipboardDir) }
    val posts = samples.archives
    MaterialTheme {
        ClipboardArchiveGallery(
            session = ArchiveGallerySession(posts.map { it.key }, posts[post].key, page),
            posts = posts,
            activity = ClipboardArchiveActivitySnapshot(emptySet(), emptyMap(), ClipboardImageTaggingState()),
            itemsFor = { it.galleryItems(samples.folder) },
            onDismiss = {}, onRetry = {}, onTagImage = { _, _ -> }, extracting = emptySet(),
            onExtractText = { _, _ -> }, onDelete = {}, onShare = {}
        )
    }
}

private const val SampleTime = 1_780_000_000_000L

internal fun writeLandscape(file: File, index: Int) {
    val palette = when(index % 4) {
        0 -> listOf("#C6C1E1", "#7975A3", "#353954", "#24263A")
        1 -> listOf("#F1BDA8", "#AF807C", "#635774", "#242744")
        2 -> listOf("#FBD194", "#E27556", "#913F4B", "#642D40")
        else -> listOf("#CFE9E5", "#739997", "#335B63", "#233E51")
    }.map(Color::parseColor)
    val h = listOf(360, 720, 420, 560, 630)[index % 5]
    val bitmap = Bitmap.createBitmap(480, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    canvas.drawColor(palette[0])
    paint.color = Color.parseColor("#FFF1CB")
    canvas.drawCircle(if(index % 2 == 0) 340f else 136f, h * 0.26f, 46f + index * 3f, paint)
    for(layer in 1..3) {
        paint.color = palette[layer]
        canvas.drawPath(Path().apply {
            moveTo(0f, h.toFloat())
            for(x in 0..5) {
                val ridge = (index * 7 + x * (3 + index % 4) + layer * 5 + x * x) % 9
                lineTo(x * 96f, h * (0.12f + 0.16f * layer + ridge * 0.04f))
            }
            lineTo(480f, h.toFloat())
            close()
        }, paint)
    }
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    bitmap.recycle()
}

internal class BrowserSamples(dir: File) {
    // Seed the same thumbnail cache the cards read on their first frame.
    val folder = File(dir, "browser-preview").apply { mkdirs() }
    private val pictures = List(13) { index ->
        File(folder, "sample-$index.jpg").apply {
            if(index < 3) writeClipboardSample(this, index) else writeLandscape(this, index)
            decodeClipboardBitmap(this)
            decodeClipboardBitmap(this, preferThumbnail = false)
        }
    }

    private fun post(
        provider: ClipboardPreviewProvider,
        id: String,
        title: String,
        author: String,
        vararg images: Int,
        failed: Boolean = false
    ): ClipboardLinkArchive {
        val url = "https://social.example/$id"
        val media = images.mapIndexed { index, image ->
            ClipboardArchiveMedia(
                sourceUrl = "$url/$index.jpg", sourceIndex = index, mimeType = "image/jpeg",
                fileName = pictures[image].name, status = ClipboardArchiveMediaStatus.Saved
            )
        } + if(failed) listOf(
            ClipboardArchiveMedia("$url/missing.jpg", images.size, "image/jpeg", status = ClipboardArchiveMediaStatus.Failed)
        ) else emptyList()
        return ClipboardLinkArchive(
            key = "${provider.name.lowercase()}:$id", provider = provider, sourceUrl = url, sourceId = id,
            metadata = ClipboardPreviewMetadata(
                provider, url, id, title = title, authorName = author, imageCount = media.size
            ),
            media = media, createdAtEpochMs = SampleTime, updatedAtEpochMs = SampleTime
        )
    }

    val archives = listOf(
        post(ClipboardPreviewProvider.PIXIV, "201", "Weekend by the sea", "Mira Chen", 0),
        post(ClipboardPreviewProvider.MASTODON, "202", "A balcony garden in three steps", "Fern Studio", 2, 1, failed = true),
        post(ClipboardPreviewProvider.REDDIT, "203", "My weekend packing checklist", "papertrail", 1),
        post(ClipboardPreviewProvider.PIXIV, "204", "Field notes from the coast", "Mira Chen", 4, 5, 7),
        post(ClipboardPreviewProvider.TWITTER, "205", "Sketchbook tour", "North Pier", failed = true),
        post(ClipboardPreviewProvider.PIXIV, "206", "Last light", "Jun Park", 6),
        post(ClipboardPreviewProvider.MASTODON, "207", "A walk above the clouds", "Ash Gray", 8),
        post(ClipboardPreviewProvider.REDDIT, "208", "Sunrise studies", "inkstudio", 9, 3, 11, 7, 12, 6),
        post(ClipboardPreviewProvider.PIXIV, "209", "Over the pass", "Jun Park", 10),
        post(ClipboardPreviewProvider.TWITTER, "210", "After rain", "North Pier", 11),
        post(ClipboardPreviewProvider.PIXIV, "211", "In the valley", "Mira Chen", 12),
        post(ClipboardPreviewProvider.MASTODON, "212", "Open studio", "Fern Studio", 2, 0),
        post(ClipboardPreviewProvider.REDDIT, "213", "Colour studies", "papertrail", 5, 8, 3),
        post(ClipboardPreviewProvider.PIXIV, "214", "Harbour", "Ash Gray", 3),
        post(ClipboardPreviewProvider.TWITTER, "215", "The ferry was late, so I had time to sketch the whole harbour twice.", "North Pier")
    )
    val files = archives.associate { archive ->
        archive.key to archive.media.mapNotNull { media -> media.fileName?.let { File(folder, it) } }
    }

    private fun note(text: String, pinned: Boolean = false) =
        ClipboardEntry(SampleTime, pinned, text, null, listOf("text/plain"))

    private fun link(post: ClipboardLinkArchive) = note(post.sourceUrl).copy(
        previewText = post.metadata?.title,
        previewMetadata = post.metadata,
        previewFetchStatus = ClipboardPreviewFetchStatus.Success,
        previewMediaFiles = files.getValue(post.key).mapIndexed { index, file ->
            ClipboardPreviewMedia("browser-preview/${file.name}", sourceIndex = index, mimeType = "image/jpeg")
        }
    )

    val clips = listOf(
        note("Meet at the ferry terminal by 8:15 on Saturday.", pinned = true),
        link(archives[0]),
        ClipboardEntry(SampleTime, false, null, null, listOf("image/jpeg"), backingFile = "browser-preview/sample-1.jpg"),
        note("Weekend list\n• Water bottles\n• Sunscreen\n• Camera batteries"),
        link(archives[1]),
        note("reservations@example.org"),
        note("https://maps.example/routes/harbour-walk?start=east-pier"),
        link(archives[2]),
        note("Gate B · platform 4")
    )
    val index = buildClipboardSearchIndex(clipboardSearchSource(archives, clips))
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun BrowserPreview(
    collapsed: Boolean = false,
    archive: Boolean = false,
    compact: Boolean = false,
    transfers: Boolean = false,
    offline: Boolean = false,
    empty: Boolean = false,
    search: String = "",
    filter: ClipboardHistoryFilter = ClipboardHistoryFilter.All,
    provider: ClipboardArchiveProviderFilter = ClipboardArchiveProviderFilter.All,
    select: Boolean = false,
    dark: Boolean = false,
    showFilters: Boolean = false
) {
    val context = LocalContext.current
    val samples = remember { BrowserSamples(context.clipboardDir) }
    val query = remember { mutableStateOf(search) }
    val parsed = parseClipboardSearch(query.value)
    val results = ClipboardClipResults(samples.clips, samples.index, parsed)
    val entries = results.entriesFor(filter)
    val allArchives = when {
        empty -> emptyList()
        transfers -> samples.archives.mapIndexed { index, post ->
            when(index) {
                4 -> post.copy(media = post.media.map { it.copy(status = ClipboardArchiveMediaStatus.Pending) })
                7 -> post.copy(media = post.media.map { media ->
                    if(media.sourceIndex == 5) media.copy(status = ClipboardArchiveMediaStatus.Failed, fileName = null)
                    else media
                })
                else -> post
            }
        }
        else -> samples.archives
    }
    val progress = if(transfers) {
        val post = allArchives[1]
        val media = post.media.last()
        mapOf(post.key to ClipboardArchiveDownloadProgress(
            post.key, media.sourceUrl, media.sourceIndex, 64L, 100L, 2, 3
        ))
    } else emptyMap()
    val archives = allArchives.filter { it.matchesProviderFilter(provider) && samples.index.matches(it, parsed) }
    val selected = if(select) entries.take(2) else emptyList()

    MaterialTheme(colorScheme = if(dark) darkColorScheme() else lightColorScheme()) {
        Surface {
            Column(Modifier.fillMaxSize()) {
                val mode = if(archive) ClipboardHistoryContentMode.Archives else ClipboardHistoryContentMode.Clips
                when {
                    select -> ClipboardHistoryTitle(stringResource(R.string.clipboard_history_selected_count, selected.size), {})
                    search.isNotEmpty() -> ClipboardSearchBar(
                        mode, query, remember { ActionTextEditController() },
                        if(archive) archives.size else entries.size, {}, false, {}
                    )
                    else -> ClipboardBrowserTitle(
                        mode = mode, onModeSelected = {}, onSearch = {},
                        archiveDownloadActionCount = if(empty) 0 else 2,
                        archiveFiltersActive = provider != ClipboardArchiveProviderFilter.All,
                        onShowFilters = {}, compact = compact, onToggleGrid = {},
                        onExtract = {}, tagCount = 2, onTag = {},
                        onBack = {}, onCleanup = {}, onDownloads = {}
                    )
                }
                if(empty && !archive) {
                    ClipboardEmptyHistory(Modifier.weight(1f))
                    return@Column
                }
                ClipboardBrowserControls(
                    visible = !collapsed, selectionMode = select, activeMode = mode,
                    activeFilter = filter, filterCounts = results.counts,
                    onFilterSelected = {}, suggestions = {}, status = {}
                )
                if(showFilters) {
                    val density = LocalDensity.current
                    ClipboardArchiveFilterSheet(
                        resultCount = archives.size,
                        sheetState = remember(density) {
                            SheetState(skipPartiallyExpanded = true, density = density, initialValue = SheetValue.Expanded)
                        },
                        providerFilter = provider, statusFilter = ClipboardArchiveStatusFilter.All,
                        mediaFilter = ClipboardMediaFilter.All, colorFilter = ClipboardArchiveColorFilter.All,
                        sortMode = ClipboardArchiveSortMode.ClipDate, sortDirection = ClipboardArchiveSortDirection.Descending,
                        onProviderFilterSelected = {}, onStatusFilterSelected = {}, onMediaFilterSelected = {},
                        onColorFilterSelected = {}, onSortModeSelected = {}, onSortDirectionSelected = {},
                        onResetFilters = {}, onDismiss = {}
                    )
                }
                if(archive) {
                    ClipboardArchivesContent(
                        modifier = Modifier.weight(1f), gridState = rememberLazyStaggeredGridState(),
                        visibleArchives = archives, previewFilesByKey = samples.files,
                        colorAnalysisInProgress = false, archiveBackfillInProgress = false,
                        archiveBackfillRemainingCount = 0, useSingleColumn = false,
                        loadingArchiveKeys = progress.keys, progressByArchiveKey = progress,
                        compact = compact, onClearSearch = if(search.isBlank()) null else ({}),
                        onResetFilters = if(provider == ClipboardArchiveProviderFilter.All) null else ({}),
                        onOpen = { _, _ -> }, onRetry = if(offline) null else ({}),
                        selectedKeys = if(select) archives.take(2).map { it.key }.toSet() else emptySet(),
                        onSelect = {}
                    )
                    if(select) ClipboardArchiveSelectionBar(2, false, {}, {}, {}, {})
                } else {
                    ClipboardClipsContent(
                        modifier = Modifier.weight(1f), gridState = rememberLazyStaggeredGridState(),
                        visibleEntries = entries, activeFilter = filter, useSingleColumn = false,
                        selectionMode = select, selectedKeys = selected.map { it.selectionKey() },
                        previewLoadingByText = emptyMap(), expectedPreviewMediaCount = { it.previewMetadata?.imageCount },
                        canRetryPreview = { true }, canRearchive = { false },
                        onPin = {}, onRetryPreview = {}, onRearchive = {},
                        previewState = ClipboardPreviewState(true, ClipboardEmbedDisplayMode.ShowEmbed),
                        onClearSearch = if(search.isBlank()) null else ({}), onResetFilter = {}, onToggleSelection = {}, onOpenPreview = { _, _ -> }, onDelete = {}, onCopy = {}
                    )
                    if(select) ClipboardHistorySelectionBottomBar(
                        allVisibleSelected = false, hasPinnedSelection = selected.any { it.pinned },
                        hasUnpinnedSelection = selected.any { !it.pinned },
                        onSelectAll = {}, onDeleteSelected = {}, onPinSelected = {}, onUnpinSelected = {}
                    )
                }
            }
        }
    }
}

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserHistoryViewer() {
    val context = LocalContext.current
    val samples = remember { BrowserSamples(context.clipboardDir) }
    MaterialTheme {
        ClipboardHistoryImagePreviewDialog(
            samples.clips[4], ClipboardPreviewState(true, ClipboardEmbedDisplayMode.ShowEmbed),
            false, {}, {}, {}, { _, _ -> }
        )
    }
}

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveDetails() {
    val context = LocalContext.current
    val samples = remember { BrowserSamples(context.clipboardDir) }
    MaterialTheme { ClipboardArchiveMetadataDetailsSheet(samples.archives[3], {}) }
}

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserFailureDetails() {
    val context = LocalContext.current
    val samples = remember { BrowserSamples(context.clipboardDir) }
    val failed = samples.archives[1].galleryItems(samples.folder).last()
    MaterialTheme {
        ClipboardArchiveFailureDetailsSheet(
            failed.copy(media = failed.media.copy(failureDetail = "HTTP 429. Please retry in 5 minutes.")), {}
        )
    }
}

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserOcr() {
    MaterialTheme {
        ClipboardOcrSheet(
            ClipboardOcrResult(
                ClipboardOcrInput("https://social.example/203", "checklist.jpg", 1),
                ClipboardOcrModelRevision, 2,
                regions = listOf(ClipboardOcrRegion(
                    "Weekend by the sea\n\nSaturday, 8:15 AM\nFerry terminal, Gate B\n\nPacking list\nWater bottles\nSunscreen\nCamera batteries",
                    0.98f, emptyList()
                ))
            ), false, {}, {}
        )
    }
}

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserClipDelete() {
    val context = LocalContext.current
    val samples = remember { BrowserSamples(context.clipboardDir) }
    MaterialTheme { ClipboardDeleteConfirmationDialog(DeleteRequest.Bulk(samples.clips.take(2)), {}, {}) }
}

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveSelection() = BrowserPreview(archive = true, select = true)

@Preview(widthDp = 390, heightDp = 780)
@Composable
private fun ClipboardBrowserArchiveBulkDelete() {
    val context = LocalContext.current
    val samples = remember { BrowserSamples(context.clipboardDir) }
    MaterialTheme {
        ClipboardArchiveDeleteConfirmationDialog(
            ArchiveDeleteRequest(samples.archives.take(2)), 12400000L, true, {}, {}
        )
    }
}
