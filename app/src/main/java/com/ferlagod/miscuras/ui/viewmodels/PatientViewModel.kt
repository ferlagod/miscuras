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
package com.ferlagod.miscuras.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.miscuras.data.dao.PatientDao
import com.ferlagod.miscuras.data.entities.EvaluationEntity
import com.ferlagod.miscuras.data.entities.PatientEntity
import com.ferlagod.miscuras.data.entities.WoundEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * ViewModel que gestiona la lista de pacientes y sus operaciones.
 */
class PatientViewModel(private val patientDao: PatientDao) : ViewModel() {

    private val _patients = MutableStateFlow<List<PatientEntity>>(emptyList())
    val patients: StateFlow<List<PatientEntity>> = _patients.asStateFlow()

    private val _currentPatientWounds = MutableStateFlow<List<WoundEntity>>(emptyList())
    val currentPatientWounds: StateFlow<List<WoundEntity>> = _currentPatientWounds.asStateFlow()

    private val _currentWoundEvaluations = MutableStateFlow<List<EvaluationEntity>>(emptyList())
    val currentWoundEvaluations: StateFlow<List<EvaluationEntity>> = _currentWoundEvaluations.asStateFlow()
    
    /** Estado de cura de las heridas activas, agrupado por herida y por paciente. */
    private val _cureStatus = MutableStateFlow<List<com.ferlagod.miscuras.data.models.WoundCureStatus>>(emptyList())
    val cureStatus: StateFlow<List<com.ferlagod.miscuras.data.models.WoundCureStatus>> = _cureStatus.asStateFlow()

    private val _currentWound = MutableStateFlow<WoundEntity?>(null)
    val currentWound: StateFlow<WoundEntity?> = _currentWound.asStateFlow()

    private val _agenda = MutableStateFlow<List<com.ferlagod.miscuras.data.models.AgendaItem>>(emptyList())
    val agenda: StateFlow<List<com.ferlagod.miscuras.data.models.AgendaItem>> = _agenda.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            patientDao.getAgenda()
                .catch { e -> e.printStackTrace() }
                .collect { _agenda.value = it }
        }
        viewModelScope.launch(Dispatchers.IO) {
            patientDao.getActiveWoundCureStatus()
                .catch { e -> e.printStackTrace() }
                .collect { _cureStatus.value = it }
        }
        viewModelScope.launch(Dispatchers.IO) {
            patientDao.getAllPatients()
                .catch { e -> e.printStackTrace() }
                .collect { list ->
                    _patients.value = list
                }
        }
    }

    private var woundsJob: Job? = null
    private var evaluationsJob: Job? = null
    private var woundJob: Job? = null

    fun loadWoundsForPatient(patientId: Long) {
        woundsJob?.cancel()
        woundsJob = viewModelScope.launch(Dispatchers.IO) {
            patientDao.getWoundsForPatient(patientId)
                .catch { e -> e.printStackTrace() }
                .collect { list ->
                    _currentPatientWounds.value = list
                }
        }
    }

    fun loadEvaluationsForWound(woundId: Long) {
        evaluationsJob?.cancel()
        woundJob?.cancel()
        // Vaciar el estado anterior para no mostrar (ni actuar sobre) la herida abierta previamente
        if (_currentWound.value?.id != woundId) {
            _currentWound.value = null
            _currentWoundEvaluations.value = emptyList()
        }
        // Observación reactiva: el alta/reapertura se refleja al instante
        woundJob = viewModelScope.launch(Dispatchers.IO) {
            patientDao.getWoundByIdFlow(woundId)
                .catch { e -> e.printStackTrace() }
                .collect { _currentWound.value = it }
        }
        evaluationsJob = viewModelScope.launch(Dispatchers.IO) {
            patientDao.getEvaluationsForWound(woundId)
                .catch { e -> e.printStackTrace() }
                .collect { list ->
                    _currentWoundEvaluations.value = list
                }
        }
    }

    fun addPatient(name: String, room: String, allergies: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            patientDao.insertPatient(PatientEntity(anonymizedName = name, roomNumber = room, allergies = allergies.ifBlank { null }))
        }
    }

    fun addWound(patientId: Long, woundName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            patientDao.insertWound(WoundEntity(patientId = patientId, name = woundName))
        }
    }

    fun updatePatientDetails(patient: PatientEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val previousPhoto = patientDao.getPatientById(patient.id)?.photoUri
            patientDao.updatePatient(patient)
            // Foto sustituida: borrar la anterior para no dejar imágenes clínicas huérfanas
            if (previousPhoto != null && previousPhoto != patient.photoUri) {
                try {
                    java.io.File(previousPhoto.removePrefix("file://").removePrefix("file:")).delete()
                } catch (e: Exception) { e.printStackTrace() }
            }
        }
    }

    fun deletePatient(patientId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val patient = patientDao.getPatientById(patientId)
            val wounds = patientDao.getWoundsForPatientSync(patientId)
            for (wound in wounds) {
                val evals = patientDao.getEvaluationsForWoundSync(wound.id)
                for (eval in evals) {
                    eval.photoPath?.let { path ->
                        try { java.io.File(path).delete() } catch (e: Exception) { e.printStackTrace() }
                    }
                }
            }
            patient?.photoUri?.let { uriStr ->
                try {
                    val cleanPath = when {
                        uriStr.startsWith("file://") -> uriStr.removePrefix("file://")
                        uriStr.startsWith("file:") -> uriStr.removePrefix("file:")
                        else -> uriStr
                    }
                    val file = java.io.File(cleanPath)
                    if (file.exists()) file.delete()
                } catch (e: Exception) { e.printStackTrace() }
            }
            patientDao.deletePatientById(patientId)
        }
    }

    fun deleteWound(woundId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val evals = patientDao.getEvaluationsForWoundSync(woundId)
            for (eval in evals) {
                eval.photoPath?.let { path ->
                    try { java.io.File(path).delete() } catch (e: Exception) { e.printStackTrace() }
                }
            }
            patientDao.deleteWoundById(woundId)
        }
    }

    fun deleteEvaluation(evaluationId: Long, photoPath: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            photoPath?.let { path ->
                try { java.io.File(path).delete() } catch (e: Exception) { e.printStackTrace() }
            }
            patientDao.deleteEvaluationById(evaluationId)
        }
    }

    fun reopenWound(woundId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val wound = patientDao.getWoundById(woundId)
            if (wound != null) {
                patientDao.updateWound(wound.copy(isDischarged = false, dischargedAt = null))
            }
        }
    }

    fun dischargeWound(woundId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val wound = patientDao.getWoundById(woundId)
            if (wound != null) {
                patientDao.updateWound(wound.copy(
                    isDischarged = true,
                    dischargedAt = System.currentTimeMillis()
                ))
            }
        }
    }
}
