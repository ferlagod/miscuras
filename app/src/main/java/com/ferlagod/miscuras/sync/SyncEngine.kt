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

import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive

/** Tipos en el orden en que deben crearse: un hijo necesita que exista su padre. */
enum class RecordType(val key: String) { PATIENT("patient"), WOUND("wound"), EVALUATION("evaluation") }

/** Registro tal como viaja: sin ids locales, con la foto referida por su huella. */
data class SyncRecord(
    val uuid: String,
    val type: RecordType,
    val parent: String?,
    val data: JsonObject,
    val photo: String?
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("v", 1)
        addProperty("uuid", uuid)
        addProperty("type", type.key)
        addProperty("parent", parent)
        addProperty("photo", photo)
        add("data", data)
    }

    companion object {
        fun fromJson(o: JsonObject): SyncRecord = SyncRecord(
            uuid = o.get("uuid").asString,
            type = RecordType.entries.first { it.key == o.get("type").asString },
            parent = o.get("parent")?.takeUnless { it.isJsonNull }?.asString,
            data = o.getAsJsonObject("data") ?: JsonObject(),
            photo = o.get("photo")?.takeUnless { it.isJsonNull }?.asString
        )
    }
}

data class SyncState(
    val uuid: String,
    val type: RecordType,
    val fileName: String,
    val etag: String?,
    val base: SyncRecord,
    val deleted: Boolean
)

/** Base de datos local vista por el motor. */
interface SyncStore {
    fun records(): List<SyncRecord>
    fun states(): List<SyncState>
    fun saveState(state: SyncState)

    /** Deja en [data] solo los campos que conoce esta versión de la app, para poder comparar. */
    fun project(type: RecordType, data: JsonObject): JsonObject

    /** Guarda [record] si el local sigue siendo [expected]; false si cambió mientras se sincronizaba. */
    fun upsert(record: SyncRecord, expected: SyncRecord?): Boolean
    fun delete(record: SyncRecord)

    fun readPhoto(sha: String): ByteArray?
    fun savePhoto(sha: String, bytes: ByteArray)

    /** Fotos que usa algún registro pero cuyo archivo no está en este dispositivo. */
    fun missingPhotos(): Set<String>
}

/** Carpeta del servidor. */
interface RemoteFolder {
    /** Nombre de archivo → ETag. */
    suspend fun list(): Map<String, String?>
    suspend fun get(name: String): ByteArray?

    /** Con [ifMatch] solo sobrescribe esa versión; con null, solo crea. Lanza [RemoteChangedException]. */
    suspend fun put(name: String, bytes: ByteArray, ifMatch: String?, create: Boolean): String?
    suspend fun remove(name: String)
}

class RemoteChangedException : Exception("Remote file changed")

data class SyncResult(val downloaded: Int = 0, val uploaded: Int = 0, val unreadable: Int = 0, val rerun: Boolean = false)

/**
 * Sincronización en los dos sentidos, con un archivo cifrado por registro.
 *
 * - Un cambio se detecta comparando con la última versión sincronizada, no con fechas: los relojes
 *   desajustados no importan.
 * - Si dos dispositivos cambian el mismo registro se combinan campo a campo. Los textos libres
 *   (alergias, notas...) se juntan; en el resto gana el último en sincronizar.
 * - Borrar gana siempre: un paciente borrado desaparece de todos los dispositivos. La excepción es
 *   restaurar una copia de seguridad, que recupera lo que contiene.
 * - Que un archivo falte en el servidor NO es un borrado: se vuelve a subir.
 */
