package org.futo.inputmethod.latin.uix.actions.clipboard

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.futo.inputmethod.latin.R
import java.io.File
import kotlin.io.path.createTempDirectory

class ClipboardArchiveUiTest {
    @Test
    fun archiveSelectionUsesVisibleOrderAndExcludesHiddenPostsFromBulkActions() {
        val first = sampleArchive(listOf(savedArchiveMedia())).copy(key = "one", sourceUrl = "https://social.example/1")
        val second = first.copy(key = "two", sourceUrl = "https://social.example/2")
        val failed = sampleArchive(listOf(failedArchiveMedia())).copy(key = "three")
        val keys = setOf(second.key, failed.key, first.key)
        val selection = ArchiveSelection(listOf(first, second), keys)
        assertEquals("https://social.example/1\nhttps://social.example/2", selection.links())
        val downloads = archiveDownloadItems(listOf(first, second, failed), emptyMap(), emptySet())
        assertTrue(selection.retryable(downloads).isEmpty())
        assertEquals(setOf(first.key, second.key), ArchiveDeleteRequest(selection.posts).keys)
        val withFailure = ArchiveSelection(listOf(first, failed), keys)
        assertEquals(listOf(failed.key), withFailure.retryable(downloads).map { it.archiveKey })
        assertTrue(withFailure.retryable(downloads.map { it.copy(canRetry = false) }).isEmpty())
    }

    @Test
    fun archiveCollageKeepsPageNumbersWhenSavedFilesHaveGaps() {
        val saved = savedArchiveMedia()
        val archive = sampleArchive(listOf(
            saved.copy(sourceIndex = 8, fileName = "last.jpg"),
            failedArchiveMedia(),
            saved.copy(sourceIndex = 4, fileName = "middle.jpg"),
            saved
        ))
        val files = listOf(File("saved.jpg"), File("middle.jpg"), File("last.jpg"))
        assertEquals(
            listOf(ArchiveTile(0, files[0]), ArchiveTile(1, null), ArchiveTile(2, files[1]), ArchiveTile(3, files[2])),
            archive.previewTiles(files)
        )
    }

    @Test
    fun missingThumbnailDoesNotShiftTheNextSavedFileToAnEarlierPage() {
        val first = savedArchiveMedia()
        val next = first.copy(sourceIndex = 1, fileName = "next.jpg")
        val file = File("next.jpg")
        assertEquals(
            listOf(ArchiveTile(0, null), ArchiveTile(1, file)),
            sampleArchive(listOf(first, next)).previewTiles(listOf(file))
        )
    }

    @Test
    fun archiveCollagePrioritizesSavedMediaBeyondTheFirstFourPages() {
        val files = (2..6).map { File("image-$it.jpg") }
        val archive = sampleArchive(listOf(failedArchiveMedia()) + files.mapIndexed { i, file ->
            savedArchiveMedia().copy(sourceIndex = i + 2, fileName = file.name)
        })
        assertEquals(files.take(4).mapIndexed { i, file -> ArchiveTile(i + 1, file) }, archive.previewTiles(files))
    }

    @Test
    fun statusUsesAMissingTileUnlessItWouldCoverTheAlbumOverflowCount() {
        val saved = ArchiveTile(0, File("saved.jpg"))
        val missing = ArchiveTile(1, null)
        assertEquals(1, listOf(saved, missing, saved).statusTileIndex(3))
        val four = listOf(saved, saved, saved, missing)
        assertEquals(3, four.statusTileIndex(4))
        assertNull(four.statusTileIndex(5))
        assertNull(listOf(saved, saved, saved, saved).statusTileIndex(5))
    }

    @Test
    fun galleryStartsAtTappedTileAndTraversesFilteredPostsIncludingEmptyManifests() {
        val album = sampleArchive(listOf(savedArchiveMedia(), failedArchiveMedia()))
        val empty = sampleArchive(emptyList()).copy(key = "empty")
        val single = sampleArchive(listOf(savedArchiveMedia())).copy(key = "single")
        val posts = listOf(single, album, empty)
        val session = ArchiveGallerySession(posts.map { it.key }, album.key, 1)
        val index = ArchiveGalleryIndex(posts)
        assertEquals(4, index.size)
        assertEquals(2, index.startPage(session))
        assertEquals(ArchiveGalleryIndex.Page(single, 0, 0), index.page(0))
        assertEquals(ArchiveGalleryIndex.Page(album, 1, 0), index.page(1))
        assertEquals(ArchiveGalleryIndex.Page(album, 1, 1), index.page(2))
        assertEquals(ArchiveGalleryIndex.Page(empty, 3, 0), index.page(3))
    }

    @Test
    fun batchOcrEligibilityExcludesCompletedImagesIncludingEmptyResults() {
        val media = savedArchiveMedia()
        val result = ClipboardOcrResult(media.ocrInput()!!, ClipboardOcrModelRevision, 10L)
        assertEquals(listOf(media), sampleArchive(listOf(media)).mediaNeedingOcr())
        assertTrue(sampleArchive(emptyList()).mediaNeedingOcr().isEmpty())
        assertTrue(sampleArchive(listOf(media.copy(ocr = result))).mediaNeedingOcr().isEmpty())
        assertTrue(sampleArchive(listOf(media.copy(ocr = result.copy(regions = listOf(
            ClipboardOcrRegion("Hello 世界", 0.9f, emptyList())
        ))))).mediaNeedingOcr().isEmpty())

        val failed = media.copy(ocr = result.copy(failed = true))
        val outdated = media.copy(ocr = result.copy(modelRevision = "old-model"))
        assertEquals(listOf(failed), sampleArchive(listOf(failed)).mediaNeedingOcr())
        assertEquals(listOf(outdated), sampleArchive(listOf(outdated)).mediaNeedingOcr())
    }

    @Test
    fun batchOcrEligibilityExcludesDeletedUnsavedAndUnsupportedMedia() {
        val media = savedArchiveMedia()
        val archive = sampleArchive(listOf(media))
        for(key in listOf(media.archiveMediaKey(), "${media.sourceIndex}:${media.sourceUrl}")) {
            assertTrue(archive.copy(deletedMediaKeys = setOf(key)).mediaNeedingOcr().isEmpty())
        }
        val ineligible = listOf(
            media.copy(status = ClipboardArchiveMediaStatus.Pending),
            media.copy(status = ClipboardArchiveMediaStatus.Missing),
            media.copy(fileName = null),
            media.copy(mimeType = "video/mp4"),
            media.copy(mimeType = "image/gif")
        )
        assertEquals(listOf(media), sampleArchive(ineligible + media).mediaNeedingOcr())
    }

    @Test
    fun keyboardClips_excludesThePlaceholderAndKeepsNewestFirstWithinEachGroup() {
        val first = sampleTwitterEntry("1", 1L).copy(pinned = true)
        val second = sampleTwitterEntry("2", 2L).copy(pinned = true)
        val latest = sampleTwitterEntry("3", 3L).copy(pinned = false)
        val entries = listOf(DefaultClipboardEntry, first, second, latest)
        assertEquals(listOf(latest, second, first), keyboardClips(entries, pinnedFirst = false, pinnedOnly = false))
        assertEquals(listOf(second, first, latest), keyboardClips(entries, pinnedFirst = true, pinnedOnly = false))
        assertEquals(listOf(second, first), keyboardClips(entries, pinnedFirst = false, pinnedOnly = true))
        assertTrue(keyboardClips(listOf(DefaultClipboardEntry), pinnedFirst = true, pinnedOnly = true).isEmpty())
    }

    @Test
    fun keyboardLink_showsPostTextAlongsideMediaAndPastesTheCopiedUrl() {
        val metadata = ClipboardPreviewMetadata(ClipboardPreviewProvider.TWITTER, title = "Weekend", bodyText = "At the coast")
        val link = sampleTwitterEntry("1", 1L).copy(
            text = "https://social.example/post/1", previewImageFile = "coast.jpg",
            previewText = metadata.title, previewMetadata = metadata
        )
        assertEquals("At the coast", link.keyboardExcerpt())
        assertEquals(link.text, clipboardSelectionText(listOf(link)))
        assertEquals("Weekend", link.copy(previewMetadata = metadata.copy(bodyText = null)).keyboardExcerpt())
        assertNull(link.copy(previewText = link.text, previewMetadata = null).keyboardExcerpt())
    }

    @Test
    fun keyboardSelection_tracksIdentityAndUsesVisibleOrder() {
        val first = sampleTwitterEntry("1", 1L)
        val second = sampleTwitterEntry("2", 2L)
        val selection = ClipboardKeyboardSelection()
        selection.toggle(second)
        selection.toggle(first)
        val updatedFirst = first.copy(timestamp = 10L, pinned = true)
        assertEquals(listOf(updatedFirst, second), selection.entries(listOf(updatedFirst, second)))
        selection.retainVisible(listOf(second))
        assertFalse(selection.contains(first))
        assertTrue(selection.contains(second))
        selection.toggle(second)
        assertFalse(selection.active)
        selection.toggle(first)
        selection.clear()
        assertFalse(selection.active)
    }

