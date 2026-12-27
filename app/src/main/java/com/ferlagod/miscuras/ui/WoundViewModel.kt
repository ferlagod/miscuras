/*
 * Mis Curas
 * Copyright (C) 2026 Fernando Lago (ferlagod)
 *
 * Este programa es software libre: puede redistribuirlo y/o modificarlo
 * bajo los términos de la Licencia Pública General GNU publicada por
 * la Free Software Foundation, ya sea la versión 3 de la Licencia, o
 * (a su elección) cualquier versión posterior.
 */
package com.ferlagod.miscuras.ui

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.miscuras.data.dao.PatientDao
import com.ferlagod.miscuras.domain.usecase.EvaluateWoundUseCase
import com.ferlagod.miscuras.data.repository.FeedbackRepository
import com.ferlagod.miscuras.data.database.AppDatabase
import com.ferlagod.miscuras.data.entities.ApositoEntity
import com.ferlagod.miscuras.data.entities.EvaluationEntity
import com.ferlagod.miscuras.data.repository.ApositosRepository
import com.ferlagod.miscuras.domain.rules.RulesEngine
import com.ferlagod.miscuras.domain.BackupService
import com.ferlagod.miscuras.domain.BackupState
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ferlagod.miscuras.R

/**
 * Enumera los pasos del asistente de evaluación de heridas.
 */
enum class WizardStep(val progress: Float) {
    ETIOLOGY(0.20f),
    SIZE_AND_LOCATION(0.40f),
    EXUDATE(0.60f),
    EDGES(0.80f),
    INFECTION(1.0f)
}

/**
 * Estado unificado de la UI para la pantalla de evaluación de heridas.
 * Toda la información necesaria para renderizar la pantalla vive aquí
 * de forma inmutable.
 */

data class WizardState(
    val currentWizardStep: WizardStep = WizardStep.ETIOLOGY,
    val selectedEtiology: String = "",
    val selectedLecho: String = "",
    // Los valores clínicos empiezan sin seleccionar: deben valorarse explícitamente
    val selectedExudado: String = "",
    val selectedExudateType: String = "",
    val selectedInfeccion: Boolean = false,
    val woundLength: String = "",
    val woundWidth: String = "",
    val woundDepth: String = "",
    val hasCavitation: Boolean = false,
    val cavitationDetails: String = "",
    val specialLocation: String = "Ninguno",
    val infectionGerm: String = "Desconocido",
    val selectedBordes: String = "",
    val selectedPerilesional: String = "",
    val painLevel: Float = 0f,
    val photoPath: String? = null,
    val notes: String = "",
    /** Fecha de la cura si no es la actual (cura registrada más tarde o evaluación editada). */
    val evaluationDate: Long? = null,
    // Datos del paciente relevantes para la seguridad (vacíos en evaluación rápida)
    val patientAllergies: String = "",
    val patientHistory: String = ""
) {
    val isPielIntacta: Boolean get() = selectedLecho == "Piel Intacta (Prevención)"

    /** Indica si el paso tiene todos los datos obligatorios. */
    fun isStepComplete(step: WizardStep): Boolean = when (step) {
        WizardStep.ETIOLOGY -> selectedEtiology.isNotEmpty() && selectedLecho.isNotEmpty()
        WizardStep.SIZE_AND_LOCATION -> true
        WizardStep.EXUDATE -> selectedExudado.isNotEmpty() && (selectedExudado == "Nulo" || selectedExudateType.isNotEmpty())
        WizardStep.EDGES -> selectedBordes.isNotEmpty() && selectedPerilesional.isNotEmpty()
        WizardStep.INFECTION -> true
    }

    /** Copia persistible en SavedStateHandle: la evaluación sobrevive al cierre del proceso en segundo plano. */
    fun toBundle(): android.os.Bundle = android.os.Bundle().apply {
        putString("step", currentWizardStep.name)
        putString("etiology", selectedEtiology)
        putString("lecho", selectedLecho)
        putString("exudado", selectedExudado)
        putString("exudateType", selectedExudateType)
        putBoolean("infeccion", selectedInfeccion)
        putString("length", woundLength)
        putString("width", woundWidth)
        putString("depth", woundDepth)
        putBoolean("hasCavitation", hasCavitation)
        putString("cavitationDetails", cavitationDetails)
        putString("location", specialLocation)
        putString("germ", infectionGerm)
        putString("bordes", selectedBordes)
        putString("perilesional", selectedPerilesional)
        putFloat("pain", painLevel)
        putString("photo", photoPath)
        putString("notes", notes)
        evaluationDate?.let { putLong("date", it) }
    }

    companion object {
        /** Las alergias y antecedentes no se guardan: se releen siempre de la ficha del paciente. */
        fun fromBundle(b: android.os.Bundle): WizardState {
            val d = WizardState()
            return WizardState(
                currentWizardStep = WizardStep.entries.find { it.name == b.getString("step") } ?: d.currentWizardStep,
                selectedEtiology = b.getString("etiology", d.selectedEtiology),
                selectedLecho = b.getString("lecho", d.selectedLecho),
                selectedExudado = b.getString("exudado", d.selectedExudado),
                selectedExudateType = b.getString("exudateType", d.selectedExudateType),
                selectedInfeccion = b.getBoolean("infeccion", d.selectedInfeccion),
                woundLength = b.getString("length", d.woundLength),
                woundWidth = b.getString("width", d.woundWidth),
                woundDepth = b.getString("depth", d.woundDepth),
                hasCavitation = b.getBoolean("hasCavitation", d.hasCavitation),
                cavitationDetails = b.getString("cavitationDetails", d.cavitationDetails),
                specialLocation = b.getString("location", d.specialLocation),
                infectionGerm = b.getString("germ", d.infectionGerm),
                selectedBordes = b.getString("bordes", d.selectedBordes),
                selectedPerilesional = b.getString("perilesional", d.selectedPerilesional),
                painLevel = b.getFloat("pain", d.painLevel),
                photoPath = b.getString("photo"),
                notes = b.getString("notes", d.notes),
                evaluationDate = if (b.containsKey("date")) b.getLong("date") else null
            )
        }
    }

    /** Evaluación lista para buscar recomendación. */
    val isComplete: Boolean
        get() = if (isPielIntacta) isStepComplete(WizardStep.ETIOLOGY)
                else WizardStep.entries.all { isStepComplete(it) }
}

