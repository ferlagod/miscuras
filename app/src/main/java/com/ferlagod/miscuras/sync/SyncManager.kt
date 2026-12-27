/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.ferlagod.miscuras.sync

import android.content.Context
import android.util.Log
import androidx.annotation.StringRes
import com.ferlagod.miscuras.BuildConfig
import com.ferlagod.miscuras.R
import com.ferlagod.miscuras.data.database.AppDatabase
import com.ferlagod.miscuras.data.entities.SyncMetaEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.net.ssl.SSLException

data class SyncAccount(val folderUrl: String, val user: String, val password: String)

data class SyncError(@StringRes val textRes: Int, val arg: String? = null)

data class SyncStatus(
    val connected: Boolean = false,
    val server: String = "",
    val syncing: Boolean = false,
    val lastSync: Long? = null,
    val unreadable: Int = 0,
    val error: SyncError? = null
)

/** La carpeta del servidor se ha vuelto a crear con otra clave. */
class VaultChangedException : Exception("Vault changed")

/** Cuenta, estado y disparo de la sincronización. Singleton: la app y el trabajo periódico comparten cerrojo. */
class SyncManager(private val context: Context, private val db: AppDatabase) {

    private val dao get() = db.syncDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var observer: Job? = null

    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    companion object {
        private const val TAG = "SyncManager"
        private const val URL = "url"
        private const val USER = "user"
        private const val PASSWORD = "password"
        private const val KEY = "key"
        private const val KEYINFO = "keyinfo"
        private const val LAST = "last_sync"
        private const val MAX_ROUNDS = 4

        fun errorOf(e: Throwable): SyncError = when (e) {
            is WebDavAuthException -> SyncError(R.string.sync_err_auth)
            is WebDavException -> SyncError(R.string.sync_err_server, e.code.toString())
            is LoginFlow.NotNextcloudException -> SyncError(R.string.sync_err_not_nextcloud)
            is WrongPassphraseException -> SyncError(R.string.sync_err_passphrase)
            is VaultChangedException -> SyncError(R.string.sync_err_vault)
            is SSLException -> SyncError(R.string.sync_err_certificate)
            is IOException -> SyncError(R.string.sync_err_network)
            else -> SyncError(R.string.sync_err_unknown)
        }
    }

    /** Al abrir la app: si hay cuenta, sincroniza y vigila los cambios. */
    fun start() {
        if (observer?.isActive == true) return // giro de pantalla: ya está en marcha
        scope.launch {
            try {
                val account = account() ?: return@launch
                _status.update { it.copy(connected = true, server = host(account.folderUrl), lastSync = dao.meta(LAST)?.toLongOrNull()) }
                activate()
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo iniciar la sincronización", e)
            }
        }
    }

    @OptIn(FlowPreview::class)
    private fun activate() {
        SyncWorker.schedule(context)
        observer?.cancel()
        observer = scope.launch {
            launch { synchronize() }
            // Agrupa los cambios seguidos (p. ej. al dar de alta un paciente y su herida)
            dao.observeChanges().drop(1).debounce(4_000).collect { synchronize() }
        }
    }

    private fun account(): SyncAccount? {
        val url = dao.meta(URL) ?: return null
        return SyncAccount(url, dao.meta(USER).orEmpty(), dao.meta(PASSWORD).orEmpty())
    }

    private fun host(url: String) = url.substringAfter("://").substringBefore("/")

    private fun client(a: SyncAccount) = WebDavClient(a.folderUrl, a.user, a.password)

    /** Comprueba la cuenta. true si la carpeta ya tiene datos de Mis Curas (hay que abrirlos con su contraseña). */
    suspend fun check(account: SyncAccount): Boolean {
        val client = client(account)
        client.ensureFolder()
        return client.get(SyncCrypto.KEYINFO) != null
    }

    /** Conecta la cuenta creando el almacén cifrado o abriendo el que ya existe. */
    suspend fun connect(account: SyncAccount, passphrase: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val client = client(account)
            client.ensureFolder()
            val existing = client.get(SyncCrypto.KEYINFO)?.let { String(it) }
            val (crypto, info) = if (existing != null) SyncCrypto.open(passphrase, existing) to existing
            else SyncCrypto.create(passphrase).also { client.put(SyncCrypto.KEYINFO, it.second.toByteArray(), null, create = true) }
            db.runInTransaction {
                dao.clearStates()
                dao.clearMeta()
                mapOf(URL to account.folderUrl, USER to account.user, PASSWORD to account.password, KEY to crypto.export(), KEYINFO to info)
                    .forEach { (k, v) -> dao.saveMeta(SyncMetaEntity(k, v)) }
            }
            _status.value = SyncStatus(connected = true, server = host(account.folderUrl))
        }
        activate()
    }

    /** Olvida la cuenta. Los datos locales y los del servidor se conservan. */
    suspend fun disconnect() = withContext(Dispatchers.IO) {
        observer?.cancel()
        SyncWorker.cancel(context)
        mutex.withLock {
            db.runInTransaction { dao.clearStates(); dao.clearMeta() }
            _status.value = SyncStatus()
        }
    }

    fun syncNow() { scope.launch { synchronize() } }

    /** @return null si todo ha ido bien o no hay cuenta. */
    suspend fun synchronize(): Throwable? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val account = account() ?: return@withLock null
            _status.update { it.copy(syncing = true) }
            try {
                val client = client(account)
                client.ensureFolder()
                checkVault(client)
                val engine = SyncEngine(RoomSyncStore(context, db), client, SyncCrypto.import(dao.meta(KEY)!!))
                var result: SyncResult
                var rounds = 0
                do result = engine.synchronize() while (result.rerun && ++rounds < MAX_ROUNDS)
                val now = System.currentTimeMillis()
                dao.saveMeta(SyncMetaEntity(LAST, now.toString()))
                _status.update { it.copy(syncing = false, lastSync = now, unreadable = result.unreadable, error = null) }
                null
            } catch (e: CancellationException) {
                _status.update { it.copy(syncing = false) }
                throw e
            } catch (e: Exception) {
                if (BuildConfig.DEBUG) Log.w(TAG, "Error de sincronización", e)
                _status.update { it.copy(syncing = false, error = errorOf(e)) }
                e
            }
        }
    }

    /** Si la carpeta se vació se repone la clave; si es otra, no se mezcla nada. */
    private suspend fun checkVault(client: WebDavClient) {
        val known = dao.meta(KEYINFO)!!
        val remote = client.get(SyncCrypto.KEYINFO)?.let { String(it) }
        if (remote == null) client.put(SyncCrypto.KEYINFO, known.toByteArray(), null, create = true)
        else if (remote != known) throw VaultChangedException()
    }
}
