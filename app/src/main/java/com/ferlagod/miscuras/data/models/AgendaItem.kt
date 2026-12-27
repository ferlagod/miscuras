/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.ferlagod.miscuras.data.models

import java.util.Calendar

/** Herida activa con los datos necesarios para planificar su cura. Resultado de una consulta de Room. */
data class AgendaItem(
    val woundId: Long,
    val woundName: String,
    val patientName: String,
    val room: String,
    val lastEvaluationAt: Long?,
    val cureIntervalHours: Int?
) {
    val dueAt: Long?
        get() = if (lastEvaluationAt != null && cureIntervalHours != null) lastEvaluationAt + cureIntervalHours * 3_600_000L else null

    fun section(now: Long): AgendaSection {
        if (lastEvaluationAt == null) return AgendaSection.UNEVALUATED
        val due = dueAt ?: return AgendaSection.UPCOMING
        return when {
            due < now -> AgendaSection.OVERDUE
            due <= endOfDay(now) -> AgendaSection.TODAY
            else -> AgendaSection.UPCOMING
        }
    }

    companion object {
        fun endOfDay(now: Long): Long = Calendar.getInstance().run {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
            timeInMillis
        }

        /** Orden de ronda: «2» antes que «10» y las habitaciones vacías al final. */
        val byRoom: Comparator<AgendaItem> = compareBy(
            { it.room.isBlank() },
            { Regex("\\d+").find(it.room)?.value?.toLongOrNull() ?: Long.MAX_VALUE },
            { it.room.lowercase() },
            { it.patientName.lowercase() }
        )
    }
}

enum class AgendaSection { OVERDUE, TODAY, UPCOMING, UNEVALUATED }