/**
 * Representa el estado actual de una evaluación de herida.
 */
data class EvaluationState(
    val bradenScore: Int? = null,
    val resvechScore: Int? = null,
    val cureIntervalHours: Int? = null,
    val familiaRecomendada: String? = null,
    val productos: List<ApositoEntity> = emptyList(),
    val selectedTreatmentProducts: Set<String> = emptySet(),
    val cureFrequency: String? = null,
    val showResults: Boolean = false,
    val isLoading: Boolean = false,
    val isSaved: Boolean = false,
    val noMatchFound: Boolean = false,
    val safetyAlerts: List<com.ferlagod.miscuras.domain.rules.SafetyAlert> = emptyList(),
    val aiResponse: String? = null,
    val isAiLoading: Boolean = false,
    val aiFailed: Boolean = false,
    /** Fecha de la evaluación anterior de la que se han copiado los datos. */
    val copiedFrom: Long? = null,
    /** Evaluación guardada que se está corrigiendo (null si es nueva). */
    val editingId: Long? = null
)

/**
 * Representa el estado de la configuración de la aplicación (idioma, tema, etc.).
 */
data class ConfigState(
    val showSplash: Boolean = true,
    val showArMeasure: Boolean = false,
    val showBraden: Boolean = false,
    val showResvech: Boolean = false,
    val showGlossary: Boolean = false,
    val currentLanguage: String = "es",
    val currentTheme: String = "system",
    val showAddProductDialog: Boolean = false,
    val isFormSubmitting: Boolean = false,
    val formResultMsg: String? = null,
    val formSuccess: Boolean = false,
    val hasSeenDisclaimer: Boolean = false,
    val isExpertMode: Boolean = false
)
/**
 * ViewModel principal para el flujo de evaluación de heridas.
 * Gestiona el estado de la UI ([WoundUiState]), procesa la lógica de negocio, reglas clínicas y obtiene recomendaciones desde el repositorio.
 */
