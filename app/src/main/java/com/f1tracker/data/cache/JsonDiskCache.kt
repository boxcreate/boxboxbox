package com.f1tracker.data.cache

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Stores JSON documents as individual files inside a directory, normally a folder in the
 * application cache directory. Every operation is best effort: I/O failures are reported as
 * absent entries and never thrown to the caller.
 */
class JsonDiskCache(private val directory: File) {

    /** Returns the cached document for [key], or null when it is missing or older than [maxAgeMs]. */
    suspend fun read(key: String, maxAgeMs: Long = Long.MAX_VALUE): String? = withContext(Dispatchers.IO) {
        try {
            val file = fileFor(key)
            if (!file.isFile) return@withContext null
            val age = System.currentTimeMillis() - file.lastModified()
            if (age > maxAgeMs) null else file.readText()
        } catch (_: Exception) {
            null
        }
    }

    /** Writes [json] for [key], replacing any previous document atomically where the file system allows it. */
    suspend fun write(key: String, json: String): Unit = withContext(Dispatchers.IO) {
        try {
            if (!directory.isDirectory) directory.mkdirs()
            val target = fileFor(key)
            val temp = File(directory, target.name + ".tmp")
            temp.writeText(json)
            if (!temp.renameTo(target)) {
                target.writeText(json)
                temp.delete()
            }
        } catch (_: Exception) {
            // A failed cache write only costs a later network request.
        }
    }

    private fun fileFor(key: String): File {
        val safe = key.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(directory, "$safe.json")
    }
}
