package com.incometracker.app.data

import com.incometracker.app.domain.AppData
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Keeps all app data in one JSON file. [data] is null until [load] has finished. */
class IncomeRepository(
    private val file: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()
    private val state = MutableStateFlow<AppData?>(null)
    val data: StateFlow<AppData?> = state.asStateFlow()

    /** Called after a successful persist so home-screen widgets can refresh. */
    var afterPersist: (() -> Unit)? = null

    suspend fun load() = mutex.withLock {
        if (state.value == null) state.value = withContext(io) { read() ?: AppData().also(::write) }
    }

    /** Persists the change before publishing it, so a failed write never shows unsaved data. */
    suspend fun update(transform: (AppData) -> AppData) = mutex.withLock {
        val current = checkNotNull(state.value) { "load() has not finished" }
        val updated = transform(current)
        withContext(io) { write(updated) }
        state.value = updated
        afterPersist?.invoke()
    }

    /** Writes all data to a document the user picked, in the same format as [file]. */
    suspend fun exportTo(open: () -> OutputStream?) {
        val bytes = Backup.write(data.filterNotNull().first())
        withContext(io) {
            documentIo { (open() ?: throw IOException("no stream")).use { it.write(bytes) } }
        }
    }

    /** Reads and checks a document without touching the stored data; pass the result to [update] to apply it. */
    @Throws(InvalidBackupException::class, IOException::class)
    suspend fun readBackup(open: () -> InputStream?): AppData = withContext(io) {
        val bytes = documentIo { (open() ?: throw IOException("no stream")).use { it.readUpTo(Backup.MAX_BYTES + 1) } }
        if (bytes.size > Backup.MAX_BYTES) throw InvalidBackupException("文件太大，不是赚了么的备份")
        Backup.read(bytes)
    }

    private fun InputStream.readUpTo(limit: Int): ByteArray {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (bytes.size() < limit) {
            val count = read(buffer, 0, minOf(buffer.size, limit - bytes.size()))
            if (count < 0) break
            bytes.write(buffer, 0, count)
        }
        return bytes.toByteArray()
    }

    /** Documents come from other apps, which may fail with any unchecked exception. */
    private inline fun <T> documentIo(block: () -> T): T = try {
        block()
    } catch (e: RuntimeException) {
        throw IOException(e)
    }

    private fun read(): AppData? {
        if (!file.exists()) return null
        return try {
            val stored = StoredDataMigration.migrate(StorageJson.parseToJsonElement(file.readText()))
            StorageJson.decodeFromJsonElement(AppData.serializer(), stored)
        } catch (_: SerializationException) {
            setAsideUnreadableFile()
        } catch (_: IllegalArgumentException) {
            setAsideUnreadableFile()
        } catch (_: java.time.DateTimeException) {
            setAsideUnreadableFile()
        }
    }

    /** Keeps the unreadable file next to the new one instead of overwriting the user's records. */
    private fun setAsideUnreadableFile(): AppData? {
        val backup = File(file.parentFile, "${file.name}.corrupt-${System.currentTimeMillis()}")
        Files.move(file.toPath(), backup.toPath(), REPLACE_EXISTING)
        return null
    }

    private fun write(data: AppData) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeBytes(Backup.write(data))
        Files.move(temp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }
}
