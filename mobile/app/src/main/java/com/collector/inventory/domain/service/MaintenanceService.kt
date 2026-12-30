package com.collector.inventory.domain.service

import com.collector.inventory.core.AppLogger
import com.collector.inventory.domain.repo.CollectionTypeRepository
import com.collector.inventory.domain.repo.DraftStore
import com.collector.inventory.domain.repo.ImageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MaintenanceService(
    private val drafts: DraftStore,
    private val images: ImageStore,
    private val types: CollectionTypeRepository,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val stagingKeyRegex = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png|webp)")

    suspend fun runSweep(): com.collector.inventory.domain.repo.SweepResult = withContext(Dispatchers.IO) {
        val now = clock()
        val opId = AppLogger.newOpId()
        val started = System.currentTimeMillis()
        val draftsRemoved = drafts.deleteOlderThan(now - DRAFT_TTL_MS)
        val remainingDrafts = drafts.list()
        val activeStagingKeys = remainingDrafts.flatMap { (_, content) ->
            stagingKeyRegex.findAll(content).map { it.value }
        }.toSet()
        val dbKeys = types.listStoredImageKeys().toSet()
        val result = images.sweep(now, activeStagingKeys, dbKeys)
        val merged = result.copy(draftsRemoved = draftsRemoved, durationMs = System.currentTimeMillis() - started)
        AppLogger.event(
            opId = opId,
            action = "maintenance.sweep",
            outcome = if (merged.missingFiles > 0 || merged.failedOrphans()) "warn" else "success",
            count = (merged.stagingRemoved + merged.orphansQuarantined + merged.missingFiles).toLong(),
            durationMs = merged.durationMs,
        )
        merged
    }

    private fun com.collector.inventory.domain.repo.SweepResult.failedOrphans(): Boolean = orphansQuarantined > 0

    companion object {
        private const val DRAFT_TTL_MS = 7L * 24 * 60 * 60 * 1000
    }
}
