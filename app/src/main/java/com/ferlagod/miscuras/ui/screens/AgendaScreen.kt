/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.ferlagod.miscuras.ui.screens

import android.Manifest
import android.content.SharedPreferences
import android.os.Build
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ferlagod.miscuras.R
import com.ferlagod.miscuras.data.models.AgendaItem
import com.ferlagod.miscuras.data.models.AgendaSection
import com.ferlagod.miscuras.domain.CureReminder
import com.ferlagod.miscuras.ui.components.StatusPill
import com.ferlagod.miscuras.ui.components.rememberCurrentTimeMillis
import com.ferlagod.miscuras.ui.viewmodels.PatientViewModel
import org.koin.compose.koinInject

/** Curas de todos los pacientes ordenadas por urgencia o por habitación, para preparar el turno. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgendaScreen(
    patientViewModel: PatientViewModel,
    onBackClick: () -> Unit,
    onWoundClick: (Long) -> Unit,
    prefs: SharedPreferences = koinInject()
) {
    val agenda by patientViewModel.agenda.collectAsState()
    val now by rememberCurrentTimeMillis()
    var byRoom by rememberSaveable { mutableStateOf(false) }
    val sections = remember(agenda, now) { agenda.groupBy { it.section(now) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.agenda_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "sort") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !byRoom, onClick = { byRoom = false }, label = { Text(stringResource(R.string.agenda_sort_urgency)) })
                    FilterChip(selected = byRoom, onClick = { byRoom = true }, label = { Text(stringResource(R.string.agenda_sort_room)) })
                }
            }
            if (agenda.isEmpty()) {
                item(key = "empty") { Text(stringResource(R.string.agenda_empty), modifier = Modifier.padding(vertical = 24.dp)) }
            } else if (byRoom) {
                items(agenda.sortedWith(AgendaItem.byRoom), key = { it.woundId }) { AgendaCard(it, now, onWoundClick) }
            } else {
                AgendaSection.entries.forEach { section ->
                    val list = sections[section].orEmpty().sortedWith(compareBy<AgendaItem> { it.dueAt ?: Long.MAX_VALUE }.then(AgendaItem.byRoom))
                    if (list.isNotEmpty()) {
                        item(key = section.name) {
                            Text(
                                "${stringResource(section.title())} (${list.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (section == AgendaSection.OVERDUE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                        items(list, key = { it.woundId }) { AgendaCard(it, now, onWoundClick) }
                    }
                }
            }
            item(key = "reminder") { ReminderSwitch(prefs) }
        }
    }
}

private fun AgendaSection.title() = when (this) {
    AgendaSection.OVERDUE -> R.string.agenda_overdue
    AgendaSection.TODAY -> R.string.agenda_today
    AgendaSection.UPCOMING -> R.string.agenda_upcoming
    AgendaSection.UNEVALUATED -> R.string.agenda_unevaluated
}

@Composable
private fun AgendaCard(item: AgendaItem, now: Long, onClick: (Long) -> Unit) {
    val context = LocalContext.current
    val section = item.section(now)
    Card(
        onClick = { onClick(item.woundId) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.patientName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(item.woundName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(item.room.ifBlank { stringResource(R.string.agenda_no_room) }, style = MaterialTheme.typography.titleSmall)
            }
            val due = item.dueAt
            val text = when {
                section == AgendaSection.UNEVALUATED -> stringResource(R.string.wound_not_evaluated)
                due == null -> stringResource(R.string.agenda_no_schedule)
                else -> stringResource(
                    R.string.agenda_due,
                    DateUtils.formatDateTime(context, due, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL or DateUtils.FORMAT_SHOW_TIME)
                )
            }
            val scheme = MaterialTheme.colorScheme
            val (container, content) = when (section) {
                AgendaSection.OVERDUE -> scheme.errorContainer to scheme.onErrorContainer
                AgendaSection.TODAY -> scheme.tertiaryContainer to scheme.onTertiaryContainer
                else -> scheme.surfaceVariant to scheme.onSurfaceVariant
            }
            StatusPill(text = text, container = container, content = content)
        }
    }
}

@Composable
private fun ReminderSwitch(prefs: SharedPreferences) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(CureReminder.isEnabled(prefs) && CureReminder.canNotify(context)) }
    fun turnOn() {
        enabled = CureReminder.canNotify(context)
        if (enabled) CureReminder.setEnabled(context, prefs, true)
        else Toast.makeText(context, context.getString(R.string.reminder_denied), Toast.LENGTH_LONG).show()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { turnOn() }
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.reminder_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.reminder_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = enabled,
            onCheckedChange = { wanted ->
                when {
                    !wanted -> { enabled = false; CureReminder.setEnabled(context, prefs, false) }
                    Build.VERSION.SDK_INT >= 33 && !CureReminder.canNotify(context) -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else -> turnOn()
                }
            }
        )
    }
}
