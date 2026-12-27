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

import android.content.Context
import androidx.annotation.StringRes

/** Gravedad de una alerta, de mayor a menor. */
enum class AlertSeverity { CRITICAL, WARNING, INFO }

/** Referencia a un texto traducible usado como argumento de otra alerta. */
data class ResArg(@StringRes val id: Int)

/**
 * Alerta clínica independiente del idioma: el motor de reglas decide qué avisar y la
 * interfaz la muestra traducida y según su gravedad.
 */
data class SafetyAlert(
    val severity: AlertSeverity,
    @StringRes val textRes: Int,
    val args: List<Any> = emptyList()
) {
    fun text(context: Context): String {
        val resolved = args.map { if (it is ResArg) context.getString(it.id) else it }.toTypedArray()
        return context.getString(textRes, *resolved)
    }
}
