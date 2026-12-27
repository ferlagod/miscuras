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
package com.ferlagod.miscuras.ui

import android.content.Context
import com.ferlagod.miscuras.R

/**
 * Mapea términos clínicos a cadenas de recursos para su internacionalización.
 */
object ClinicalTermMapper {
    fun translateClinicalTerm(term: String, context: Context): String {
        return when (term.trim()) {
            "No especificada" -> context.getString(R.string.etiology_not_specified)
            "UPP" -> context.getString(R.string.etiology_upp)
            "Úlcera Venosa" -> context.getString(R.string.etiology_venous)
            "Úlcera Arterial" -> context.getString(R.string.etiology_arterial)
            "Pie Diabético" -> context.getString(R.string.etiology_diabetic)
            "Quirúrgica" -> context.getString(R.string.etiology_surgical)
            "Quemadura" -> context.getString(R.string.etiology_burn)
            "Traumática" -> context.getString(R.string.etiology_traumatic)
            "Indeterminada" -> context.getString(R.string.etiology_indeterminate)
            "Necrosis" -> context.getString(R.string.necrosis)
            "Esfacelo" -> context.getString(R.string.esfacelo)
            "Granulación" -> context.getString(R.string.granulacion)
            "Epitelización" -> context.getString(R.string.epitelizacion)
            "Piel Intacta (Prevención)" -> context.getString(R.string.piel_intacta)
            "Nulo" -> context.getString(R.string.nulo)
            "Bajo" -> context.getString(R.string.bajo)
            "Moderado" -> context.getString(R.string.moderado)
            "Alto" -> context.getString(R.string.alto)
            "Seroso" -> context.getString(R.string.exu_seroso)
            "Turbio" -> context.getString(R.string.exu_turbio)
            "Purulento" -> context.getString(R.string.exu_purulento)
            "Hemorrágico" -> context.getString(R.string.exu_hemorragico)
            "Serohemorrágico" -> context.getString(R.string.exu_serohemorragico)
            "Sana" -> context.getString(R.string.peri_sana)
            "Macerada" -> context.getString(R.string.peri_macerada)
            "Descamativa" -> context.getString(R.string.peri_descamativa)
            "Eccematosa" -> context.getString(R.string.peri_eccematosa)
            "Eritematosa" -> context.getString(R.string.peri_eritematosa)
            "Sanos/Íntegros" -> context.getString(R.string.borde_sano)
            "Macerados" -> context.getString(R.string.borde_macerado)
            "Descamativos" -> context.getString(R.string.borde_descamativo)
            "Hiperqueratósicos" -> context.getString(R.string.borde_hiperqueratosico)
            "Socavados" -> context.getString(R.string.borde_socavado)
            "Epibólicos (enrollados)" -> context.getString(R.string.borde_epibolico)
            "Ninguno" -> context.getString(R.string.location_none)
            "Talón" -> context.getString(R.string.location_heel)
            "Sacro" -> context.getString(R.string.location_sacrum)
            "Desconocido" -> context.getString(R.string.germ_none)
            "Pseudomonas aeruginosa" -> context.getString(R.string.germ_pseudomonas)
            "MRSA" -> context.getString(R.string.germ_mrsa)
            "Candida albicans" -> context.getString(R.string.germ_candida)
            "Acinetobacter" -> context.getString(R.string.germ_acinetobacter)
            "Biofilm complejo" -> context.getString(R.string.germ_biofilm)
            "Espuma Poliuretano" -> context.getString(R.string.fam_foam)
            "Hidrofibra" -> context.getString(R.string.fam_hydrofiber)
            "Plata" -> context.getString(R.string.fam_silver)
            "Malla Plata" -> context.getString(R.string.fam_silver_mesh)
            "Carbón y plata" -> context.getString(R.string.fam_charcoal_silver)
            "Carbon" -> context.getString(R.string.fam_charcoal)
            "Alginato" -> context.getString(R.string.fam_alginate)
            "Malla Silicona" -> context.getString(R.string.fam_silicone_mesh)
            "Hidrocoloide" -> context.getString(R.string.fam_hydrocolloid)
            "Hidrogel" -> context.getString(R.string.fam_hydrogel)
            "Acidos Grasos Hiperoxigenados" -> context.getString(R.string.fam_ahgo)
            "Desbridante Enzimatico" -> context.getString(R.string.fam_enzymatic)
            "Desbridamiento Mecanico" -> context.getString(R.string.fam_mechanical)
            "Pomada" -> context.getString(R.string.fam_ointment)
            "Limpieza de heridas" -> context.getString(R.string.fam_cleansing)
            "Protector Cutaneo" -> context.getString(R.string.fam_skin_protector)
            "Superabsorbente" -> context.getString(R.string.fam_superabsorbent)
            "Colágeno" -> context.getString(R.string.fam_collagen)
            "Cadexómero Yodado" -> context.getString(R.string.fam_cadexomer)
            "Alginogel" -> context.getString(R.string.fam_alginogel)
            "Malla DACC" -> context.getString(R.string.fam_dacc)
            "Modulador de Proteasas" -> context.getString(R.string.fam_protease)
            "Compresión Bicomponente" -> context.getString(R.string.fam_compression)
            "TPN" -> context.getString(R.string.fam_npwt)
            "Oxigenacion Topica" -> context.getString(R.string.fam_oxygen)
            "Miel Médica" -> context.getString(R.string.fam_honey)
            "No Aplica" -> context.getString(R.string.fam_none)
            "Cada 24 horas (exudado alto e infección activa)." -> context.getString(R.string.freq_24)
            "Cada 24-48 horas (vigilar signos de infección local)." -> context.getString(R.string.freq_24_48)
            "Cada 48 horas (riesgo de saturación y maceración)." -> context.getString(R.string.freq_48)
            "Revisión por turno (8-12 horas) y reaplicación de ácidos grasos." -> context.getString(R.string.freq_shift)
            "Cada 5-7 días (favorecer reposo del tejido neoformado)." -> context.getString(R.string.freq_5_7d)
            "Cada 3-4 días." -> context.getString(R.string.freq_3_4d)
            "Cada 48-72 horas (según saturación del apósito secundario)." -> context.getString(R.string.freq_48_72)
            else -> term
        }
    }

