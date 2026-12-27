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

import android.content.Context
import com.ferlagod.miscuras.data.database.AppDatabase
import com.ferlagod.miscuras.data.entities.EvaluationEntity
import com.ferlagod.miscuras.data.entities.PatientEntity
import com.ferlagod.miscuras.data.entities.SyncPhotoEntity
import com.ferlagod.miscuras.data.entities.SyncStateEntity
import com.ferlagod.miscuras.data.entities.WoundEntity
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Callable

/** Traduce la base de datos local a registros sincronizables. Llamar siempre fuera del hilo principal. */
class RoomSyncStore(private val context: Context, private val db: AppDatabase) : SyncStore {

    private val gson = GsonBuilder().serializeNulls().create()
    private val patients = db.patientDao()
    private val sync = db.syncDao()

    /** Campos que solo tienen sentido en este dispositivo o que viajan aparte. */
    private val localFields = setOf("id", "uuid", "patientId", "woundId", "photoUri", "photoPath")

    private fun clean(path: String) = path.removePrefix("file://").removePrefix("file:")

    private fun json(entity: Any): JsonObject =
        gson.toJsonTree(entity).asJsonObject.apply { localFields.forEach { remove(it) } }

    private fun classOf(type: RecordType): Class<*> = when (type) {
        RecordType.PATIENT -> PatientEntity::class.java
        RecordType.WOUND -> WoundEntity::class.java
        RecordType.EVALUATION -> EvaluationEntity::class.java
    }

    override fun project(type: RecordType, data: JsonObject): JsonObject = json(gson.fromJson(data, classOf(type)))

    override fun records(): List<SyncRecord> = db.runInTransaction(Callable { runBlocking { readAll() } })

    /** Con [only] solo se convierte ese registro. */
    private suspend fun readAll(only: String? = null): List<SyncRecord> {
        sync.fillPatientUuids(); sync.fillWoundUuids(); sync.fillEvaluationUuids()
        val hashes = sync.photos().associate { it.path to it.sha }.toMutableMap()
        fun sha(path: String?): String? {
            val file = path?.takeIf { it.isNotBlank() }?.let { File(clean(it)) } ?: return null
            hashes[file.path]?.let { return it }
            if (!file.exists()) return null
            return sha256(file.readBytes()).also { hashes[file.path] = it; sync.savePhoto(SyncPhotoEntity(file.path, it)) }
        }
        val allPatients = patients.getAllPatientsSync()
        val allWounds = patients.getAllWoundsSync()
        val patientUuid = allPatients.associate { it.id to it.uuid!! }
        val woundUuid = allWounds.associate { it.id to it.uuid!! }
        return allPatients.filter { only == null || it.uuid == only }.map { SyncRecord(it.uuid!!, RecordType.PATIENT, null, json(it), sha(it.photoUri)) } +
            allWounds.filter { only == null || it.uuid == only }.map { SyncRecord(it.uuid!!, RecordType.WOUND, patientUuid[it.patientId], json(it), null) } +
            patients.getAllEvaluationsSync().filter { only == null || it.uuid == only }.map { SyncRecord(it.uuid!!, RecordType.EVALUATION, woundUuid[it.woundId], json(it), sha(it.photoPath)) }
    }

    override fun states(): List<SyncState> = sync.states().mapNotNull { s ->
        val base = SyncRecord.fromJson(JsonParser.parseString(s.base).asJsonObject)
        SyncState(s.uuid, base.type, s.fileName, s.etag, base, s.deleted)
    }

    override fun saveState(state: SyncState) =
        sync.saveState(SyncStateEntity(state.uuid, state.type.key, state.fileName, state.etag, state.base.toJson().toString(), state.deleted))

