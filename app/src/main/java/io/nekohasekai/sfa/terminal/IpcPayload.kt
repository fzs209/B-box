package io.nekohasekai.sfa.terminal

import android.content.Context
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream

/** Anonymous file-descriptor payloads for terminal IPC and its test fixtures. */
internal object IpcPayload {
    fun read(descriptor: ParcelFileDescriptor?): ByteArray? = descriptor?.let {
        ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() }
    }

    /** Also works with a local Binder in instrumentation tests: retain before the sender closes. */
    fun retain(descriptor: ParcelFileDescriptor?): ParcelFileDescriptor? = descriptor?.let {
        try {
            it.dup()
        } finally {
            runCatching { it.close() }
        }
    }

    /** Only the FD crosses Binder. Unlinking leaves no named payload file after this returns. */
    fun write(context: Context, bytes: ByteArray?): ParcelFileDescriptor? {
        if (bytes == null) return null
        val directory = File(context.cacheDir, "terminal-ipc")
        check(directory.isDirectory || directory.mkdirs() || directory.isDirectory) { "Unable to create terminal IPC directory" }
        val file = File.createTempFile("message-", ".ipc", directory)
        var descriptor: ParcelFileDescriptor? = null
        try {
            FileOutputStream(file).use { it.write(bytes) }
            descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            check(file.delete()) { "Unable to unlink terminal IPC payload" }
            return descriptor
        } catch (error: Throwable) {
            runCatching { descriptor?.close() }
            throw error
        } finally {
            file.delete()
        }
    }
}
