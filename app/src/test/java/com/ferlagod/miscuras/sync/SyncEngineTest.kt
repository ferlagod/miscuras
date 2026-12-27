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
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

/** Dos dispositivos contra un servidor WebDAV de prueba, con cifrado y HTTP reales. */
class SyncEngineTest {

    /** Dispositivo en memoria con el mismo comportamiento que la base de datos (borrado en cascada). */
    private class Device : SyncStore {
        val rows = LinkedHashMap<String, SyncRecord>()
        val sync = LinkedHashMap<String, SyncState>()
        val photos = HashMap<String, ByteArray>()
        var beforeUpsert: (() -> Unit)? = null

        override fun records() = rows.values.map { it.copy(data = it.data.deepCopy()) }
        override fun states() = sync.values.toList()
        override fun saveState(state: SyncState) { sync[state.uuid] = state }
        override fun project(type: RecordType, data: JsonObject) = data.deepCopy().apply { remove("future") }
        override fun upsert(record: SyncRecord, expected: SyncRecord?): Boolean {
            beforeUpsert?.invoke(); beforeUpsert = null
            if (rows[record.uuid] != expected) return false
            rows[record.uuid] = record.copy(data = project(record.type, record.data))
            return true
        }
        override fun delete(record: SyncRecord) = remove(record.uuid)
        fun remove(uuid: String) {
            rows.values.filter { it.parent == uuid }.forEach { remove(it.uuid) }
            rows.remove(uuid)
        }
        override fun readPhoto(sha: String) = photos[sha]
        override fun savePhoto(sha: String, bytes: ByteArray) { photos[sha] = bytes }
        override fun missingPhotos() = rows.values.mapNotNull { it.photo }.filter { it !in photos }.toSet()

        fun set(uuid: String, type: RecordType, parent: String?, photo: String? = null, vararg fields: Pair<String, String>) {
            rows[uuid] = SyncRecord(uuid, type, parent, JsonObject().apply { fields.forEach { addProperty(it.first, it.second) } }, photo)
        }
        fun change(uuid: String, key: String, value: String) {
            val r = rows.getValue(uuid)
            rows[uuid] = r.copy(data = r.data.deepCopy().apply { addProperty(key, value) })
        }
        fun field(uuid: String, key: String): String? = rows[uuid]?.data?.get(key)?.asString
    }

    private val server = MockWebServer()
    private val dav = FakeWebDav("/dav/MisCuras")
    private val a = Device()
    private val b = Device()
    private lateinit var client: WebDavClient

    companion object {
        private const val PASS = "una contraseña larga"
        private val vault by lazy { SyncCrypto.create(PASS) } // PBKDF2 es lento a propósito: una vez basta
    }

    @Before fun start() {
        server.dispatcher = dav
        server.start()
        client = WebDavClient(server.url("/dav/MisCuras").toString(), "ana", "clave")
    }

    @After fun stop() = server.shutdown()

    private fun sync(device: Device): SyncResult = runBlocking {
        client.ensureFolder()
        var result: SyncResult
        var rounds = 0
        do { result = SyncEngine(device, client, vault.first).synchronize() } while (result.rerun && ++rounds < 4)
        result
    }

    private fun seed() {
        a.set("p", RecordType.PATIENT, null, null, "name" to "J.G.", "allergies" to "Plata")
        a.set("w", RecordType.WOUND, "p", null, "name" to "Talón")
        a.photos["foto1"] = byteArrayOf(1, 2, 3)
        a.set("e", RecordType.EVALUATION, "w", "foto1", "length" to "3", "notes" to "")
    }

    private fun converge() { sync(a); sync(b); sync(a); sync(b); assertEquals(a.rows, b.rows) }

    @Test fun allDataReachesTheOtherDevice_andServerSeesNothingReadable() {
        seed(); sync(a); sync(b)
        assertEquals(a.rows, b.rows)
        assertTrue(byteArrayOf(1, 2, 3).contentEquals(b.photos["foto1"]))
        assertTrue(dav.files.isNotEmpty())
        dav.files.forEach { (name, file) ->
            assertTrue(name, Regex("[0-9a-f]{32}\\.mc[rp]").matches(name))
            assertFalse(String(file.bytes, Charsets.ISO_8859_1).contains("J.G."))
        }
    }

    @Test fun nothingToDo_uploadsNothing() {
        seed(); converge()
        assertEquals(0, sync(a).uploaded)
        assertEquals(0, sync(b).downloaded)
    }

