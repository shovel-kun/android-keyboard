package org.futo.inputmethod.latin.uix.actions.clipboard

import java.io.File
import java.text.ParseException
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt
import org.futo.inputmethod.latin.R

internal enum class ClipboardArchiveProviderFilter(val provider: ClipboardPreviewProvider?) {
    All(null),
    Pixiv(ClipboardPreviewProvider.PIXIV),
    Fanbox(ClipboardPreviewProvider.FANBOX),
    Twitter(ClipboardPreviewProvider.TWITTER),
    Reddit(ClipboardPreviewProvider.REDDIT),
    YouTube(ClipboardPreviewProvider.YOUTUBE),
    Mastodon(ClipboardPreviewProvider.MASTODON),
    Nhentai(ClipboardPreviewProvider.NHENTAI),
    Hitomi(ClipboardPreviewProvider.HITOMI)
}

internal enum class ClipboardArchiveStatusFilter {
    All,
    Complete,
    Partial,
    FailedInProgress
}

internal enum class ClipboardArchiveColorFilter(val labelRes: Int, val swatchArgb: Long?) {
    All(R.string.clipboard_history_archive_filter_all, null),
    Red(R.string.clipboard_history_archive_color_red, 0xffe53935),
    Orange(R.string.clipboard_history_archive_color_orange, 0xfffb8c00),
    Yellow(R.string.clipboard_history_archive_color_yellow, 0xfffdd835),
    Green(R.string.clipboard_history_archive_color_green, 0xff43a047),
    Blue(R.string.clipboard_history_archive_color_blue, 0xff1e88e5),
    Purple(R.string.clipboard_history_archive_color_purple, 0xff8e24aa),
    Pink(R.string.clipboard_history_archive_color_pink, 0xffd81b60),
    Brown(R.string.clipboard_history_archive_color_brown, 0xff795548),
    Black(R.string.clipboard_history_archive_color_black, 0xff111111),
    White(R.string.clipboard_history_archive_color_white, 0xffffffff),
    Gray(R.string.clipboard_history_archive_color_gray, 0xff808080)
}

internal enum class ClipboardArchiveSortMode(val storedValue: Int) {
    ClipDate(0),
    ArchiveAdded(1),
    LastUpdated(2),
    PostDate(3),
    Status(4);

    companion object {
        fun fromStoredValue(value: Int): ClipboardArchiveSortMode =
            entries.firstOrNull { it.storedValue == value } ?: ClipDate
    }
}

internal enum class ClipboardArchiveSortDirection(val storedValue: Int) {
    Descending(0),
    Ascending(1);

    companion object {
        fun fromStoredValue(value: Int): ClipboardArchiveSortDirection =
            entries.firstOrNull { it.storedValue == value } ?: Descending
    }
}

internal enum class ClipboardArchiveDisplayStatus {
    Complete,
    Saving,
    Waiting,
    Partial,
    Failed,
    Retry
}

internal enum class ClipboardArchiveDownloadRowStatus {
    Active,
    Waiting,
    Failed
}

// Positive consumed scroll moves towards the beginning of the history.
internal class ClipboardControlsScrollTracker(private val thresholdPx: Float) {
    private var distance = 0f

    fun onScroll(delta: Float, currentlyVisible: Boolean): Boolean {
        if(delta == 0f) return currentlyVisible
        if((delta > 0f) != (distance > 0f)) distance = 0f
        distance += delta
        if(kotlin.math.abs(distance) < thresholdPx) return currentlyVisible
        distance = 0f
        return delta > 0f
    }
}

internal data class ClipboardHeaderActions(
    val filters: Boolean,
    val grid: Boolean,
    val downloads: Boolean
)

// Back, the tabs, Search and More already have space reserved.
internal fun clipboardHeaderActions(
    slots: Int,
    archive: Boolean,
    canToggleGrid: Boolean,
    downloadCount: Int
): ClipboardHeaderActions {
    val filters = archive && slots >= 1
    val grid = archive && canToggleGrid && slots >= 2
    val downloadSlot = when {
        !archive -> 1
        canToggleGrid -> 3
        else -> 2
    }
    return ClipboardHeaderActions(filters, grid, downloadCount > 0 && slots >= downloadSlot)
}

internal data class ClipboardArchiveGalleryItem(
    val media: ClipboardArchiveMedia,
    val file: File?,
    val position: Int,
    val totalCount: Int,
    val displayStatus: ClipboardArchiveDisplayStatus
) {
    val isShareable: Boolean get() = file != null
    val hasFailureDetails: Boolean get() = media.failureDetail?.isNotBlank() == true
}