    @Test
    fun keyboardBulkPaste_joinsTransformedTextAndRejectsMediaWithoutText() {
        val first = sampleTwitterEntry("1", 1L).copy(text = "first\nline")
        val second = first.copy(text = "second")
        assertEquals("FIRST\nLINE\nSECOND", clipboardSelectionText(listOf(first, second)) { it.uppercase() })
        assertNull(clipboardSelectionText(emptyList()))
        assertNull(clipboardSelectionText(listOf(first, second.copy(text = null, backingFile = "photo.jpg"))))
        assertEquals("first\nline", clipboardSelectionText(listOf(first.copy(previewImageFile = "preview.jpg"))))
    }

    @Test
    fun clipFilterCountsMatchEachChoiceWithinTheCurrentSearch() {
        val clips = listOf(
            sampleTwitterEntry("1", 1L).copy(text = "Ferry schedule", pinned = true),
            sampleTwitterEntry("2", 2L).copy(text = "Ferry ticket"),
            sampleTwitterEntry("3", 3L).copy(text = "Groceries", pinned = true)
        )
        val index = buildClipboardSearchIndex(clipboardSearchSource(emptyList(), clips))
        val results = ClipboardClipResults(clips, index, parseClipboardSearch("ferry"))
        assertEquals(2, results.counts[ClipboardHistoryFilter.All])
        assertEquals(1, results.counts[ClipboardHistoryFilter.Pinned])
        for(filter in ClipboardHistoryFilter.entries) {
            assertEquals(results.entriesFor(filter).size, results.counts[filter])
        }
        val empty = ClipboardClipResults(clips, index, parseClipboardSearch("snowfall"))
        assertTrue(empty.counts.values.all { it == 0 })
    }

    @Test
    fun clipMediaFilters_classifyFilesAndMixedEmbedsWithoutTreatingTextAsMedia() {
        val text = sampleTwitterEntry("1", 1L)
        assertTrue(ClipboardHistoryFilter.Text.matches(text))
        assertTrue(ClipboardHistoryFilter.All.matches(text))
        assertFalse(ClipboardHistoryFilter.Images.matches(text))
        assertFalse(ClipboardHistoryFilter.Videos.matches(text))

        val video = text.copy(text = null, backingFile = "clip.MP4", mimeTypes = emptyList())
        assertTrue(ClipboardHistoryFilter.Videos.matches(video))
        assertFalse(ClipboardHistoryFilter.Images.matches(video))
        assertTrue(video.matchesQuery("videos"))

        val typedVideo = video.copy(backingFile = "opaque", mimeTypes = listOf("video/webm"))
        assertTrue(ClipboardHistoryFilter.Videos.matches(typedVideo))
        assertFalse(ClipboardHistoryFilter.Images.matches(typedVideo))

        val gif = video.copy(backingFile = "animation.gif", mimeTypes = listOf("image/*"))
        assertTrue(ClipboardHistoryFilter.Gifs.matches(gif))
        assertTrue(ClipboardHistoryFilter.Images.matches(gif))
        assertFalse(ClipboardHistoryFilter.Videos.matches(gif))

        val mixed = text.copy(
            previewMediaFiles = listOf(
                ClipboardPreviewMedia("photo.jpg"),
                ClipboardPreviewMedia("movie", mimeType = "video/mp4")
            )
        )
        assertTrue(ClipboardHistoryFilter.Images.matches(mixed))
        assertTrue(ClipboardHistoryFilter.Videos.matches(mixed))
        assertFalse(ClipboardHistoryFilter.Gifs.matches(mixed))
        assertTrue(mixed.matchesQuery("videos"))
        assertFalse(mixed.matchesQuery("gifs"))

        val legacy = text.copy(previewImageFile = "legacy.gif")
        assertTrue(ClipboardHistoryFilter.Gifs.matches(legacy))
        assertTrue(ClipboardHistoryFilter.Pinned.matches(legacy.copy(pinned = true)))
        val unknown = video.copy(backingFile = "document.pdf", mimeTypes = listOf("application/pdf"))
        assertFalse(ClipboardHistoryFilter.Images.matches(unknown))
        assertFalse(ClipboardHistoryFilter.Videos.matches(unknown))
    }

    @Test
    fun archiveMediaFilters_matchKnownTypesBeforeDownloadAndComposeWithOtherFilters() {
        val video = sampleArchive(
            media = listOf(
                savedArchiveMedia().copy(
                    fileName = null,
                    mimeType = "video/mp4",
                    status = ClipboardArchiveMediaStatus.Pending
                )
            )
        )
        assertTrue(video.matchesMediaFilter(ClipboardMediaFilter.Videos))
        assertFalse(video.matchesMediaFilter(ClipboardMediaFilter.Images))
        assertTrue(
            video.matchesMediaFilter(ClipboardMediaFilter.Videos) &&
                video.matchesProviderFilter(ClipboardArchiveProviderFilter.Pixiv)
        )
        assertFalse(
            video.matchesMediaFilter(ClipboardMediaFilter.Videos) &&
                video.matchesProviderFilter(ClipboardArchiveProviderFilter.Twitter)
        )

        val gif = savedArchiveMedia().copy(
            fileName = null,
            sourceUrl = "https://example.com/animation.GIF?token=a.b#fragment"
        )
        val mixed = video.copy(media = video.media + gif)
        assertTrue(mixed.matchesMediaFilter(ClipboardMediaFilter.Images))
        assertTrue(mixed.matchesMediaFilter(ClipboardMediaFilter.Gifs))
        assertTrue(mixed.matchesMediaFilter(ClipboardMediaFilter.Videos))
        assertTrue(sampleArchive(emptyList()).matchesMediaFilter(ClipboardMediaFilter.All))
        assertFalse(sampleArchive(emptyList()).matchesMediaFilter(ClipboardMediaFilter.Videos))
    }

    @Test
    fun mediaClassification_prefersDeclaredTypeAndFallsBackForGenericMimeTypes() {
        assertTrue(ClipboardMediaFilter.Videos.matches("VIDEO/MP4; codecs=avc1", "thumb.jpg"))
        assertFalse(ClipboardMediaFilter.Images.matches("video/mp4", "thumb.jpg"))
        assertTrue(ClipboardMediaFilter.Images.matches("application/octet-stream", "image.avif"))
        assertTrue(ClipboardMediaFilter.Gifs.matches("image/gif", "opaque"))
        assertFalse(ClipboardMediaFilter.Gifs.matches("image/png", "image.png"))
        assertFalse(ClipboardMediaFilter.Videos.matches(null, "unknown"))
    }

    @Test
    fun archiveSearchMatchesAiTagsWithSpacesOrUnderscores() {
        val archive = sampleArchive(
            media = listOf(
                savedArchiveMedia().copy(
                    imageTagging = ClipboardImageTaggingResult(
                        modelRevision = ClipboardImageTagModelRevision,
                        attemptedAtEpochMs = 10L,
                        tags = listOf(
                            ClipboardImageTag(
                                "blue_hair",
                                0.91f,
                                ClipboardImageTagCategory.General
                            )
                        )
                    )
                )
            )
        )

        assertTrue(archive.matchesArchiveQuery("blue hair"))
        assertTrue(archive.matchesArchiveQuery("blue_hair"))
        assertFalse(archive.matchesArchiveQuery("green hair"))
    }

    @Test
    fun archiveDetailsKeepAiTagsSeparateFromProviderTags() {
        val archive = sampleArchive(
            media = listOf(
                savedArchiveMedia().copy(
                    imageTagging = ClipboardImageTaggingResult(
                        modelRevision = ClipboardImageTagModelRevision,
                        attemptedAtEpochMs = 10L,
                        tags = listOf(
                            ClipboardImageTag("solo", 0.88f, ClipboardImageTagCategory.General)
                        )
                    )
                )
            )
        ).copy(metadata = sampleMetadata().copy(tags = listOf("provider-tag")))

        val details = archive.archiveMetadataDetailsText()

        assertTrue(details.contains("Tags: provider-tag"))
        assertTrue(details.contains("AI tags: solo (88%)"))
    }

    @Test
    fun sortedClipboardArchives_clipDateUsesMatchingCurrentClipTimestamp() {
        val oldClipArchive = sampleTwitterArchive("1").copy(createdAtEpochMs = 100L, updatedAtEpochMs = 900L)
        val newClipArchive = sampleTwitterArchive("2").copy(createdAtEpochMs = 200L, updatedAtEpochMs = 100L)
        val entries = listOf(
            sampleTwitterEntry("1", timestamp = 10L),
            sampleTwitterEntry("2", timestamp = 20L)
        )

        assertEquals(
            listOf("twitter:2", "twitter:1"),
            sortedClipboardArchives(
                archives = listOf(oldClipArchive, newClipArchive),
                entries = entries,
                sortMode = ClipboardArchiveSortMode.ClipDate
            ).map { it.key }
        )
    }

