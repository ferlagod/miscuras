/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.ferlagod.miscuras.ui

import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.ferlagod.miscuras.R
import org.koin.compose.koinInject

/** Bloqueo opcional con la huella o el PIN del teléfono. El estado vive lo que vive el proceso. */
object AppLock {
    private const val PREF = "app_lock"
    private const val GRACE_MS = 60_000L

    var locked by mutableStateOf(false)
        private set
    private var backgroundAt: Long? = null
    private var started = false

    fun isEnabled(prefs: SharedPreferences) = prefs.getBoolean(PREF, false)

    fun onCreate(activity: FragmentActivity, prefs: SharedPreferences) {
        if (!started) {
            started = true
            locked = isEnabled(prefs)
        }
        applySecureFlag(activity, isEnabled(prefs))
    }

    fun onStart(prefs: SharedPreferences) {
        val since = backgroundAt ?: return
        backgroundAt = null
        if (isEnabled(prefs) && SystemClock.elapsedRealtime() - since >= GRACE_MS) locked = true
    }

    fun onStop() {
        backgroundAt = SystemClock.elapsedRealtime()
    }

    fun unlock(activity: FragmentActivity) = authenticate(activity) { locked = false }

    fun setEnabled(activity: FragmentActivity, prefs: SharedPreferences, enabled: Boolean, onDone: () -> Unit) {
        if (enabled && !hasCredential(activity)) {
            Toast.makeText(activity, activity.getString(R.string.lock_needs_credential), Toast.LENGTH_LONG).show()
            return
        }
        authenticate(activity) {
            prefs.edit().putBoolean(PREF, enabled).apply()
            applySecureFlag(activity, enabled)
            onDone()
        }
    }

    private fun hasCredential(context: Context) = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    private fun authenticate(activity: FragmentActivity, onSuccess: () -> Unit) {
        // Quitar el bloqueo del teléfono ya exige conocerlo; sin él no habría forma de volver a entrar
        if (!hasCredential(activity)) return onSuccess()
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        }
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(activity.getString(R.string.app_name))
                .setSubtitle(activity.getString(R.string.lock_prompt))
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build()
        )
    }

    private fun applySecureFlag(activity: FragmentActivity, secure: Boolean) {
        if (secure) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}

private tailrec fun Context.findActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Muestra [content] y, encima, la pantalla de bloqueo. Es un diálogo para tapar también las hojas y
 * diálogos abiertos; lo que se estaba escribiendo sigue ahí al desbloquear.
 */
@Composable
fun AppLockGate(content: @Composable () -> Unit) {
    var opened by remember { mutableStateOf(!AppLock.locked) }
    if (!AppLock.locked) SideEffect { opened = true }
    if (opened || !AppLock.locked) content()
    if (AppLock.locked) {
        val activity = LocalContext.current.findActivity() ?: return
        Dialog(
            onDismissRequest = { activity.moveTaskToBack(true) },
            properties = DialogProperties(
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                securePolicy = SecureFlagPolicy.SecureOn
            )
        ) {
            Surface(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.lock_screen_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Button(onClick = { AppLock.unlock(activity) }) { Text(stringResource(R.string.lock_unlock)) }
                }
            }
        }
        LaunchedEffect(Unit) { AppLock.unlock(activity) }
    }
}

/** Interruptor para los ajustes. */
@Composable
fun AppLockSetting(prefs: SharedPreferences = koinInject()) {
    val activity = LocalContext.current.findActivity() ?: return
    var enabled by remember { mutableStateOf(AppLock.isEnabled(prefs)) }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.lock_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = enabled, onCheckedChange = { wanted -> AppLock.setEnabled(activity, prefs, wanted) { enabled = wanted } })
    }
}
