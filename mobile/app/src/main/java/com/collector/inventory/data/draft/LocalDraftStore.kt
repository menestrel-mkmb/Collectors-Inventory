package com.collector.inventory.data.draft

import com.collector.inventory.domain.repo.DraftStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class LocalDraftStore(filesDir: File) : DraftStore {
    private val draftsDir = File(filesDir, "drafts")
    private val idRegex = Regex("^[A-Za-z0-9_-]{1,64}$")

    private fun fileFor(id: String): File {
        require(idRegex.matches(id)) { "invalid draft id" }
        return File(draftsDir, "$id.json")
    }

    override suspend fun save(id: String, content: String) = withContext(Dispatchers.IO) {
        draftsDir.mkdirs()
        val target = fileFor(id)
        val temp = File(draftsDir, "$id.tmp")
        temp.writeText(content)
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        target.setLastModified(System.currentTimeMillis())
        Unit
    }

    override suspend fun load(id: String): String? = withContext(Dispatchers.IO) {
        val file = fileFor(id)
        if (file.isFile) runCatching { file.readText() }.getOrNull() else null
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        val file = fileFor(id)
        if (file.exists()) file.delete()
        Unit
    }

    override suspend fun list(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        if (!draftsDir.isDirectory) return@withContext emptyList()
        draftsDir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?.mapNotNull { file ->
                val content = runCatching { file.readText() }.getOrNull() ?: return@mapNotNull null
                file.name.removeSuffix(".json") to content
            }
            ?: emptyList()
    }

    override suspend fun deleteOlderThan(cutoff: Long): Int = withContext(Dispatchers.IO) {
        if (!draftsDir.isDirectory) return@withContext 0
        var deleted = 0
        draftsDir.listFiles { file -> file.isFile && file.name.endsWith(".json") }?.forEach { file ->
            if (file.lastModified() < cutoff && file.delete()) deleted++
        }
        deleted
    }
}
