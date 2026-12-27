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
package com.ferlagod.miscuras.domain.rules

import com.ferlagod.miscuras.R
import com.ferlagod.miscuras.data.entities.ApositoEntity
import com.ferlagod.miscuras.ui.WizardState
import java.text.Normalizer

/**
 * Resultado del filtrado de seguridad por paciente (alergias, antecedentes, antibióticos tópicos).
 */
data class SafetyFilterResult(
    val productos: List<ApositoEntity>,
    val alerts: List<SafetyAlert>
)

/** Familia recomendada con el motivo principal por el que se indica en esta herida. */
data class FamilyReason(val family: String, @androidx.annotation.StringRes val reasonRes: Int)

/**
 * Motor de reglas clínicas desacoplado del ViewModel.
 * Evalúa las alertas de seguridad, modificaciones por microorganismos, etiología,
 * alergias del paciente y filtrado dimensional.
 */
class RulesEngine {

    companion object {
        private val SILVER_FAMILIES = setOf("Plata", "Malla Plata", "Carbón y plata")
        private val ANTIMICROBIAL_FAMILIES = SILVER_FAMILIES + setOf("Cadexómero Yodado", "Malla DACC", "Alginogel", "Miel Médica")
        private val DEBRIDING_FAMILIES = setOf("Desbridante Enzimatico", "Desbridamiento Mecanico", "Hidrogel", "Alginogel", "Miel Médica")
        private val ABSORBENT_FAMILIES = setOf("Superabsorbente", "Hidrofibra", "Alginato", "Espuma Poliuretano")
        private val LOW_ADHERENCE_FAMILIES = setOf("Malla Silicona", "Hidrocoloide", "Espuma Poliuretano", "Colágeno")
        private val SILVER_NAME_REGEX = Regex("\\bS?Ag\\b")

        /** Normaliza a minúsculas y sin tildes para comparaciones robustas. */
        fun normalize(text: String): String =
            Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
                .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")

        /** Herida cavitada: marcada explícitamente, con bordes socavados o con profundidad > 0. */
        fun isCavitated(state: WizardState): Boolean {
            val depth = state.woundDepth.replace(",", ".").trim().toFloatOrNull()
            return state.hasCavitation || state.selectedBordes == "Socavados" || (depth != null && depth > 0f)
        }

        /** Maceración en los bordes o en la piel perilesional: hay que proteger la piel. */
        fun isMacerated(state: WizardState): Boolean =
            state.selectedBordes == "Macerados" || state.selectedPerilesional == "Macerada"

        /** Antibióticos tópicos (y combinaciones con antibiótico) detectados por su ficha. */
        fun isTopicalAntibiotic(p: ApositoEntity): Boolean {
            val d = normalize(p.descripcion)
            return d.contains("antibiotico topico") || d.contains("neomicina")
        }

        private fun containsSilver(p: ApositoEntity): Boolean {
            val d = normalize(p.descripcion)
            return p.familiaGenerica in SILVER_FAMILIES ||
                SILVER_NAME_REGEX.containsMatchIn(p.nombreComercial) ||
                d.contains("argentic") || d.contains("plata")
        }

        /** Productos que se pegan a la piel. Los hidrocoloides son autoadhesivos por naturaleza. */
        internal fun isAdhesive(p: ApositoEntity): Boolean {
            if (p.familiaGenerica == "Hidrocoloide") return true
            if (p.familiaGenerica == "Protector Cutaneo") return false // la ficha habla del daño por adhesivos
            val text = normalize("${p.nombreComercial} ${p.descripcion}")
                .replace(Regex("\\b(no|non|sin|sin bordes)[ -]adhesiv\\w*"), "")
            return text.contains("adhesi")
        }

        internal fun containsSilicone(p: ApositoEntity): Boolean =
            Regex("silicon|safetac|mepilex|mepitel").containsMatchIn(normalize("${p.nombreComercial} ${p.descripcion}"))

        private fun isDressingFiller(p: ApositoEntity): Boolean {
            val d = normalize(p.dimensiones)
            val n = normalize(p.nombreComercial)
            return d.contains("cinta") || n.contains("cinta") || n.contains("packing") || n.contains("paching")
        }
    }