    @Test
    fun sortedClipboardArchives_clipDateFallsBackToArchiveCreatedForArchiveOnlyRecords() {
        val olderArchiveOnly = sampleTwitterArchive("1").copy(createdAtEpochMs = 10L)
        val newerArchiveOnly = sampleTwitterArchive("2").copy(createdAtEpochMs = 20L)

        assertEquals(
            listOf("twitter:2", "twitter:1"),
            sortedClipboardArchives(
                archives = listOf(olderArchiveOnly, newerArchiveOnly),
                entries = emptyList(),
                sortMode = ClipboardArchiveSortMode.ClipDate
            ).map { it.key }
        )
    }

    @Test
    fun sortedClipboardArchives_archiveAddedAndLastUpdatedUseArchiveFields() {
        val oldestCreatedNewestUpdated = sampleTwitterArchive("1").copy(createdAtEpochMs = 10L, updatedAtEpochMs = 30L)
        val newestCreatedOldestUpdated = sampleTwitterArchive("2").copy(createdAtEpochMs = 30L, updatedAtEpochMs = 10L)

        assertEquals(
            listOf("twitter:2", "twitter:1"),
            sortedClipboardArchives(
                archives = listOf(oldestCreatedNewestUpdated, newestCreatedOldestUpdated),
                entries = emptyList(),
                sortMode = ClipboardArchiveSortMode.ArchiveAdded
            ).map { it.key }
        )
        assertEquals(
            listOf("twitter:1", "twitter:2"),
            sortedClipboardArchives(
                archives = listOf(oldestCreatedNewestUpdated, newestCreatedOldestUpdated),
                entries = emptyList(),
                sortMode = ClipboardArchiveSortMode.LastUpdated
            ).map { it.key }
        )
    }

    @Test
    fun sortedClipboardArchives_ascendingReversesDescendingOrder() {
        val oldest = sampleTwitterArchive("1").copy(createdAtEpochMs = 10L)
        val newest = sampleTwitterArchive("2").copy(createdAtEpochMs = 20L)

        assertEquals(
            listOf("twitter:1", "twitter:2"),
            sortedClipboardArchives(
                archives = listOf(oldest, newest),
                entries = emptyList(),
                sortMode = ClipboardArchiveSortMode.ArchiveAdded,
                sortDirection = ClipboardArchiveSortDirection.Ascending
            ).map { it.key }
        )
    }

    @Test
    fun sortedClipboardArchives_statusPutsNeedsAttentionBeforePartialAndComplete() {
        val complete = sampleTwitterArchive("complete").copy(
            media = listOf(savedArchiveMedia()),
            createdAtEpochMs = 30L
        )
        val partial = sampleTwitterArchive("partial").copy(
            media = listOf(savedArchiveMedia(), failedArchiveMedia()),
            createdAtEpochMs = 20L
        )
        val pending = sampleTwitterArchive("pending").copy(
            media = listOf(ClipboardArchiveMedia("https://img.example/pending.jpg", 0)),
            createdAtEpochMs = 10L
        )

        assertEquals(
            listOf("twitter:pending", "twitter:partial", "twitter:complete"),
            sortedClipboardArchives(
                archives = listOf(complete, partial, pending),
                entries = emptyList(),
                sortMode = ClipboardArchiveSortMode.Status
            ).map { it.key }
        )
    }

    @Test
    fun sortedClipboardArchives_postDateFallsBackWithoutDroppingArchive() {
        val dated = sampleTwitterArchive("dated").copy(
            metadata = sampleTwitterMetadata("dated").copy(createdAt = "2026-05-08T01:00:00Z")
        )
        val invalidDate = sampleTwitterArchive("invalid").copy(
            metadata = sampleTwitterMetadata("invalid").copy(createdAt = "not-a-date"),
            createdAtEpochMs = 20L
        )
        val missingDate = sampleTwitterArchive("missing").copy(
            metadata = sampleTwitterMetadata("missing").copy(createdAt = null),
            createdAtEpochMs = 10L
        )

        assertEquals(
            listOf("twitter:dated", "twitter:invalid", "twitter:missing"),
            sortedClipboardArchives(
                archives = listOf(missingDate, invalidDate, dated),
                entries = emptyList(),
                sortMode = ClipboardArchiveSortMode.PostDate
            ).map { it.key }
        )
    }

