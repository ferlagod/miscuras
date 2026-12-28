/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.ferlagod.miscuras.ui.viewmodels

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ferlagod.miscuras.BuildConfig
import com.ferlagod.miscuras.R
import com.ferlagod.miscuras.sync.LoginFlow
import com.ferlagod.miscuras.sync.SyncAccount
import com.ferlagod.miscuras.sync.SyncError
import com.ferlagod.miscuras.sync.SyncManager
import com.ferlagod.miscuras.sync.WebDavClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Pasos para conectar una cuenta de sincronización. */
data class SyncSetupState(
    val busy: Boolean = false,
    /** Dirección que hay que abrir en el navegador (se consume al abrirla). */
    val openUrl: String? = null,
    val waitingBrowser: Boolean = false,
    /** Cuenta comprobada, a falta de la contraseña de cifrado. */
    val account: SyncAccount? = null,
    val existingData: Boolean = false,
    val error: SyncError? = null
)

class SyncViewModel(private val manager: SyncManager) : ViewModel() {

    val status = manager.status

    private val _setup = MutableStateFlow(SyncSetupState())
    val setup: StateFlow<SyncSetupState> = _setup.asStateFlow()

    private var job: Job? = null

    private fun run(block: suspend () -> Unit) {
        job?.cancel()
        job = viewModelScope.launch {
            _setup.update { it.copy(busy = true, error = null) }
            try {
                block()
                _setup.update { it.copy(busy = false, waitingBrowser = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) Log.w("SyncSetup", "Error al conectar la cuenta", e)
                _setup.update { it.copy(busy = false, waitingBrowser = false, error = SyncManager.errorOf(e)) }
            }
        }
    }

    fun loginNextcloud(server: String) {
        if (!WebDavClient.isValidUrl(LoginFlow.serverBase(server))) return fail(R.string.sync_err_https)
        run {
            val flow = LoginFlow()
            val session = flow.start(server)
            _setup.update { it.copy(openUrl = session.loginUrl, waitingBrowser = true) }
            val login = flow.await(session)
            verify(SyncAccount(LoginFlow.folderUrl(login.server, login.userId), login.loginName, login.password))
        }
    }

    fun connectWebDav(url: String, user: String, password: String) {
        val folder = url.trim().let { if (it.contains("://")) it else "https://$it" }
        if (!WebDavClient.isValidUrl(folder)) return fail(R.string.sync_err_https)
        run { verify(SyncAccount(folder.trimEnd('/') + "/", user.trim(), password)) }
    }

    private suspend fun verify(account: SyncAccount) {
        val existing = manager.check(account)
        _setup.update { it.copy(account = account, existingData = existing) }
    }

    fun activate(passphrase: String) {
        val account = _setup.value.account ?: return
        run {
            manager.connect(account, passphrase)
            _setup.value = SyncSetupState()
        }
    }

    fun urlOpened() = _setup.update { it.copy(openUrl = null) }

    fun cancelSetup() {
        job?.cancel()
        _setup.value = SyncSetupState()
    }

    fun syncNow() = manager.syncNow()

    fun disconnect() { viewModelScope.launch { manager.disconnect() } }

    private fun fail(res: Int) = _setup.update { it.copy(error = SyncError(res)) }
}