internal data class ClipboardArchiveDownloadListItem(
    val archiveKey: String,
    val sourceUrl: String,
    val sourceIndex: Int,
    val mediaCount: Int,
    val position: Int,
    val provider: ClipboardPreviewProvider,
    val providerLabel: String,
    val title: String,
    val subtitle: String?,
    val status: ClipboardArchiveDownloadRowStatus,
    val failureSummaryLabelRes: Int?,
    val progress: ClipboardArchiveDownloadProgress?,
    val lastAttemptAtEpochMs: Long?,
    val retryAvailableAtEpochMs: Long?,
    val canStop: Boolean,
    val canRetry: Boolean
)

internal data class ClipboardArchiveDownloadSummary(
    val activeCount: Int,
    val waitingCount: Int,
    val retryCount: Int
)

internal data class ClipboardArchiveDownloadGroups(
    val active: List<ClipboardArchiveDownloadListItem>,
    val waiting: List<ClipboardArchiveDownloadListItem>,
    val needsAttention: List<ClipboardArchiveDownloadListItem>
)

internal data class ClipboardArchiveDownloadPresentation(
    val summary: ClipboardArchiveDownloadSummary,
    val groups: ClipboardArchiveDownloadGroups,
    val retryableItems: List<ClipboardArchiveDownloadListItem>,
    val activeItems: List<ClipboardArchiveDownloadListItem>
)

internal fun archiveDownloadPresentation(items: List<ClipboardArchiveDownloadListItem>): ClipboardArchiveDownloadPresentation {
    val active = mutableListOf<ClipboardArchiveDownloadListItem>()
    val waiting = mutableListOf<ClipboardArchiveDownloadListItem>()
    val needsAttention = mutableListOf<ClipboardArchiveDownloadListItem>()
    val retryable = mutableListOf<ClipboardArchiveDownloadListItem>()
    val stoppable = mutableListOf<ClipboardArchiveDownloadListItem>()

    items.forEach { item ->
        when(item.status) {
            ClipboardArchiveDownloadRowStatus.Active -> active.add(item)
            ClipboardArchiveDownloadRowStatus.Waiting -> waiting.add(item)
            ClipboardArchiveDownloadRowStatus.Failed -> needsAttention.add(item)
        }
        if(item.canRetry) retryable.add(item)
        if(item.canStop) stoppable.add(item)
    }

    return ClipboardArchiveDownloadPresentation(
        summary = ClipboardArchiveDownloadSummary(
            activeCount = active.size,
            waitingCount = waiting.size,
            retryCount = needsAttention.size
        ),
        groups = ClipboardArchiveDownloadGroups(
            active = active,
            waiting = waiting,
            needsAttention = needsAttention
        ),
        retryableItems = retryable,
        activeItems = stoppable
    )
}

internal fun sortedClipboardArchives(archives: Collection<ClipboardLinkArchive>): List<ClipboardLinkArchive> =
    sortedClipboardArchives(
        archives = archives,
        entries = emptyList(),
        sortMode = ClipboardArchiveSortMode.LastUpdated
    )

internal fun sortedClipboardArchives(
    archives: Collection<ClipboardLinkArchive>,
    entries: Collection<ClipboardEntry>,
    sortMode: ClipboardArchiveSortMode,
    sortDirection: ClipboardArchiveSortDirection = ClipboardArchiveSortDirection.Descending
): List<ClipboardLinkArchive> {
    val clipDateByArchiveKey = entries
        .mapNotNull { entry -> entry.previewMetadata?.archiveKey()?.let { it to entry.timestamp } }
        .groupingBy { it.first }
        .fold(0L) { newest, item -> maxOf(newest, item.second) }
    val clipDateByText = entries
        .mapNotNull { entry -> entry.text?.let { it to entry.timestamp } }
        .groupingBy { it.first }
        .fold(0L) { newest, item -> maxOf(newest, item.second) }

    fun clipDate(archive: ClipboardLinkArchive): Long =
        clipDateByArchiveKey[archive.key]
            ?: clipDateByText[archive.sourceUrl]
            ?: archive.metadata?.sourceUrl?.let(clipDateByText::get)
            ?: archive.createdAtEpochMs

    fun stableDateComparator(primaryDate: (ClipboardLinkArchive) -> Long): Comparator<ClipboardLinkArchive> =
        compareByDescending<ClipboardLinkArchive>(primaryDate)
            .thenByDescending { it.createdAtEpochMs }
            .thenByDescending { it.updatedAtEpochMs }
            .thenBy { it.key }

    val comparator = when (sortMode) {
        ClipboardArchiveSortMode.ClipDate -> stableDateComparator(::clipDate)
        ClipboardArchiveSortMode.ArchiveAdded -> stableDateComparator { it.createdAtEpochMs }
        ClipboardArchiveSortMode.LastUpdated -> stableDateComparator { it.updatedAtEpochMs }
        ClipboardArchiveSortMode.PostDate ->
            compareByDescending<ClipboardLinkArchive> { it.metadata?.createdAt?.parseArchivePostDateEpochMs() ?: clipDate(it) }
                .thenByDescending { clipDate(it) }
                .thenByDescending { it.createdAtEpochMs }
                .thenByDescending { it.updatedAtEpochMs }
                .thenBy { it.key }
        ClipboardArchiveSortMode.Status ->
            compareBy<ClipboardLinkArchive> { it.archiveSortStatusRank() }
                .thenByDescending { clipDate(it) }
                .thenByDescending { it.createdAtEpochMs }
                .thenByDescending { it.updatedAtEpochMs }
                .thenBy { it.key }
    }
    return archives.sortedWith(
        if(sortDirection == ClipboardArchiveSortDirection.Descending) comparator else comparator.reversed()
    )
}

