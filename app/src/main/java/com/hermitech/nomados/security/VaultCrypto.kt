package com.hermitech.nomados.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM with a key generated inside the Android Keystore. The key never
 * leaves the device, so vault files can only be opened on this phone.
 * File layout: [int ivLength][iv][ciphertext+tag].
 */
object VaultCrypto {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "nomad_os_vault_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val sealed = cipher.doFinal(plain)
        val out = ByteArrayOutputStream(4 + iv.size + sealed.size)
        DataOutputStream(out).use { it.writeInt(iv.size); it.write(iv); it.write(sealed) }
        return out.toByteArray()
    }

    fun decrypt(blob: ByteArray): ByteArray {
        val input = DataInputStream(blob.inputStream())
        val ivLen = input.readInt()
        require(ivLen in 12..16) { "Vault file is damaged" }
        val iv = ByteArray(ivLen).also { input.readFully(it) }
        val sealed = blob.copyOfRange(4 + ivLen, blob.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(sealed)
    }
}
