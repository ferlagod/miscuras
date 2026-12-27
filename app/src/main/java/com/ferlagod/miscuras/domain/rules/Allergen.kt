/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.ferlagod.miscuras.domain.rules

import androidx.annotation.StringRes
import com.ferlagod.miscuras.R

/**
 * Alérgenos relevantes en curas. La ficha guarda texto libre, así que se reconocen en los tres
 * idiomas de la app. [pattern] se aplica al texto normalizado (minúsculas y sin tildes); las
 * palabras cortas llevan límites para no confundir, p. ej., «plátano» con «plata».
 */
enum class Allergen(@StringRes val labelRes: Int, pattern: String) {
    LATEX(R.string.alg_latex, "latex|caucho|borracha|rubber"),
    ADHESIVE(R.string.alg_adhesive, "adhesiv|adesiv|esparadrapo|colofonia|colophony|acrilat|acrylate"),
    SILICONE(R.string.alg_silicone, "silicon"),
    IODINE(R.string.alg_iodine, "yod|iod|povidon|betadin"),
    SILVER(R.string.alg_silver, "\\bplata\\b|\\bprata\\b|silver|argent"),
    SULFA(R.string.alg_sulfa, "sulf|sulph"),
    NEOMYCIN(R.string.alg_neomycin, "neomicin|neomycin|aminogluc|aminoglyc|aminoglic"),
    FUSIDIC(R.string.alg_fusidic, "fusid"),
    NITROFURAN(R.string.alg_nitrofuran, "nitrofur|furacin"),
    COLLAGENASE(R.string.alg_collagenase, "colagenas|collagenas"),
    HONEY(R.string.alg_honey, "\\bmiel\\b|\\bmel\\b|honey|abeja|abelha|\\bbees?\\b|propole|propolis"),
    PHMB(R.string.alg_phmb, "poli-?hexanid|polyhexanid|phmb|prontosan");

    private val regex = Regex(pattern)

    fun isIn(text: String): Boolean = regex.containsMatchIn(RulesEngine.normalize(text))

    companion object {
        fun findIn(text: String): Set<Allergen> = entries.filter { it.isIn(text) }.toSet()

        private fun parts(text: String) = text.split(",", ";", "\n").map { it.trim() }.filter { it.isNotEmpty() }

        /** Añade [allergen] al texto con su nombre [label] o quita los apartados que lo mencionan. */
        fun toggle(text: String, allergen: Allergen, label: String): String =
            if (allergen.isIn(text)) parts(text).filterNot { allergen.isIn(it) }.joinToString(", ")
            else (parts(text) + label).joinToString(", ")
    }
}