    /**
     * Genera la lista de alertas de seguridad basadas en el estado clínico de la herida.
     */
    fun generateSafetyAlerts(state: WizardState): List<SafetyAlert> {
        val alerts = mutableListOf<SafetyAlert>()

        if (state.selectedEtiology == "Úlcera Arterial") {
            alerts.add(SafetyAlert(AlertSeverity.CRITICAL, R.string.sa_arterial))
        }
        if (state.selectedEtiology == "Úlcera Venosa") {
            alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_venous))
        }
        if (state.selectedEtiology == "Pie Diabético") {
            alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_diabetic))
        }

        if (state.selectedInfeccion) {
            alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_infection))
        }

        if (state.selectedLecho == "Necrosis") {
            alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_necrosis))
            if (state.selectedExudado == "Nulo") {
                alerts.add(SafetyAlert(AlertSeverity.CRITICAL, R.string.sa_dry_necrosis))
            }
        }

        if (state.selectedExudado == "Alto") {
            alerts.add(SafetyAlert(AlertSeverity.INFO, R.string.sa_high_exudate))
        }

        if (state.painLevel >= 4f) {
            alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_pain, listOf(state.painLevel.toInt().toString())))
        }

        if (isCavitated(state)) {
            alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_cavity))
        }

        if (isMacerated(state)) {
            alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_macerated))
        }
        when (state.selectedPerilesional) {
            "Eccematosa" -> alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_eczema))
            "Eritematosa" -> alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_erythema))
        }
        if (state.selectedBordes == "Hiperqueratósicos" || state.selectedBordes == "Epibólicos (enrollados)") {
            alerts.add(SafetyAlert(AlertSeverity.INFO, R.string.sa_stalled_edges))
        }

        return alerts
    }

    fun generatePostRecommendationAlerts(state: WizardState, recommendedFamilies: String): List<SafetyAlert> {
        val alerts = mutableListOf<SafetyAlert>()
        val families = recommendedFamilies.split("/").map { it.trim() }

        if ((families.contains("Alginato") || families.contains("Hidrofibra")) && (state.selectedExudado == "Nulo" || state.selectedExudado == "Bajo")) {
            alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_alginate_dry))
        }

        if (families.contains("Cadexómero Yodado") && state.selectedExudado == "Nulo") {
            alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_cadexomer_dry))
        }

        if (families.contains("Compresión Bicomponente")) {
            alerts.add(SafetyAlert(AlertSeverity.CRITICAL, R.string.sa_compression))
        }

        if (families.contains("TPN") && state.selectedInfeccion) {
            alerts.add(SafetyAlert(AlertSeverity.CRITICAL, R.string.sa_npwt_infected))
        }

        return alerts
    }

    /**
     * Modifica las familias de apósitos base según el germen infectante detectado.
     */
    fun applyGermOverrides(baseFamilies: String, isSuperficialInfection: Boolean, germ: String): String {
        if (!isSuperficialInfection || germ == "Desconocido") return baseFamilies

        val newFamilies = mutableSetOf<String>()
        newFamilies.addAll(baseFamilies.split("/").map { it.trim() })
        newFamilies.remove("No Aplica")

        when (germ) {
            "Pseudomonas aeruginosa" -> {
                newFamilies.add("Plata")
                newFamilies.add("Cadexómero Yodado")
                newFamilies.add("Limpieza de heridas")
                newFamilies.add("Alginogel")
            }
            "MRSA" -> {
                newFamilies.add("Plata")
                newFamilies.add("Limpieza de heridas")
                newFamilies.add("Alginogel")
                newFamilies.add("Malla DACC")
            }
            "Candida albicans" -> {
                newFamilies.add("Plata")
                newFamilies.add("Limpieza de heridas")
                newFamilies.add("Malla DACC")
            }
            "Acinetobacter" -> {
                newFamilies.add("Plata")
                newFamilies.add("Limpieza de heridas")
                newFamilies.add("Malla DACC")
            }
            "Biofilm complejo" -> {
                newFamilies.add("Cadexómero Yodado")
                newFamilies.add("Limpieza de heridas")
                newFamilies.add("Plata")
                newFamilies.add("Alginogel")
            }
        }
        return newFamilies.joinToString(" / ")
    }

    /**
     * Agrega o elimina familias según la etiología y la morfología de la herida.
     */
    fun applyEtiologyOverrides(baseFamilies: String, etiology: String, state: WizardState): String {
        val families = baseFamilies.split("/").map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()

        when (etiology) {
            "Úlcera Venosa" -> families.add("Compresión Bicomponente")
            "Úlcera Arterial" -> {
                families.remove("Compresión Bicomponente")
                families.remove("Vendaje Compresivo")
                families.remove("Desbridante Enzimatico")
                families.remove("Desbridamiento Mecanico")
                families.remove("TPN")
                families.remove("Hidrocoloide")
            }
            "Pie Diabético" -> families.remove("Hidrocoloide")
        }

        // TPN nunca sobre escara necrótica sin desbridar
        if (state.selectedLecho == "Necrosis") families.remove("TPN")

        // Reglas de cavitación: rellenar el espacio muerto según la humedad del lecho
        if (isCavitated(state) && !families.contains("No Aplica")) {
            val lechoSeco = state.selectedExudado == "Nulo" || state.selectedExudado == "Bajo"
            if (lechoSeco) {
                families.add("Hidrogel")
            } else if (!families.contains("Hidrofibra") && !families.contains("Alginato")) {
                families.add("Hidrofibra")
            }
        }

        // Bordes o piel macerados: añadir protección cutánea
        if (isMacerated(state)) families.add("Protector Cutaneo")

        // Cadexómero Yodado en lecho seco necesita hidratación
        if (families.contains("Cadexómero Yodado") && (state.selectedExudado == "Nulo" || state.selectedExudado == "Bajo")) {
            families.add("Hidrogel")
        }

        if (families.isEmpty()) families.add("Limpieza de heridas")
        if (families.size > 1) families.remove("No Aplica")

        return families.joinToString(" / ")
    }

    /**
     * Excluye productos inseguros para el paciente concreto:
     * - Antibióticos tópicos cuando no hay infección (uso no recomendado por GNEAUPP/TIME).
     * - Productos con alérgenos registrados en el perfil del paciente.
     * - Cadexómero yodado ante patología tiroidea.
     */
    fun filterProductsByPatientSafety(products: List<ApositoEntity>, state: WizardState): SafetyFilterResult {
        val alerts = mutableListOf<SafetyAlert>()
        var result = products

        if (!state.selectedInfeccion) {
            val removed = result.filter { isTopicalAntibiotic(it) }
            if (removed.isNotEmpty()) {
                result = result - removed.toSet()
                alerts.add(SafetyAlert(AlertSeverity.INFO, R.string.sa_antibiotics, listOf(removed.joinToString { it.nombreComercial })))
            }
        }

        val history = normalize(state.patientHistory)
        val excluded = linkedMapOf<Int, MutableList<String>>()

        fun exclude(reason: Int, predicate: (ApositoEntity) -> Boolean) {
            val removed = result.filter(predicate)
            if (removed.isNotEmpty()) {
                result = result - removed.toSet()
                excluded.getOrPut(reason) { mutableListOf() }.addAll(removed.map { it.nombreComercial })
            }
        }

        fun has(text: String, vararg keys: String) = keys.any { text.contains(it) }

        val found = Allergen.findIn(state.patientAllergies)
        fun desc(p: ApositoEntity) = normalize(p.descripcion)
        found.forEach { allergen ->
            when (allergen) {
                Allergen.IODINE -> exclude(R.string.reason_iodine) { it.familiaGenerica == "Cadexómero Yodado" || desc(it).contains("yodo") }
                Allergen.SILVER -> exclude(R.string.reason_silver) { containsSilver(it) }
                Allergen.SULFA -> exclude(R.string.reason_sulfa) { desc(it).contains("sulfadiazina") }
                Allergen.NEOMYCIN -> exclude(R.string.reason_neomycin) { desc(it).contains("neomicina") }
                Allergen.FUSIDIC -> exclude(R.string.reason_fusidic) { desc(it).contains("fusid") }
                Allergen.NITROFURAN -> exclude(R.string.reason_nitrofuran) { desc(it).contains("nitrofura") }
                Allergen.COLLAGENASE -> exclude(R.string.reason_collagenase) { desc(it).contains("colagenasa") || normalize(it.nombreComercial).contains("colagenasa") }
                Allergen.HONEY -> exclude(R.string.reason_honey) { it.familiaGenerica == "Miel Médica" }
                Allergen.PHMB -> exclude(R.string.reason_phmb) { desc(it).contains("polihexanida") }
                Allergen.ADHESIVE -> exclude(R.string.reason_adhesive) { isAdhesive(it) }
                Allergen.SILICONE -> exclude(R.string.reason_silicone) { containsSilicone(it) }
                // El catálogo no indica qué productos llevan látex: solo se puede avisar
                Allergen.LATEX -> alerts.add(SafetyAlert(AlertSeverity.CRITICAL, R.string.sa_latex))
            }
        }

        if (has(history, "tiroid", "tirox", "metimazol", "carbimazol", "graves", "hashimoto", "bocio")) {
            exclude(R.string.reason_thyroid) { it.familiaGenerica == "Cadexómero Yodado" }
        }

        excluded.forEach { (reason, names) ->
            alerts.add(SafetyAlert(AlertSeverity.CRITICAL, R.string.sa_excluded, listOf(ResArg(reason), names.distinct().joinToString())))
        }
        if (state.patientAllergies.isNotBlank()) {
            alerts.add(SafetyAlert(AlertSeverity.WARNING, R.string.sa_allergy_reminder, listOf(state.patientAllergies.trim())))
        }

        return SafetyFilterResult(result, alerts)
    }

    /**
     * Quita de la recomendación las familias cuyos productos se han excluido por completo por
     * seguridad (p. ej. plata en un paciente alérgico): no basta con ocultar los productos, el
     * nombre de la familia se muestra, se guarda en el historial y sale en el informe.
     */
    fun removeUnsafeFamilies(families: String, allProducts: List<ApositoEntity>, safeProducts: List<ApositoEntity>): String {
        val withProducts = allProducts.map { it.familiaGenerica }.toSet()
        val safe = safeProducts.map { it.familiaGenerica }.toSet()
        return families.split("/").map { it.trim() }
            .filter { it !in withProducts || it in safe }
            .ifEmpty { listOf("Limpieza de heridas") }
            .joinToString(" / ")
    }

    /**
     * Ordena las familias según el problema dominante de la herida (infección, tejido no viable,
     * cavidad, exudado...) y explica por qué se indica cada una. Solo ordena: no añade ni quita.
     */
    fun prioritizeFamilies(families: List<String>, state: WizardState): List<FamilyReason> {
        val nonViable = state.selectedLecho == "Necrosis" || state.selectedLecho == "Esfacelo"
        val wet = state.selectedExudado == "Alto" || state.selectedExudado == "Moderado"
        val cavity = isCavitated(state)

        fun evaluate(family: String): Pair<Int, Int> = when {
            family == "Compresión Bicomponente" -> 0 to R.string.why_compression
            family == "Acidos Grasos Hiperoxigenados" && state.isPielIntacta -> 0 to R.string.why_prevent
            state.selectedInfeccion && family in ANTIMICROBIAL_FAMILIES -> 1 to R.string.why_infection
            nonViable && family in DEBRIDING_FAMILIES -> 2 to R.string.why_debride
            cavity && wet && (family == "Hidrofibra" || family == "Alginato") -> 3 to R.string.why_fill
            !wet && family == "Hidrogel" -> 3 to R.string.why_hydrate
            wet && family in ABSORBENT_FAMILIES -> 4 to R.string.why_absorb
            family == "Protector Cutaneo" && isMacerated(state) -> 5 to R.string.why_skin
            !nonViable && family in LOW_ADHERENCE_FAMILIES -> 6 to R.string.why_new_tissue
            family == "Carbon" || family == "Carbón y plata" -> 7 to R.string.why_odour
            family == "Limpieza de heridas" -> 9 to R.string.why_clean
            else -> 8 to R.string.why_other
        }
        return families.map { it to evaluate(it) }
            .sortedBy { (_, score) -> score.first } // orden estable: a igual prioridad, el de la regla
            .map { (family, score) -> FamilyReason(family, score.second) }
    }

    /**
     * Filtra los productos brutos basándose en las dimensiones y la localización.
     * - Los productos de relleno (cintas) y los de aplicación libre (geles, cremas, soluciones,
     *   almohadillas de desbridamiento) no se filtran por tamaño.
     * - Los apósitos primarios (que se recortan) solo deben cubrir la herida; los apósitos con
     *   borde o de cobertura deben sobrepasarla un margen de seguridad.
     */
    fun filterProductsByDimensions(
        products: List<ApositoEntity>,
        woundLength: Float?,
        woundWidth: Float?,
        specialLocation: String
    ): List<ApositoEntity> {
        val hasSizeInfo = woundLength != null && woundWidth != null
        val hasLocationInfo = specialLocation != "Ninguno"
        val coverMargin = 4.0f // Margen de seguridad para apósitos de cobertura/con borde

        return products.filter { producto ->
            val dimStr = normalize(producto.dimensiones)
            val nomStr = normalize(producto.nombreComercial)

            val isGeneric = isGenericFormat(dimStr) ||
                isDressingFiller(producto) ||
                producto.familiaGenerica == "Desbridamiento Mecanico"

            if (isGeneric) return@filter true

            val matchesSize = if (hasSizeInfo) {
                val uso = normalize(producto.usoPrimarioSecundario)
                val margin = if (uso.contains("ambos") || uso.contains("secundari")) coverMargin else 0f
                val requiredL = woundLength!! + margin
                val requiredW = woundWidth!! + margin
                val matches = DIM_REGEX.findAll(dimStr)
                if (matches.any()) {
                    matches.any { match ->
                        val pL = match.groupValues[1].replace(",", ".").toFloat()
                        val pW = match.groupValues[2].replace(",", ".").toFloat()
                        (pL >= requiredL && pW >= requiredW) || (pW >= requiredL && pL >= requiredW)
                    }
                } else {
                    true // Sin dimensiones interpretables
                }
            } else true

            // Sin localización especial se excluyen los apósitos anatómicos (talón/sacro);
            // con localización no se descarta nada y se prioriza al ordenar.
            val matchesLocation = if (hasLocationInfo) {
                true
            } else {
                !isAnatomic(dimStr, nomStr)
            }

            matchesSize && matchesLocation
        }
    }

    /** Indica si el producto es anatómico para la localización indicada (para ordenar). */
    fun matchesAnatomicLocation(producto: ApositoEntity, specialLocation: String): Boolean {
        val dimStr = normalize(producto.dimensiones)
        val nomStr = normalize(producto.nombreComercial)
        return when (normalize(specialLocation)) {
            "talon" -> dimStr.contains("talon") || dimStr.contains("heel") || nomStr.contains("talon") || nomStr.contains("heel")
            "sacro" -> dimStr.contains("sacro") || dimStr.contains("sacrum") || nomStr.contains("sacro") || nomStr.contains("sacrum")
            else -> false
        }
    }

    fun isGenericFormat(normalizedDims: String): Boolean =
        normalizedDims.contains("pomada") || normalizedDims.contains("crema") ||
            normalizedDims.contains("gel") || normalizedDims.contains("ml") ||
            normalizedDims.contains("spray") || Regex("\\d+\\s*g\\b").containsMatchIn(normalizedDims) ||
            normalizedDims.contains("solucion") || normalizedDims.contains("venda") || normalizedDims.contains("kit")

    private fun isAnatomic(dimStr: String, nomStr: String): Boolean =
        listOf("talon", "heel", "sacro", "sacrum").any { dimStr.contains(it) || nomStr.contains(it) }

    private val DIM_REGEX = Regex("(\\d+(?:[,.]\\d+)?)\\s*x\\s*(\\d+(?:[,.]\\d+)?)")

    /**
     * Determina la frecuencia recomendada para el cambio de apósitos
     * basándose en las directrices clínicas de exudado e infección.
     */
    /**
     * Intervalo máximo (horas) hasta la siguiente cura, coherente con [determineCureFrequency].
     * Se usa el extremo superior del rango para avisar de curas vencidas.
     */
    fun determineCureIntervalHours(state: WizardState): Int = when {
        state.selectedInfeccion && state.selectedExudado == "Alto" -> 24
        state.selectedInfeccion -> 48
        state.selectedExudado == "Alto" -> 48
        state.selectedLecho == "Piel Intacta (Prevención)" -> 12
        state.selectedLecho == "Epitelización" && state.selectedExudado == "Nulo" -> 168
        state.selectedExudado == "Nulo" || state.selectedExudado == "Bajo" -> 96
        else -> 72
    }

    fun determineCureFrequency(state: WizardState): String {
        return if (state.selectedInfeccion && state.selectedExudado == "Alto") {
            "Cada 24 horas (exudado alto e infección activa)."
        } else if (state.selectedInfeccion) {
            "Cada 24-48 horas (vigilar signos de infección local)."
        } else if (state.selectedExudado == "Alto") {
            "Cada 48 horas (riesgo de saturación y maceración)."
        } else if (state.selectedLecho == "Piel Intacta (Prevención)") {
            "Revisión por turno (8-12 horas) y reaplicación de ácidos grasos."
        } else if (state.selectedLecho == "Epitelización" && state.selectedExudado == "Nulo") {
            "Cada 5-7 días (favorecer reposo del tejido neoformado)."
        } else if (state.selectedExudado == "Nulo" || state.selectedExudado == "Bajo") {
            "Cada 3-4 días."
        } else {
            "Cada 48-72 horas (según saturación del apósito secundario)."
        }
    }
}
