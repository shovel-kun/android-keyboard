package org.futo.inputmethod.latin.uix.actions.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ClipboardArchiveReducerTest {
    @Test
    fun extractedTextRoundTripsAndRejectsReplacedOrDeletedMedia() {
        val media = savedMedia().copy(lastAttemptAtEpochMs = 10L)
        val archive = sampleArchive(listOf(media))
        val result = ClipboardOcrResult(media.ocrInput()!!, "model1", 20L, 400, 600,
            listOf(ClipboardOcrRegion("Hello 世界", 0.95f, listOf(ClipboardOcrPoint(10f, 20f)))))
        val event = ClipboardArchiveEvent.MediaTextExtracted(0, result)
        val updated = reduceArchive(archive, event)!!
        assertEquals(result, decodeClipboardArchive(encodeClipboardArchive(updated)).media.single().ocr)
        assertEquals(archive.updatedAtEpochMs, updated.updatedAtEpochMs)
        assertEquals(null, decodeClipboardArchive(encodeClipboardArchive(archive)).media.single().ocr)

        val replaced = reduceArchive(updated, ClipboardArchiveEvent.MediaDownloadSaved(
            media.sourceUrl, media.fileName!!, media.mimeType, 30L))!!
        assertEquals(null, replaced.media.single().ocr)
        assertEquals(replaced, reduceArchive(replaced, event))
        val deleted = archive.copy(deletedMediaKeys = setOf(media.archiveMediaKey()))
        assertEquals(deleted, reduceArchive(deleted, event))
        val empty = result.copy(regions = emptyList())
        assertEquals(empty, reduceArchive(archive, event.copy(result = empty))!!.media.single().ocr)
    }

    @Test
    fun importedOcrOnlyMergesForTheSameSavedImage() {
        val media = savedMedia().copy(lastAttemptAtEpochMs = 10L)
        val archive = sampleArchive(listOf(media))
        val result = ClipboardOcrResult(media.ocrInput()!!, "model1", 20L)
        val incoming = archive.copy(media = listOf(media.copy(ocr = result)))
        val merged = reduceArchive(archive, ClipboardArchiveEvent.ImportedArchive(incoming))!!
        assertEquals(result, merged.media.single().ocr)
        val otherFile = archive.copy(media = listOf(media.copy(fileName = "other.jpg")))
        assertEquals(null, reduceArchive(otherFile, ClipboardArchiveEvent.ImportedArchive(incoming))!!.media.single().ocr)
    }

    @Test
    fun mediaTaggedStoresTagsWithoutChangingArchiveStatusOrTimestamps() {
        val archive = sampleArchive(media = listOf(savedMedia())).copy(
            createdAtEpochMs = 10L,
            updatedAtEpochMs = 20L
        )
        val result = ClipboardImageTaggingResult(
            modelRevision = ClipboardImageTagModelRevision,
            attemptedAtEpochMs = 30L,
            tags = listOf(
                ClipboardImageTag("blue_hair", 0.9f, ClipboardImageTagCategory.General)
            )
        )

        val updated = reduceArchive(
            archive,
            ClipboardArchiveEvent.MediaTagged(sourceIndex = 0, result = result)
        )!!

        assertEquals(ClipboardLinkArchiveStatus.Complete, updated.status)
        assertEquals(10L, updated.createdAtEpochMs)
        assertEquals(20L, updated.updatedAtEpochMs)
        assertEquals(result, updated.media.single().imageTagging)
        assertEquals(updated, decodeClipboardArchive(encodeClipboardArchive(updated)))
    }

    @Test
    fun mediaDownloadSavedClearsTagsForReplacedFile() {
        val priorTags = ClipboardImageTaggingResult(
            modelRevision = ClipboardImageTagModelRevision,
            attemptedAtEpochMs = 10L,
            tags = listOf(ClipboardImageTag("cat", 0.8f, ClipboardImageTagCategory.General))
        )
        val archive = sampleArchive(media = listOf(savedMedia().copy(imageTagging = priorTags)))

        val updated = reduceArchive(
            archive,
            ClipboardArchiveEvent.MediaDownloadSaved(
                sourceUrl = archive.media.single().sourceUrl,
                fileName = "replacement.jpg",
                mimeType = "image/jpeg",
                now = 30L
            )
        )!!

        assertEquals(null, updated.media.single().imageTagging)
    }

    @Test
    fun manifestSeen_createsPendingArchiveForNewMedia() {
        val archive = reduceArchive(
            archive = null,
            event = ClipboardArchiveEvent.ManifestSeen(sampleManifest(), now = 10L)
        )!!

        assertEquals("pixiv:123", archive.key)
        assertEquals(ClipboardLinkArchiveStatus.Pending, archive.status)
        assertEquals(listOf(ClipboardArchiveMediaStatus.Pending), archive.media.map { it.status })
    }

    @Test
    fun mediaDownloadSaved_movesPendingToSaved() {
        val archive = sampleArchive(
            media = listOf(ClipboardArchiveMedia("https://img.example/one.jpg", 0))
        )

        val updated = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.MediaDownloadSaved(
                sourceUrl = "https://img.example/one.jpg",
                fileName = "one.jpg",
                mimeType = "image/jpeg",
                now = 20L
            )
        )!!

        assertEquals(ClipboardLinkArchiveStatus.Complete, updated.status)
        assertEquals(ClipboardArchiveMediaStatus.Saved, updated.media.single().status)
        assertEquals("one.jpg", updated.media.single().fileName)
    }

    @Test
    fun mediaDownloadFailure_doesNotDowngradeSavedMedia() {
        val archive = sampleArchive(
            media = listOf(savedMedia())
        )

        val failed = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.MediaDownloadFailed(
                sourceUrl = "https://img.example/one.jpg",
                now = 20L,
                failureDetail = "network failed"
            )
        )!!
        val skipped = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.MediaSkippedTooLarge(
                sourceUrl = "https://img.example/one.jpg",
                now = 30L,
                failureDetail = "too large"
            )
        )!!

        assertEquals(ClipboardArchiveMediaStatus.Saved, failed.media.single().status)
        assertEquals("one.jpg", failed.media.single().fileName)
        assertEquals(ClipboardArchiveMediaStatus.Saved, skipped.media.single().status)
        assertEquals("one.jpg", skipped.media.single().fileName)
    }

    @Test
    fun mediaDownloadFailure_updatesReconciledMissingMedia() {
        val archive = sampleArchive(
            media = listOf(savedMedia())
        )
        val missing = archive.withMissingArchiveFilesMarked(existingFileNames = emptySet(), now = 15L)

        val failed = reduceArchive(
            archive = missing,
            event = ClipboardArchiveEvent.MediaDownloadFailed(
                sourceUrl = "https://img.example/one.jpg",
                now = 20L,
                failureDetail = "network failed"
            )
        )!!

        assertEquals(ClipboardArchiveMediaStatus.Failed, failed.media.single().status)
        assertEquals("one.jpg", failed.media.single().fileName)
        assertEquals(20L, failed.media.single().lastAttemptAtEpochMs)
        assertEquals("network failed", failed.media.single().failureDetail)
    }

    @Test
    fun diskReconcileMarksSavedMediaMissingWhenFileIsGone() {
        val archive = sampleArchive(
            media = listOf(savedMedia(fileName = "missing.jpg"))
        )

        val updated = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.DiskReconciled(
                existingFileNames = emptySet(),
                now = 20L
            )
        )!!

        assertEquals(ClipboardArchiveMediaStatus.Missing, updated.media.single().status)
        assertEquals("missing.jpg", updated.media.single().fileName)
        assertEquals(20L, updated.media.single().lastAttemptAtEpochMs)
        assertEquals("Saved archive file is missing from disk: missing.jpg", updated.media.single().failureDetail)
    }

    @Test
    fun manifestSeenPreservesReconciledMissingMediaBySourceIndex() {
        val archive = sampleArchive(
            media = listOf(savedMedia(sourceUrl = "https://img.example/old.jpg", fileName = "missing.jpg"))
        ).withMissingArchiveFilesMarked(existingFileNames = emptySet(), now = 15L)

        val updated = mergeArchiveWithManifest(
            archive = archive,
            manifest = sampleManifest(url = "https://img.example/new.jpg"),
            now = 20L
        )

        assertEquals("https://img.example/new.jpg", updated.media.single().sourceUrl)
        assertEquals(ClipboardArchiveMediaStatus.Missing, updated.media.single().status)
        assertEquals("missing.jpg", updated.media.single().fileName)
    }

    @Test
    fun mediaFailures_storeDetailsAndSuccessClearsThem() {
        val archive = sampleArchive(
            media = listOf(ClipboardArchiveMedia("https://img.example/one.jpg", 0))
        )

        val failed = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.MediaDownloadFailed(
                sourceUrl = "https://img.example/one.jpg",
                now = 20L,
                failureDetail = "java.io.IOException: timeout"
            )
        )!!
        val saved = reduceArchive(
            archive = failed,
            event = ClipboardArchiveEvent.MediaDownloadSaved(
                sourceUrl = "https://img.example/one.jpg",
                fileName = "one.jpg",
                mimeType = "image/jpeg",
                now = 30L
            )
        )!!

        assertEquals("java.io.IOException: timeout", failed.media.single().failureDetail)
        assertEquals(null, saved.media.single().failureDetail)
    }

    @Test
    fun skippedTooLarge_isRetryableAndKeepsFailureDetails() {
        val archive = sampleArchive(
            media = listOf(ClipboardArchiveMedia("https://img.example/large.jpg", 0))
        )

        val skipped = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.MediaSkippedTooLarge(
                sourceUrl = "https://img.example/large.jpg",
                now = 20L,
                failureDetail = "Preview media exceeded 50000000 bytes"
            )
        )!!

        assertEquals(ClipboardArchiveMediaStatus.SkippedTooLarge, skipped.media.single().status)
        assertEquals("Preview media exceeded 50000000 bytes", skipped.media.single().failureDetail)
        assertEquals(listOf("https://img.example/large.jpg"), skipped.retryableMedia().map { it.sourceUrl })
        assertEquals(emptyList<String>(), skipped.autoDownloadableMedia().map { it.sourceUrl })
    }

    @Test
    fun missingProviderMedia_isAutoDownloadableButSourcePageMissingIsManualOnly() {
        val archive = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/missing.jpg",
                    sourceIndex = 0,
                    fileName = "missing.jpg",
                    status = ClipboardArchiveMediaStatus.Missing
                ),
                ClipboardArchiveMedia(
                    sourceUrl = "https://www.phixiv.net/en/artworks/123",
                    sourceIndex = 1,
                    fileName = "placeholder.jpg",
                    status = ClipboardArchiveMediaStatus.Missing
                )
            )
        )

        assertEquals(
            listOf("https://img.example/missing.jpg"),
            archive.autoDownloadableMedia().map { it.sourceUrl }
        )
    }

    @Test
    fun completeArchive_ignoresLaterManifestSnapshotChanges() {
        val archive = sampleArchive(
            media = listOf(savedMedia(sourceUrl = "https://img.example/old.jpg"))
        ).copy(
            metadata = ClipboardPreviewMetadata(
                provider = ClipboardPreviewProvider.PIXIV,
                sourceUrl = "https://www.phixiv.net/en/artworks/123",
                sourceId = "123",
                title = "Archived title",
                bodyText = "Archived body",
                authorName = "Archived artist",
                stats = ClipboardPreviewStats(likeCount = 10L)
            ),
            referencedArchiveKeys = listOf("twitter:456")
        )

        val updated = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.ManifestSeen(
                manifest = sampleManifest(
                    mediaItems = listOf(
                        ClipboardLinkPreviewMedia("https://img.example/replaced.jpg", 0, "image/jpeg"),
                        ClipboardLinkPreviewMedia("https://img.example/injected.jpg", 1, "image/jpeg")
                    ),
                    metadata = ClipboardPreviewMetadata(
                        provider = ClipboardPreviewProvider.PIXIV,
                        sourceUrl = "https://www.phixiv.net/en/artworks/123",
                        sourceId = "123",
                        title = "Account vanished",
                        bodyText = "Unknown deletion response",
                        authorName = "Unavailable user",
                        stats = ClipboardPreviewStats(likeCount = 0L)
                    ),
                    referencedManifests = listOf(
                        sampleManifest(
                            metadata = ClipboardPreviewMetadata(
                                provider = ClipboardPreviewProvider.TWITTER,
                                sourceUrl = "https://x.com/injected/status/789",
                                sourceId = "789"
                            )
                        )
                    )
                ),
                now = 20L
            )
        )!!

        assertEquals(archive, updated)
    }

    @Test
    fun incompleteArchive_addsNewPendingMediaWithoutRewritingSnapshot() {
        val archive = sampleArchive(
            media = listOf(
                savedMedia(),
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/failed.jpg",
                    sourceIndex = 2,
                    status = ClipboardArchiveMediaStatus.Failed,
                    failureDetail = "timeout"
                )
            )
        ).copy(
            metadata = ClipboardPreviewMetadata(
                provider = ClipboardPreviewProvider.PIXIV,
                sourceUrl = "https://www.phixiv.net/en/artworks/123",
                sourceId = "123",
                title = "Archived title",
                authorName = "Archived artist"
            )
        )

        val updated = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.ManifestSeen(
                manifest = sampleManifest(
                    mediaItems = listOf(
                        ClipboardLinkPreviewMedia("https://img.example/one-refreshed.jpg", 0, "image/jpeg"),
                        ClipboardLinkPreviewMedia("https://img.example/two.jpg", 1, "image/jpeg")
                    ),
                    metadata = ClipboardPreviewMetadata(
                        provider = ClipboardPreviewProvider.PIXIV,
                        sourceUrl = "https://www.phixiv.net/en/artworks/123",
                        sourceId = "123",
                        title = "Account vanished",
                        authorName = "Unavailable user"
                    )
                ),
                now = 20L
            )
        )!!

        assertEquals("Archived title", updated.metadata?.title)
        assertEquals("Archived artist", updated.metadata?.authorName)
        assertEquals(listOf(0, 1, 2), updated.media.map { it.sourceIndex })
        assertEquals(
            listOf(
                ClipboardArchiveMediaStatus.Saved,
                ClipboardArchiveMediaStatus.Pending,
                ClipboardArchiveMediaStatus.Failed
            ),
            updated.media.map { it.status }
        )
        assertEquals("https://img.example/one.jpg", updated.media.first().sourceUrl)
        assertEquals(listOf("one.jpg"), updated.savedPreviewMedia().map { it.fileName })
    }

    @Test
    fun diskReconcile_movesBetweenSavedAndMissingWhenFileStateChanges() {
        val archive = sampleArchive(
            media = listOf(savedMedia())
        )

        val refreshed = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.ManifestSeen(sampleManifest(url = "https://img.example/refreshed.jpg"), 20L)
        )!!
        val reconciledPresent = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.DiskReconciled(existingFileNames = setOf("one.jpg"), now = 30L)
        )!!
        val reconciledMissing = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.DiskReconciled(existingFileNames = emptySet(), now = 40L)
        )!!

        assertEquals(ClipboardArchiveMediaStatus.Saved, refreshed.media.single().status)
        assertEquals(ClipboardArchiveMediaStatus.Saved, reconciledPresent.media.single().status)
        assertEquals(ClipboardArchiveMediaStatus.Missing, reconciledMissing.media.single().status)

        val restored = reduceArchive(
            archive = reconciledMissing,
            event = ClipboardArchiveEvent.DiskReconciled(existingFileNames = setOf("one.jpg"), now = 50L)
        )!!

        assertEquals(ClipboardArchiveMediaStatus.Saved, restored.media.single().status)
        assertEquals("one.jpg", restored.media.single().fileName)
        assertEquals(50L, restored.media.single().lastAttemptAtEpochMs)
        assertEquals(null, restored.media.single().failureDetail)
    }

    @Test
    fun unavailableManifest_doesNotDowngradeSavedArchive() {
        val archive = sampleArchive(
            media = listOf(savedMedia())
        ).copy(
            metadata = ClipboardPreviewMetadata(
                provider = ClipboardPreviewProvider.PIXIV,
                sourceUrl = "https://www.phixiv.net/en/artworks/123",
                sourceId = "123",
                title = "Original title",
                bodyText = "Original archived body",
                authorName = "Original artist"
            )
        )

        val updated = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.ManifestSeen(
                manifest = ClipboardLinkPreviewManifest(
                    snippet = "This post is from a suspended account.",
                    mediaItems = emptyList(),
                    metadata = ClipboardPreviewMetadata(
                        provider = ClipboardPreviewProvider.PIXIV,
                        sourceUrl = "https://www.phixiv.net/en/artworks/123",
                        sourceId = "123",
                        title = "This post is from a suspended account.",
                        bodyText = "This post is from a suspended account.",
                        authorName = "Not found"
                    )
                ),
                now = 50L
            )
        )!!

        assertEquals(listOf(ClipboardArchiveMediaStatus.Saved), updated.media.map { it.status })
        assertEquals(listOf("one.jpg"), updated.savedPreviewMedia().map { it.fileName })
        assertEquals("Original title", updated.metadata?.title)
        assertEquals("Original archived body", updated.metadata?.bodyText)
        assertEquals("Original artist", updated.metadata?.authorName)
        assertEquals(true, updated.providerManifestAvailable)
    }

    @Test
    fun unavailableManifest_doesNotCreateNewArchive() {
        val archive = reduceArchive(
            archive = null,
            event = ClipboardArchiveEvent.ManifestSeen(
                manifest = ClipboardLinkPreviewManifest(
                    snippet = "This post is unavailable.",
                    mediaItems = emptyList(),
                    metadata = ClipboardPreviewMetadata(
                        provider = ClipboardPreviewProvider.TWITTER,
                        sourceUrl = "https://x.com/futo/status/123",
                        sourceId = "123",
                        bodyText = "This post is unavailable."
                    )
                ),
                now = 50L
            )
        )

        assertEquals(null, archive)
    }

    @Test
    fun reducerNormalizesDuplicateSourceIndexes() {
        val archive = sampleArchive(
            media = listOf(
                savedMedia(fileName = "one.jpg"),
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/duplicate.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Pending
                )
            )
        )

        val updated = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.DiskReconciled(existingFileNames = setOf("one.jpg"), now = 20L)
        )!!

        assertEquals(1, updated.media.size)
        assertEquals(0, updated.media.single().sourceIndex)
        assertEquals(ClipboardArchiveMediaStatus.Saved, updated.media.single().status)
        assertEquals("one.jpg", updated.media.single().fileName)
    }

    @Test
    fun fallbackArchiveFillsMissingSourceIndexesWithoutDuplicates() {
        val entry = ClipboardEntry(
            timestamp = 1L,
            pinned = false,
            text = "https://www.pixiv.net/artworks/123",
            uri = null,
            mimeTypes = listOf("text/plain"),
            previewMediaFiles = listOf(
                ClipboardPreviewMedia(
                    fileName = "second.jpg",
                    sourceIndex = 1,
                    mimeType = "image/jpeg"
                )
            )
        )
        val archive = newFallbackArchiveFromEntry(
            entry = entry,
            metadata = ClipboardPreviewMetadata(
                provider = ClipboardPreviewProvider.PIXIV,
                sourceUrl = "https://www.phixiv.net/en/artworks/123",
                sourceId = "123",
                imageCount = 2
            ),
            savedMedia = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/second.jpg",
                    sourceIndex = 1,
                    mimeType = "image/jpeg",
                    fileName = "second.jpg",
                    status = ClipboardArchiveMediaStatus.Saved
                )
            ),
            now = 10L
        )!!

        assertEquals(listOf(0, 1), archive.media.map { it.sourceIndex })
        assertEquals(
            listOf(ClipboardArchiveMediaStatus.Missing, ClipboardArchiveMediaStatus.Saved),
            archive.media.map { it.status }
        )
    }

    @Test
    fun fallbackArchiveWithoutSavedMediaCreatesRetryablePlaceholder() {
        val entry = ClipboardEntry(
            timestamp = 1L,
            pinned = false,
            text = "https://www.pixiv.net/artworks/123",
            uri = null,
            mimeTypes = listOf("text/plain")
        )
        val archive = newFallbackArchiveFromEntry(
            entry = entry,
            metadata = ClipboardPreviewMetadata(
                provider = ClipboardPreviewProvider.PIXIV,
                sourceUrl = "https://www.phixiv.net/en/artworks/123",
                sourceId = "123"
            ),
            savedMedia = emptyList(),
            now = 10L
        )!!

        assertEquals(false, archive.providerManifestAvailable)
        assertEquals(listOf(0), archive.media.map { it.sourceIndex })
        assertEquals(listOf(ClipboardArchiveMediaStatus.Missing), archive.media.map { it.status })
        assertEquals(listOf("https://www.phixiv.net/en/artworks/123"), archive.retryableMedia().map { it.sourceUrl })
    }

    @Test
    fun fallbackArchiveWithoutSavedTwitterMediaDoesNotCreateStatusUrlPlaceholder() {
        val entry = ClipboardEntry(
            timestamp = 1L,
            pinned = false,
            text = "https://x.com/maybeurwifie/status/2048952037258215905",
            uri = null,
            mimeTypes = listOf("text/plain")
        )
        val archive = newFallbackArchiveFromEntry(
            entry = entry,
            metadata = ClipboardPreviewMetadata(
                provider = ClipboardPreviewProvider.TWITTER,
                sourceUrl = "https://x.com/maybeurwifie/status/2048952037258215905",
                sourceId = "2048952037258215905"
            ),
            savedMedia = emptyList(),
            now = 10L
        )!!

        assertEquals(false, archive.providerManifestAvailable)
        assertEquals(emptyList<ClipboardArchiveMedia>(), archive.media)
        assertEquals(ClipboardLinkArchiveStatus.Failed, archive.status)
        assertEquals(emptyList<ClipboardArchiveMedia>(), archive.retryableMedia())
    }

    @Test
    fun savedTextOnlyTweetDoesNotOfferMediaRetryAfterReload() {
        val body = "The last ferry leaves at six."
        val manifest = checkNotNull(parseTwitterApiPreviewForTest(
            """{"tweet":{"id":"123","url":"https://x.com/example/status/123","text":"$body"}}"""
        ))
        val archive = decodeClipboardArchive(encodeClipboardArchive(checkNotNull(newArchiveFromManifest(manifest))))
        assertEquals(body, archive.textOnlyTweet())
        assertEquals(ClipboardArchiveDisplayStatus.Complete, archive.displayStatus())
        assertEquals(false, archive.canRefetchManifest())
        assertEquals(false, archive.hasRetryableMedia())
        assertEquals(0, archiveDownloadActionCount(listOf(archive)))

        val metadata = checkNotNull(archive.metadata)
        assertEquals(body, archive.copy(metadata = metadata.copy(imageCount = 0)).textOnlyTweet())
        val unresolved = archive.copy(metadata = metadata.copy(bodyText = null))
        assertEquals(null, unresolved.textOnlyTweet())
        assertEquals(true, unresolved.canRefetchManifest())
        val expectedPhoto = archive.copy(metadata = metadata.copy(imageCount = 1))
        assertEquals(null, expectedPhoto.textOnlyTweet())
        assertEquals(true, expectedPhoto.canRefetchManifest())
        val missing = archive.copy(media = listOf(savedMedia().copy(status = ClipboardArchiveMediaStatus.Missing)))
        assertEquals(null, missing.textOnlyTweet())
        assertEquals(true, missing.hasRetryableMedia())
    }

    @Test
    fun manifestSeenWithNoTwitterMediaMarksArchiveComplete() {
        val archive = reduceArchive(
            archive = null,
            event = ClipboardArchiveEvent.ManifestSeen(
                manifest = ClipboardLinkPreviewManifest(
                    snippet = "Fun fact:",
                    mediaItems = emptyList(),
                    metadata = ClipboardPreviewMetadata(
                        provider = ClipboardPreviewProvider.TWITTER,
                        sourceUrl = "https://x.com/maybeurwifie/status/2048952037258215905",
                        sourceId = "2048952037258215905"
                    )
                ),
                now = 10L
            )
        )!!

        assertEquals(true, archive.providerManifestAvailable)
        assertEquals(emptyList<ClipboardArchiveMedia>(), archive.media)
        assertEquals(ClipboardLinkArchiveStatus.Complete, archive.status)
        assertEquals("Fun fact:", archive.textOnlyTweet())
        assertEquals(false, archive.canRefetchManifest())
    }

    @Test
    fun manifestSeenStoresReferencedArchiveKeysWithoutMergingReferencedMedia() {
        val archive = reduceArchive(
            archive = null,
            event = ClipboardArchiveEvent.ManifestSeen(
                manifest = sampleManifest(
                    url = "https://img.example/parent.jpg",
                    referencedManifests = listOf(
                        sampleManifest(
                            url = "https://img.example/quote.jpg",
                            metadata = ClipboardPreviewMetadata(
                                provider = ClipboardPreviewProvider.TWITTER,
                                sourceUrl = "https://x.com/quote/status/456",
                                sourceId = "456"
                            )
                        )
                    )
                ),
                now = 10L
            )
        )!!

        assertEquals(listOf("twitter:456"), archive.referencedArchiveKeys)
        assertEquals(listOf("https://img.example/parent.jpg"), archive.media.map { it.sourceUrl })
        assertEquals(listOf(0), archive.media.map { it.sourceIndex })
    }

    @Test
    fun decodeClipboardArchivesDropsFailedTwitterStatusPageMediaFromBackup() {
        val archive = ClipboardLinkArchive(
            key = "twitter:2048952037258215905",
            provider = ClipboardPreviewProvider.TWITTER,
            sourceUrl = "https://x.com/maybeurwifie/status/2048952037258215905",
            sourceId = "2048952037258215905",
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://x.com/maybeurwifie/status/2048952037258215905",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Failed,
                    failureDetail = "Unsupported media type"
                )
            ),
            providerManifestAvailable = false,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L
        )

        val decoded = decodeClipboardArchives(encodeClipboardArchives(listOf(archive))).single()

        assertEquals(emptyList<ClipboardArchiveMedia>(), decoded.media)
        assertEquals(ClipboardLinkArchiveStatus.Failed, decoded.status)
        assertEquals(emptyList<ClipboardArchiveDownloadListItem>(), archiveDownloadItems(listOf(decoded), emptyMap(), emptySet()))
    }

    @Test
    fun manifestSeenWithNoMediaClearsRetryPlaceholder() {
        val archive = ClipboardLinkArchive(
            key = "twitter:2048952037258215905",
            provider = ClipboardPreviewProvider.TWITTER,
            sourceUrl = "https://x.com/maybeurwifie/status/2048952037258215905",
            sourceId = "2048952037258215905",
            metadata = ClipboardPreviewMetadata(
                provider = ClipboardPreviewProvider.TWITTER,
                sourceUrl = "https://x.com/maybeurwifie/status/2048952037258215905",
                sourceId = "2048952037258215905"
            ),
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://x.com/maybeurwifie/status/2048952037258215905",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Failed,
                    failureDetail = "Unsupported media type"
                )
            ),
            providerManifestAvailable = false,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L
        )

        val updated = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.ManifestSeen(
                manifest = ClipboardLinkPreviewManifest(
                    snippet = "Fun fact:",
                    mediaItems = emptyList(),
                    metadata = ClipboardPreviewMetadata(
                        provider = ClipboardPreviewProvider.TWITTER,
                        sourceUrl = "https://x.com/maybeurwifie/status/2048952037258215905",
                        sourceId = "2048952037258215905",
                        title = "Fetched title",
                        bodyText = "Fetched body",
                        authorName = "Fetched author"
                    )
                ),
                now = 10L
            )
        )!!

        assertEquals(true, updated.providerManifestAvailable)
        assertEquals(ClipboardLinkArchiveStatus.Complete, updated.status)
        assertEquals(emptyList<ClipboardArchiveMedia>(), updated.media)
        assertEquals("Fetched title", updated.metadata?.title)
        assertEquals("Fetched body", updated.metadata?.bodyText)
        assertEquals("Fetched author", updated.metadata?.authorName)
        assertEquals(false, updated.hasRetryableMedia())
        assertEquals("Fetched body", updated.textOnlyTweet())
        assertEquals(false, updated.canRefetchManifest())
    }

    @Test
    fun manifestSeenWithNoMediaClearsUnsavedFailedMedia() {
        val archive = ClipboardLinkArchive(
            key = "twitter:2048952037258215905",
            provider = ClipboardPreviewProvider.TWITTER,
            sourceUrl = "https://x.com/maybeurwifie/status/2048952037258215905",
            sourceId = "2048952037258215905",
            metadata = ClipboardPreviewMetadata(
                provider = ClipboardPreviewProvider.TWITTER,
                sourceUrl = "https://x.com/maybeurwifie/status/2048952037258215905",
                sourceId = "2048952037258215905"
            ),
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://pbs.twimg.com/media/real.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Failed,
                    failureDetail = "timeout"
                )
            ),
            providerManifestAvailable = true,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 1L
        )

        val updated = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.ManifestSeen(
                manifest = ClipboardLinkPreviewManifest(
                    snippet = "Fun fact:",
                    mediaItems = emptyList(),
                    metadata = ClipboardPreviewMetadata(
                        provider = ClipboardPreviewProvider.TWITTER,
                        sourceUrl = "https://x.com/maybeurwifie/status/2048952037258215905",
                        sourceId = "2048952037258215905"
                    )
                ),
                now = 10L
            )
        )!!

        assertEquals(emptyList<ClipboardArchiveMedia>(), updated.media)
        assertEquals(ClipboardLinkArchiveStatus.Complete, updated.status)
        assertEquals(false, updated.hasAutoDownloadableMedia())
        assertEquals(false, updated.hasRetryableMedia())
        assertEquals("Fun fact:", updated.textOnlyTweet())
        assertEquals(false, updated.canRefetchManifest())
    }

    @Test
    fun completeArchiveWithSavedMediaCannotRefetchManifestAsRetry() {
        val archive = sampleArchive(
            media = listOf(savedMedia())
        ).copy(providerManifestAvailable = true)

        assertEquals(false, archive.hasRetryableMedia())
        assertEquals(false, archive.canRefetchManifest())
    }

    @Test
    fun emptyCompleteArchive_refetchAddsMediaWithoutRewritingSnapshot() {
        val archive = sampleArchive(media = emptyList()).copy(
            metadata = ClipboardPreviewMetadata(
                provider = ClipboardPreviewProvider.PIXIV,
                sourceUrl = "https://www.phixiv.net/en/artworks/123",
                sourceId = "123",
                title = "Archived title",
                authorName = "Archived artist"
            )
        )

        val updated = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.ManifestSeen(
                manifest = sampleManifest(
                    metadata = ClipboardPreviewMetadata(
                        provider = ClipboardPreviewProvider.PIXIV,
                        sourceUrl = "https://www.phixiv.net/en/artworks/123",
                        sourceId = "123",
                        title = "Account vanished",
                        authorName = "Unavailable user"
                    )
                ),
                now = 20L
            )
        )!!

        assertEquals("Archived title", updated.metadata?.title)
        assertEquals("Archived artist", updated.metadata?.authorName)
        assertEquals(listOf("https://img.example/one.jpg"), updated.media.map { it.sourceUrl })
        assertEquals(listOf(ClipboardArchiveMediaStatus.Pending), updated.media.map { it.status })
    }

    @Test
    fun importedArchiveDoesNotRestoreDeletedMedia() {
        val deletedMedia = ClipboardArchiveMedia(
            sourceUrl = "https://pbs.twimg.com/media/deleted.jpg",
            sourceIndex = 0,
            status = ClipboardArchiveMediaStatus.Failed
        )
        val existing = sampleArchive(
            media = emptyList()
        ).copy(
            deletedMediaKeys = setOf(deletedMedia.archiveMediaKey())
        )
        val imported = sampleArchive(
            media = listOf(deletedMedia)
        )

        val merged = mergeClipboardArchives(
            currentArchives = listOf(existing),
            importedArchives = listOf(imported)
        ).single()

        assertEquals(emptyList<ClipboardArchiveMedia>(), merged.media)
        assertEquals(setOf(deletedMedia.archiveMediaKey()), merged.deletedMediaKeys)
    }

    @Test
    fun manifestSeenDoesNotRestoreDeletedMedia() {
        val deletedMedia = ClipboardArchiveMedia(
            sourceUrl = "https://img.example/deleted.jpg",
            sourceIndex = 0,
            status = ClipboardArchiveMediaStatus.Failed
        )
        val archive = sampleArchive(
            media = emptyList()
        ).copy(
            deletedMediaKeys = setOf(deletedMedia.archiveMediaKey())
        )

        val updated = mergeArchiveWithManifest(
            archive = archive,
            manifest = ClipboardLinkPreviewManifest(
                snippet = null,
                metadata = archive.metadata,
                mediaItems = listOf(
                    ClipboardLinkPreviewMedia(
                        url = deletedMedia.sourceUrl,
                        sourceIndex = deletedMedia.sourceIndex,
                        mimeType = "image/jpeg"
                    )
                )
            ),
            now = 20L
        )

        assertEquals(emptyList<ClipboardArchiveMedia>(), updated.media)
        assertEquals(setOf(deletedMedia.archiveMediaKey()), updated.deletedMediaKeys)
    }

    @Test
    fun manifestSeenDoesNotRestoreDeletedMediaWhenUrlChanges() {
        val archive = sampleArchive(
            media = emptyList()
        ).copy(
            deletedMediaKeys = setOf("index:0")
        )

        val updated = mergeArchiveWithManifest(
            archive = archive,
            manifest = ClipboardLinkPreviewManifest(
                snippet = null,
                metadata = archive.metadata,
                mediaItems = listOf(
                    ClipboardLinkPreviewMedia(
                        url = "https://img.example/new-url.jpg",
                        sourceIndex = 0,
                        mimeType = "image/jpeg"
                    )
                )
            ),
            now = 20L
        )

        assertEquals(emptyList<ClipboardArchiveMedia>(), updated.media)
    }

    @Test
    fun filterDeletedClipboardArchivesRemovesDeletedArchiveKeys() {
        val kept = sampleArchive(media = emptyList()).copy(key = "pixiv:kept", sourceId = "kept")
        val deleted = sampleArchive(media = emptyList()).copy(key = "pixiv:deleted", sourceId = "deleted")

        assertEquals(
            listOf("pixiv:kept"),
            filterDeletedClipboardArchives(
                archives = listOf(deleted, kept),
                deletedArchiveKeys = setOf("pixiv:deleted")
            ).map { it.key }
        )
    }

    @Test
    fun importedArchive_preservesSavedMediaOverPendingOrFailedCopies() {
        val existing = sampleArchive(
            media = listOf(savedMedia())
        )
        val incoming = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/one-imported.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Failed
                ),
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/two.jpg",
                    sourceIndex = 1,
                    status = ClipboardArchiveMediaStatus.Pending
                )
            )
        )

        val updated = reduceArchive(
            archive = existing,
            event = ClipboardArchiveEvent.ImportedArchive(incoming)
        )!!

        assertEquals(listOf(0, 1), updated.media.map { it.sourceIndex })
        assertEquals(
            listOf(ClipboardArchiveMediaStatus.Saved, ClipboardArchiveMediaStatus.Pending),
            updated.media.map { it.status }
        )
        assertEquals("one.jpg", updated.media.first().fileName)
    }

    @Test
    fun importedArchiveWithoutMediaCreatesRetryablePlaceholder() {
        val incoming = sampleArchive(media = emptyList())

        val updated = reduceArchive(
            archive = null,
            event = ClipboardArchiveEvent.ImportedArchive(incoming)
        )!!

        assertEquals(false, updated.providerManifestAvailable)
        assertEquals(ClipboardLinkArchiveStatus.Failed, updated.status)
        assertEquals(listOf(ClipboardArchiveMediaStatus.Missing), updated.media.map { it.status })
        assertEquals(listOf(incoming.sourceUrl), updated.retryableMedia().map { it.sourceUrl })
    }

    @Test
    fun savedMediaWithoutFileNameIsNormalizedAwayFromSaved() {
        val archive = sampleArchive(
            media = listOf(
                ClipboardArchiveMedia(
                    sourceUrl = "https://img.example/broken.jpg",
                    sourceIndex = 0,
                    status = ClipboardArchiveMediaStatus.Saved
                )
            )
        )

        val updated = reduceArchive(
            archive = archive,
            event = ClipboardArchiveEvent.DiskReconciled(existingFileNames = emptySet(), now = 20L)
        )!!

        assertEquals(ClipboardArchiveMediaStatus.Missing, updated.media.single().status)
        assertNotNull(updated.media.single().lastAttemptAtEpochMs)
    }

    private fun sampleManifest(
        url: String = "https://img.example/one.jpg",
        mediaItems: List<ClipboardLinkPreviewMedia> = listOf(
            ClipboardLinkPreviewMedia(url, 0, "image/jpeg")
        ),
        metadata: ClipboardPreviewMetadata = ClipboardPreviewMetadata(
            provider = ClipboardPreviewProvider.PIXIV,
            sourceUrl = "https://www.phixiv.net/en/artworks/123",
            sourceId = "123"
        ),
        referencedManifests: List<ClipboardLinkPreviewManifest> = emptyList()
    ) = ClipboardLinkPreviewManifest(
        snippet = "remote",
        mediaItems = mediaItems,
        metadata = metadata,
        referencedManifests = referencedManifests
    )

    private fun sampleArchive(
        media: List<ClipboardArchiveMedia>
    ) = ClipboardLinkArchive(
        key = "pixiv:123",
        provider = ClipboardPreviewProvider.PIXIV,
        sourceUrl = "https://www.phixiv.net/en/artworks/123",
        sourceId = "123",
        metadata = ClipboardPreviewMetadata(
            provider = ClipboardPreviewProvider.PIXIV,
            sourceUrl = "https://www.phixiv.net/en/artworks/123",
            sourceId = "123"
        ),
        media = media,
        createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L
    )

    private fun savedMedia(
        sourceUrl: String = "https://img.example/one.jpg",
        fileName: String = "one.jpg"
    ) = ClipboardArchiveMedia(
        sourceUrl = sourceUrl,
        sourceIndex = 0,
        mimeType = "image/jpeg",
        fileName = fileName,
        status = ClipboardArchiveMediaStatus.Saved
    )
}
