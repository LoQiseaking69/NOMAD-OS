package com.hermitech.nomados.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultPathsTest {
    @Test fun acceptsNamesTheVaultCreates() {
        assertTrue(VaultPaths.isSafeStoredName("3f1c2b8e-9a7d-4e4f-8a51-0c9d6b2e7f10.enc"))
    }

    @Test fun rejectsNamesThatLeaveTheVault() {
        listOf("../databases/nomad.db", "..", "a/b.enc", "a\\b.enc", "/etc/passwd", "", ".hidden", "x..enc", "a b.enc")
            .forEach { assertFalse(it, VaultPaths.isSafeStoredName(it)) }
    }
}
