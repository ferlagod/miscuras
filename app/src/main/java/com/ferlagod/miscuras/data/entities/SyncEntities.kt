/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.ferlagod.miscuras.data.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Última versión sincronizada de cada registro. Comparándola con la base de datos se sabe qué ha
 * cambiado o se ha borrado aquí, y permite combinar cambios hechos en dos dispositivos.
 */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val uuid: String,
    val type: String,
    val fileName: String,
    /** Versión remota conocida; null obliga a volver a leerla en la próxima ronda. */
    val etag: String?,
    val base: String,
    val deleted: Boolean = false
)

/** Huella (SHA-256) de cada foto local, para no recalcularla en cada ronda. */
@Entity(tableName = "sync_photos")
data class SyncPhotoEntity(
    @PrimaryKey val path: String,
    val sha: String
)

/** Cuenta y ajustes de la sincronización. Se guardan en la base de datos cifrada. */
@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey val name: String,
    val value: String
)