class SyncEngine(
    private val store: SyncStore,
    private val remote: RemoteFolder,
    private val crypto: SyncCrypto
) {
    companion object {
        private val FREE_TEXT = mapOf("allergies" to ", ", "medication" to "\n", "medicalHistory" to "\n", "notes" to "\n")

        private fun JsonObject.value(key: String): JsonElement = get(key) ?: JsonNull.INSTANCE

        internal fun merge(base: SyncRecord, local: SyncRecord, other: SyncRecord): SyncRecord {
            val data = JsonObject()
            (local.data.keySet() + other.data.keySet()).forEach { key ->
                val b = base.data.value(key)
                val l = local.data.value(key)
                val r = other.data.value(key)
                data.add(key, when {
                    l == r || r == b -> l
                    l == b -> r
                    key in FREE_TEXT -> join(l, r, FREE_TEXT.getValue(key))
                    else -> l
                })
            }
            val photo = if (local.photo == base.photo) other.photo else local.photo
            return local.copy(data = data, photo = photo)
        }

        private fun join(l: JsonElement, r: JsonElement, separator: String): JsonElement {
            val a = if (l.isJsonNull) "" else l.asString.trim()
            val b = if (r.isJsonNull) "" else r.asString.trim()
            return when {
                a.contains(b, ignoreCase = true) -> l
                b.contains(a, ignoreCase = true) -> r
                else -> JsonPrimitive(a + separator + b)
            }
        }
    }

    private class RemoteRecord(val fileName: String, val etag: String?, val record: SyncRecord, val deleted: Boolean)

    private val states = HashMap<String, SyncState>()
    private var downloaded = 0
    private var uploaded = 0
    private var rerun = false

    /** Archivos con una versión remota aún sin aplicar: no se pueden sobrescribir en esta ronda. */
    private val postponed = HashSet<String>()

    suspend fun synchronize(): SyncResult {
        states.clear()
        postponed.clear()
        store.states().associateByTo(states) { it.uuid }
        val listing = HashMap(remote.list())
        val unreadable = HashSet<String>()

        pull(listing, unreadable)
        push(listing, unreadable)
        downloadPhotos(listing)
        return SyncResult(downloaded, uploaded, unreadable.size, rerun)
    }

    private fun postpone(r: RemoteRecord) {
        rerun = true
        postponed += r.fileName
    }

    private fun save(state: SyncState) {
        states[state.uuid] = state
        store.saveState(state)
    }

    private fun projected(r: SyncRecord) = r.copy(data = store.project(r.type, r.data))

    // ── Descarga ──

    private suspend fun pull(listing: Map<String, String?>, unreadable: MutableSet<String>) {
        val byFile = states.values.associateBy { it.fileName }
        val changed = mutableListOf<RemoteRecord>()
        for ((name, etag) in listing) {
            if (!name.endsWith(SyncCrypto.RECORD_EXT)) continue
            if (etag != null && byFile[name]?.etag == etag) continue
            val bytes = remote.get(name) ?: continue
            try {
                val json = JsonParser.parseString(String(crypto.decrypt(bytes, name), Charsets.UTF_8)).asJsonObject
                val record = SyncRecord.fromJson(json)
                require(crypto.recordFile(record.uuid) == name)
                changed += RemoteRecord(name, etag, record, json.get("deleted")?.asBoolean == true)
            } catch (_: Exception) {
                // Dañado o de una versión posterior: ni se aplica ni se sobrescribe
                unreadable += name
            }
        }

        val local = store.records().associateByTo(HashMap()) { it.uuid }
        changed.filter { !it.deleted }.sortedBy { it.record.type.ordinal }.forEach { applyChange(it, local, unreadable) }
        // Los borrados, de hijos a padres
        changed.filter { it.deleted }.sortedByDescending { it.record.type.ordinal }.forEach { r ->
            // Sin estado previo el registro viene de una copia restaurada: se recuperó a propósito,
            // así que se publica de nuevo en lugar de volver a borrarse
            if (states.containsKey(r.record.uuid)) {
                local.remove(r.record.uuid)?.let { store.delete(it); downloaded++ }
            }
            save(SyncState(r.record.uuid, r.record.type, r.fileName, r.etag, r.record, deleted = true))
        }
    }

    private fun applyChange(r: RemoteRecord, local: MutableMap<String, SyncRecord>, unreadable: MutableSet<String>) {
        val incoming = r.record
        val state = states[incoming.uuid]
        val current = local[incoming.uuid]
        val synced = SyncState(incoming.uuid, incoming.type, r.fileName, r.etag, incoming, deleted = false)

        if (current == null) {
            val deletedHere = state != null && !state.deleted
            val parentGone = incoming.parent != null && incoming.parent !in local
            if (deletedHere || (parentGone && states.containsKey(incoming.parent))) {
                // Borrado aquí (o su paciente): la subida publicará el borrado sobre esta versión
                save(synced)
                return
            }
            if (parentGone) {
                unreadable += r.fileName // su paciente o herida aún no ha llegado
                return
            }
            if (store.upsert(incoming, null)) {
                local[incoming.uuid] = projected(incoming)
                downloaded++
                save(synced)
            } else postpone(r)
            return
        }

        val remoteView = projected(incoming)
        val baseView = state?.takeIf { !it.deleted }?.let { projected(it.base) }
        val result = when {
            remoteView == current -> current
            baseView == current -> remoteView
            // Sin versión común (p. ej. tras restaurar una copia) se combina contra «vacío»
            else -> merge(baseView ?: SyncRecord(current.uuid, current.type, current.parent, JsonObject(), null), current, remoteView)
        }
        if (result != current) {
            if (!store.upsert(result, current)) { postpone(r); return }
            local[current.uuid] = result
            downloaded++
        }
        save(synced)
    }

    // ── Subida ──

    private suspend fun push(listing: MutableMap<String, String?>, unreadable: Set<String>) {
        val records = store.records()
        val present = records.map { it.uuid }.toSet()
        val usedPhotos = records.mapNotNull { it.photo }.toSet()

        for (record in records.sortedBy { it.type.ordinal }) {
            val name = crypto.recordFile(record.uuid)
            if (name in unreadable || name in postponed) continue
            val state = states[record.uuid]?.takeIf { !it.deleted }
            record.photo?.let { uploadPhoto(it, listing) }
            if (state != null && name in listing && projected(state.base) == record) continue

            // Conserva los campos que pudiera haber añadido una versión más nueva de la app
            val data = state?.base?.data?.deepCopy() ?: JsonObject()
            record.data.entrySet().forEach { (k, v) -> data.add(k, v) }
            val outgoing = record.copy(data = data)
            if (write(name, outgoing.toJson(), listing) { SyncState(record.uuid, record.type, name, it, outgoing, false) }) {
                state?.base?.photo?.let { if (it != record.photo) removePhoto(it, usedPhotos, listing) }
            }
        }

        states.values.filter { !it.deleted && it.uuid !in present && it.fileName !in unreadable && it.fileName !in postponed }
            .sortedByDescending { it.type.ordinal }
            .forEach { state ->
                val tombstone = SyncRecord(state.uuid, state.type, state.base.parent, JsonObject(), null)
                val json = tombstone.toJson().apply { addProperty("deleted", true) }
                if (write(state.fileName, json, listing) { state.copy(etag = it, base = tombstone, deleted = true) }) {
                    state.base.photo?.let { removePhoto(it, usedPhotos, listing) }
                }
            }
    }

    private suspend fun write(name: String, json: JsonObject, listing: MutableMap<String, String?>, state: (String?) -> SyncState): Boolean {
        val exists = name in listing
        return try {
            val etag = remote.put(name, crypto.encrypt(json.toString().toByteArray(), name), listing[name], create = !exists)
            listing[name] = etag
            save(state(etag))
            uploaded++
            true
        } catch (_: RemoteChangedException) {
            rerun = true // otro dispositivo se adelantó: la siguiente ronda lo combina
            false
        }
    }

    private suspend fun uploadPhoto(sha: String, listing: MutableMap<String, String?>) {
        val name = crypto.photoFile(sha)
        if (name in listing) return
        val bytes = store.readPhoto(sha) ?: return
        try {
            listing[name] = remote.put(name, crypto.encrypt(bytes, name), null, create = true)
        } catch (_: RemoteChangedException) {
            listing[name] = null // ya la subió otro dispositivo: el contenido es el mismo
        }
    }

    private suspend fun removePhoto(sha: String, used: Set<String>, listing: MutableMap<String, String?>) {
        val name = crypto.photoFile(sha)
        if (sha in used || name !in listing) return
        remote.remove(name)
        listing.remove(name)
    }

    private suspend fun downloadPhotos(listing: Map<String, String?>) {
        for (sha in store.missingPhotos()) {
            val name = crypto.photoFile(sha)
            if (name !in listing) continue
            val bytes = remote.get(name) ?: continue
            try {
                store.savePhoto(sha, crypto.decrypt(bytes, name))
            } catch (_: java.security.GeneralSecurityException) {
                // Foto dañada en el servidor: se vuelve a intentar en la próxima ronda
            }
        }
    }
}
