/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.ferlagod.miscuras.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ferlagod.miscuras.R
import com.ferlagod.miscuras.domain.rules.Allergen

/**
 * Alergias del paciente: las que afectan a los apósitos se marcan con un toque (así el filtro de
 * seguridad las reconoce siempre) y el resto se escribe a mano.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AllergyField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(stringResource(R.string.patient_allergies_hint)) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            stringResource(R.string.allergy_chips_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Allergen.entries.forEach { allergen ->
                val label = stringResource(allergen.labelRes)
                FilterChip(
                    selected = allergen.isIn(value),
                    onClick = { onValueChange(Allergen.toggle(value, allergen, label)) },
                    label = { Text(label) }
                )
            }
        }
    }
}
