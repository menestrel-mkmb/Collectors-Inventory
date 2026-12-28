package com.collector.inventory.data.image

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.error.ErrorCodes
import com.collector.inventory.domain.repo.ImageStore
import com.collector.inventory.domain.repo.StagedImage
import com.collector.inventory.domain.repo.SweepResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.UUID

class LocalImageStore(
    private val filesDir: File,
    private val resolver: ContentResolver? = null,
) : ImageStore {
    private val stagingDir = File(filesDir, "staging")
    private val imagesDir = File(filesDir, "images/items")
    private val quarantineDir = File(filesDir, "quarantine")

    private val stagingRegex = Regex("^[0-9a-f-]{36}\\.(jpg|png|webp)$")
    private val finalKeyRegex = Regex("^images/items/\\d+/\\d+/[0-9a-f-]{36}\\.(jpg|png|webp)$")

    override suspend fun stage(uri: Uri): StagedImage = withContext(Dispatchers.IO) {
        val input = resolver?.openInputStream(uri)
            ?: throw DomainError(ErrorCodes.IMAGE_STORAGE_ERROR, "Não foi possível abrir a imagem selecionada.")
        input.use { stageStream(it) }
    }

    suspend fun stageStream(input: InputStream): StagedImage = withContext(Dispatchers.IO) {
        filesDir.mkdirs()
        if (filesDir.usableSpace in 1..<MIN_FREE_BYTES) {
            throw DomainError(ErrorCodes.STORAGE_FULL, "Espaço insuficiente no aparelho.")
        }
        stagingDir.mkdirs()
        val temp = File(stagingDir, ".part-${UUID.randomUUID()}")
        var total = 0
        try {
            temp.outputStream().use { output ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_IMAGE_BYTES) {
                        throw DomainError(ErrorCodes.FILE_TOO_LARGE, "Arquivo excede 10 MB.")
                    }
                    output.write(buffer, 0, read)
                }
            }
        } catch (e: DomainError) {
            temp.delete()
            throw e
        } catch (_: Exception) {
            temp.delete()
            throw DomainError(ErrorCodes.STORAGE_FULL, "Não foi possível salvar a imagem no aparelho.")
        }
        if (total == 0) {
            temp.delete()
            throw DomainError(ErrorCodes.EMPTY_FILE, "Arquivo vazio.")
        }
        val detected = detectImageMime(temp)
        if (detected == null) {
            temp.delete()
            throw DomainError(ErrorCodes.UNSUPPORTED_MEDIA_TYPE, "Formato não suportado. Use JPG, PNG ou WebP.")
        }
        validateDimensions(temp)
        val key = "${UUID.randomUUID()}.${detected.extension}"
        val destination = File(stagingDir, key)
        if (!temp.renameTo(destination)) {
            temp.delete()
            throw DomainError(ErrorCodes.IMAGE_STORAGE_ERROR, "Não foi possível preparar a imagem.")
        }
        StagedImage(key, detected.mimeType, detected.extension, total)
    }

    private fun validateDimensions(file: File) {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { file.inputStream().use { BitmapFactory.decodeStream(it, null, options) } }
        val width = options.outWidth
        val height = options.outHeight
        if (width > 0 && height > 0) {
            val pixels = width.toLong() * height.toLong()
            if (pixels > MAX_PIXELS || width > MAX_SIDE || height > MAX_SIDE) {
                file.delete()
                throw DomainError(ErrorCodes.FILE_TOO_LARGE, "Imagem com dimensões muito grandes.")
            }
        }
    }

    private fun detectImageMime(file: File): Detected? {
        val header = ByteArray(12)
        val read = file.inputStream().use { it.read(header) }
        if (read >= 3 && header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()) {
            return Detected("image/jpeg", "jpg")
        }
        if (read >= 8 &&
            header[0] == 0x89.toByte() && header[1] == 0x50.toByte() && header[2] == 0x4E.toByte() &&
            header[3] == 0x47.toByte() && header[4] == 0x0D.toByte() && header[5] == 0x0A.toByte() &&
            header[6] == 0x1A.toByte() && header[7] == 0x0A.toByte()
        ) {
            return Detected("image/png", "png")
        }
        if (read >= 12 && String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(header, 8, 4, Charsets.US_ASCII) == "WEBP"
        ) {
            return Detected("image/webp", "webp")
        }
        return null
    }

    private data class Detected(val mimeType: String, val extension: String)

    override suspend fun copyToFinal(stagingKey: String, itemId: Int, viewId: Int): String = withContext(Dispatchers.IO) {
        val source = stagingFile(stagingKey)
            ?: throw DomainError(ErrorCodes.IMAGE_STORAGE_ERROR, "Imagem temporária não encontrada. Escolha novamente.")
        if (itemId <= 0 || viewId <= 0) throw DomainError(ErrorCodes.IMAGE_STORAGE_ERROR, "Destino de imagem inválido.")
        val extension = stagingKey.substringAfterLast('.')
        val directory = File(imagesDir, "$itemId/$viewId")
        if (!directory.exists() && !directory.mkdirs()) {
            throw DomainError(ErrorCodes.STORAGE_FULL, "Não foi possível criar o diretório da imagem.")
        }
        if (filesDir.usableSpace < source.length() + MIN_FREE_MARGIN) {
            throw DomainError(ErrorCodes.STORAGE_FULL, "Espaço insuficiente no aparelho.")
        }
        val finalFile = File(directory, "${UUID.randomUUID()}.$extension")
        val temp = File(directory, ".tmp-${UUID.randomUUID()}")
        try {
            source.inputStream().use { input ->
                temp.outputStream().use { output -> input.copyTo(output, 16 * 1024) }
            }
            if (!temp.renameTo(finalFile)) throw DomainError(ErrorCodes.IMAGE_STORAGE_ERROR, "Não foi possível finalizar a imagem.")
        } catch (e: DomainError) {
            temp.delete()
            throw e
        } catch (_: Exception) {
            temp.delete()
            throw DomainError(ErrorCodes.STORAGE_FULL, "Não foi possível salvar a imagem no aparelho.")
        }
        "images/items/$itemId/$viewId/${finalFile.name}"
    }

    override fun resolve(key: String): File? {
        if (!finalKeyRegex.matches(key)) return null
        val file = File(filesDir, key)
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return null
        val root = runCatching { imagesDir.canonicalFile }.getOrNull() ?: return null
        if (!canonical.path.startsWith(root.path + File.separator)) return null
        return canonical.takeIf { it.isFile }
    }

    override fun delete(key: String) {
        resolve(key)?.delete()
    }

    override fun deleteStaging(key: String) {
        stagingFile(key)?.delete()
    }

    override fun stagingFile(key: String): File? {
        if (!stagingRegex.matches(key)) return null
        val file = File(stagingDir, key)
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return null
        val root = runCatching { stagingDir.canonicalFile }.getOrNull() ?: return null
        if (!canonical.path.startsWith(root.path + File.separator)) return null
        return canonical.takeIf { it.isFile }
    }

    override suspend fun sweep(now: Long, activeStagingKeys: Set<String>, dbFinalKeys: Set<String>): SweepResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        var stagingRemoved = 0
        var orphansQuarantined = 0
        var quarantineRemoved = 0
        var missingFiles = 0

        if (stagingDir.isDirectory) {
            stagingDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    val name = file.name
                    if (name !in activeStagingKeys && now - file.lastModified() > STAGING_TTL_MS) {
                        if (file.delete()) stagingRemoved++
                    }
                }
            }
        }

        if (imagesDir.isDirectory) {
            imagesDir.walkTopDown().forEach { file ->
                if (file.isFile) {
                    val relative = "images/items/" + file.relativeTo(imagesDir).path.replace(File.separatorChar, '/')
                    if (relative !in dbFinalKeys) {
                        val target = File(quarantineDir, relative)
                        target.parentFile?.mkdirs()
                        if (target.exists()) target.delete()
                        if (file.renameTo(target)) orphansQuarantined++
                    }
                }
            }
        }

        if (quarantineDir.isDirectory) {
            quarantineDir.walkTopDown().forEach { file ->
                if (file.isFile && now - file.lastModified() > QUARANTINE_TTL_MS) {
                    if (file.delete()) quarantineRemoved++
                }
            }
        }

        for (key in dbFinalKeys) {
            if (finalKeyRegex.matches(key) && resolve(key) == null) missingFiles++
        }

        SweepResult(
            stagingRemoved = stagingRemoved,
            draftsRemoved = 0,
            orphansQuarantined = orphansQuarantined,
            quarantineRemoved = quarantineRemoved,
            missingFiles = missingFiles,
            durationMs = System.currentTimeMillis() - started,
        )
    }

    companion object {
        const val MAX_IMAGE_BYTES = 10 * 1024 * 1024
        const val MAX_PIXELS = 100_000_000L
        const val MAX_SIDE = 16384
        private const val MIN_FREE_BYTES = 16L * 1024 * 1024
        private const val MIN_FREE_MARGIN = 4L * 1024 * 1024
        private const val STAGING_TTL_MS = 24L * 60 * 60 * 1000
        private const val QUARANTINE_TTL_MS = 7L * 24 * 60 * 60 * 1000
    }
}