    override fun upsert(record: SyncRecord, expected: SyncRecord?): Boolean {
        var replacedPhoto: String? = null
        val saved = db.runInTransaction(Callable {
            runBlocking {
                // El profesional pudo editar el registro mientras se descargaba: no se pisa
                if (readAll(only = record.uuid).firstOrNull() != expected) return@runBlocking false
                when (record.type) {
                    RecordType.PATIENT -> {
                        val old = patients.getAllPatientsSync().find { it.uuid == record.uuid }
                        val path = photoPath(record.photo, old?.photoUri)
                        val entity = gson.fromJson(record.data, PatientEntity::class.java).copy(id = old?.id ?: 0, uuid = record.uuid, photoUri = path)
                        if (old == null) patients.insertPatient(entity) else patients.updatePatient(entity)
                        replacedPhoto = old?.photoUri?.takeIf { it != path }
                    }
                    RecordType.WOUND -> {
                        val old = patients.getAllWoundsSync().find { it.uuid == record.uuid }
                        val patientId = patients.getAllPatientsSync().find { it.uuid == record.parent }?.id ?: return@runBlocking false
                        val entity = gson.fromJson(record.data, WoundEntity::class.java).copy(id = old?.id ?: 0, uuid = record.uuid, patientId = patientId)
                        if (old == null) patients.insertWound(entity) else patients.updateWound(entity)
                    }
                    RecordType.EVALUATION -> {
                        val old = patients.getAllEvaluationsSync().find { it.uuid == record.uuid }
                        val woundId = patients.getAllWoundsSync().find { it.uuid == record.parent }?.id ?: return@runBlocking false
                        val path = photoPath(record.photo, old?.photoPath)
                        val entity = gson.fromJson(record.data, EvaluationEntity::class.java).copy(id = old?.id ?: 0, uuid = record.uuid, woundId = woundId, photoPath = path)
                        if (old == null) patients.insertEvaluation(entity) else patients.updateEvaluation(entity)
                        replacedPhoto = old?.photoPath?.takeIf { it != path }
                    }
                }
                true
            }
        })
        if (saved) replacedPhoto?.let(::deletePhotoFile)
        return saved
    }

    /** Ruta local de la foto [sha]; el archivo puede no estar todavía (ver [missingPhotos]). */
    private fun photoPath(sha: String?, currentPath: String?): String? {
        if (sha == null) return null
        val known = sync.photos()
        currentPath?.let { path -> if (known.any { it.path == clean(path) && it.sha == sha }) return path }
        val file = File(File(context.filesDir, "photos").apply { mkdirs() }, "SYNC_$sha.jpg")
        sync.savePhoto(SyncPhotoEntity(file.path, sha))
        return file.path
    }

    override fun delete(record: SyncRecord) {
        val photos = mutableListOf<String>()
        db.runInTransaction {
            runBlocking {
                when (record.type) {
                    RecordType.PATIENT -> patients.getAllPatientsSync().find { it.uuid == record.uuid }?.let { p ->
                        p.photoUri?.let { photos += it }
                        patients.getWoundsForPatientSync(p.id).forEach { w -> photos += patients.getEvaluationsForWoundSync(w.id).mapNotNull { it.photoPath } }
                        patients.deletePatientById(p.id)
                    }
                    RecordType.WOUND -> patients.getAllWoundsSync().find { it.uuid == record.uuid }?.let { w ->
                        photos += patients.getEvaluationsForWoundSync(w.id).mapNotNull { it.photoPath }
                        patients.deleteWoundById(w.id)
                    }
                    RecordType.EVALUATION -> patients.getAllEvaluationsSync().find { it.uuid == record.uuid }?.let { e ->
                        e.photoPath?.let { photos += it }
                        patients.deleteEvaluationById(e.id)
                    }
                }
            }
        }
        photos.forEach(::deletePhotoFile)
    }

    private fun usedPhotoPaths(): Set<String> = runBlocking {
        (patients.getAllPatientsSync().mapNotNull { it.photoUri } + patients.getAllEvaluationsSync().mapNotNull { it.photoPath })
            .map(::clean).toSet()
    }

    private fun deletePhotoFile(path: String) {
        val file = File(clean(path))
        if (file.path in usedPhotoPaths()) return // la misma imagen puede estar en dos registros
        file.delete()
        sync.deletePhoto(file.path)
    }

    override fun readPhoto(sha: String): ByteArray? =
        sync.photos().filter { it.sha == sha }.map { File(it.path) }.firstOrNull { it.exists() }?.readBytes()

    override fun savePhoto(sha: String, bytes: ByteArray) {
        if (sha256(bytes) != sha) return
        sync.photos().filter { it.sha == sha }.map { File(it.path) }.filter { !it.exists() }.forEach { target ->
            target.parentFile?.mkdirs()
            val tmp = File(target.path + ".tmp")
            tmp.writeBytes(bytes)
            tmp.renameTo(target)
        }
    }

    override fun missingPhotos(): Set<String> {
        val used = usedPhotoPaths()
        return sync.photos().filter { it.path in used && !File(it.path).exists() }.map { it.sha }.toSet()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
