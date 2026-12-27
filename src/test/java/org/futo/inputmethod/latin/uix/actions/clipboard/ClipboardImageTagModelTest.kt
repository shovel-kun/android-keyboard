package org.futo.inputmethod.latin.uix.actions.clipboard

import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory

class ClipboardImageTagModelTest {
    private val directory = createTempDirectory().toFile()
    private val bytes = ByteArray(3_000_000) { (it % 251).toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private val offsets = mutableListOf<Long>()

    @After
    fun cleanUp() {
        directory.deleteRecursively()
    }

    private fun model(
        ensureAllowed: () -> Unit = {},
        open: (Long) -> ClipboardModelResponse
    ) = ClipboardImageTagModel(directory, hash, bytes.size.toLong(), ensureAllowed) { offset ->
        offsets += offset
        open(offset)
    }

    private fun rest(offset: Long, end: Int = bytes.size) =
        ClipboardModelResponse(bytes.copyOfRange(offset.toInt(), end).inputStream(), resumed = offset > 0L)

    @Test
    fun interruptedDownloadResumesAndInstallsOnce() = runBlocking {
        val model = model { offset -> rest(offset, if(offset == 0L) 1_200_000 else bytes.size) }

        assertThrows(IOException::class.java) { runBlocking { model.download().collect() } }
        assertFalse(model.isInstalled)
        model.download().collect()
        model.download().collect()

        assertTrue(model.isInstalled)
        assertArrayEquals(bytes, model.file.readBytes())
        assertEquals(listOf(0L, 1_200_000L), offsets)
    }

    @Test
    fun restartsWhenTheServerIgnoresTheOffset() = runBlocking {
        File(directory, "$hash.part").writeBytes(ByteArray(500))
        val model = model { ClipboardModelResponse(bytes.inputStream(), resumed = false) }

        model.download().collect()

        assertArrayEquals(bytes, model.file.readBytes())
    }

    @Test
    fun corruptDownloadIsDiscarded() {
        val model = model { ClipboardModelResponse(ByteArray(bytes.size).inputStream(), resumed = false) }

        assertThrows(IOException::class.java) { runBlocking { model.download().collect() } }

        assertFalse(model.isInstalled)
        assertEquals(0, directory.listFiles()!!.size)
    }

    @Test
    fun replacesAnOlderModel() = runBlocking {
        val old = File(directory, "old.onnx").apply { writeText("old") }

        val model = model(open = ::rest)
        model.download().collect()

        assertFalse(old.exists())
        assertTrue(model.isInstalled)
    }

    @Test
    fun offlineModeStopsBeforeConnecting() {
        val model = model(ensureAllowed = { throw ClipboardOfflineModeException() }, open = ::rest)

        assertThrows(ClipboardOfflineModeException::class.java) { runBlocking { model.download().collect() } }

        assertTrue(offsets.isEmpty())
    }
}
