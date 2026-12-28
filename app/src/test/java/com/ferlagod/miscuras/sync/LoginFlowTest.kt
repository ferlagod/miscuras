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

import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

/** Nextcloud simulado: como el real, solo acepta la contraseña de aplicación con el nombre de acceso. */
class LoginFlowTest {

    private val auth = Credentials.basic("ana@correo.es", "app-pass", Charsets.UTF_8)
    private var userLookupFails = false

    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val path = request.url.encodedPath
        val authorized = request.header("Authorization") == auth
        val (code, body) = when {
            path == "/index.php/login/v2" -> 200 to
                """{"poll":{"token":"t","endpoint":"https://nube.es/login/v2/poll"},"login":"https://nube.es/login/v2/flow/x"}"""
            path == "/login/v2/poll" -> 200 to
                """{"server":"https://nube.es","loginName":"ana@correo.es","appPassword":"app-pass"}"""
            path == "/ocs/v2.php/cloud/user" && userLookupFails -> throw IOException("sin red")
            !authorized -> 401 to ""
            path == "/ocs/v2.php/cloud/user" -> 200 to """{"ocs":{"data":{"id":"ana"}}}"""
            path == "/remote.php/dav/files/ana/MisCuras/" -> 207 to ""
            else -> 404 to ""
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("x").body(body.toResponseBody()).build()
    }.build()

    private fun login() = runBlocking { LoginFlow(http).run { await(start("nube.es")) } }

    @Test fun loginWithEmail_usesLoginNameForAccess_andUserIdForTheFolder() {
        val account = login()
        assertEquals("ana@correo.es", account.loginName)
        assertEquals("ana", account.userId)
        val folder = LoginFlow.folderUrl(account.server, account.userId)
        runBlocking { WebDavClient(folder, account.loginName, account.password, http).ensureFolder() }
        // Lo que se hacía antes: el servidor lo rechaza
        assertThrows(WebDavAuthException::class.java) {
            runBlocking { WebDavClient(folder, account.userId, account.password, http).ensureFolder() }
        }
    }

    @Test fun networkCutAfterAuthorizing_isReported_insteadOfWaitingForever() {
        userLookupFails = true
        assertThrows(IOException::class.java) { login() }
    }
}