    private const val TREATMENT_SEPARATOR = "Pauta recomendada:"

    /** Separa las familias guardadas. Antes se unían con " y ", que choca con «Carbón y plata». */
    fun splitFamilies(families: String): List<String> =
        families.replace("Carbón y plata", "\u0000")
            .split(", ", " y ")
            .map { it.replace("\u0000", "Carbón y plata").trim() }
            .filter { it.isNotEmpty() }

    fun translateFamilies(families: String, context: Context): String =
        splitFamilies(families).joinToString(", ") { translateClinicalTerm(it, context) }

    /** Tratamiento guardado (siempre en español) → (familias, pauta) en el idioma de la interfaz. */
    fun translateTreatment(stored: String, context: Context): Pair<String, String> =
        translateFamilies(stored.substringBefore(TREATMENT_SEPARATOR).trim(), context) to
            translateClinicalTerm(stored.substringAfter(TREATMENT_SEPARATOR, ""), context)

    /**
     * Convierte un término traducido al término de BD buscando SOLO entre las opciones de su
     * categoría. Evita colisiones cuando dos categorías comparten traducción
     * (p. ej. en inglés "Macerated" es tanto borde como piel perilesional).
     */
    fun mapToDbTerm(translatedTerm: String, context: Context, candidates: List<String>): String {
        val trimmed = translatedTerm.trim()
        return candidates.firstOrNull { translateClinicalTerm(it, context).trim() == trimmed }
            ?: mapToDbTerm(translatedTerm, context)
    }

    fun mapToDbTerm(translatedTerm: String, context: Context): String {
        return when (translatedTerm.trim()) {
            context.getString(R.string.etiology_not_specified) -> "No especificada"
            context.getString(R.string.etiology_upp) -> "UPP"
            context.getString(R.string.etiology_venous) -> "Úlcera Venosa"
            context.getString(R.string.etiology_arterial) -> "Úlcera Arterial"
            context.getString(R.string.etiology_diabetic) -> "Pie Diabético"
            context.getString(R.string.etiology_surgical) -> "Quirúrgica"
            context.getString(R.string.etiology_burn) -> "Quemadura"
            context.getString(R.string.etiology_traumatic) -> "Traumática"
            context.getString(R.string.etiology_indeterminate) -> "Indeterminada"
            context.getString(R.string.necrosis) -> "Necrosis"
            context.getString(R.string.esfacelo) -> "Esfacelo"
            context.getString(R.string.granulacion) -> "Granulación"
            context.getString(R.string.epitelizacion) -> "Epitelización"
            context.getString(R.string.piel_intacta) -> "Piel Intacta (Prevención)"
            context.getString(R.string.nulo) -> "Nulo"
            context.getString(R.string.bajo) -> "Bajo"
            context.getString(R.string.moderado) -> "Moderado"
            context.getString(R.string.alto) -> "Alto"
            context.getString(R.string.exu_seroso) -> "Seroso"
            context.getString(R.string.exu_turbio) -> "Turbio"
            context.getString(R.string.exu_purulento) -> "Purulento"
            context.getString(R.string.exu_hemorragico) -> "Hemorrágico"
            context.getString(R.string.exu_serohemorragico) -> "Serohemorrágico"
            context.getString(R.string.peri_sana) -> "Sana"
            context.getString(R.string.peri_macerada) -> "Macerada"
            context.getString(R.string.peri_descamativa) -> "Descamativa"
            context.getString(R.string.peri_eccematosa) -> "Eccematosa"
            context.getString(R.string.peri_eritematosa) -> "Eritematosa"
            context.getString(R.string.borde_sano) -> "Sanos/Íntegros"
            context.getString(R.string.borde_macerado) -> "Macerados"
            context.getString(R.string.borde_descamativo) -> "Descamativos"
            context.getString(R.string.borde_hiperqueratosico) -> "Hiperqueratósicos"
            context.getString(R.string.borde_socavado) -> "Socavados"
            context.getString(R.string.borde_epibolico) -> "Epibólicos (enrollados)"
            context.getString(R.string.location_none) -> "Ninguno"
            context.getString(R.string.location_heel) -> "Talón"
            context.getString(R.string.location_sacrum) -> "Sacro"
            context.getString(R.string.germ_none) -> "Desconocido"
            context.getString(R.string.germ_pseudomonas) -> "Pseudomonas aeruginosa"
            context.getString(R.string.germ_mrsa) -> "MRSA"
            context.getString(R.string.germ_candida) -> "Candida albicans"
            context.getString(R.string.germ_acinetobacter) -> "Acinetobacter"
            context.getString(R.string.germ_biofilm) -> "Biofilm complejo"
            else -> translatedTerm
        }
    }
}