private fun String.parseArchivePostDateEpochMs(): Long? =
    try {
        Instant.parse(this).toEpochMilli()
    } catch (_: DateTimeParseException) {
        parseTwitterArchivePostDateEpochMs()
    }

private fun String.parseTwitterArchivePostDateEpochMs(): Long? =
    try {
        SimpleDateFormat("EEE MMM dd HH:mm:ss Z yyyy", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .parse(this)
            ?.time
    } catch (_: ParseException) {
        null
    }

private fun ClipboardLinkArchive.archiveSortStatusRank(): Int = when {
    status in setOf(
        ClipboardLinkArchiveStatus.Pending,
        ClipboardLinkArchiveStatus.InProgress,
        ClipboardLinkArchiveStatus.Failed
    ) -> 0
    status == ClipboardLinkArchiveStatus.Partial -> 1
    else -> 2
}

internal fun ClipboardLinkArchive.savedMediaCount(): Int =
    media.count { it.status == ClipboardArchiveMediaStatus.Saved && it.fileName != null }

internal fun ClipboardLinkArchive.expectedMediaCount(): Int = media.size

internal fun ClipboardArchiveDownloadProgress.progressPercent(): Int? =
    progressFraction?.let { (it * 100f).roundToInt().coerceIn(0, 100) }

internal fun archiveMediaShareMimeType(
    media: ClipboardArchiveMedia,
    targetFile: File
): String =
    when {
        targetFile.isClipboardVideoFile() -> targetFile.guessedClipboardMimeType() ?: "video/*"
        targetFile.isClipboardImageFile() -> targetFile.guessedClipboardMimeType()
            ?: media.mimeType?.takeIf { it.startsWith("image/") }
            ?: "image/*"
        else -> media.mimeType ?: targetFile.guessedClipboardMimeType() ?: "application/octet-stream"
    }

internal fun archiveDownloadItems(
    archives: Collection<ClipboardLinkArchive>,
    progressByArchiveKey: Map<String, ClipboardArchiveDownloadProgress>,
    loadingArchiveKeys: Set<String>,
    queuedSourceUrlsByArchiveKey: Map<String, Set<String>> = emptyMap(),
    cooldownsByProvider: Map<ClipboardPreviewProvider, ClipboardPreviewProviderCooldown> = emptyMap(),
    clipboardDir: File? = null,
    existingArchiveFileNames: Set<String>? = null
): List<ClipboardArchiveDownloadListItem> =
    archives.flatMap { rawArchive ->
        val archive = when {
            existingArchiveFileNames != null -> rawArchive.withMissingArchiveFilesMarked(
                existingArchiveFileNames,
                now = rawArchive.updatedAtEpochMs
            )
            clipboardDir != null -> rawArchive.withMissingArchiveFilesMarked(clipboardDir, now = rawArchive.updatedAtEpochMs)
            else -> rawArchive
        }.withNormalizedArchiveMedia()
        val progress = progressByArchiveKey[archive.key]
        val archiveLoading = archive.key in loadingArchiveKeys
        val queuedSourceUrls = queuedSourceUrlsByArchiveKey[archive.key].orEmpty()
        val cooldown = cooldownsByProvider[archive.provider]
        archive.media.mapIndexedNotNull { index, media ->
            if(!media.status.isRetryableArchiveMediaStatus() &&
                !(archiveLoading && progress?.sourceUrl == media.sourceUrl)) return@mapIndexedNotNull null
            val active = archiveLoading && progress?.sourceUrl == media.sourceUrl
            val queued = media.sourceUrl in queuedSourceUrls
            ClipboardArchiveDownloadListItem(
                archiveKey = archive.key,
                sourceUrl = media.sourceUrl,
                sourceIndex = media.sourceIndex,
                mediaCount = archive.media.size,
                position = index + 1,
                provider = archive.provider,
                providerLabel = archive.providerLabel(),
                title = archive.displayTitle(),
                subtitle = archive.displaySubtitle() ?: archive.sourceUrl,
                status = when {
                    active -> ClipboardArchiveDownloadRowStatus.Active
                    queued -> ClipboardArchiveDownloadRowStatus.Waiting
                    media.status == ClipboardArchiveMediaStatus.Pending -> ClipboardArchiveDownloadRowStatus.Waiting
                    else -> ClipboardArchiveDownloadRowStatus.Failed
                },
                failureSummaryLabelRes = cooldown?.let {
                    R.string.clipboard_history_archive_failure_rate_limited
                } ?: media.failureSummaryLabelRes(),
                progress = progress?.takeIf { active },
                lastAttemptAtEpochMs = media.lastAttemptAtEpochMs,
                retryAvailableAtEpochMs = cooldown?.retryAfterEpochMs,
                canStop = active,
                canRetry = !active && !queued && cooldown == null && media.status.isRetryableArchiveMediaStatus()
            )
        }
    }.sortedWith(
        compareBy<ClipboardArchiveDownloadListItem> {
            when (it.status) {
                ClipboardArchiveDownloadRowStatus.Active -> 0
                ClipboardArchiveDownloadRowStatus.Waiting -> 1
                ClipboardArchiveDownloadRowStatus.Failed -> 2
            }
        }.thenByDescending { it.lastAttemptAtEpochMs ?: 0L }
            .thenBy { it.providerLabel }
            .thenBy { it.title }
            .thenBy { it.sourceIndex }
    )

internal fun archiveDownloadActionCount(
    archives: Collection<ClipboardLinkArchive>,
    existingArchiveFileNames: Set<String>? = null
): Int =
    archives.sumOf { rawArchive ->
        val archive = existingArchiveFileNames
            ?.let { rawArchive.withMissingArchiveFilesMarked(it, now = rawArchive.updatedAtEpochMs) }
            ?: rawArchive
        val normalizedArchive = archive.withNormalizedArchiveMedia()
        normalizedArchive.media.count { it.status.isRetryableArchiveMediaStatus() }
    }

internal fun providerArchiveDownloadResumeKeys(
    archives: Collection<ClipboardLinkArchive>,
    existingArchiveFileNames: Set<String>,
    isRetryBlocked: (ClipboardLinkArchive) -> Boolean = { false }
): List<String> =
    archives.map {
        it.withMissingArchiveFilesMarked(existingArchiveFileNames, now = it.updatedAtEpochMs)
    }.filter {
        it.providerManifestAvailable && it.hasAutoDownloadableMedia() && !isRetryBlocked(it)
    }.map { it.key }

internal fun retryableQueuedArchiveSourceUrls(
    archive: ClipboardLinkArchive,
    queuedSourceUrls: Set<String>
): Set<String> =
    queuedSourceUrls.intersect(archive.retryableMedia().map { it.sourceUrl }.toSet())

internal fun ClipboardLinkArchive.failureSummaryLabelRes(): Int? =
    media.firstNotNullOfOrNull { it.failureSummaryLabelRes() }

internal fun ClipboardArchiveMedia.failureSummaryLabelRes(): Int? =
    when (status) {
        ClipboardArchiveMediaStatus.Failed -> if(failureDetail.isRateLimitFailureDetail()) {
            R.string.clipboard_history_archive_failure_rate_limited
        } else {
            R.string.clipboard_history_archive_failure_download_failed
        }
        ClipboardArchiveMediaStatus.Missing -> R.string.clipboard_history_archive_failure_file_missing
        ClipboardArchiveMediaStatus.SkippedTooLarge -> R.string.clipboard_history_archive_failure_too_large
        ClipboardArchiveMediaStatus.Saved,
        ClipboardArchiveMediaStatus.Pending -> null
    }

private fun String?.isRateLimitFailureDetail(): Boolean =
    this?.contains("Rate limited", ignoreCase = true) == true ||
        this?.contains("HTTP 429", ignoreCase = true) == true

internal fun ClipboardPreviewProvider.providerLabel(): String = when (this) {
    ClipboardPreviewProvider.PIXIV -> "Pixiv"
    ClipboardPreviewProvider.FANBOX -> "FANBOX"
    ClipboardPreviewProvider.TWITTER -> "Twitter/X"
    ClipboardPreviewProvider.REDDIT -> "Reddit"
    ClipboardPreviewProvider.YOUTUBE -> "YouTube"
    ClipboardPreviewProvider.MASTODON -> "Mastodon"
    ClipboardPreviewProvider.NHENTAI -> "nhentai"
    ClipboardPreviewProvider.HITOMI -> "hitomi.la"
}

internal fun ClipboardPreviewProvider.providerIconRes(): Int = when (this) {
    ClipboardPreviewProvider.PIXIV -> R.drawable.provider_pixiv
    ClipboardPreviewProvider.FANBOX -> R.drawable.provider_fanbox
    ClipboardPreviewProvider.TWITTER -> R.drawable.provider_x
    ClipboardPreviewProvider.REDDIT -> R.drawable.link
    ClipboardPreviewProvider.YOUTUBE -> R.drawable.provider_youtube
    ClipboardPreviewProvider.MASTODON -> R.drawable.link
    ClipboardPreviewProvider.NHENTAI -> R.drawable.provider_nhentai
    ClipboardPreviewProvider.HITOMI -> R.drawable.provider_hitomi
}

internal fun ClipboardArchiveProviderFilter.labelRes(): Int =
    when (this) {
        ClipboardArchiveProviderFilter.All -> R.string.clipboard_history_archive_filter_all
        else -> provider?.providerFilterLabelRes() ?: R.string.clipboard_history_archive_filter_all
    }

private fun ClipboardPreviewProvider.providerFilterLabelRes(): Int = when (this) {
    ClipboardPreviewProvider.PIXIV -> R.string.clipboard_history_archive_filter_pixiv
    ClipboardPreviewProvider.FANBOX -> R.string.clipboard_history_archive_filter_fanbox
    ClipboardPreviewProvider.TWITTER -> R.string.clipboard_history_archive_filter_twitter
    ClipboardPreviewProvider.REDDIT -> R.string.clipboard_history_archive_filter_reddit
    ClipboardPreviewProvider.YOUTUBE -> R.string.clipboard_history_archive_filter_youtube
    ClipboardPreviewProvider.MASTODON -> R.string.clipboard_history_archive_filter_mastodon
    ClipboardPreviewProvider.NHENTAI -> R.string.clipboard_history_archive_filter_nhentai
    ClipboardPreviewProvider.HITOMI -> R.string.clipboard_history_archive_filter_hitomi
}

internal fun ClipboardLinkArchive.providerLabel(): String = provider.providerLabel()

internal fun ClipboardLinkArchive.displayTitle(): String =
    metadata?.title
        ?: metadata?.bodyText?.takeIf { it.isNotBlank() }
        ?: sourceUrl

internal fun ClipboardLinkArchive.displaySubtitle(): String? =
    listOfNotNull(
        metadata?.authorName,
        metadata?.authorHandle?.let { "@${it.removePrefix("@")}" }
    ).joinToString(" ").takeIf { it.isNotBlank() }
        ?: metadata?.sourceId

internal fun ClipboardLinkArchive.displayStatus(loading: Boolean = false): ClipboardArchiveDisplayStatus {
    if(loading) return ClipboardArchiveDisplayStatus.Saving
    if(status == ClipboardLinkArchiveStatus.Complete) return ClipboardArchiveDisplayStatus.Complete
    if(media.any {
        it.status == ClipboardArchiveMediaStatus.Failed ||
            it.status == ClipboardArchiveMediaStatus.Missing ||
            it.status == ClipboardArchiveMediaStatus.SkippedTooLarge
    }) {
        return ClipboardArchiveDisplayStatus.Retry
    }
    if(media.any { it.status == ClipboardArchiveMediaStatus.Pending }) {
        return ClipboardArchiveDisplayStatus.Waiting
    }
    if(status == ClipboardLinkArchiveStatus.Partial) return ClipboardArchiveDisplayStatus.Partial
    return ClipboardArchiveDisplayStatus.Failed
}

internal data class ClipboardArchiveDetailRow(
    val label: String,
    val value: String
)

internal data class ClipboardArchiveDetailSection(
    val title: String,
    val rows: List<ClipboardArchiveDetailRow>
)

internal fun ClipboardLinkArchive.archiveMetadataDetailSections(): List<ClipboardArchiveDetailSection> = buildList {
    add(
        ClipboardArchiveDetailSection(
            title = "Source",
            rows = listOfNotNull(
                ClipboardArchiveDetailRow("Provider", providerLabel()),
                ClipboardArchiveDetailRow("Archive status", status.detailsLabel()),
                ClipboardArchiveDetailRow("Saved media", "${savedMediaCount()}/${expectedMediaCount()}"),
                ClipboardArchiveDetailRow("Source URL", sourceUrl),
                sourceId?.let { ClipboardArchiveDetailRow("Source ID", it) }
            )
        )
    )

    metadata?.let { metadata ->
        val contentRows = listOfNotNull(
            metadata.title?.let { ClipboardArchiveDetailRow("Title", it) },
            metadata.bodyText?.let { ClipboardArchiveDetailRow("Body", it) },
            metadata.createdAt?.let { ClipboardArchiveDetailRow("Created at", it) },
            metadata.imageCount?.let { ClipboardArchiveDetailRow("Image count", it.toString()) },
            metadata.selectedImageIndex?.let { ClipboardArchiveDetailRow("Selected image index", it.toString()) },
            metadata.tags.takeIf { it.isNotEmpty() }?.let {
                ClipboardArchiveDetailRow("Tags", it.joinToString(", "))
            },
            metadata.stats?.detailsText()?.let { ClipboardArchiveDetailRow("Stats", it) },
            metadata.flags.detailsText()?.let { ClipboardArchiveDetailRow("Flags", it) }
        )
        if(contentRows.isNotEmpty()) {
            add(ClipboardArchiveDetailSection("Content", contentRows))
        }

        val authorRows = listOfNotNull(
            metadata.authorName?.let { ClipboardArchiveDetailRow("Name", it) },
            metadata.authorHandle?.let { ClipboardArchiveDetailRow("Handle", it) },
            metadata.authorId?.let { ClipboardArchiveDetailRow("ID", it) },
            metadata.sourceUrl?.let { ClipboardArchiveDetailRow("Metadata source URL", it) },
            metadata.sourceId?.let { ClipboardArchiveDetailRow("Metadata source ID", it) }
        )
        if(authorRows.isNotEmpty()) {
            add(ClipboardArchiveDetailSection("Author", authorRows))
        }
    }

    add(
        ClipboardArchiveDetailSection(
            title = "Archive",
            rows = listOf(
                ClipboardArchiveDetailRow("Archive key", key),
                ClipboardArchiveDetailRow("Archive created", createdAtEpochMs.archiveReadableDateTime()),
                ClipboardArchiveDetailRow("Archive updated", updatedAtEpochMs.archiveReadableDateTime())
            )
        )
    )

    add(
        ClipboardArchiveDetailSection(
            title = "Media",
            rows = mediaDetailsRows()
        )
    )
}

internal fun ClipboardLinkArchive.archiveMetadataDetailsText(): String =
    archiveMetadataDetailSections().joinToString("\n\n") { section ->
        buildString {
            appendLine(section.title)
            section.rows.forEach { row ->
                appendLine("${row.label}: ${row.value}")
            }
        }.trimEnd()
    }

private fun ClipboardLinkArchive.mediaDetailsRows(): List<ClipboardArchiveDetailRow> {
    if(media.isEmpty()) return listOf(ClipboardArchiveDetailRow("Media", "No media"))
    return media.sortedBy { it.sourceIndex }.flatMap { media ->
        listOfNotNull(
            ClipboardArchiveDetailRow("Media ${media.sourceIndex + 1}", media.status.detailsLabel()),
            ClipboardArchiveDetailRow("Source URL", media.sourceUrl),
            media.mimeType?.let { ClipboardArchiveDetailRow("MIME type", it) },
            media.fileName?.let { ClipboardArchiveDetailRow("File name", it) },
            media.lastAttemptAtEpochMs?.let {
                ClipboardArchiveDetailRow("Last attempted", it.archiveReadableDateTime())
            },
            media.failureSummaryText()?.let { ClipboardArchiveDetailRow("Failure", it) },
            media.imageTagging?.tags?.takeIf { it.isNotEmpty() }?.let { tags ->
                ClipboardArchiveDetailRow(
                    "AI tags",
                    tags.joinToString(", ") {
                        "${it.name.replace('_', ' ')} (${(it.probability * 100).roundToInt()}%)"
                    }
                )
            },
            media.ocr?.let {
                ClipboardArchiveDetailRow("Extracted text", when {
                    it.failed -> "Extraction failed - retry Extract text"
                    it.text.isBlank() -> "No text found"
                    else -> it.text
                })
            },
            media.imageTagging?.failure?.let {
                ClipboardArchiveDetailRow("AI tagging", "Failed - tap Tag image to retry")
            }
        )
    }
}

internal fun Long.archiveReadableDateTime(): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    return formatter.format(Date(this))
}

