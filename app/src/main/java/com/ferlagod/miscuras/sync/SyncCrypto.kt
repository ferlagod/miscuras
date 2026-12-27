/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.ferlagod.miscuras.sync

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPassphraseException : Exception("Wrong passphrase")

/**
 * Cifrado de extremo a extremo de la sincronización.
 *
 * Archivo = "MCS1" | iv(12) | AES-256-GCM(contenido), con el nombre del archivo como dato
 * autenticado para que el servidor no pueda intercambiar archivos. Los nombres son un HMAC del
 * identificador: tampoco revelan nada.
 */
class SyncCrypto private constructor(private val keyBytes: ByteArray) {

    private val encKey = SecretKeySpec(keyBytes, 0, 32, "AES")
    private val nameKey = SecretKeySpec(keyBytes, 32, 32, "HmacSHA256")

    fun encrypt(plain: ByteArray, fileName: String): ByteArray {
        val iv = ByteArray(IV_LEN).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, encKey, GCMParameterSpec(128, iv))
        cipher.updateAAD(fileName.toByteArray())
        return MAGIC + iv + cipher.doFinal(plain)
    }

    /** @throws GeneralSecurityException si la clave no es correcta o el archivo se ha alterado. */
    fun decrypt(data: ByteArray, fileName: String): ByteArray {
        if (data.size < MAGIC.size + IV_LEN + 16 || !data.copyOf(MAGIC.size).contentEquals(MAGIC)) {
            throw GeneralSecurityException("Not a Mis Curas file")
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, encKey, GCMParameterSpec(128, data, MAGIC.size, IV_LEN))
        cipher.updateAAD(fileName.toByteArray())
        val start = MAGIC.size + IV_LEN
        return cipher.doFinal(data, start, data.size - start)
    }

    fun recordFile(uuid: String) = opaqueName("record:$uuid") + RECORD_EXT
    fun photoFile(sha: String) = opaqueName("photo:$sha") + PHOTO_EXT

    private fun opaqueName(id: String): String =
        Mac.getInstance("HmacSHA256").apply { init(nameKey) }.doFinal(id.toByteArray())
            .take(16).joinToString("") { "%02x".format(it) }

    fun export(): String = Base64.getEncoder().encodeToString(keyBytes)

    companion object {
        const val KEYINFO = "keyinfo.json"
        const val RECORD_EXT = ".mcr"
        const val PHOTO_EXT = ".mcp"
        const val MIN_PASSPHRASE = 10
        private const val IV_LEN = 12
        private const val ITERATIONS = 600_000
        private const val MIN_ITERATIONS = 300_000
        private const val FORMAT = "miscuras-keyinfo"
        private const val CHECK_TEXT = "miscuras-key-check-v1"
        private val MAGIC = "MCS1".toByteArray(Charsets.US_ASCII)

        fun import(key: String) = SyncCrypto(Base64.getDecoder().decode(key))

        private fun derive(passphrase: String, salt: ByteArray, iterations: Int): SyncCrypto {
            val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, 512)
            try {
                return SyncCrypto(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
            } finally {
                spec.clearPassword()
            }
        }

        /** Crea un almacén nuevo: la clave y el `keyinfo.json` que permite abrirlo en otro dispositivo. */
        fun create(passphrase: String): Pair<SyncCrypto, String> {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val crypto = derive(passphrase, salt, ITERATIONS)
            val b64 = Base64.getEncoder()
            val info = JsonObject().apply {
                addProperty("format", FORMAT)
                addProperty("version", 1)
                addProperty("kdf", "PBKDF2WithHmacSHA256")
                addProperty("iterations", ITERATIONS)
                addProperty("salt", b64.encodeToString(salt))
                addProperty("check", b64.encodeToString(crypto.encrypt(CHECK_TEXT.toByteArray(), KEYINFO)))
            }
            return crypto to info.toString()
        }

        /** Abre un almacén existente. */
        fun open(passphrase: String, keyInfo: String): SyncCrypto {
            val info = JsonParser.parseString(keyInfo).asJsonObject
            if (info.get("format")?.asString != FORMAT || info.get("version")?.asInt != 1) throw GeneralSecurityException("Unknown key format")
            val iterations = info.get("iterations").asInt
            // Un servidor malicioso no puede rebajar el coste de adivinar la contraseña
            if (iterations !in MIN_ITERATIONS..10_000_000) throw GeneralSecurityException("Unexpected iterations")
            val crypto = derive(passphrase, Base64.getDecoder().decode(info.get("salt").asString), iterations)
            try {
                crypto.decrypt(Base64.getDecoder().decode(info.get("check").asString), KEYINFO)
            } catch (_: GeneralSecurityException) {
                throw WrongPassphraseException()
            }
            return crypto
        }
    }
}
