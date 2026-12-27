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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.miscuras.R
import com.ferlagod.miscuras.sync.SyncCrypto
import com.ferlagod.miscuras.sync.SyncError
import com.ferlagod.miscuras.sync.SyncStatus
import com.ferlagod.miscuras.ui.viewmodels.SyncSetupState
import com.ferlagod.miscuras.ui.viewmodels.SyncViewModel
import org.koin.androidx.compose.koinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Conexión con Nextcloud / WebDAV y estado de la sincronización. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncScreen(onBackClick: () -> Unit, viewModel: SyncViewModel = koinViewModel()) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val setup by viewModel.setup.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(setup.openUrl) {
        setup.openUrl?.let { uriHandler.openUri(it); viewModel.urlOpened() }
    }
    val inSetup = setup.account != null || setup.waitingBrowser
    BackHandler(enabled = inSetup) { viewModel.cancelSetup() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sync_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = { if (inSetup) viewModel.cancelSetup() else onBackClick() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when {
                status.connected -> ConnectedContent(status, viewModel::syncNow, viewModel::disconnect)
                setup.account != null -> PassphraseContent(setup, viewModel::activate)
                else -> AccountContent(setup, viewModel)
            }
        }
    }
}

@Composable
private fun ErrorText(error: SyncError?) {
    if (error == null) return
    Text(
        text = if (error.arg != null) stringResource(error.textRes, error.arg) else stringResource(error.textRes),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium
    )
}

@Composable
private fun MainButton(text: Int, enabled: Boolean, busy: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled && !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp)) {
        if (busy) CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        else Text(stringResource(text), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: Int, hint: Int? = null, secret: Boolean = false, uri: Boolean = false, error: String? = null, help: String? = null) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        placeholder = hint?.let { { Text(stringResource(it)) } },
        singleLine = true,
        isError = error != null,
        supportingText = (error ?: help)?.let { { Text(it) } },
        trailingIcon = if (secret) {
            {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = stringResource(if (visible) R.string.cd_hide_password else R.string.cd_show_password)
                    )
                }
            }
        } else null,
        visualTransformation = if (secret && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = if (secret) KeyboardType.Password else if (uri) KeyboardType.Uri else KeyboardType.Text
        ),
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    )
}

@Composable
private fun AccountContent(setup: SyncSetupState, viewModel: SyncViewModel) {
    var nextcloud by rememberSaveable { mutableStateOf(true) }
    var server by rememberSaveable { mutableStateOf("") }
    var folder by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Text(stringResource(R.string.sync_intro), style = MaterialTheme.typography.bodyMedium)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer)) {
        Text(stringResource(R.string.sync_responsibility), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = nextcloud, onClick = { nextcloud = true }, label = { Text(stringResource(R.string.sync_kind_nextcloud)) })
        FilterChip(selected = !nextcloud, onClick = { nextcloud = false }, label = { Text(stringResource(R.string.sync_kind_webdav)) })
    }
    if (nextcloud) {
        Field(server, { server = it }, R.string.sync_server_label, R.string.sync_server_hint, uri = true)
        if (setup.waitingBrowser) Text(stringResource(R.string.sync_login_waiting), style = MaterialTheme.typography.bodyMedium)
        ErrorText(setup.error)
        MainButton(R.string.sync_login_browser, server.isNotBlank(), setup.busy) { viewModel.loginNextcloud(server) }
    } else {
        Field(folder, { folder = it }, R.string.sync_folder_label, R.string.sync_folder_hint, uri = true)
        Text(stringResource(R.string.sync_folder_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Field(user, { user = it }, R.string.sync_user_label)
        Field(password, { password = it }, R.string.sync_password_label, secret = true)
        ErrorText(setup.error)
        MainButton(R.string.sync_connect, folder.isNotBlank() && user.isNotBlank() && password.isNotEmpty(), setup.busy) {
            viewModel.connectWebDav(folder, user, password)
        }
    }
}

@Composable
private fun PassphraseContent(setup: SyncSetupState, onActivate: (String) -> Unit) {
    var passphrase by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val creating = !setup.existingData
    // El botón está siempre activo: al pulsarlo se indica qué falta
    var tried by remember { mutableStateOf(false) }
    val tooShort = if (creating) passphrase.length < SyncCrypto.MIN_PASSPHRASE else passphrase.isEmpty()
    val mismatch = creating && repeat != passphrase
    val count = stringResource(R.string.sync_pass_count, passphrase.length, SyncCrypto.MIN_PASSPHRASE)
    val shortError = if (creating) stringResource(R.string.sync_pass_short, SyncCrypto.MIN_PASSPHRASE, passphrase.length) else stringResource(R.string.sync_pass_open_title)

    Text(
        stringResource(if (creating) R.string.sync_pass_new_title else R.string.sync_pass_open_title),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
    )
    Text(
        if (creating) stringResource(R.string.sync_pass_new_text, SyncCrypto.MIN_PASSPHRASE) else stringResource(R.string.sync_pass_open_text),
        style = MaterialTheme.typography.bodyMedium
    )
    Field(
        passphrase, { passphrase = it }, R.string.sync_pass_label, secret = true,
        error = if (tooShort && (tried || repeat.isNotEmpty())) shortError else null,
        help = if (creating && tooShort) count else null
    )
    if (creating) Field(
        repeat, { repeat = it }, R.string.sync_pass_repeat, secret = true,
        error = if (mismatch && (tried || repeat.isNotEmpty())) stringResource(R.string.sync_pass_mismatch) else null
    )
    ErrorText(setup.error)
    MainButton(R.string.sync_activate, true, setup.busy) {
        tried = true
        if (!tooShort && !mismatch) onActivate(passphrase)
    }
}

@Composable
private fun ConnectedContent(status: SyncStatus, onSync: () -> Unit, onDisconnect: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }

    Text(stringResource(R.string.sync_connected_to, status.server), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                status.syncing -> stringResource(R.string.sync_running)
                status.lastSync != null -> stringResource(R.string.sync_last, SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(status.lastSync)))
                else -> stringResource(R.string.sync_never)
            },
            style = MaterialTheme.typography.bodyLarge
        )
    }
    ErrorText(status.error)
    if (status.unreadable > 0) {
        Text(stringResource(R.string.sync_unreadable, status.unreadable), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }
    Text(stringResource(R.string.sync_auto), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    MainButton(R.string.sync_now, true, status.syncing, onSync)
    OutlinedButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Text(stringResource(R.string.sync_disconnect), color = MaterialTheme.colorScheme.error)
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.sync_disconnect)) },
            text = { Text(stringResource(R.string.sync_disconnect_text)) },
            confirmButton = { TextButton(onClick = { confirm = false; onDisconnect() }) { Text(stringResource(R.string.sync_disconnect), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel_button)) } }
        )
    }
}
