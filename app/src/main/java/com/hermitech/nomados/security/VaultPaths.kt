package com.hermitech.nomados.security

/**
 * Vault file names come from the database, and a restored backup can put any text there.
 * Only plain names the vault itself creates are allowed, so a crafted backup cannot make
 * delete, export or exists reach files outside the vault folder.
 */
object VaultPaths {
    private val SAFE = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$")

    fun isSafeStoredName(name: String): Boolean = SAFE.matches(name) && ".." !in name
}