internal fun ClipboardArchiveMedia.failureDetailsText(): String = buildList {
    add("Failure")
    failureSummaryText()?.let { add("Summary: $it") }
    add("Source URL: $sourceUrl")
    add("Source index: ${sourceIndex + 1}")
    mimeType?.let { add("MIME type: $it") }
    fileName?.let { add("File name: $it") }
    lastAttemptAtEpochMs?.let { add("Last attempted: ${it.archiveReadableDateTime()}") }
    failureDetail?.takeIf { it.isNotBlank() }?.let {
        add("")
        add("Raw detail")
        add(it)
    }
}.joinToString("\n")

internal fun ClipboardLinkArchiveStatus.detailsLabel(): String = when (this) {
    ClipboardLinkArchiveStatus.Pending -> "Pending"
    ClipboardLinkArchiveStatus.InProgress -> "In progress"
    ClipboardLinkArchiveStatus.Complete -> "Complete"
    ClipboardLinkArchiveStatus.Partial -> "Partial"
    ClipboardLinkArchiveStatus.Failed -> "Failed"
}

internal fun ClipboardArchiveMediaStatus.detailsLabel(): String = when (this) {
    ClipboardArchiveMediaStatus.Pending -> "Pending"
    ClipboardArchiveMediaStatus.Saved -> "Saved"
    ClipboardArchiveMediaStatus.Failed -> "Failed"
    ClipboardArchiveMediaStatus.SkippedTooLarge -> "Too large"
    ClipboardArchiveMediaStatus.Missing -> "Missing"
}

