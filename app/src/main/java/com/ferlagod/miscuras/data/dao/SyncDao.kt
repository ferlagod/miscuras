/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.ferlagod.miscuras.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ferlagod.miscuras.data.entities.SyncMetaEntity
import com.ferlagod.miscuras.data.entities.SyncPhotoEntity
import com.ferlagod.miscuras.data.entities.SyncStateEntity
import kotlinx.coroutines.flow.Flow

/** Acceso a los datos internos de la sincronización. Funciones bloqueantes: llamar fuera del hilo principal. */
@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_state")
    fun states(): List<SyncStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveState(state: SyncStateEntity)

    @Query("DELETE FROM sync_state")
    fun clearStates()

    @Query("SELECT * FROM sync_photos")
    fun photos(): List<SyncPhotoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun savePhoto(photo: SyncPhotoEntity)

    @Query("DELETE FROM sync_photos WHERE path = :path")
    fun deletePhoto(path: String)

    @Query("DELETE FROM sync_photos")
    fun clearPhotos()

    @Query("SELECT value FROM sync_meta WHERE name = :name")
    fun meta(name: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveMeta(meta: SyncMetaEntity)

    @Query("DELETE FROM sync_meta")
    fun clearMeta()

    /** Se emite con cualquier cambio en pacientes, heridas o evaluaciones. */
    @Query("SELECT (SELECT COUNT(*) FROM pacientes) + (SELECT COUNT(*) FROM heridas) + (SELECT COUNT(*) FROM evaluaciones)")
    fun observeChanges(): Flow<Int>

    // Registros sin identificador (creados antes de la v39 o restaurados de una copia antigua). Es
    // determinista: el mismo registro restaurado en dos dispositivos recibe el mismo identificador.
    @Query("UPDATE pacientes SET uuid = 'p-' || createdAt || '-' || id WHERE uuid IS NULL OR uuid = ''")
    fun fillPatientUuids(): Int

    @Query("UPDATE heridas SET uuid = 'w-' || createdAt || '-' || id WHERE uuid IS NULL OR uuid = ''")
    fun fillWoundUuids(): Int

    @Query("UPDATE evaluaciones SET uuid = 'e-' || timestamp || '-' || id WHERE uuid IS NULL OR uuid = ''")
    fun fillEvaluationUuids(): Int
}