    @Test
    fun archiveFilters_matchProviderAndStatus() {
        val completePixiv = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/one.jpg",
                    sourceIndex = 0,
                    fileName = "one.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                )
            )
        )
        val partialTwitter = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/one.jpg",
                    sourceIndex = 0,
                    fileName = "one.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                ),
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/two.jpg",
                    sourceIndex = 1,
                    status = ClipboardArchiveMediaStatus.Failed
                )
            )
        ).copy(
            key = "twitter:456",
            provider = ClipboardPreviewProvider.TWITTER
        )
        val pendingTwitter = partialTwitter.copy(
            key = "twitter:789",
            media = listOf(ClipboardArchiveMedia("https://img.example/pending.jpg", 0))
        )
        val redditArchive = partialTwitter.copy(
            key = "reddit:abc123",
            provider = ClipboardPreviewProvider.REDDIT
        )
        val youTubeArchive = partialTwitter.copy(
            key = "youtube:dQw4w9WgXcQ",
            provider = ClipboardPreviewProvider.YOUTUBE
        )
        val mastodonArchive = partialTwitter.copy(
            key = "mastodon:mastodon.social:1234567890",
            provider = ClipboardPreviewProvider.MASTODON
        )
        val fanboxArchive = partialTwitter.copy(
            key = "fanbox:12057950",
            provider = ClipboardPreviewProvider.FANBOX
        )

        assertTrue(completePixiv.matchesProviderFilter(ClipboardArchiveProviderFilter.Pixiv))
        assertFalse(completePixiv.matchesProviderFilter(ClipboardArchiveProviderFilter.Twitter))
        assertTrue(redditArchive.matchesProviderFilter(ClipboardArchiveProviderFilter.Reddit))
        assertFalse(redditArchive.matchesProviderFilter(ClipboardArchiveProviderFilter.Pixiv))
        assertTrue(youTubeArchive.matchesProviderFilter(ClipboardArchiveProviderFilter.YouTube))
        assertFalse(youTubeArchive.matchesProviderFilter(ClipboardArchiveProviderFilter.Reddit))
        assertTrue(mastodonArchive.matchesProviderFilter(ClipboardArchiveProviderFilter.Mastodon))
        assertFalse(mastodonArchive.matchesProviderFilter(ClipboardArchiveProviderFilter.YouTube))
        assertTrue(fanboxArchive.matchesProviderFilter(ClipboardArchiveProviderFilter.Fanbox))
        assertFalse(fanboxArchive.matchesProviderFilter(ClipboardArchiveProviderFilter.Pixiv))
        assertTrue(partialTwitter.matchesStatusFilter(ClipboardArchiveStatusFilter.Partial))
        assertTrue(partialTwitter.matchesStatusFilter(ClipboardArchiveStatusFilter.FailedInProgress))
        assertTrue(pendingTwitter.matchesStatusFilter(ClipboardArchiveStatusFilter.FailedInProgress))
        assertFalse(completePixiv.matchesStatusFilter(ClipboardArchiveStatusFilter.FailedInProgress))
        assertTrue(
            completePixiv.matchesColorFilter(
                ClipboardArchiveColorFilter.Blue,
                setOf(ClipboardArchiveColorFilter.Blue, ClipboardArchiveColorFilter.White)
            )
        )
        assertFalse(
            completePixiv.matchesColorFilter(
                ClipboardArchiveColorFilter.Red,
                setOf(ClipboardArchiveColorFilter.Blue, ClipboardArchiveColorFilter.White)
            )
        )
        assertTrue(completePixiv.matchesColorFilter(ClipboardArchiveColorFilter.All, emptySet()))
    }

    @Test
    fun prominentArchiveColors_classifiesCommonColorFamilies() {
        val colors = prominentClipboardArchiveColors(
            intArrayOf(
                colorPixel(0xe53935),
                colorPixel(0xfb8c00),
                colorPixel(0xfdd835),
                colorPixel(0x43a047),
                colorPixel(0x1e88e5),
                colorPixel(0x8e24aa),
                colorPixel(0xd81b60),
                colorPixel(0x795548),
                colorPixel(0x111111),
                colorPixel(0xffffff),
                colorPixel(0x808080)
            ),
            minimumFraction = 0f
        )

        assertEquals(ClipboardArchiveColorFilter.entries.toSet() - ClipboardArchiveColorFilter.All, colors)
    }

    @Test
    fun prominentArchiveColors_ignoresTransparentAndInsignificantColors() {
        val colors = prominentClipboardArchiveColors(
            IntArray(96) { colorPixel(0x1e88e5) } +
                IntArray(4) { colorPixel(0xe53935) } +
                intArrayOf(0x00fdd835)
        )

        assertEquals(setOf(ClipboardArchiveColorFilter.Blue), colors)
    }

    @Test
    fun providerPresentation_includesYouTubeMastodonAndFanbox() {
        assertEquals("YouTube", ClipboardPreviewProvider.YOUTUBE.providerLabel())
        assertEquals(R.drawable.provider_youtube, ClipboardPreviewProvider.YOUTUBE.providerIconRes())
        assertEquals(
            R.string.clipboard_history_archive_filter_youtube,
            ClipboardArchiveProviderFilter.YouTube.labelRes()
        )
        assertEquals("Mastodon", ClipboardPreviewProvider.MASTODON.providerLabel())
        assertEquals(R.drawable.link, ClipboardPreviewProvider.MASTODON.providerIconRes())
        assertEquals(
            R.string.clipboard_history_archive_filter_mastodon,
            ClipboardArchiveProviderFilter.Mastodon.labelRes()
        )
        assertEquals("FANBOX", ClipboardPreviewProvider.FANBOX.providerLabel())
        assertEquals(R.drawable.provider_fanbox, ClipboardPreviewProvider.FANBOX.providerIconRes())
        assertEquals(
            R.string.clipboard_history_archive_filter_fanbox,
            ClipboardArchiveProviderFilter.Fanbox.labelRes()
        )
        assertEquals("nhentai", ClipboardPreviewProvider.NHENTAI.providerLabel())
        assertEquals(R.drawable.provider_nhentai, ClipboardPreviewProvider.NHENTAI.providerIconRes())
        assertEquals(
            R.string.clipboard_history_archive_filter_nhentai,
            ClipboardArchiveProviderFilter.Nhentai.labelRes()
        )
        assertEquals("hitomi.la", ClipboardPreviewProvider.HITOMI.providerLabel())
        assertEquals(R.drawable.provider_hitomi, ClipboardPreviewProvider.HITOMI.providerIconRes())
        assertEquals(
            R.string.clipboard_history_archive_filter_hitomi,
            ClipboardArchiveProviderFilter.Hitomi.labelRes()
        )
    }

    @Test
    fun galleryItems_preserveExpectedOrderAndPlaceholders() {
        val clipboardDir = createTempDirectory().toFile()
        try {
            File(clipboardDir, "one.jpg").writeText("image")
            val archive = sampleArchive(
                media = listOf(
                    ClipboardArchiveMedia(
                        sourceUrl = "https://img.example/two.jpg",
                        sourceIndex = 1,
                        status = ClipboardArchiveMediaStatus.Failed
                    ),
                    ClipboardArchiveMedia(
                        sourceUrl = "https://img.example/one.jpg",
                        sourceIndex = 0,
                        fileName = "one.jpg",
                        status = ClipboardArchiveMediaStatus.Saved
                    )
                )
            )

            val items = archive.galleryItems(clipboardDir)

            assertEquals(listOf(0, 1), items.map { it.media.sourceIndex })
            assertTrue(items.first().isShareable)
            assertFalse(items.last().isShareable)
            assertEquals(ClipboardArchiveDisplayStatus.Retry, items.last().displayStatus)
        } finally {
            clipboardDir.deleteRecursively()
        }
    }

    @Test
    fun galleryItems_resolveSharedClipboardMedia() {
        val clipboardDir = createTempDirectory().toFile()
        try {
            val sharedFile = File(clipboardDir, "shared.jpg")
            sharedFile.writeText("image")
            val archive = sampleArchive(
                media = listOf(
                    ClipboardArchiveMedia(
                        sourceUrl = "https://img.example/shared.jpg",
                        sourceIndex = 0,
                        fileName = "shared.jpg",
                        status = ClipboardArchiveMediaStatus.Saved
                    )
                )
            )

            val item = archive.galleryItems(clipboardDir).single()

            assertEquals(sharedFile, item.file)
            assertTrue(item.isShareable)
            assertEquals(ClipboardArchiveDisplayStatus.Complete, item.displayStatus)
        } finally {
            clipboardDir.deleteRecursively()
        }
    }

    @Test
    fun clipboardArchiveUiSnapshot_usesImmutableStorageMembershipWithoutFileProbes() {
        val clipboardDir = createTempDirectory().toFile()
        try {
            val archive = sampleArchive(
                media = listOf(
                    ClipboardArchiveMedia(
                        sourceUrl = "https://img.example/saved.jpg",
                        sourceIndex = 0,
                        fileName = "saved.jpg",
                        status = ClipboardArchiveMediaStatus.Saved
                    )
                )
            )
            val archives = mutableListOf(archive)
            val fileNames = mutableSetOf("saved.jpg")
            val snapshot = clipboardArchiveUiSnapshot(
                archives = archives,
                clipboardDir = clipboardDir,
                storageFileNames = fileNames
            )

            archives.clear()
            fileNames.clear()

            assertEquals(listOf(archive.key), snapshot.archives.map { it.key })
            assertEquals("saved.jpg", snapshot.previewFilesByArchiveKey[archive.key]?.single()?.name)
            assertFalse(File(clipboardDir, "saved.jpg").exists())
        } finally {
            clipboardDir.deleteRecursively()
        }
    }

    @Test
    fun archiveDisplayStatus_usesPlainUserFacingStates() {
        val complete = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/one.jpg",
                    sourceIndex = 0,
                    fileName = "one.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                )
            )
        )
        val retryable = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/one.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Failed
                )
            )
        )
        val skipped = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/one.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.SkippedTooLarge
                )
            )
        )
        val pending = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/one.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Pending
                )
            )
        )

        assertEquals(ClipboardArchiveDisplayStatus.Complete, complete.displayStatus())
        assertEquals(ClipboardArchiveDisplayStatus.Retry, retryable.displayStatus())
        assertEquals(ClipboardArchiveDisplayStatus.Retry, skipped.displayStatus())
        assertEquals(ClipboardArchiveDisplayStatus.Waiting, pending.displayStatus())
        assertEquals(ClipboardArchiveDisplayStatus.Saving, pending.displayStatus(loading = true))
    }

    @Test
    fun archiveCardPlaceholderLabel_usesOnlyMediaFailureStates() {
        assertEquals(
            R.string.clipboard_history_archive_waiting,
            archiveCardMediaPlaceholderLabelRes(ClipboardArchiveDisplayStatus.Waiting)
        )
        assertEquals(
            R.string.clipboard_history_archive_missing,
            archiveCardMediaPlaceholderLabelRes(ClipboardArchiveDisplayStatus.Retry)
        )
    }

    @Test
    fun failureSummaryLabels_areConciseAndDoNotExposeRawDetails() {
        val failed = ClipboardArchiveMedia(
            sourceUrl = "https://img.example/one.jpg",
            sourceIndex = 0,
            status = ClipboardArchiveMediaStatus.Failed,
            failureDetail = "java.io.IOException: full raw timeout"
        )
        val skipped = failed.copy(status = ClipboardArchiveMediaStatus.SkippedTooLarge)
        val missing = failed.copy(status = ClipboardArchiveMediaStatus.Missing)

        assertEquals(R.string.clipboard_history_archive_failure_download_failed, failed.failureSummaryLabelRes())
        assertEquals(R.string.clipboard_history_archive_failure_too_large, skipped.failureSummaryLabelRes())
        assertEquals(R.string.clipboard_history_archive_failure_file_missing, missing.failureSummaryLabelRes())
        assertEquals(
            R.string.clipboard_history_archive_failure_download_failed,
            sampleArchive(listOf(failed)).failureSummaryLabelRes()
        )
    }

    @Test
    fun archiveDownloadProgress_reportsPercentOnlyForKnownTotals() {
        val known = ClipboardArchiveDownloadProgress(
            archiveKey = "pixiv:123",
            sourceUrl = "https://img.example/one.jpg",
            sourceIndex = 0,
            completedBytes = 42L,
            totalBytes = 100L,
            savedCount = 3,
            expectedCount = 8
        )
        val unknown = known.copy(totalBytes = null)

        assertEquals(42, known.progressPercent())
        assertEquals(null, unknown.progressPercent())
    }

    @Test
    fun scrollControls_requireDeliberateMovementInEitherDirection() {
        val tracker = ClipboardControlsScrollTracker(48f)
        assertFalse(tracker.onScroll(1f, currentlyVisible = false))
        assertFalse(tracker.onScroll(23f, currentlyVisible = false))
        assertTrue(tracker.onScroll(24f, currentlyVisible = false))
        assertTrue(tracker.onScroll(-1f, currentlyVisible = true))
        assertFalse(tracker.onScroll(-47f, currentlyVisible = true))
    }

    @Test
    fun scrollControls_directionReversalDiscardsPreviousMovement() {
        val tracker = ClipboardControlsScrollTracker(48f)
        assertFalse(tracker.onScroll(47f, currentlyVisible = false))
        assertFalse(tracker.onScroll(-1f, currentlyVisible = false))
        assertFalse(tracker.onScroll(1f, currentlyVisible = false))
        assertFalse(tracker.onScroll(0f, currentlyVisible = false))
        assertTrue(tracker.onScroll(47f, currentlyVisible = false))
    }

    @Test
    fun clipboardKeys_surviveFilteringPinningAndRecopying() {
        val first = sampleTwitterEntry("first", 1L)
        val second = sampleTwitterEntry("second", 1L)
        val entries = listOf(first, second)
        assertNotEquals(first.lazyListKey(), second.lazyListKey())
        assertEquals(entries[1].lazyListKey(), entries.filter { it == second }[0].lazyListKey())
        assertEquals(second.lazyListKey(), second.copy(pinned = true, timestamp = 99L).lazyListKey())
        assertNotEquals(first.lazyListKey(), first.copy(text = null, backingFile = first.text).lazyListKey())
        assertTrue(first.copy(text = "x".repeat(10000)).lazyListKey().length < 512)
    }

    @Test
    fun clipboardSearch_matchesTextAndMetadataIgnoringCaseAndOuterWhitespace() {
        val entry = sampleTwitterEntry("first", 1L).copy(previewText = "A Mixed CASE Caption")
        assertTrue(entry.matchesQuery("  MIXED case  "))
        assertTrue(entry.matchesQuery("   "))
        assertFalse(entry.matchesQuery("unrelated caption"))
    }

    @Test
    fun clipboardCardDecoding_boundsLargeImagesWithoutUpscalingThumbnails() {
        assertEquals(1, clipboardCardBitmapSampleSize(384, 384))
        for((width, height) in listOf(4000 to 3000, 3000 to 4000, 20000 to 200, 769 to 769)) {
            val sample = clipboardCardBitmapSampleSize(width, height)
            assertTrue((maxOf(width, height) + sample - 1) / sample <= 768)
            assertEquals(0, sample and (sample - 1))
        }
        assertEquals(1, clipboardCardBitmapSampleSize(-1, -1))
    }

    @Test
    fun archiveHeader_keepsFiltersThenGridAsSpaceShrinks() {
        fun actions(slots: Int) = clipboardHeaderActions(slots, archive = true, canToggleGrid = true, downloadCount = 2)
        assertEquals(ClipboardHeaderActions(true, true, true), actions(3))
        assertEquals(ClipboardHeaderActions(true, true, false), actions(2))
        assertEquals(ClipboardHeaderActions(true, false, false), actions(1))
        assertEquals(ClipboardHeaderActions(false, false, false), actions(0))
    }

    @Test
    fun archiveHeader_singleColumnLeavesRoomForDownloads() {
        val actions = clipboardHeaderActions(2, archive = true, canToggleGrid = false, downloadCount = 1)
        assertEquals(ClipboardHeaderActions(true, false, true), actions)
    }

    @Test
    fun clipboardHeader_idleDownloadsStayInOverflowEvenWithSpace() {
        val actions = clipboardHeaderActions(3, archive = true, canToggleGrid = true, downloadCount = 0)
        assertEquals(ClipboardHeaderActions(true, true, false), actions)
    }

    @Test
    fun clipsHeader_usesFirstAvailableSpaceForDownloads() {
        val actions = clipboardHeaderActions(1, archive = false, canToggleGrid = true, downloadCount = 3)
        assertEquals(ClipboardHeaderActions(false, false, true), actions)
    }

    @Test
    fun archiveMediaShareMimeType_prefersActualVideoFileOverStaleImageMetadata() {
        val staleGifMetadata = ClipboardArchiveMedia(
            sourceUrl = "https://example.com/animated.gif",
            sourceIndex = 0,
            mimeType = "image/gif",
            fileName = "preview_hash.mp4",
            status = ClipboardArchiveMediaStatus.Saved
        )

        val mimeType = archiveMediaShareMimeType(
            media = staleGifMetadata,
            targetFile = File("preview_hash.mp4")
        )

        assertEquals("video/mp4", mimeType)
    }

    @Test
    fun archiveDownloadPosition_usesRemainingMediaOrderWithoutChangingSourceIndex() {
        val archive = sampleArchive(listOf(0, 3).map { index ->
            ClipboardArchiveMedia("https://img.example/$index.jpg", index, status = ClipboardArchiveMediaStatus.Failed)
        })
        val items = archiveDownloadItems(listOf(archive), emptyMap(), emptySet())
        assertEquals(listOf(1, 2), items.map { it.position })
        assertEquals(listOf(0, 3), items.map { it.sourceIndex })
    }

    @Test
    fun archiveDownloadItems_ordersActiveBeforeFailedAndExcludesComplete() {
        val complete = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/complete.jpg",
                    sourceIndex = 0,
                    fileName = "complete.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                )
            )
        ).copy(key = "pixiv:complete")
        val failed = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/failed.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Failed,
                    lastAttemptAtEpochMs = 20L,
                    failureDetail = "raw timeout"
                )
            )
        ).copy(key = "pixiv:failed")
        val active = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/active.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Pending
                )
            )
        ).copy(key = "pixiv:active")
        val progress = ClipboardArchiveDownloadProgress(
            archiveKey = active.key,
            sourceUrl = "https://img.example/active.jpg",
            sourceIndex = 0,
            completedBytes = 50L,
            totalBytes = 100L,
            savedCount = 0,
            expectedCount = 1
        )

        val items = archiveDownloadItems(
            archives = listOf(complete, failed, active),
            progressByArchiveKey = mapOf(active.key to progress),
            loadingArchiveKeys = setOf(active.key)
        )

        assertEquals(listOf(active.key, failed.key), items.map { it.archiveKey })
        assertEquals(ClipboardArchiveDownloadRowStatus.Active, items.first().status)
        assertTrue(items.first().canStop)
        assertFalse(items.first().canRetry)
        assertEquals(ClipboardArchiveDownloadRowStatus.Failed, items.last().status)
        assertFalse(items.last().canStop)
        assertTrue(items.last().canRetry)
    }

    @Test
    fun archiveDownloadPresentation_matchDownloadScreenSections() {
        val active = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/active.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Pending
                )
            )
        ).copy(key = "pixiv:active")
        val waiting = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/waiting.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Pending
                )
            )
        ).copy(key = "pixiv:waiting")
        val failed = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/failed.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Failed
                )
            )
        ).copy(key = "pixiv:failed")
        val missing = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/missing.jpg",
                    sourceIndex = 0,
                    fileName = "missing.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                )
            )
        ).copy(key = "pixiv:missing")
        val tooLarge = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/large.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.SkippedTooLarge
                )
            )
        ).copy(key = "pixiv:large")
        val cooldownBlocked = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/cooldown.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Failed,
                    failureDetail = "HTTP 429 Too Many Requests"
                )
            )
        ).copy(
            key = "twitter:cooldown",
            provider = ClipboardPreviewProvider.TWITTER
        )
        val progress = ClipboardArchiveDownloadProgress(
            archiveKey = active.key,
            sourceUrl = "https://img.example/active.jpg",
            sourceIndex = 0,
            completedBytes = 50L,
            totalBytes = 100L,
            savedCount = 0,
            expectedCount = 1
        )

        val items = archiveDownloadItems(
            archives = listOf(active, waiting, failed, missing, tooLarge, cooldownBlocked),
            progressByArchiveKey = mapOf(active.key to progress),
            loadingArchiveKeys = setOf(active.key),
            cooldownsByProvider = mapOf(
                ClipboardPreviewProvider.TWITTER to ClipboardPreviewProviderCooldown(
                    provider = ClipboardPreviewProvider.TWITTER,
                    retryAfterEpochMs = 123_456L,
                    detail = "rate limited"
                )
            ),
            existingArchiveFileNames = emptySet()
        )
        val presentation = archiveDownloadPresentation(items)
        val summary = presentation.summary
        val groups = presentation.groups

        assertEquals(1, summary.activeCount)
        assertEquals(1, summary.waitingCount)
        assertEquals(4, summary.retryCount)
        assertEquals(
            setOf(waiting.key, failed.key, missing.key, tooLarge.key),
            presentation.retryableItems.map { it.archiveKey }.toSet()
        )
        assertEquals(listOf(active.key), presentation.activeItems.map { it.archiveKey })
        assertEquals(listOf(active.key), groups.active.map { it.archiveKey })
        assertEquals(listOf(waiting.key), groups.waiting.map { it.archiveKey })
        assertEquals(
            setOf(failed.key, missing.key, tooLarge.key, cooldownBlocked.key),
            groups.needsAttention.map { it.archiveKey }.toSet()
        )
        assertFalse(groups.needsAttention.first { it.archiveKey == cooldownBlocked.key }.canRetry)
    }

    @Test
    fun archiveDownloadItems_showsQueuedRetriesWhileArchiveDownloadIsActive() {
        val archive = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/active.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Pending
                ),
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/queued.jpg",
                    sourceIndex = 1,
                    status = ClipboardArchiveMediaStatus.Failed
                ),
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/retryable.jpg",
                    sourceIndex = 2,
                    status = ClipboardArchiveMediaStatus.Failed
                )
            )
        )
        val progress = ClipboardArchiveDownloadProgress(
            archiveKey = archive.key,
            sourceUrl = "https://img.example/active.jpg",
            sourceIndex = 0,
            completedBytes = 50L,
            totalBytes = 100L,
            savedCount = 0,
            expectedCount = 3
        )

        val items = archiveDownloadItems(
            archives = listOf(archive),
            progressByArchiveKey = mapOf(archive.key to progress),
            loadingArchiveKeys = setOf(archive.key),
            queuedSourceUrlsByArchiveKey = mapOf(
                archive.key to setOf("https://img.example/queued.jpg")
            )
        )

        val active = items.first { it.sourceUrl == "https://img.example/active.jpg" }
        val queued = items.first { it.sourceUrl == "https://img.example/queued.jpg" }
        val retryable = items.first { it.sourceUrl == "https://img.example/retryable.jpg" }

        assertEquals(ClipboardArchiveDownloadRowStatus.Active, active.status)
        assertFalse(active.canRetry)
        assertEquals(ClipboardArchiveDownloadRowStatus.Waiting, queued.status)
        assertFalse(queued.canRetry)
        assertEquals(ClipboardArchiveDownloadRowStatus.Failed, retryable.status)
        assertTrue(retryable.canRetry)
    }

    @Test
    fun archiveDownloadItems_matchProviderFilter() {
        val pixivItem = sampleDownloadItem(ClipboardPreviewProvider.PIXIV)
        val twitterItem = sampleDownloadItem(ClipboardPreviewProvider.TWITTER)
        val redditItem = sampleDownloadItem(ClipboardPreviewProvider.REDDIT)
        val youTubeItem = sampleDownloadItem(ClipboardPreviewProvider.YOUTUBE)
        val mastodonItem = sampleDownloadItem(ClipboardPreviewProvider.MASTODON)
        val fanboxItem = sampleDownloadItem(ClipboardPreviewProvider.FANBOX)

        assertTrue(pixivItem.matchesProviderFilter(ClipboardArchiveProviderFilter.All))
        assertTrue(pixivItem.matchesProviderFilter(ClipboardArchiveProviderFilter.Pixiv))
        assertFalse(pixivItem.matchesProviderFilter(ClipboardArchiveProviderFilter.Twitter))
        assertTrue(twitterItem.matchesProviderFilter(ClipboardArchiveProviderFilter.Twitter))
        assertFalse(twitterItem.matchesProviderFilter(ClipboardArchiveProviderFilter.Pixiv))
        assertTrue(redditItem.matchesProviderFilter(ClipboardArchiveProviderFilter.Reddit))
        assertFalse(redditItem.matchesProviderFilter(ClipboardArchiveProviderFilter.Twitter))
        assertTrue(youTubeItem.matchesProviderFilter(ClipboardArchiveProviderFilter.YouTube))
        assertFalse(youTubeItem.matchesProviderFilter(ClipboardArchiveProviderFilter.Pixiv))
        assertTrue(mastodonItem.matchesProviderFilter(ClipboardArchiveProviderFilter.Mastodon))
        assertFalse(mastodonItem.matchesProviderFilter(ClipboardArchiveProviderFilter.Reddit))
        assertTrue(fanboxItem.matchesProviderFilter(ClipboardArchiveProviderFilter.Fanbox))
        assertFalse(fanboxItem.matchesProviderFilter(ClipboardArchiveProviderFilter.Pixiv))
    }

    @Test
    fun archiveDownloadItems_ignoresCurrentEmptyArchive() {
        val archive = sampleArchive(media = emptyList())

        val items = archiveDownloadItems(
            archives = listOf(archive),
            progressByArchiveKey = emptyMap(),
            loadingArchiveKeys = emptySet()
        )

        assertTrue(items.isEmpty())
    }

    @Test
    fun archiveDownloadItems_includesLegacyEmptyArchivePlaceholder() {
        val archive = sampleArchive(media = emptyList()).withLegacyRetryablePlaceholderIfEmpty()

        val item = archiveDownloadItems(
            archives = listOf(archive),
            progressByArchiveKey = emptyMap(),
            loadingArchiveKeys = emptySet()
        ).single()

        assertEquals(archive.key, item.archiveKey)
        assertEquals(archive.sourceUrl, item.sourceUrl)
        assertEquals(R.string.clipboard_history_archive_failure_file_missing, item.failureSummaryLabelRes)
        assertTrue(item.canRetry)
    }

    @Test
    fun savedMediaMissingOnDiskAppearsRetryableInGalleryAndDownloads() {
        val clipboardDir = createTempDirectory().toFile()
        try {
            val archive = sampleArchive(
                media = listOf(
                    ClipboardArchiveMedia(
                        sourceUrl = "https://img.example/missing.jpg",
                        sourceIndex = 0,
                        fileName = "missing.jpg",
                        status = ClipboardArchiveMediaStatus.Saved
                    )
                )
            )

            val galleryItem = archive.galleryItems(clipboardDir).single()
            val downloadItem = archiveDownloadItems(
                archives = listOf(archive),
                progressByArchiveKey = emptyMap(),
                loadingArchiveKeys = emptySet(),
                clipboardDir = clipboardDir
            ).single()

            assertEquals(ClipboardArchiveMediaStatus.Missing, galleryItem.media.status)
            assertEquals(ClipboardArchiveDisplayStatus.Retry, galleryItem.displayStatus)
            assertFalse(galleryItem.isShareable)
            assertEquals(ClipboardArchiveDownloadRowStatus.Failed, downloadItem.status)
            assertEquals(R.string.clipboard_history_archive_failure_file_missing, downloadItem.failureSummaryLabelRes)
            assertTrue(downloadItem.canRetry)
        } finally {
            clipboardDir.deleteRecursively()
        }
    }

    @Test
    fun savedMediaMissingOnDiskUsesSameRetrySourceInDownloadsAndRetryableMedia() {
        val archive = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/missing.jpg",
                    sourceIndex = 0,
                    fileName = "missing.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                )
            )
        )
        val existingArchiveFileNames = emptySet<String>()
        val currentArchive = archive.withMissingArchiveFilesMarked(existingArchiveFileNames)

        val item = archiveDownloadItems(
            archives = listOf(archive),
            progressByArchiveKey = emptyMap(),
            loadingArchiveKeys = emptySet(),
            existingArchiveFileNames = existingArchiveFileNames
        ).single()

        assertEquals(currentArchive.retryableMedia().single().sourceUrl, item.sourceUrl)
        assertTrue(item.canRetry)
    }

    @Test
    fun savedMediaPresentOnDiskStaysOutOfDownloads() {
        val clipboardDir = createTempDirectory().toFile()
        try {
            File(clipboardDir, "complete.jpg").writeText("image")
            val archive = sampleArchive(
                media = listOf(
                    ClipboardArchiveMedia(
                        sourceUrl = "https://img.example/complete.jpg",
                        sourceIndex = 0,
                        fileName = "complete.jpg",
                        status = ClipboardArchiveMediaStatus.Saved
                    )
                )
            )

            val items = archiveDownloadItems(
                archives = listOf(archive),
                progressByArchiveKey = emptyMap(),
                loadingArchiveKeys = emptySet(),
                clipboardDir = clipboardDir
            )

            assertEquals(emptyList<ClipboardArchiveDownloadListItem>(), items)
        } finally {
            clipboardDir.deleteRecursively()
        }
    }

    @Test
    fun retryableQueuedArchiveSourceUrlsKeepsOnlyReconciledRetryableMedia() {
        val archive = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/missing.jpg",
                    sourceIndex = 0,
                    fileName = "missing.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                ),
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/complete.jpg",
                    sourceIndex = 1,
                    fileName = "complete.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                ),
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/failed.jpg",
                    sourceIndex = 2,
                    status = ClipboardArchiveMediaStatus.Failed
                )
            )
        ).withMissingArchiveFilesMarked(existingFileNames = setOf("complete.jpg"))

        val retryable = retryableQueuedArchiveSourceUrls(
            archive = archive,
            queuedSourceUrls = setOf(
                "https://img.example/missing.jpg",
                "https://img.example/complete.jpg",
                "https://img.example/failed.jpg",
                "https://img.example/stale.jpg"
            )
        )

        assertEquals(
            setOf(
                "https://img.example/missing.jpg",
                "https://img.example/failed.jpg"
            ),
            retryable
        )
    }

    @Test
    fun providerArchiveDownloadResumeKeysUsesReconciledMissingMedia() {
        val complete = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/complete.jpg",
                    sourceIndex = 0,
                    fileName = "complete.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                )
            )
        ).copy(key = "pixiv:complete")
        val missing = complete.copy(
            key = "pixiv:missing",
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/missing.jpg",
                    sourceIndex = 0,
                    fileName = "missing.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                )
            )
        )
        val blocked = missing.copy(key = "pixiv:blocked")

        val keys = providerArchiveDownloadResumeKeys(
            archives = listOf(complete, missing, blocked),
            existingArchiveFileNames = setOf("complete.jpg"),
            isRetryBlocked = { it.key == blocked.key }
        )

        assertEquals(listOf(missing.key), keys)
    }

    @Test
    fun archiveDownloadItems_includesTooLargeWithoutRawFailureDetails() {
        val archive = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/large.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.SkippedTooLarge,
                    failureDetail = "Raw size detail that should stay out of the row"
                )
            )
        )

        val item = archiveDownloadItems(
            archives = listOf(archive),
            progressByArchiveKey = emptyMap(),
            loadingArchiveKeys = emptySet()
        ).single()

        assertEquals(R.string.clipboard_history_archive_failure_too_large, item.failureSummaryLabelRes)
        assertTrue(item.canRetry)
    }

    @Test
    fun archiveDownloadItems_disablesRetryDuringProviderCooldown() {
        val archive = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/failed.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Failed,
                    failureDetail = "HTTP 429 Too Many Requests"
                )
            )
        )
        val retryAfter = 123_456L

        val item = archiveDownloadItems(
            archives = listOf(archive),
            progressByArchiveKey = emptyMap(),
            loadingArchiveKeys = emptySet(),
            cooldownsByProvider = mapOf(
                ClipboardPreviewProvider.PIXIV to ClipboardPreviewProviderCooldown(
                    provider = ClipboardPreviewProvider.PIXIV,
                    retryAfterEpochMs = retryAfter,
                    detail = "rate limited"
                )
            )
        ).single()

        assertEquals(R.string.clipboard_history_archive_failure_rate_limited, item.failureSummaryLabelRes)
        assertEquals(retryAfter, item.retryAvailableAtEpochMs)
        assertFalse(item.canRetry)
    }

    @Test
    fun archiveDownloadActionCount_matchesFullRowsForRetryableStates() {
        val complete = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/complete.jpg",
                    sourceIndex = 0,
                    fileName = "complete.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                )
            )
        ).copy(key = "pixiv:complete")
        val savedMissing = complete.copy(
            key = "pixiv:missing",
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/missing.jpg",
                    sourceIndex = 0,
                    fileName = "missing.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                )
            )
        )
        val failed = complete.copy(
            key = "pixiv:failed",
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/failed.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Failed
                )
            )
        )
        val tooLarge = complete.copy(
            key = "pixiv:large",
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/large.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.SkippedTooLarge
                )
            )
        )
        val cooldownBlocked = failed.copy(key = "pixiv:cooldown")
        val active = complete.copy(
            key = "pixiv:active",
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/active.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Pending
                )
            )
        )
        val archives = listOf(complete, savedMissing, failed, tooLarge, cooldownBlocked, active)
        val existingArchiveFileNames = setOf("complete.jpg")
        val progress = ClipboardArchiveDownloadProgress(
            archiveKey = active.key,
            sourceUrl = "https://img.example/active.jpg",
            sourceIndex = 0,
            completedBytes = 20L,
            totalBytes = 100L,
            savedCount = 0,
            expectedCount = 1
        )

        val rows = archiveDownloadItems(
            archives = archives,
            progressByArchiveKey = mapOf(active.key to progress),
            loadingArchiveKeys = setOf(active.key),
            cooldownsByProvider = mapOf(
                ClipboardPreviewProvider.PIXIV to ClipboardPreviewProviderCooldown(
                    provider = ClipboardPreviewProvider.PIXIV,
                    retryAfterEpochMs = 123_456L,
                    detail = "rate limited"
                )
            ),
            existingArchiveFileNames = existingArchiveFileNames
        )

        assertEquals(rows.size, archiveDownloadActionCount(archives, existingArchiveFileNames))
    }

    @Test
    fun archiveMetadataDetailsText_includesCoreArchiveAndSavedMediaFields() {
        val archive = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/complete.jpg",
                    sourceIndex = 0,
                    mimeType = "image/jpeg",
                    fileName = "complete.jpg",
                    status = ClipboardArchiveMediaStatus.Saved,
                    lastAttemptAtEpochMs = 42L
                )
            )
        ).copy(
            key = "pixiv:complete",
            createdAtEpochMs = 10L,
            updatedAtEpochMs = 20L,
            metadata = sampleMetadata().copy(title = "Archive title")
        )

        val details = archive.archiveMetadataDetailsText()

        assertTrue(details.contains("Provider: Pixiv"))
        assertTrue(details.contains("Archive key: pixiv:complete"))
        assertTrue(details.contains("Archive status: Complete"))
        assertTrue(details.contains("Source URL: https://www.phixiv.net/en/artworks/123"))
        assertTrue(details.contains("Title: Archive title"))
        assertTrue(details.contains("Saved media: 1/1"))
        assertTrue(details.contains("Archive created: 1970"))
        assertTrue(details.contains("Archive updated: 1970"))
        assertFalse(details.contains("Archive created: 10"))
        assertFalse(details.contains("Archive updated: 20"))
        assertTrue(details.contains("Media 1: Saved"))
        assertTrue(details.contains("MIME type: image/jpeg"))
        assertTrue(details.contains("File name: complete.jpg"))
        assertTrue(details.contains("Last attempted: 1970"))
    }

    @Test
    fun archiveMetadataDetailsText_rendersTagsStatsAndFlagsOnlyWhenPresent() {
        val plain = sampleArchive(media = emptyList())
        val rich = plain.copy(
            metadata = sampleMetadata().copy(
                tags = listOf("illustration", "bookmark"),
                stats = ClipboardPreviewStats(
                    likeCount = 12L,
                    bookmarkCount = 4L,
                    viewCount = 99L
                ),
                flags = ClipboardPreviewFlags(
                    aiGenerated = true,
                    animated = true
                )
            )
        )

        val plainDetails = plain.archiveMetadataDetailsText()
        val richDetails = rich.archiveMetadataDetailsText()

        assertFalse(plainDetails.contains("Tags:"))
        assertFalse(plainDetails.contains("Stats:"))
        assertFalse(plainDetails.contains("Flags:"))
        assertTrue(richDetails.contains("Tags: illustration, bookmark"))
        assertTrue(richDetails.contains("Stats: likes=12, bookmarks=4, views=99"))
        assertTrue(richDetails.contains("Flags: aiGenerated, animated"))
    }

    @Test
    fun archiveMetadataDetailsText_includesPendingFailedAndMissingMediaRows() {
        val archive = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/pending.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Pending
                ),
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/failed.jpg",
                    sourceIndex = 1,
                    status = ClipboardArchiveMediaStatus.Failed,
                    failureDetail = "HTTP 429 Too Many Requests"
                ),
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/missing.jpg",
                    sourceIndex = 2,
                    fileName = "missing.jpg",
                    status = ClipboardArchiveMediaStatus.Missing
                )
            )
        )

        val details = archive.archiveMetadataDetailsText()

        assertTrue(details.contains("Media 1: Pending"))
        assertTrue(details.contains("Media 2: Failed"))
        assertTrue(details.contains("Failure: Rate limited"))
        assertTrue(details.contains("Media 3: Missing"))
        assertTrue(details.contains("File name: missing.jpg"))
        assertTrue(details.contains("Failure: File missing"))
    }

    @Test
    fun failureDetailsText_usesReadableAttemptTimeAndKeepsRawDetail() {
        val media = ClipboardArchiveMedia(
            sourceUrl = "https://img.example/failed.jpg",
            sourceIndex = 1,
            mimeType = "image/jpeg",
            fileName = "failed.jpg",
            status = ClipboardArchiveMediaStatus.Failed,
            lastAttemptAtEpochMs = 42L,
            failureDetail = "HTTP 500 server exploded"
        )

        val details = media.failureDetailsText()

        assertTrue(details.contains("Summary: Download failed"))
        assertTrue(details.contains("Source URL: https://img.example/failed.jpg"))
        assertTrue(details.contains("Source index: 2"))
        assertTrue(details.contains("Last attempted: 1970"))
        assertFalse(details.contains("Last attempted: 42"))
        assertTrue(details.contains("Raw detail"))
        assertTrue(details.contains("HTTP 500 server exploded"))
    }

    @Test
    fun clipboardPreviewShareTarget_usesCurrentPreviewPageMimeType() {
        val dir = createTempDirectory().toFile()
        try {
            val first = File(dir, "first.jpg").apply { writeText("first") }
            val second = File(dir, "second.mp4").apply { writeText("second") }
            val entry = ClipboardEntry(
                timestamp = 1L,
                pinned = false,
                text = "https://x.com/futo/status/123",
                uri = null,
                mimeTypes = listOf("text/plain"),
                previewMediaFiles = listOf(
                    ClipboardPreviewMedia(fileName = first.name, mimeType = "image/jpeg"),
                    ClipboardPreviewMedia(fileName = second.name, mimeType = "video/mp4")
                )
            )

            val target = clipboardPreviewShareTarget(
                entry = entry,
                previewState = ClipboardPreviewState(
                    linkPreviewsEnabled = true,
                    embedDisplayMode = ClipboardEmbedDisplayMode.ShowEmbed
                ),
                mediaFiles = listOf(first, second),
                page = 1
            )

            assertEquals(second, target?.file)
            assertEquals("video/mp4", target?.mimeType)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun clipboardPreviewShareTarget_fallsBackToBackingFileMimeType() {
        val dir = createTempDirectory().toFile()
        try {
            val file = File(dir, "clip.dat").apply { writeText("clip") }
            val entry = ClipboardEntry(
                timestamp = 1L,
                pinned = false,
                text = null,
                uri = null,
                mimeTypes = listOf("image/png"),
                backingFile = file.name
            )

            val target = clipboardPreviewShareTarget(
                entry = entry,
                previewState = ClipboardPreviewState(
                    linkPreviewsEnabled = true,
                    embedDisplayMode = ClipboardEmbedDisplayMode.ShowEmbed
                ),
                mediaFiles = listOf(file),
                page = 0
            )

            assertEquals(file, target?.file)
            assertEquals("image/png", target?.mimeType)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun clipboardPreviewShareTarget_returnsNullForMissingPageOrFile() {
        val dir = createTempDirectory().toFile()
        try {
            val file = File(dir, "first.jpg").apply { writeText("first") }
            val missing = File(dir, "missing.jpg")
            val entry = ClipboardEntry(
                timestamp = 1L,
                pinned = false,
                text = "https://x.com/futo/status/123",
                uri = null,
                mimeTypes = listOf("text/plain"),
                previewMediaFiles = listOf(
                    ClipboardPreviewMedia(fileName = file.name, mimeType = "image/jpeg"),
                    ClipboardPreviewMedia(fileName = missing.name, mimeType = "image/jpeg")
                )
            )
            val previewState = ClipboardPreviewState(
                linkPreviewsEnabled = true,
                embedDisplayMode = ClipboardEmbedDisplayMode.ShowEmbed
            )

            assertEquals(
                null,
                clipboardPreviewShareTarget(
                    entry = entry,
                    previewState = previewState,
                    mediaFiles = listOf(file, missing),
                    page = 1
                )
            )
            assertEquals(
                null,
                clipboardPreviewShareTarget(
                    entry = entry,
                    previewState = previewState,
                    mediaFiles = listOf(file),
                    page = 2
                )
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun clipboardBitmapCacheKey_changesWhenFileMetadataChanges() {
        val archiveDir = createTempDirectory().toFile()
        try {
            val file = File(archiveDir, "preview.jpg")
            file.writeText("old")
            file.setLastModified(1_000L)
            val oldKey = clipboardBitmapCacheKey(file, preferThumbnail = true)

            file.writeText("new content")
            file.setLastModified(2_000L)
            val newKey = clipboardBitmapCacheKey(file, preferThumbnail = true)

            assertNotEquals(oldKey, newKey)
        } finally {
            archiveDir.deleteRecursively()
        }
    }

    @Test
    fun zoomedPreviewOffset_clampsToVisibleImageBounds() {
        val offset = clampClipboardHistoryPreviewOffset(
            offset = Offset(500f, -500f),
            zoom = 2f,
            baseImageWidthPx = 300f,
            baseImageHeightPx = 200f,
            containerWidthPx = 200f,
            containerHeightPx = 100f
        )

        assertEquals(200f, offset.x)
        assertEquals(-150f, offset.y)
    }

    @Test
    fun zoomedPreviewOffset_resetsWhenImageDoesNotOverflowAxis() {
        val offset = clampClipboardHistoryPreviewOffset(
            offset = Offset(40f, 40f),
            zoom = 1f,
            baseImageWidthPx = 120f,
            baseImageHeightPx = 80f,
            containerWidthPx = 200f,
            containerHeightPx = 100f
        )

        assertEquals(Offset.Zero, offset)
    }

    @Test
    fun zoomedPreviewEdgeSwipe_accumulatesOnlyAtHorizontalEdges() {
        val partial = clipboardHistoryPreviewEdgeSwipeProgress(
            offsetX = -100f,
            panX = -20f,
            maxOffsetX = 100f,
            accumulatedPx = 0f,
            thresholdPx = 48f
        )
        val complete = clipboardHistoryPreviewEdgeSwipeProgress(
            offsetX = -100f,
            panX = -30f,
            maxOffsetX = 100f,
            accumulatedPx = partial.accumulatedPx,
            thresholdPx = 48f
        )
        val notAtEdge = clipboardHistoryPreviewEdgeSwipeProgress(
            offsetX = -60f,
            panX = -80f,
            maxOffsetX = 100f,
            accumulatedPx = 20f,
            thresholdPx = 48f
        )

        assertEquals(null, partial.direction)
        assertEquals(20f, partial.accumulatedPx)
        assertEquals(ClipboardHistoryPreviewEdgeSwipe.Next, complete.direction)
        assertEquals(0f, complete.accumulatedPx)
        assertEquals(null, notAtEdge.direction)
        assertEquals(0f, notAtEdge.accumulatedPx)
    }

    @Test
    fun zoomedPreviewEdgeSwipe_ignoresImagesWithoutHorizontalOverflow() {
        val progress = clipboardHistoryPreviewEdgeSwipeProgress(
            offsetX = 0f,
            panX = 80f,
            maxOffsetX = 0f,
            accumulatedPx = 20f,
            thresholdPx = 48f
        )

        assertEquals(null, progress.direction)
        assertEquals(0f, progress.accumulatedPx)
    }

    @Test
    fun zoomedPreviewState_usesSmallDeadZoneAboveOneToAvoidPagerFlicker() {
        assertFalse(isClipboardHistoryPreviewZoomed(1f))
        assertFalse(isClipboardHistoryPreviewZoomed(1.01f))
        assertTrue(isClipboardHistoryPreviewZoomed(1.02f))
    }

    private fun sampleMetadata() = ClipboardPreviewMetadata(
        provider = ClipboardPreviewProvider.PIXIV,
        sourceUrl = "https://www.phixiv.net/en/artworks/123",
        sourceId = "123",
        title = "Original title",
        bodyText = "Original body",
        authorName = "Original artist",
        authorHandle = "artist_handle",
        authorId = "artist-123",
        createdAt = "2026-01-02T03:04:05Z",
        imageCount = 1,
        selectedImageIndex = 0
    )

    private fun sampleArchive(
        media: List<ClipboardArchiveMedia>
    ) = ClipboardLinkArchive(
        key = "pixiv:123",
        provider = ClipboardPreviewProvider.PIXIV,
        sourceUrl = "https://www.phixiv.net/en/artworks/123",
        sourceId = "123",
        metadata = sampleMetadata(),
        media = media,
        createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L
    )

    private fun sampleTwitterEntry(id: String, timestamp: Long) = ClipboardEntry(
        timestamp = timestamp,
        pinned = false,
        text = "https://x.com/example/status/$id",
        uri = null,
        mimeTypes = listOf("text/plain")
    )

    private fun sampleTwitterMetadata(id: String) = ClipboardPreviewMetadata(
        provider = ClipboardPreviewProvider.TWITTER,
        sourceUrl = "https://x.com/example/status/$id",
        sourceId = id,
        authorHandle = "example"
    )

    private fun sampleTwitterArchive(id: String) = ClipboardLinkArchive(
        key = "twitter:$id",
        provider = ClipboardPreviewProvider.TWITTER,
        sourceUrl = "https://x.com/example/status/$id",
        sourceId = id,
        metadata = sampleTwitterMetadata(id),
        media = listOf(savedArchiveMedia()),
        createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L
    )

    private fun savedArchiveMedia() = ClipboardArchiveMedia(
        sourceUrl = "https://img.example/saved.jpg",
        sourceIndex = 0,
        fileName = "saved.jpg",
        status = ClipboardArchiveMediaStatus.Saved
    )

    private fun failedArchiveMedia() = ClipboardArchiveMedia(
        sourceUrl = "https://img.example/failed.jpg",
        sourceIndex = 1,
        status = ClipboardArchiveMediaStatus.Failed
    )

    private fun colorPixel(rgb: Int): Int = 0xff000000.toInt() or rgb

    private fun sampleDownloadItem(provider: ClipboardPreviewProvider) = ClipboardArchiveDownloadListItem(
        archiveKey = "archive:${provider.name}",
        sourceUrl = "https://img.example/${provider.name}.jpg",
        sourceIndex = 0,
        mediaCount = 1,
        position = 1,
        provider = provider,
        providerLabel = provider.name,
        title = provider.name,
        subtitle = null,
        status = ClipboardArchiveDownloadRowStatus.Failed,
        failureSummaryLabelRes = null,
        progress = null,
        lastAttemptAtEpochMs = null,
        retryAvailableAtEpochMs = null,
        canStop = false,
        canRetry = true
    )
}