internal fun ClipboardArchiveMedia.failureSummaryText(): String? = when (status) {
    ClipboardArchiveMediaStatus.Failed -> if(failureDetail.isRateLimitFailureDetail()) {
        "Rate limited"
    } else {
        "Download failed"
    }
    ClipboardArchiveMediaStatus.Missing -> "File missing"
    ClipboardArchiveMediaStatus.SkippedTooLarge -> "Too large"
    ClipboardArchiveMediaStatus.Saved,
    ClipboardArchiveMediaStatus.Pending -> null
}

private fun ClipboardPreviewStats.detailsText(): String? = listOfNotNull(
    likeCount?.let { "likes=$it" },
    bookmarkCount?.let { "bookmarks=$it" },
    viewCount?.let { "views=$it" },
    replyCount?.let { "replies=$it" },
    repostCount?.let { "reposts=$it" },
    quoteCount?.let { "quotes=$it" },
    commentCount?.let { "comments=$it" }
).joinToString(", ").takeIf { it.isNotBlank() }

private fun ClipboardPreviewFlags.detailsText(): String? = listOfNotNull(
    "aiGenerated".takeIf { aiGenerated },
    "animated".takeIf { animated },
    "restricted".takeIf { restricted },
    "noteTweet".takeIf { noteTweet }
).joinToString(", ").takeIf { it.isNotBlank() }

