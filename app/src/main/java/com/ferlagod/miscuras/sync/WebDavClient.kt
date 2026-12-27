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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

open class WebDavException(val code: Int) : IOException("HTTP $code")
class WebDavAuthException(code: Int) : WebDavException(code)

/**
 * Cliente WebDAV mínimo (RFC 4918), adaptado del de Mis Notas. Una sola carpeta, ETags e
 * If-Match / If-None-Match para no pisar nunca un cambio remoto que no se haya visto.
 */
class WebDavClient(
    folderUrl: String,
    user: String,
    password: String,
    private val http: OkHttpClient = defaultHttp
) : RemoteFolder {

    private val root = folderUrl.trimEnd('/') + "/"
    private val auth = Credentials.basic(user, password, Charsets.UTF_8)

    companion object {
        const val USER_AGENT = "Mis Curas"
        private val XML = "application/xml; charset=utf-8".toMediaType()
        private val BINARY = "application/octet-stream".toMediaType()
        private const val PROPFIND = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:getetag/><d:resourcetype/></d:prop></d:propfind>"""

        /** Sin saltos de HTTPS a HTTP: la contraseña viaja en cada petición. */
        val defaultHttp: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .followSslRedirects(false)
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(120, TimeUnit.SECONDS)
                .build()
        }

        private fun normalize(etag: String?): String? =
            etag?.trim()?.removePrefix("W/")?.trim('"')?.takeIf { it.isNotBlank() }

        fun isValidUrl(url: String): Boolean = url.toHttpUrlOrNull()?.isHttps == true
    }

    private fun request(name: String = "") = Request.Builder()
        .url(root + name)
        .header("Authorization", auth)
        .header("User-Agent", USER_AGENT)

    private suspend fun <T> call(request: Request, handle: (Response) -> T): T = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { response ->
            if (response.code == 401 || response.code == 403) throw WebDavAuthException(response.code)
            handle(response)
        }
    }

    private fun propfind(depth: Int) = request().method("PROPFIND", PROPFIND.toRequestBody(XML)).header("Depth", "$depth").build()

    /** Comprueba el acceso y crea la carpeta si no existe. */
    suspend fun ensureFolder() {
        val code = call(propfind(0)) { it.code }
        if (code in 200..299) return
        if (code != 404) throw WebDavException(code)
        call(request().method("MKCOL", null).build()) { if (!it.isSuccessful && it.code != 405) throw WebDavException(it.code) }
    }

    override suspend fun list(): Map<String, String?> = call(propfind(1)) { response ->
        if (!response.isSuccessful) throw WebDavException(response.code)
        parse(response.body?.bytes() ?: ByteArray(0))
    }

    override suspend fun get(name: String): ByteArray? = call(request(name).get().build()) { response ->
        if (response.code == 404) null
        else if (!response.isSuccessful) throw WebDavException(response.code)
        else response.body?.bytes() ?: ByteArray(0)
    }

    override suspend fun put(name: String, bytes: ByteArray, ifMatch: String?, create: Boolean): String? {
        val builder = request(name).put(bytes.toRequestBody(BINARY))
        if (create) builder.header("If-None-Match", "*") else if (ifMatch != null) builder.header("If-Match", "\"$ifMatch\"")
        return call(builder.build()) { response ->
            if (response.code == 412) throw RemoteChangedException()
            if (!response.isSuccessful) throw WebDavException(response.code)
            normalize(response.header("OC-ETag") ?: response.header("ETag"))
        }
    }

    override suspend fun remove(name: String) = call(request(name).delete().build()) { response ->
        if (!response.isSuccessful && response.code != 404) throw WebDavException(response.code)
    }

    private fun parse(xml: ByteArray): Map<String, String?> {
        val document = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true; isExpandEntityReferences = false }
            .newDocumentBuilder().parse(xml.inputStream())
        val responses = document.getElementsByTagNameNS("DAV:", "response")
        return buildMap {
            for (i in 0 until responses.length) {
                val node = responses.item(i) as org.w3c.dom.Element
                if (node.getElementsByTagNameNS("DAV:", "collection").length > 0) continue
                val href = node.getElementsByTagNameNS("DAV:", "href").item(0)?.textContent?.trim() ?: continue
                val name = URLDecoder.decode(href.replace("+", "%2B"), "UTF-8").trimEnd('/').substringAfterLast('/')
                put(name, normalize(node.getElementsByTagNameNS("DAV:", "getetag").item(0)?.textContent))
            }
        }
    }
}
