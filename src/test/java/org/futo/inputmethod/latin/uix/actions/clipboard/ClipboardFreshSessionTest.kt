package org.futo.inputmethod.latin.uix.actions.clipboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardFreshSessionTest {
    private val old = ClipboardEntry(50L, true, "Old note", null, listOf("text/plain"))
    private val fresh = old.copy(timestamp = 101L, pinned = false, text = "New note", sessionCopy = ClipboardSessionCopy(100L))

    @Test
    fun freshSessionSurvivesReloadAndRestoresAllClips() {
        val photo = fresh.copy(text = null, backingFile = "photo.jpg", mimeTypes = listOf("image/jpeg"))
        val entries = listOf(old, fresh, photo)
        val loaded = decodeClipboardEntries(encodeClipboardEntries(entries))
        assertEquals(listOf(fresh, photo), visibleClipboardEntries(loaded, 100L))
        assertEquals(entries, visibleClipboardEntries(loaded, 0L))
        assertTrue(visibleClipboardEntries(loaded, 200L).isEmpty())
        assertTrue(visibleClipboardEntries(loaded, null).isEmpty())
    }

    @Test
    fun newTimestampAloneCannotExposeAnOldClip() {
        val updated = old.copy(timestamp = 130L, pinned = false)
        assertTrue(visibleClipboardEntries(listOf(updated), 100L).isEmpty())
        val copied = updated.copy(timestamp = 140L, sessionCopy = old.copiedInSession(100L))
        val merged = deduplicateClipboardEntries(listOf(old, copied))
        assertEquals(1, visibleClipboardEntries(merged, 100L).size)
        assertEquals(1, visibleClipboardEntries(merged, 0L).size)
    }

    @Test
    fun copyingAPinnedClipAgainDoesNotRevealOrDestroyTheOriginalPin() {
        val copied = old.copy(sessionCopy = old.copiedInSession(100L))
        assertFalse(visibleClipboardEntries(listOf(copied), 100L).single().pinned)
        assertTrue(visibleClipboardEntries(listOf(copied), 0L).single().pinned)
        val pinned = copied.withSessionPin(100L, true, 120L)
        assertTrue(visibleClipboardEntries(listOf(pinned), 100L).single().pinned)
        val unpinned = pinned.withSessionPin(100L, false, 130L)
        assertFalse(visibleClipboardEntries(listOf(unpinned), 100L).single().pinned)
        val restored = requireNotNull(unpinned.afterRemoval(100L))
        assertTrue(restored.pinned)
        assertTrue(visibleClipboardEntries(listOf(restored), 100L).isEmpty())
        assertNull(fresh.afterRemoval(100L))
    }

    @Test
    fun repeatedCopiesKeepTheSessionPinUntilTheNextSession() {
        val copied = old.copy(sessionCopy = old.copiedInSession(100L))
        val pinned = copied.withSessionPin(100L, true, 120L)
        val repeated = pinned.copy(sessionCopy = pinned.copiedInSession(100L))
        assertTrue(visibleClipboardEntries(listOf(repeated), 100L).single().pinned)
        val next = repeated.copy(sessionCopy = repeated.copiedInSession(200L))
        assertFalse(visibleClipboardEntries(listOf(next), 200L).single().pinned)
        assertTrue(visibleClipboardEntries(listOf(next), 0L).single().pinned)
        assertNull(next.copiedInSession(0L))
    }

    @Test
    fun shortcutsOnlyAcceptCopiesAfterTheSwitch() {
        assertFalse(canShowPrimaryClip(null, 101L))
        assertFalse(canShowPrimaryClip(100L, 99L))
        assertFalse(canShowPrimaryClip(100L, 100L))
        assertTrue(canShowPrimaryClip(100L, 101L))
        assertTrue(canShowPrimaryClip(0L, 99L))
    }
}