internal fun ClipboardLinkArchive.matchesArchiveQuery(query: String): Boolean {
    if(query.isBlank()) return true

    val normalized = query.normalizeArchiveTagSearchText()
    val metadata = metadata
    val haystacks = buildList {
        add(providerLabel())
        add(sourceUrl)
        sourceId?.let(::add)
        metadata?.sourceUrl?.let(::add)
        metadata?.sourceId?.let(::add)
        metadata?.title?.let(::add)
        metadata?.bodyText?.let(::add)
        metadata?.authorName?.let(::add)
        metadata?.authorHandle?.let(::add)
        metadata?.authorId?.let(::add)
        metadata?.tags?.forEach(::add)
        media.forEach { archiveMedia ->
            archiveMedia.imageTagging?.tags?.forEach { add(it.name) }
        }
    }

    if(haystacks.any { it.normalizeArchiveTagSearchText().contains(normalized) }) return true

    val ocrQuery = query.normalizeOcrSearchText()
    return media.any { item ->
        item.archiveMediaKey() !in deletedMediaKeys &&
            "${item.sourceIndex}:${item.sourceUrl}" !in deletedMediaKeys &&
            item.ocr?.takeUnless { it.failed }?.text
                ?.normalizeOcrSearchText()?.contains(ocrQuery) == true
    }
}

