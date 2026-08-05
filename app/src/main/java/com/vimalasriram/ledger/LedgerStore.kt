package com.vimalasriram.ledger

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Durable key/value storage for the ledger, backed by one JSON file per key in
 * the app's private `files/ledger/` directory.
 *
 * The web UI stores exactly two keys — `budget` and `expenses` — each holding a
 * JSON document it serialises itself. This class is deliberately value-agnostic:
 * it stores and returns the string verbatim and never parses it.
 *
 * Writes are atomic. Each value goes to a temp file that is flushed to disk
 * before being renamed over the target, so a crash or battery death mid-write
 * leaves the previous ledger intact rather than a half-written file.
 */
class LedgerStore(private val baseDir: File) {

    init {
        if (!baseDir.isDirectory && !baseDir.mkdirs()) {
            throw IOException("Cannot create ledger directory: $baseDir")
        }
    }

    /** Returns the stored value, or null if this key has never been written. */
    fun read(key: String): String? {
        val file = fileFor(key)
        return if (file.isFile) file.readText(Charsets.UTF_8) else null
    }

    /** Atomically replaces the value stored under [key]. */
    @Throws(IOException::class)
    fun write(key: String, value: String) {
        val target = fileFor(key)
        val temp = File(baseDir, "$key.json.tmp")

        FileOutputStream(temp).use { out ->
            out.write(value.toByteArray(Charsets.UTF_8))
            out.flush()
            // Force the bytes out of the page cache before the rename, otherwise
            // the rename can land while the contents are still only in memory.
            out.fd.sync()
        }

        if (!temp.renameTo(target)) {
            // renameTo already replaces an existing file on Android's filesystems;
            // this is a belt-and-braces path for the rare case it does not.
            target.delete()
            if (!temp.renameTo(target)) {
                temp.delete()
                throw IOException("Could not commit ledger key '$key'")
            }
        }
    }

    private fun fileFor(key: String): File {
        require(SAFE_KEY.matches(key)) { "Unsupported ledger key: '$key'" }
        return File(baseDir, "$key.json")
    }

    companion object {
        /**
         * Keys come from JavaScript, so they are constrained to a flat, safe
         * alphabet — no separators, no traversal, no surprises on disk.
         */
        private val SAFE_KEY = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
