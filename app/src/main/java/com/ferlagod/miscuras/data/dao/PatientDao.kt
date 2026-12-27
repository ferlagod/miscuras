/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.ferlagod.miscuras.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.ferlagod.miscuras.data.entities.EvaluationEntity
import com.ferlagod.miscuras.data.entities.PatientEntity
import com.ferlagod.miscuras.data.entities.WoundEntity
import kotlinx.coroutines.flow.Flow

@Dao
/**
 * Data Access Object (DAO) para interactuar con la tabla de pacientes.
 */
interface PatientDao {
    @Insert
    fun insertPatient(patient: PatientEntity): Long

    @Query("SELECT * FROM pacientes ORDER BY createdAt DESC")
    fun getAllPatients(): Flow<List<PatientEntity>>

    @Insert
    fun insertWound(wound: WoundEntity): Long

    @Query("SELECT * FROM heridas WHERE patientId = :patientId ORDER BY createdAt DESC")
    fun getWoundsForPatient(patientId: Long): Flow<List<WoundEntity>>
    
    @Query("SELECT * FROM heridas WHERE id = :woundId")
    fun getWoundById(woundId: Long): WoundEntity?

    @Query("SELECT * FROM heridas WHERE id = :woundId")
    fun getWoundByIdFlow(woundId: Long): Flow<WoundEntity?>

    /** Última evaluación e intervalo de cura de cada herida activa (para avisos de cura pendiente). */
    @Query("""
        SELECT h.id AS woundId, h.patientId AS patientId,
               e.timestamp AS lastEvaluationAt, e.cureIntervalHours AS cureIntervalHours
        FROM heridas h
        LEFT JOIN evaluaciones e ON e.id = (
            SELECT e2.id FROM evaluaciones e2 WHERE e2.woundId = h.id ORDER BY e2.timestamp DESC LIMIT 1
        )
        WHERE h.isDischarged = 0
    """)
    fun getActiveWoundCureStatus(): Flow<List<com.ferlagod.miscuras.data.models.WoundCureStatus>>

    /** Heridas activas con su paciente y su última cura, para la agenda y el recordatorio. */
    @Query("""
        SELECT h.id AS woundId, h.name AS woundName, p.anonymizedName AS patientName, p.roomNumber AS room,
               e.timestamp AS lastEvaluationAt, e.cureIntervalHours AS cureIntervalHours
        FROM heridas h
        JOIN pacientes p ON p.id = h.patientId
        LEFT JOIN evaluaciones e ON e.id = (
            SELECT e2.id FROM evaluaciones e2 WHERE e2.woundId = h.id ORDER BY e2.timestamp DESC LIMIT 1
        )
        WHERE h.isDischarged = 0
    """)
    fun getAgenda(): Flow<List<com.ferlagod.miscuras.data.models.AgendaItem>>

    @Insert
    fun insertEvaluation(evaluation: EvaluationEntity): Long

    @Query("SELECT * FROM evaluaciones WHERE woundId = :woundId ORDER BY timestamp ASC")
    fun getEvaluationsForWound(woundId: Long): Flow<List<EvaluationEntity>>

    @Query("SELECT * FROM evaluaciones WHERE woundId = :woundId ORDER BY timestamp DESC LIMIT 1")
    fun getLatestEvaluationForWound(woundId: Long): EvaluationEntity?

    // --- Backup/Restore Methods ---
    
    @Query("SELECT * FROM pacientes")
    suspend fun getAllPatientsSync(): @JvmSuppressWildcards List<PatientEntity>

    @Query("SELECT * FROM heridas")
    suspend fun getAllWoundsSync(): @JvmSuppressWildcards List<WoundEntity>

    @Query("SELECT * FROM evaluaciones")
    suspend fun getAllEvaluationsSync(): @JvmSuppressWildcards List<EvaluationEntity>

    @Query("DELETE FROM pacientes")
    suspend fun deleteAllPatients(): @JvmSuppressWildcards Int

    @Query("DELETE FROM heridas")
    suspend fun deleteAllWounds(): @JvmSuppressWildcards Int

    @Query("DELETE FROM evaluaciones")
    suspend fun deleteAllEvaluations(): @JvmSuppressWildcards Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPatients(patients: List<PatientEntity>): @JvmSuppressWildcards List<Long>

    @Update
    suspend fun updatePatient(patient: PatientEntity): @JvmSuppressWildcards Int



    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertWounds(wounds: List<WoundEntity>): @JvmSuppressWildcards List<Long>

    @Update
    suspend fun updateWound(wound: WoundEntity): @JvmSuppressWildcards Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvaluations(evaluations: List<EvaluationEntity>): @JvmSuppressWildcards List<Long>

    @Query("SELECT * FROM pacientes WHERE id = :patientId")
    suspend fun getPatientById(patientId: Long): @JvmSuppressWildcards PatientEntity?

    @Query("DELETE FROM pacientes WHERE id = :patientId")
    suspend fun deletePatientById(patientId: Long): @JvmSuppressWildcards Int

    @Query("DELETE FROM heridas WHERE id = :woundId")
    suspend fun deleteWoundById(woundId: Long): @JvmSuppressWildcards Int

    @Query("SELECT * FROM evaluaciones WHERE id = :evaluationId")
    suspend fun getEvaluationById(evaluationId: Long): @JvmSuppressWildcards EvaluationEntity?

    @Update
    suspend fun updateEvaluation(evaluation: EvaluationEntity): @JvmSuppressWildcards Int

    @Query("DELETE FROM evaluaciones WHERE id = :evaluationId")
    suspend fun deleteEvaluationById(evaluationId: Long): @JvmSuppressWildcards Int

    @Query("SELECT * FROM evaluaciones WHERE woundId = :woundId")
    suspend fun getEvaluationsForWoundSync(woundId: Long): @JvmSuppressWildcards List<EvaluationEntity>

    @Query("SELECT * FROM heridas WHERE patientId = :patientId")
    suspend fun getWoundsForPatientSync(patientId: Long): @JvmSuppressWildcards List<WoundEntity>
}