private fun String.normalizeArchiveTagSearchText(): String =
    trim().lowercase().replace('_', ' ')

internal fun ClipboardLinkArchive.matchesProviderFilter(filter: ClipboardArchiveProviderFilter): Boolean =
    filter.provider?.let { provider == it } ?: true

internal fun ClipboardArchiveDownloadListItem.matchesProviderFilter(filter: ClipboardArchiveProviderFilter): Boolean =
    filter.provider?.let { provider == it } ?: true

internal fun ClipboardLinkArchive.matchesStatusFilter(filter: ClipboardArchiveStatusFilter): Boolean =
    when (filter) {
        ClipboardArchiveStatusFilter.All -> true
        ClipboardArchiveStatusFilter.Complete -> status == ClipboardLinkArchiveStatus.Complete
        ClipboardArchiveStatusFilter.Partial -> status == ClipboardLinkArchiveStatus.Partial
        ClipboardArchiveStatusFilter.FailedInProgress -> hasRetryableMedia() ||
            status in setOf(
                ClipboardLinkArchiveStatus.Pending,
                ClipboardLinkArchiveStatus.InProgress,
                ClipboardLinkArchiveStatus.Failed
            )
    }

internal fun ClipboardLinkArchive.matchesColorFilter(
    filter: ClipboardArchiveColorFilter,
    detectedColors: Set<ClipboardArchiveColorFilter>
): Boolean = filter == ClipboardArchiveColorFilter.All || filter in detectedColors

