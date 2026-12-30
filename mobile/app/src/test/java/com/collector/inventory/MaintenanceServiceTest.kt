package com.collector.inventory

import androidx.test.core.app.ApplicationProvider
import com.collector.inventory.data.draft.LocalDraftStore
import com.collector.inventory.data.image.LocalImageStore
import com.collector.inventory.data.repo.RoomCollectionTypeRepository
import com.collector.inventory.domain.service.MaintenanceService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MaintenanceServiceTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val png = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
    )

    @Test
    fun sweepKeepsStagingReferencedByDraftAndQuarantinesOrphans() = runBlocking {
        val root = temp.root
        val images = LocalImageStore(root)
        val drafts = LocalDraftStore(root)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = com.collector.inventory.data.db.buildDatabase(context, inMemory = true, useBundledDriver = false)
        val types = RoomCollectionTypeRepository(db.collectionTypeDao())
        val now = System.currentTimeMillis()

        val active = images.stageStream(ByteArrayInputStream(png))
        drafts.save("draft-1", """{"staging":"${active.key}"}""")
        val activeFile = File(root, "staging/${active.key}")
        activeFile.setLastModified(now - 48L * 60 * 60 * 1000)

        val stale = images.stageStream(ByteArrayInputStream(png))
        File(root, "staging/${stale.key}").setLastModified(now - 48L * 60 * 60 * 1000)

        val orphanDir = File(root, "images/items/1/1").apply { mkdirs() }
        val orphan = File(orphanDir, "${UUID.randomUUID()}.png").apply { writeBytes(png) }

        val result = MaintenanceService(drafts, images, types) { now }.runSweep()
        assertTrue(activeFile.exists())
        assertFalse(File(root, "staging/${stale.key}").exists())
        assertFalse(orphan.exists())
        assertTrue(File(root, "quarantine/images/items/1/1/${orphan.name}").exists())
        assertEquals(1, result.stagingRemoved)
        assertEquals(1, result.orphansQuarantined)
        assertNotNull(drafts.load("draft-1"))

        // Expire the draft (>7 days) and sweep again: draft and referenced staging are cleaned.
        File(root, "drafts/draft-1.json").setLastModified(now - 8L * 24 * 60 * 60 * 1000)
        activeFile.setLastModified(now - 48L * 60 * 60 * 1000)
        val later = now + 8L * 24 * 60 * 60 * 1000
        val result2 = MaintenanceService(drafts, images, types) { later }.runSweep()
        assertEquals(1, result2.draftsRemoved)
        assertFalse(activeFile.exists())
        db.close()
    }
}