    @Test fun editsOfDifferentFields_areMerged() {
        seed(); converge()
        a.change("e", "length", "2"); b.change("e", "notes", "Mejora")
        converge()
        assertEquals("2", b.field("e", "length"))
        assertEquals("Mejora", a.field("e", "notes"))
    }

    @Test fun conflictingAllergies_areJoined_neverLost() {
        seed(); converge()
        a.change("p", "allergies", "Plata, Yodo"); b.change("p", "allergies", "Látex")
        converge()
        assertTrue(a.field("p", "allergies")!!.contains("Yodo"))
        assertTrue(a.field("p", "allergies")!!.contains("Látex"))
    }

    @Test fun deletingAPatient_removesEverythingEverywhere() {
        seed(); converge()
        a.remove("p"); converge()
        assertTrue(b.rows.isEmpty())
        assertTrue("la foto también sale del servidor", dav.files.keys.none { it.endsWith(SyncCrypto.PHOTO_EXT) })
    }

    @Test fun careAddedToAPatientDeletedElsewhere_isRemovedToo() {
        seed(); converge()
        b.set("e2", RecordType.EVALUATION, "w", null, "length" to "1"); sync(b)
        a.remove("p"); converge()
        assertTrue(a.rows.isEmpty())
    }

    @Test fun wipedServer_neverDeletesLocalData_andIsFilledAgain() {
        seed(); converge()
        val before = LinkedHashMap(a.rows)
        dav.wipe(); converge()
        assertEquals(before, a.rows)
        assertEquals(4, dav.files.size)
    }

    @Test fun restoredBackup_recoversWhatWasDeleted() {
        seed(); converge()
        val backup = LinkedHashMap(a.rows)
        a.remove("p"); converge()
        a.rows.putAll(backup); a.sync.clear() // lo que hace BackupService al restaurar
        converge()
        assertEquals(backup, b.rows)
    }

    @Test fun editDuringSync_isNotOverwritten() {
        seed(); converge()
        b.change("p", "name", "Remoto"); sync(b)
        a.beforeUpsert = { a.change("p", "allergies", "Yodo") }
        converge()
        assertEquals("Yodo", b.field("p", "allergies"))
        assertEquals("Remoto", a.field("p", "name"))
    }

    @Test fun damagedFile_isSkipped_andNotOverwritten() {
        seed(); converge()
        val name = vault.first.recordFile("e")
        dav.put(name, "basura".toByteArray())
        val result = sync(a)
        assertEquals(1, result.unreadable)
        assertEquals("basura", dav.text(name))
        assertEquals("3", a.field("e", "length"))
    }

    @Test fun fieldsFromANewerVersion_surviveAnEdit() {
        seed(); sync(a)
        val name = vault.first.recordFile("w")
        val json = com.google.gson.JsonParser.parseString(String(vault.first.decrypt(dav.files.getValue(name).bytes, name))).asJsonObject
        json.getAsJsonObject("data").addProperty("future", "x")
        dav.put(name, vault.first.encrypt(json.toString().toByteArray(), name))
        sync(b)
        b.change("w", "name", "Sacro"); sync(b)
        val after = String(vault.first.decrypt(dav.files.getValue(name).bytes, name))
        assertTrue(after.contains("future") && after.contains("Sacro"))
    }

    @Test fun keyInfo_opensOnlyWithTheRightPassphrase() {
        val file = vault.first.encrypt("hola".toByteArray(), "x")
        assertEquals("hola", String(SyncCrypto.open(PASS, vault.second).decrypt(file, "x")))
        assertThrows(WrongPassphraseException::class.java) { SyncCrypto.open("otra contraseña", vault.second) }
        assertThrows(java.security.GeneralSecurityException::class.java) { vault.first.decrypt(file, "otro nombre") }
        assertThrows(java.security.GeneralSecurityException::class.java) { SyncCrypto.open(PASS, vault.second.replace("600000", "1000")) }
    }

    @Test fun loginFlow_neverLeavesHttps() {
        assertEquals("https://nube.es", LoginFlow.serverBase(" nube.es/index.php/apps/files "))
        assertEquals("https://nube.es/poll", LoginFlow.secure("http://nube.es/poll", "https://nube.es"))
        assertThrows(LoginFlow.NotNextcloudException::class.java) { LoginFlow.secure("http://malo.es/poll", "https://nube.es") }
        assertFalse(WebDavClient.isValidUrl("http://nube.es/dav"))
    }
}