internal fun ClipboardLinkArchive.galleryItems(clipboardDir: File): List<ClipboardArchiveGalleryItem> {
    val archive = withMissingArchiveFilesMarked(clipboardDir, now = updatedAtEpochMs)
    return archive.galleryItemsFromNormalizedArchive { clipboardMediaFile(clipboardDir, it) }
}

internal fun ClipboardLinkArchive.galleryItems(
    clipboardDir: File,
    existingArchiveFileNames: Set<String>
): List<ClipboardArchiveGalleryItem> {
    val archive = withMissingArchiveFilesMarked(existingArchiveFileNames, now = updatedAtEpochMs)
    return archive.galleryItemsFromNormalizedArchive { fileName ->
        File(clipboardDir, fileName).takeIf { fileName in existingArchiveFileNames }
    }
}

private fun ClipboardLinkArchive.galleryItemsFromNormalizedArchive(
    mediaFile: (String) -> File?
): List<ClipboardArchiveGalleryItem> {
    val sortedMedia = media.sortedBy { it.sourceIndex }
    return sortedMedia.mapIndexed { index, item ->
        val file = item.fileName
            ?.takeIf { item.status == ClipboardArchiveMediaStatus.Saved }
            ?.let(mediaFile)

        ClipboardArchiveGalleryItem(
            media = item,
            file = file,
            position = index + 1,
            totalCount = sortedMedia.size,
            displayStatus = item.displayStatus(file)
        )
    }
}

private fun ClipboardArchiveMedia.displayStatus(file: File?): ClipboardArchiveDisplayStatus =
    when (status) {
        ClipboardArchiveMediaStatus.Saved -> {
            if(file != null) ClipboardArchiveDisplayStatus.Complete else ClipboardArchiveDisplayStatus.Failed
        }
        ClipboardArchiveMediaStatus.Pending -> ClipboardArchiveDisplayStatus.Waiting
        ClipboardArchiveMediaStatus.Failed,
        ClipboardArchiveMediaStatus.Missing,
        ClipboardArchiveMediaStatus.SkippedTooLarge -> ClipboardArchiveDisplayStatus.Retry
    }

internal fun ClipboardLinkArchive.byline(): String =
    listOfNotNull(metadata?.authorName ?: metadata?.authorHandle, providerLabel()).joinToString(" · ")

internal data class ArchiveTile(val page: Int, val file: File?)

// The final cell of a larger album is reserved for its +N overlay.
internal fun List<ArchiveTile>.statusTileIndex(totalCount: Int): Int? =
    indices.firstOrNull { this[it].file == null && (it != 3 || totalCount <= 4) }

// Keep page numbers from the full manifest even if the grid skips missing files.
internal fun ClipboardLinkArchive.previewTiles(files: List<File>): List<ArchiveTile> {
    val byName = files.associateBy { it.name }
    val saved = mutableListOf<ArchiveTile>()
    val missing = mutableListOf<ArchiveTile>()
    for((page, item) in media.sortedBy { it.sourceIndex }.withIndex()) {
        val file = if(item.status == ClipboardArchiveMediaStatus.Saved) item.fileName?.let(byName::get) else null
        if(file != null) {
            saved.add(ArchiveTile(page, file))
            if(saved.size == 4) break
        } else if(missing.size < 4) {
            missing.add(ArchiveTile(page, null))
        }
    }
    return (saved + missing.take(4 - saved.size)).sortedBy { it.page }
}

internal data class ArchiveGallerySession(val keys: List<String>, val startKey: String, val startPage: Int)

// Index posts only. A manifest with no media still needs a page for details and retry.
internal class ArchiveGalleryIndex(val posts: List<ClipboardLinkArchive>) {
    private val starts = IntArray(posts.size + 1)
    init {
        posts.forEachIndexed { index, archive ->
            starts[index + 1] = starts[index] + archive.media.size.coerceAtLeast(1)
        }
    }
    val size get() = starts.last()

    fun startPage(session: ArchiveGallerySession): Int {
        val index = posts.indexOfFirst { it.key == session.startKey }
        if(index < 0) return 0
        return (starts[index] + session.startPage).coerceAtMost(starts[index + 1] - 1)
    }

    fun page(index: Int): Page {
        val match = starts.binarySearch(index)
        val post = if(match >= 0) match else -match - 2
        return Page(posts[post], starts[post], index - starts[post])
    }

    data class Page(val archive: ClipboardLinkArchive, val start: Int, val offset: Int)
}

internal class ArchiveSelection(visible: List<ClipboardLinkArchive>, keys: Set<String>) {
    val posts = visible.filter { it.key in keys }
    private val visibleKeys = posts.mapTo(mutableSetOf()) { it.key }

    fun retryable(downloads: List<ClipboardArchiveDownloadListItem>) =
        downloads.filter { it.canRetry && it.archiveKey in visibleKeys }

    fun links(): String = posts.joinToString("\n") { it.sourceUrl }
}
