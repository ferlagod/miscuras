/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.ferlagod.miscuras.domain

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ferlagod.miscuras.MainActivity
import com.ferlagod.miscuras.R
import com.ferlagod.miscuras.data.dao.PatientDao
import com.ferlagod.miscuras.data.models.AgendaSection
import kotlinx.coroutines.flow.first
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Aviso diario opcional con el número de curas pendientes. Nunca muestra datos de pacientes. */
class CureReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {

    private val patientDao: PatientDao by inject()
    private val prefs: SharedPreferences by inject()

    override suspend fun doWork(): Result {
        if (!CureReminder.isEnabled(prefs)) return Result.success()
        try {
            val now = System.currentTimeMillis()
            val sections = patientDao.getAgenda().first().groupingBy { it.section(now) }.eachCount()
            CureReminder.notify(applicationContext, prefs, sections[AgendaSection.OVERDUE] ?: 0, sections[AgendaSection.TODAY] ?: 0)
        } finally {
            CureReminder.schedule(applicationContext) // siguiente día
        }
        return Result.success()
    }
}

object CureReminder {
    private const val PREF = "cure_reminder"
    private const val WORK = "miscuras-reminder"
    private const val CHANNEL = "cures"
    private const val HOUR = 8

    fun isEnabled(prefs: SharedPreferences) = prefs.getBoolean(PREF, false)

    fun setEnabled(context: Context, prefs: SharedPreferences, enabled: Boolean) {
        prefs.edit().putBoolean(PREF, enabled).apply()
        if (enabled) schedule(context) else WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    /** Un trabajo único por día: uno periódico se iría desplazando de la hora fijada. */
    fun schedule(context: Context) {
        val now = Calendar.getInstance()
        val next = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, HOUR); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
            if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        val request = OneTimeWorkRequestBuilder<CureReminderWorker>()
            .setInitialDelay(next.timeInMillis - now.timeInMillis, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    @android.annotation.SuppressLint("MissingPermission") // comprobado en canNotify
    internal fun notify(context: Context, prefs: SharedPreferences, overdue: Int, today: Int) {
        if (overdue + today == 0 || !canNotify(context)) return
        // En segundo plano el contexto no lleva el idioma elegido en la app
        val config = android.content.res.Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(prefs.getString("language", "es") ?: "es"))
        }
        val localized = context.createConfigurationContext(config)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, localized.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        NotificationManagerCompat.from(context).notify(
            1,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(localized.getString(R.string.agenda_title))
                .setContentText(localized.getString(R.string.agenda_card_pending, overdue, today))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }
}
