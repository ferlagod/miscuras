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

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeoutException

/**
 * Inicio de sesión de Nextcloud en el navegador ("Login Flow v2"), adaptado del de Mis Notas. El
 * servidor entrega una contraseña de aplicación propia de este dispositivo y revocable.
 */
class LoginFlow(private val http: OkHttpClient = WebDavClient.defaultHttp) {

    data class Session(val server: String, val loginUrl: String, val pollUrl: String, val token: String)

    /**
     * [loginName] es el nombre con el que se inició sesión (puede ser un correo): Nextcloud solo acepta
     * la contraseña de aplicación con ese nombre. [userId] es el identificador interno, el de la carpeta.
     */
    data class Account(val server: String, val loginName: String, val userId: String, val password: String)
    private class Grant(val server: String, val loginName: String, val password: String)
    class NotNextcloudException : Exception("Login Flow v2 not available")

    companion object {
        /** Dirección base del servidor a partir de lo que escriba el usuario. */
        fun serverBase(raw: String): String {
            val url = raw.trim().let { if (it.contains("://")) it else "https://$it" }
            return url.substringBefore("/remote.php").substringBefore("/index.php").trimEnd('/')
        }

        fun folderUrl(server: String, userId: String): String =
            "$server/remote.php/dav/files/${java.net.URLEncoder.encode(userId, "UTF-8").replace("+", "%20")}/MisCuras/"

        /**
         * Por estas direcciones viaja la contraseña: siempre HTTPS. Tras un proxy mal configurado
         * Nextcloud devuelve `http://` de su propio servidor: se corrige; otro servidor se rechaza.
         */
        internal fun secure(raw: String, base: String): String {
            val url = raw.toHttpUrlOrNull() ?: throw NotNextcloudException()
            if (url.isHttps) return raw
            val server = base.toHttpUrlOrNull() ?: throw NotNextcloudException()
            if (!url.host.equals(server.host, ignoreCase = true)) throw NotNextcloudException()
            return url.newBuilder().scheme("https").port(server.port).build().toString()
        }
    }

    private fun post(url: String, body: FormBody) =
        Request.Builder().url(url).post(body).header("User-Agent", "Mis Curas (Android)").build()

    suspend fun start(rawServer: String): Session = withContext(Dispatchers.IO) {
        val base = serverBase(rawServer)
        http.newCall(post("$base/index.php/login/v2", FormBody.Builder().build())).execute().use { response ->
            if (!response.isSuccessful) throw NotNextcloudException()
            val json = parse(response.body?.string()) ?: throw NotNextcloudException()
            val poll = json.getAsJsonObject("poll") ?: throw NotNextcloudException()
            Session(base, secure(json.get("login").asString, base), secure(poll.get("endpoint").asString, base), poll.get("token").asString)
        }
    }

    /** Espera (20 min como máximo) a que el usuario autorice la app en el navegador. */
    suspend fun await(session: Session): Account {
        val deadline = System.currentTimeMillis() + 20 * 60_000L
        while (System.currentTimeMillis() < deadline) {
            // Fuera de poll(): el servidor entrega la contraseña una sola vez, así que un corte
            // a partir de aquí debe mostrarse como error y no seguir esperando
            poll(session)?.let { return Account(it.server, it.loginName, userId(it) ?: it.loginName, it.password) }
            delay(2_000)
        }
        throw TimeoutException()
    }

    private suspend fun poll(session: Session): Grant? = withContext(Dispatchers.IO) {
        try {
            http.newCall(post(session.pollUrl, FormBody.Builder().add("token", session.token).build())).execute().use { response ->
                if (!response.isSuccessful) return@withContext null // 404 hasta que termina
                val json = parse(response.body?.string()) ?: return@withContext null
                val server = secure(json.get("server").asString, session.server).trimEnd('/')
                Grant(server, json.get("loginName").asString, json.get("appPassword").asString)
            }
        } catch (_: IOException) {
            null // un corte momentáneo no cancela el inicio de sesión
        }
    }

    /** El nombre de acceso puede ser un correo; la carpeta usa el identificador interno. */
    private suspend fun userId(grant: Grant): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("${grant.server}/ocs/v2.php/cloud/user?format=json")
            .header("OCS-APIRequest", "true")
            .header("Authorization", Credentials.basic(grant.loginName, grant.password, Charsets.UTF_8))
            .header("User-Agent", WebDavClient.USER_AGENT)
            .build()
        http.newCall(request).execute().use { r ->
            val body = r.body?.string()
            try {
                parse(body)?.getAsJsonObject("ocs")?.getAsJsonObject("data")?.get("id")?.asString
            } catch (_: RuntimeException) {
                null // respuesta sin datos de usuario (p. ej. API desactivada)
            }
        }
    }

    private fun parse(text: String?): JsonObject? = try {
        JsonParser.parseString(text.orEmpty()).asJsonObject
    } catch (_: Exception) {
        null
    }
}