class WoundViewModel(
    private val patientDao: PatientDao,
    private val sharedPrefs: SharedPreferences,
    private val repository: ApositosRepository,
    private val evaluateWoundUseCase: EvaluateWoundUseCase,
    private val feedbackRepository: FeedbackRepository,
    private val backupService: BackupService,
    private val savedState: androidx.lifecycle.SavedStateHandle
) : ViewModel() {

    private var restoredFromProcessDeath = false

    /** Herida que se está evaluando (null en evaluación rápida). */
    private var activeWoundId: Long? = null

    private val _wizardState = MutableStateFlow(WizardState())
    val wizardState: StateFlow<WizardState> = _wizardState.asStateFlow()

    private val _evaluationState = MutableStateFlow(EvaluationState())
    val evaluationState: StateFlow<EvaluationState> = _evaluationState.asStateFlow()

    private val _configState = MutableStateFlow(ConfigState())
    val configState: StateFlow<ConfigState> = _configState.asStateFlow()

    private var aiJob: kotlinx.coroutines.Job? = null
    private var saveJob: kotlinx.coroutines.Job? = null

    /** Foto tomada en la evaluación en curso que aún no pertenece a ninguna evaluación guardada. */
    private var pendingPhotoPath: String?
        get() = savedState.get<String>(KEY_PENDING_PHOTO)
        set(value) { savedState[KEY_PENDING_PHOTO] = value }

    private val _backupState = MutableStateFlow<BackupState>(BackupState.Idle)
    val backupState: StateFlow<BackupState> = _backupState.asStateFlow()

    init {
        // Restaurar la evaluación en curso si Android cerró el proceso en segundo plano
        savedState.get<android.os.Bundle>(KEY_WIZARD)?.let { saved ->
            val restored = WizardState.fromBundle(saved)
            _wizardState.value = restored
            restoredFromProcessDeath = restored != WizardState()
            activeWoundId = savedState.get<Long>(KEY_WOUND_ID)
            _evaluationState.value = EvaluationState(
                bradenScore = savedState.get<Int>(KEY_BRADEN),
                resvechScore = savedState.get<Int>(KEY_RESVECH),
                selectedTreatmentProducts = savedState.get<ArrayList<String>>(KEY_PRODUCTS)?.toSet().orEmpty(),
                copiedFrom = savedState.get<Long>(KEY_COPIED_FROM),
                editingId = savedState.get<Long>(KEY_EDITING)
            )
            viewModelScope.launch(Dispatchers.IO) { refreshPatientSafetyData() }
        }
        viewModelScope.launch {
            _wizardState.collect { savedState[KEY_WIZARD] = it.toBundle() }
        }
        viewModelScope.launch {
            _evaluationState.collect {
                savedState[KEY_BRADEN] = it.bradenScore
                savedState[KEY_RESVECH] = it.resvechScore
                savedState[KEY_PRODUCTS] = ArrayList(it.selectedTreatmentProducts)
                savedState[KEY_COPIED_FROM] = it.copiedFrom
                savedState[KEY_EDITING] = it.editingId
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val savedLang = sharedPrefs.getString("language", "es") ?: "es"
            val savedTheme = sharedPrefs.getString("theme", "system") ?: "system"
            val disclaimerSeen = sharedPrefs.getBoolean("has_seen_disclaimer", false)
            _configState.update { 
                it.copy(
                    currentLanguage = savedLang, 
                    currentTheme = savedTheme,
                    hasSeenDisclaimer = disclaimerSeen
                ) 
            }
            
            // Forzar inicialización y carga de la BD mientras se muestra el splash
            repository.preCargarBaseDeDatos()
            
            _configState.update { it.copy(showSplash = false) }
        }
    }

    /** Datos con los que se abrió la evaluación, para detectar cambios sin guardar. */
    private var baseline: WizardState = WizardState()
    private var baselineScores: Pair<Int?, Int?> = null to null
    private var baselineProducts: Set<String> = emptySet()

    /** Indica si se perdería algo al salir de la evaluación sin guardar. */
    fun hasUnsavedChanges(): Boolean {
        val eval = _evaluationState.value
        if ((eval.bradenScore to eval.resvechScore) != baselineScores || pendingPhotoPath != null) return true
        if (eval.showResults && eval.selectedTreatmentProducts != baselineProducts) return true
        if (restoredFromProcessDeath) return true
        val base = baseline
        val w = _wizardState.value
        return w.copy(
            currentWizardStep = base.currentWizardStep,
            patientAllergies = base.patientAllergies,
            patientHistory = base.patientHistory
        ) != base
    }

    /** Relee de la base de datos las alergias y antecedentes del paciente de la herida activa. */
    private suspend fun refreshPatientSafetyData() {
        val woundId = activeWoundId ?: return
        val patient = patientDao.getWoundById(woundId)?.let { patientDao.getPatientById(it.patientId) }
        if (activeWoundId != woundId) return // se abrió otra herida mientras se leía
        _wizardState.update {
            it.copy(
                patientAllergies = patient?.allergies.orEmpty(),
                patientHistory = listOfNotNull(patient?.medicalHistory, patient?.medication).joinToString(" ")
            )
        }
    }

    companion object {
        private const val KEY_WIZARD = "wizard"
        private const val KEY_PENDING_PHOTO = "pending_photo"
        private const val KEY_WOUND_ID = "wound_id"
        private const val KEY_BRADEN = "braden"
        private const val KEY_RESVECH = "resvech"
        private const val KEY_PRODUCTS = "products"
        private const val KEY_COPIED_FROM = "copied_from"
        private const val KEY_EDITING = "editing_id"

        val opcionesEtiologia = listOf("Indeterminada", "Pie Diabético", "Quemadura", "Quirúrgica", "Traumática", "UPP", "Úlcera Arterial", "Úlcera Venosa")
        val opcionesLecho = listOf("Necrosis", "Esfacelo", "Granulación", "Epitelización", "Piel Intacta (Prevención)")
        val opcionesExudado = listOf("Nulo", "Bajo", "Moderado", "Alto")
        val opcionesTipoExudado = listOf("Seroso", "Turbio", "Purulento", "Hemorrágico", "Serohemorrágico")
        val opcionesBordes = listOf("Sanos/Íntegros", "Macerados", "Descamativos", "Hiperqueratósicos", "Socavados", "Epibólicos (enrollados)")
        val opcionesPerilesional = listOf("Sana", "Macerada", "Descamativa", "Eccematosa", "Eritematosa")
    }

    /**
     * Navegación del asistente (Wizard)
     */
    fun nextStep() {
        val current = _wizardState.value.currentWizardStep
        val values = WizardStep.entries
        
        val nextOrdinal = current.ordinal + 1
        if (nextOrdinal >= values.size) return
        
        val nextStep = values[nextOrdinal]
        val wizard = _wizardState.value
        if (!wizard.isStepComplete(current)) return
        
        // Branching logic
        if (current == WizardStep.ETIOLOGY && wizard.selectedLecho == "Piel Intacta (Prevención)") {
            buscarAposito()
            return
        }
        
        _wizardState.update { it.copy(currentWizardStep = nextStep) }
    }

    fun previousStep() {
        if (_evaluationState.value.showResults) {
            _evaluationState.update { it.copy(showResults = false) }
            return
        }
        val current = _wizardState.value.currentWizardStep
        val values = WizardStep.entries
        
        val prevOrdinal = current.ordinal - 1
        if (prevOrdinal < 0) return
        
        var prevStep = values[prevOrdinal]
        val wizard = _wizardState.value
        val eval = _evaluationState.value
        val config = _configState.value
        
        // Reverse branching logic
        if (current == WizardStep.INFECTION && wizard.selectedLecho == "Piel Intacta (Prevención)") {
            prevStep = WizardStep.ETIOLOGY
        }
        
        _wizardState.update { it.copy(currentWizardStep = prevStep) }
    }

    /**
     * Actualiza la etiología seleccionada.
     */
    fun onEtiologyChanged(etiology: String) {
        _wizardState.update { it.copy(selectedEtiology = etiology) }
    }

    /**
     * Actualiza el estado clínico del lecho de la herida seleccionado.
     * @param lecho El nuevo estado del lecho.
     */
    fun onLechoChanged(lecho: String) {
        _wizardState.update { 
            if (lecho == "Piel Intacta (Prevención)") {
                it.copy(
                    selectedLecho = lecho, selectedExudado = "Nulo", selectedExudateType = "",
                    selectedInfeccion = false, infectionGerm = "Desconocido",
                    selectedBordes = "Sanos/Íntegros", selectedPerilesional = "Sana"
                )
            } else if (it.isPielIntacta) {
                // Los valores que rellenó «Piel Intacta» no son una valoración: hay que volver a elegirlos
                it.copy(selectedLecho = lecho, selectedExudado = "", selectedBordes = "", selectedPerilesional = "")
            } else {
                it.copy(selectedLecho = lecho)
            }
        }
    }

    /**
     * Actualiza el nivel de exudado de la herida seleccionado.
     * @param exudado El nuevo nivel de exudado.
     */
    fun onExudadoChanged(exudado: String) {
        // Sin exudado no hay tipo de exudado que valorar
        _wizardState.update { it.copy(selectedExudado = exudado, selectedExudateType = if (exudado == "Nulo") "" else it.selectedExudateType) }
    }

    /** Vuelve al asistente en un paso concreto (para corregir un dato desde el resumen). */
    fun goToStep(step: WizardStep) {
        _evaluationState.update { it.copy(showResults = false) }
        _configState.update { it.copy(isExpertMode = false) }
        _wizardState.update { it.copy(currentWizardStep = step) }
    }

    fun onExudateTypeChanged(type: String) {
        _wizardState.update { it.copy(selectedExudateType = type) }
    }

    /**
     * Actualiza si la herida presenta signos clínicos de infección.
     * @param infeccion Verdadero si hay signos de infección, falso en caso contrario.
     */
    fun onInfeccionChanged(infeccion: Boolean) {
        _wizardState.update { 
            it.copy(
                selectedInfeccion = infeccion,
                infectionGerm = if (!infeccion) "Desconocido" else it.infectionGerm
            )
        }
    }

    fun onWoundLengthChanged(length: String) {
        _wizardState.update { it.copy(woundLength = length) }
    }

    fun onWoundWidthChanged(width: String) {
        _wizardState.update { it.copy(woundWidth = width) }
    }

    fun onWoundDepthChanged(depth: String) {
        _wizardState.update { it.copy(woundDepth = depth) }
    }

    fun onHasCavitationChanged(hasCavitation: Boolean) {
        _wizardState.update { it.copy(hasCavitation = hasCavitation) }
    }

    fun onCavitationDetailsChanged(details: String) {
        _wizardState.update { it.copy(cavitationDetails = details) }
    }

    fun onSpecialLocationChanged(location: String) {
        _wizardState.update { it.copy(specialLocation = location) }
    }



    fun showGlossary() {
        _configState.update { it.copy(showGlossary = true) }
    }

    fun hideGlossary() {
        _configState.update { it.copy(showGlossary = false) }
    }

    fun showArMeasure() {
        _configState.update { it.copy(showArMeasure = true) }
    }

    fun hideArMeasure() {
        _configState.update { it.copy(showArMeasure = false) }
    }

    fun showBraden() {
        _configState.update { it.copy(showBraden = true) }
    }

    fun hideBraden() {
        _configState.update { it.copy(showBraden = false) }
    }

    fun onNotesChanged(notes: String) {
        _wizardState.update { it.copy(notes = notes) }
    }

    /** null = ahora. Nunca se admite una fecha futura: falsearía el aviso de la próxima cura. */
    fun onEvaluationDateChanged(date: Long?) {
        _wizardState.update { it.copy(evaluationDate = date?.coerceAtMost(System.currentTimeMillis())) }
    }

    fun onPainLevelChanged(pain: Float) {
        _wizardState.update { it.copy(painLevel = pain) }
    }

    fun onArMeasured(lengthCm: Float, widthCm: Float) {
        val lengthStr = String.format(java.util.Locale.US, "%.1f", lengthCm)
        val widthStr = String.format(java.util.Locale.US, "%.1f", widthCm)
        _wizardState.update { 
            it.copy(
                woundLength = lengthStr, 
                woundWidth = widthStr
            ) 
        }
        _configState.update { it.copy(showArMeasure = false) }
    }

    fun onInfectionGermChanged(germ: String) {
        _wizardState.update { it.copy(infectionGerm = germ) }
    }

    fun onBordesChanged(bordes: String) {
        _wizardState.update { it.copy(selectedBordes = bordes) }
    }

    fun onPerilesionalChanged(peri: String) {
        _wizardState.update { it.copy(selectedPerilesional = peri) }
    }

    fun onBradenScoreUpdated(score: Int) {
        _evaluationState.update { it.copy(bradenScore = score) }
    }

    fun onResvechScoreUpdated(score: Int) {
        _evaluationState.update { it.copy(resvechScore = score) }
    }

    fun showResvech() {
        _configState.update { it.copy(showResvech = true) }
    }

    fun hideResvech() {
        _configState.update { it.copy(showResvech = false) }
    }

    /**
     * Genera un resumen clínico estructurado basado en los criterios TIME
     */
    fun generarResumenEvolutivo(productoSeleccionado: String, context: android.content.Context): String {
        val wizard = _wizardState.value
        val tr = { term: String -> ClinicalTermMapper.translateClinicalTerm(term, context) }
        val eval = _evaluationState.value
        val infText = if (wizard.selectedInfeccion) String.format(context.getString(R.string.rep_inf_yes_format), tr(wizard.infectionGerm)) else context.getString(R.string.no)
        val tamaño = if (wizard.woundLength.isNotEmpty() && wizard.woundWidth.isNotEmpty()) {
            val depthStr = if (wizard.woundDepth.isNotEmpty()) " x ${wizard.woundDepth}" else ""
            "${wizard.woundLength} x ${wizard.woundWidth}$depthStr cm"
        } else {
            context.getString(R.string.rep_unspecified)
        }
        
        val aiPlan = listOfNotNull(
            eval.familiaRecomendada?.let { ClinicalTermMapper.translateFamilies(it, context) },
            eval.cureFrequency?.let { context.getString(R.string.frequency_format, tr(it)) },
            eval.aiResponse
        ).joinToString("\n").ifEmpty { context.getString(R.string.rep_pending) }

        val bradenText = if (eval.bradenScore != null) {
            val riskText = when {
                eval.bradenScore >= 19 -> context.getString(R.string.braden_risk_none)
                eval.bradenScore >= 15 -> context.getString(R.string.braden_risk_low)
                eval.bradenScore in 13..14 -> context.getString(R.string.braden_risk_moderate)
                eval.bradenScore in 10..12 -> context.getString(R.string.braden_risk_high)
                else -> context.getString(R.string.braden_risk_very_high)
            }
            "\n            ${context.getString(R.string.rep_braden_title)}\n            ${String.format(context.getString(R.string.rep_braden_score_format), eval.bradenScore, riskText)}\n"
        } else ""

        val bradenPrevencion = if (eval.bradenScore != null && eval.bradenScore <= 12) {
            "\n            ${context.getString(R.string.rep_braden_preventive_title)}\n            ${context.getString(R.string.rep_braden_preventive_text)}\n"
        } else ""

        return """
            ${context.getString(R.string.rep_timers_title)}
            ${context.getString(R.string.etiology_label)}: ${tr(wizard.selectedEtiology)}
            ${context.getString(R.string.rep_tissue)}${tr(wizard.selectedLecho)}
            ${context.getString(R.string.rep_infection)}$infText
            ${context.getString(R.string.rep_moisture)}${tr(wizard.selectedExudado)}${if (wizard.selectedExudateType.isNotBlank()) " (${tr(wizard.selectedExudateType)})" else ""}
            ${String.format(context.getString(R.string.rep_edges_format), tr(wizard.selectedBordes), tr(wizard.selectedPerilesional))}
            ${String.format(context.getString(R.string.rep_pain_format), wizard.painLevel.toInt())}
            ${String.format(context.getString(R.string.rep_size_format), tamaño)}${if (wizard.hasCavitation) "\n            ${context.getString(R.string.rep_cavitation_format, if (wizard.cavitationDetails.isNotEmpty()) wizard.cavitationDetails else context.getString(R.string.yes))}" else ""}
            ${String.format(context.getString(R.string.rep_location_format), tr(wizard.specialLocation))}$bradenText

            ${context.getString(R.string.rep_plan_title)}
            $aiPlan$bradenPrevencion

            ${context.getString(R.string.rep_product_title)}
            - $productoSeleccionado
        """.trimIndent()
    }
    /**
     * Ejecuta la búsqueda de apósitos basados en los parámetros clínicos
     * actuales almacenados en el estado de la UI.
     */
    fun buscarAposito() {
        if (!_wizardState.value.isComplete) return
        _evaluationState.update { it.copy(isLoading = true, noMatchFound = false) }
        aiJob?.cancel()

        viewModelScope.launch(Dispatchers.IO) {
            // Seguridad: nunca recomendar con alergias sin cargar o desactualizadas
            refreshPatientSafetyData()
            val wizardSnapshot = _wizardState.value
            val result = evaluateWoundUseCase.getClinicalRecommendation(wizardSnapshot)

            if (result.familiaRecomendada != null) {
                val nombresDisponibles = result.productos.map { it.nombreComercial }.toSet()
                _evaluationState.update {
                    it.copy(
                        // Conservar solo productos seleccionados que siguen en la recomendación actual
                        selectedTreatmentProducts = it.selectedTreatmentProducts.intersect(nombresDisponibles),
                        familiaRecomendada = result.familiaRecomendada,
                        cureFrequency = result.cureFrequency,
                        cureIntervalHours = result.cureIntervalHours,
                        productos = result.productos,
                        safetyAlerts = result.safetyAlerts,
                        showResults = true,
                        isLoading = false,
                        noMatchFound = result.productos.isEmpty(),
                        aiResponse = null,
                        aiFailed = false,
                        isAiLoading = false
                    )
                }
            } else {
                _evaluationState.update {
                    it.copy(
                        familiaRecomendada = null,
                        cureFrequency = null,
                        // Sin recomendación no hay pauta: no arrastrar el intervalo ni la
                        // explicación de una búsqueda anterior a la evaluación que se guarde
                        cureIntervalHours = null,
                        productos = emptyList(),
                        selectedTreatmentProducts = emptySet(),
                        safetyAlerts = result.safetyAlerts,
                        showResults = true,
                        isLoading = false,
                        noMatchFound = true,
                        aiResponse = null,
                        aiFailed = false,
                        isAiLoading = false
                    )
                }
            }
        }
    }

    /** Pide la explicación educativa a la IA. Solo a petición: implica enviar datos clínicos a Google. */
    fun requestAiExplanation() {
        val families = _evaluationState.value.familiaRecomendada ?: return
        if (_evaluationState.value.isAiLoading) return
        val snapshot = _wizardState.value
        _evaluationState.update { it.copy(isAiLoading = true, aiFailed = false) }
        aiJob?.cancel()
        aiJob = viewModelScope.launch(Dispatchers.IO) {
            val respuesta = evaluateWoundUseCase.getAiExplanation(snapshot, families, _configState.value.currentLanguage)
            // Una respuesta tardía de una búsqueda anterior no debe sobrescribir la actual
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == true) {
                _evaluationState.update { it.copy(aiResponse = respuesta, aiFailed = respuesta == null, isAiLoading = false) }
            }
        }
    }

    /**
     * Reinicia el estado de resultados, regresando al usuario
     * a la vista de selección/evaluación.
     */
    fun volverASeleccion() {
        _wizardState.update {
            it.copy(currentWizardStep = WizardStep.ETIOLOGY)
        }
        _evaluationState.update {
            it.copy(
                showResults = false,
                familiaRecomendada = null,
                cureFrequency = null,
                productos = emptyList(),
                selectedTreatmentProducts = emptySet(),
                noMatchFound = false
            )
        }
    }

    /**
     * Cambia el idioma de la aplicación de forma persistente.
     * @param lang Código de idioma (ej. "es", "en", "pt").
     */
    fun changeLanguage(lang: String) {
        sharedPrefs.edit().putString("language", lang).apply()
        _configState.update { it.copy(currentLanguage = lang) }
        androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(androidx.core.os.LocaleListCompat.forLanguageTags(lang))
    }

    /**
     * Cambia el tema de la aplicación de forma persistente.
     * @param theme Código del tema ("light", "dark", "system").
     */
    fun changeTheme(theme: String) {
        sharedPrefs.edit().putString("theme", theme).apply()
        _configState.update { it.copy(currentTheme = theme) }
    }

    /**
     * Marca el disclaimer como aceptado para que no vuelva a aparecer.
     */
    fun acceptDisclaimer() {
        sharedPrefs.edit().putBoolean("has_seen_disclaimer", true).apply()
        _configState.update { it.copy(hasSeenDisclaimer = true) }
    }

    /**
     * Muestra u oculta el diálogo para sugerir productos.
     */
    fun setAddProductDialogVisibility(show: Boolean) {
        _configState.update { it.copy(showAddProductDialog = show) }
    }

    /**
     * Limpia el mensaje de resultado del formulario (por ej. al cerrar el Snackbar).
     */
    fun clearFormResultMsg() {
        _configState.update { it.copy(formResultMsg = null, formSuccess = false) }
    }

    /**
     * Envía la sugerencia del producto mediante la API de FormSubmit.
     */
    fun submitProductSuggestion(
        name: String,
        isHealthProfessional: Boolean,
        belongsToLaboratory: Boolean,
        productName: String,
        woundBed: String,
        exudateLevel: String,
        otherSuggestions: String,
        context: android.content.Context
    ) {
        _configState.update { it.copy(isFormSubmitting = true, formResultMsg = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val payload = com.ferlagod.miscuras.network.FormPayload(
                name = name,
                is_health_professional = if (isHealthProfessional) "Sí" else "No",
                belongs_to_laboratory = if (belongsToLaboratory) "Sí" else "No",
                product_name = productName,
                wound_bed = woundBed,
                exudate_level = exudateLevel,
                other_suggestions = otherSuggestions
            )
            
            val result = feedbackRepository.submitProductSuggestion(payload)
            
            if (result.isSuccess) {
                _configState.update {
                    it.copy(
                        isFormSubmitting = false,
                        showAddProductDialog = false,
                        formResultMsg = context.getString(R.string.form_success_msg),
                        formSuccess = true
                    )
                }
            } else {
                val error = result.exceptionOrNull()
                _configState.update {
                    it.copy(
                        isFormSubmitting = false,
                        formResultMsg = "${context.getString(R.string.form_error_msg)}\nException: ${error?.localizedMessage}",
                        formSuccess = false
                    )
                }
            }
        }
    }

    fun saveEvaluation(woundId: Long) {
        // Evitar evaluaciones duplicadas por pulsar varias veces "Guardar" antes de salir de la pantalla
        if (saveJob?.isActive == true || _evaluationState.value.isSaved) return
        val wizard = _wizardState.value
        val eval = _evaluationState.value
        // La foto pasa a pertenecer a la evaluación guardada: ya no se debe borrar como huérfana
        pendingPhotoPath = null
        saveJob = viewModelScope.launch(Dispatchers.IO) {
            // Al corregir una evaluación se conservan su id y, si no se cambia, su fecha y explicación
            val original = eval.editingId?.let { patientDao.getEvaluationById(it) }
            val treatment = "${eval.familiaRecomendada ?: ""}\n\nPauta recomendada: ${eval.cureFrequency ?: ""}"
            val evaluation = EvaluationEntity(
                id = original?.id ?: 0,
                woundId = original?.woundId ?: woundId,
                timestamp = wizard.evaluationDate ?: original?.timestamp ?: System.currentTimeMillis(),
                length = wizard.woundLength,
                width = wizard.woundWidth,
                depth = wizard.woundDepth,
                hasCavitation = wizard.hasCavitation,
                cavitationDetails = wizard.cavitationDetails,
                etiology = wizard.selectedEtiology,
                bedState = wizard.selectedLecho,
                exudateLevel = wizard.selectedExudado,
                exudateType = wizard.selectedExudateType,
                infection = wizard.selectedInfeccion,
                infectionGerm = wizard.infectionGerm,
                painLevel = wizard.painLevel,
                edges = wizard.selectedBordes,
                perilesional = wizard.selectedPerilesional,
                recommendedTreatment = treatment,
                aiExplanation = eval.aiResponse ?: original?.aiExplanation?.takeIf { original.recommendedTreatment == treatment } ?: "",
                photoPath = wizard.photoPath,
                selectedProducts = eval.selectedTreatmentProducts.joinToString(","),
                cureIntervalHours = eval.cureIntervalHours,
                bradenScore = eval.bradenScore,
                resvechScore = eval.resvechScore,
                specialLocation = wizard.specialLocation,
                notes = wizard.notes.trim().ifEmpty { null },
                uuid = if (original != null) original.uuid else java.util.UUID.randomUUID().toString()
            )
            if (original != null) {
                patientDao.updateEvaluation(evaluation)
                // La foto sustituida se borra solo cuando el cambio ya está guardado
                original.photoPath?.takeIf { it != evaluation.photoPath }?.let { old ->
                    try { java.io.File(old).delete() } catch (e: Exception) { e.printStackTrace() }
                }
            } else {
                patientDao.insertEvaluation(evaluation)
            }
            _evaluationState.update { it.copy(isSaved = true) }
        }
    }

    fun setPhotoPath(path: String?) {
        val newPath = path?.takeIf { p -> p.isNotBlank() }
        // Si se sustituye o elimina una foto aún no guardada, borrar el archivo para no dejar
        // imágenes clínicas huérfanas en el almacenamiento interno.
        discardPendingPhoto(except = newPath)
        pendingPhotoPath = newPath
        _wizardState.update { it.copy(photoPath = newPath) }
    }

    private fun discardPendingPhoto(except: String? = null) {
        val old = pendingPhotoPath ?: return
        if (old == except) return
        pendingPhotoPath = null
        viewModelScope.launch(Dispatchers.IO) {
            try { java.io.File(old).delete() } catch (e: Exception) { e.printStackTrace() }
        }
    }

    override fun onCleared() {
        pendingPhotoPath?.let { path ->
            try { java.io.File(path).delete() } catch (e: Exception) { e.printStackTrace() }
        }
        super.onCleared()
    }

    /** Copia los datos clínicos de una evaluación guardada al asistente. */
    private fun WizardState.withClinicalData(e: EvaluationEntity) = copy(
        selectedEtiology = e.etiology,
        selectedLecho = e.bedState,
        selectedExudado = e.exudateLevel,
        selectedExudateType = e.exudateType,
        selectedInfeccion = e.infection,
        infectionGerm = e.infectionGerm,
        painLevel = e.painLevel,
        selectedBordes = e.edges,
        selectedPerilesional = e.perilesional,
        woundLength = e.length,
        woundWidth = e.width,
        woundDepth = e.depth,
        hasCavitation = e.hasCavitation,
        cavitationDetails = e.cavitationDetails,
        specialLocation = e.specialLocation ?: "Ninguno"
    )

    private fun productsOf(e: EvaluationEntity): Set<String> =
        e.selectedProducts.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    /** Abre una evaluación guardada para corregirla. */
    fun editEvaluation(evaluation: EvaluationEntity) {
        resetWizard(evaluation.woundId, copyLatest = false)
        _wizardState.value = WizardState().withClinicalData(evaluation).copy(
            photoPath = evaluation.photoPath,
            notes = evaluation.notes.orEmpty(),
            evaluationDate = evaluation.timestamp
        )
        baseline = _wizardState.value
        baselineScores = evaluation.bradenScore to evaluation.resvechScore
        baselineProducts = productsOf(evaluation)
        _evaluationState.value = EvaluationState(
            bradenScore = evaluation.bradenScore,
            resvechScore = evaluation.resvechScore,
            selectedTreatmentProducts = baselineProducts,
            editingId = evaluation.id
        )
        viewModelScope.launch(Dispatchers.IO) { refreshPatientSafetyData() }
    }

    fun resetWizard(woundId: Long = -1L, copyLatest: Boolean = true) {
        val currentLang = _configState.value.currentLanguage
        val currentTheme = _configState.value.currentTheme
        val seenDisclaimer = _configState.value.hasSeenDisclaimer
        val currentExpertMode = _configState.value.isExpertMode

        aiJob?.cancel()
        discardPendingPhoto()
        activeWoundId = woundId.takeIf { it != -1L }
        savedState[KEY_WOUND_ID] = activeWoundId
        baseline = WizardState()
        baselineScores = null to null
        baselineProducts = emptySet()
        restoredFromProcessDeath = false
        _wizardState.value = WizardState()
        _evaluationState.value = EvaluationState()
        _configState.value = ConfigState(
            currentLanguage = currentLang,
            currentTheme = currentTheme,
            hasSeenDisclaimer = seenDisclaimer,
            isExpertMode = currentExpertMode,
            showSplash = false
        )

        if (woundId != -1L && copyLatest) {
            viewModelScope.launch(Dispatchers.IO) {
                // Alergias y antecedentes del paciente para el filtrado de seguridad
                refreshPatientSafetyData()

                val latestEval = patientDao.getLatestEvaluationForWound(woundId)
                if (latestEval != null) {
                    // Si mientras tanto se abrió otra herida, no mezclar datos
                    if (activeWoundId != woundId) return@launch
                    _wizardState.update { it.withClinicalData(latestEval) }
                    baselineProducts = productsOf(latestEval)
                    _evaluationState.update {
                        it.copy(copiedFrom = latestEval.timestamp, selectedTreatmentProducts = baselineProducts)
                    }
                    baseline = _wizardState.value
                }
            }
        }
    }

    fun resetSavedState() {
        _evaluationState.update { it.copy(isSaved = false) }
    }

    fun toggleProductSelection(codigoCn: String) {
        _evaluationState.update { currentState ->
            val newSelection = if (currentState.selectedTreatmentProducts.contains(codigoCn)) {
                currentState.selectedTreatmentProducts - codigoCn
            } else {
                currentState.selectedTreatmentProducts + codigoCn
            }
            currentState.copy(selectedTreatmentProducts = newSelection)
        }
    }

    fun toggleExpertMode() {
        _configState.update { it.copy(isExpertMode = !it.isExpertMode) }
    }

    // --- Backup & Restore ---

    fun createBackup(uri: Uri, password: String) {
        viewModelScope.launch {
            backupService.createBackup(uri, password).collect { state ->
                _backupState.value = state
            }
        }
    }

    fun restoreBackup(uri: Uri, password: String) {
        viewModelScope.launch {
            backupService.restoreBackup(uri, password).collect { state ->
                _backupState.value = state
                if (state is BackupState.Success) {
                    resetWizard() // Refresh UI state after restoring DB
                }
            }
        }
    }

    fun resetBackupState() {
        _backupState.value = BackupState.Idle
    }
}