package com.hermitech.nomados.security

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.UUID

/** Stores encrypted copies of user documents in the app's private files folder. */
class DocumentVault(private val context: Context) {
    private val dir: File get() = File(context.filesDir, "vault").apply { mkdirs() }

    data class Imported(val storedFileName: String, val displayName: String, val mimeType: String, val sizeBytes: Long)

    fun import(uri: Uri): Imported {
        val resolver = context.contentResolver
        var name = "document"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val s = c.getColumnIndex(OpenableColumns.SIZE)
                if (n >= 0 && !c.isNull(n)) name = c.getString(n)
                if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
            }
        }
        require(size <= MAX_BYTES) { "File is larger than 25 MB" }
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not read the file")
        require(bytes.size <= MAX_BYTES) { "File is larger than 25 MB" }
        val stored = UUID.randomUUID().toString() + ".enc"
        file(stored).writeBytes(VaultCrypto.encrypt(bytes))
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        return Imported(stored, name, mime, bytes.size.toLong())
    }

    /** Writes a decrypted copy to a location the user picked. */
    fun exportTo(storedFileName: String, target: Uri) {
        val plain = VaultCrypto.decrypt(file(storedFileName).readBytes())
        context.contentResolver.openOutputStream(target)?.use { it.write(plain) } ?: error("Could not write the file")
    }

    fun delete(storedFileName: String) {
        if (VaultPaths.isSafeStoredName(storedFileName)) file(storedFileName).delete()
    }

    fun exists(storedFileName: String): Boolean = VaultPaths.isSafeStoredName(storedFileName) && file(storedFileName).exists()

    /** Resolves a vault file, refusing any name that could point outside the vault folder. */
    private fun file(storedFileName: String): File {
        require(VaultPaths.isSafeStoredName(storedFileName)) { "Invalid vault file name" }
        val base = dir.canonicalFile
        val f = File(base, storedFileName).canonicalFile
        require(f.parentFile == base) { "Invalid vault file name" }
        return f
    }

    companion object {
        const val MAX_BYTES = 25L * 1024 * 1024
    }
}
