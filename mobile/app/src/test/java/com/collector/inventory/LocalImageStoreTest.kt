package com.collector.inventory

import com.collector.inventory.data.draft.LocalDraftStore
import com.collector.inventory.data.image.LocalImageStore
import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.error.ErrorCodes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID

class LocalImageStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val pngHeader = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
    )
    private val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    private val webpHeader = "RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray(Charsets.US_ASCII)

    @Test
    fun stageValidMagicAndRejectOthers() = runBlocking {
        val store = LocalImageStore(temp.root)
        val png = store.stageStream(ByteArrayInputStream(pngHeader))
        assertTrue(png.extension == "png")
        assertNotNull(store.stagingFile(png.key))

        val jpg = store.stageStream(ByteArrayInputStream(jpegHeader))
        assertEquals("jpg", jpg.extension)
        val webp = store.stageStream(ByteArrayInputStream(webpHeader))
        assertEquals("webp", webp.extension)

        val bad = try {
            store.stageStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)))
            null
        } catch (e: DomainError) {
            e
        }
        assertEquals(ErrorCodes.UNSUPPORTED_MEDIA_TYPE, bad?.code)

        val empty = try {
            store.stageStream(ByteArrayInputStream(ByteArray(0)))
            null
        } catch (e: DomainError) {
            e
        }
        assertEquals(ErrorCodes.EMPTY_FILE, empty?.code)
    }

    @Test
    fun stageRejectsOverLimitWithoutTruncating() = runBlocking {
        val store = LocalImageStore(temp.root)
        val bytes = ByteArray(LocalImageStore.MAX_IMAGE_BYTES + 1)
        pngHeader.copyInto(bytes)
        val error = try {
            store.stageStream(ByteArrayInputStream(bytes))
            null
        } catch (e: DomainError) {
            e
        }
        assertEquals(ErrorCodes.FILE_TOO_LARGE, error?.code)
        assertEquals(0, File(temp.root, "staging").listFiles()?.size ?: 0)
    }

    @Test
    fun copyResolveDeleteAndPathValidation() = runBlocking {
        val store = LocalImageStore(temp.root)
        val staged = store.stageStream(ByteArrayInputStream(pngHeader))
        val key = store.copyToFinal(staged.key, 7, 3)
        assertTrue(key.matches(Regex("^images/items/7/3/[0-9a-f-]{36}\\.png$")))
        val file = store.resolve(key)
        assertNotNull(file)
        assertTrue(file!!.length() > 0)

        assertNull(store.resolve("../staging/${staged.key}"))
        assertNull(store.resolve("/data/data/x/$key"))
        assertNull(store.resolve("images/items/7/3/evil.png"))

        store.delete(key)
        assertNull(store.resolve(key))
        // deleting missing key is a no-op
        store.delete(key)
    }

    @Test
    fun sweepKeepsActiveStagingAndQuarantinesOrphans() = runBlocking {
        val store = LocalImageStore(temp.root)
        val root = temp.root
        val stagingDir = File(root, "staging").apply { mkdirs() }
        val active = File(stagingDir, "${UUID.randomUUID()}.png").apply { writeBytes(pngHeader) }
        val stale = File(stagingDir, "${UUID.randomUUID()}.png").apply { writeBytes(pngHeader) }
        val now = System.currentTimeMillis()
        stale.setLastModified(now - 48L * 60 * 60 * 1000)

        val imagesDir = File(root, "images/items/1/1").apply { mkdirs() }
        val orphan = File(imagesDir, "${UUID.randomUUID()}.png").apply { writeBytes(pngHeader) }
        val keptName = "${UUID.randomUUID()}.png"
        val kept = File(imagesDir, keptName).apply { writeBytes(pngHeader) }

        val result = store.sweep(now, activeStagingKeys = setOf(active.name), dbFinalKeys = setOf("images/items/1/1/$keptName"))
        assertTrue(active.exists())
        assertFalse(stale.exists())
        assertFalse(orphan.exists())
        assertTrue(kept.exists())
        assertTrue(File(root, "quarantine/images/items/1/1/${orphan.name}").exists())
        assertEquals(1, result.stagingRemoved)
        assertEquals(1, result.orphansQuarantined)
        assertEquals(0, result.missingFiles)
    }

    @Test
    fun draftStoreRoundTripAndExpiry() = runBlocking {
        val store = LocalDraftStore(temp.root)
        val content = """{"a":1,"staging":"${UUID.randomUUID()}.jpg"}"""
        store.save("draft-1", content)
        assertEquals(content, store.load("draft-1"))
        assertEquals(1, store.list().size)
        store.save("draft-1", "{}")
        assertEquals("{}", store.load("draft-1"))
        store.delete("draft-1")
        assertNull(store.load("draft-1"))

        store.save("draft-2", "{}")
        val file = File(temp.root, "drafts/draft-2.json")
        file.setLastModified(System.currentTimeMillis() - 10_000)
        assertEquals(1, store.deleteOlderThan(System.currentTimeMillis() - 5_000))
        assertEquals(0, store.list().size)
    }
}
