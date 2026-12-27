/*
 * Mis Curas
 * Copyright (C) 2026 Fernando Lago (ferlagod)
 *
 * Este programa es software libre: puede redistribuirlo y/o modificarlo
 * bajo los términos de la Licencia Pública General GNU publicada por
 * la Free Software Foundation, ya sea la versión 3 de la Licencia, o
 * (a su elección) cualquier versión posterior.
 */
package com.ferlagod.miscuras

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.ferlagod.miscuras.data.database.AppDatabase
import com.ferlagod.miscuras.data.repository.ApositosRepository
import com.ferlagod.miscuras.ui.WoundViewModel
import com.ferlagod.miscuras.ui.screens.WoundScreen
import com.ferlagod.miscuras.ui.theme.MisCurasTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.ferlagod.miscuras.ui.screens.DashboardScreen
import com.ferlagod.miscuras.ui.screens.PatientDetailScreen
import com.ferlagod.miscuras.ui.screens.WoundDetailScreen
import com.ferlagod.miscuras.ui.viewmodels.PatientViewModel

import org.koin.android.ext.android.get
import org.koin.androidx.compose.koinViewModel

/**
 * Actividad principal y punto de entrada de la aplicación.
 * Configura la base de datos de Room en su primera ejecución y establece 
 * la raíz de navegación de Jetpack Compose invocando a [WoundScreen].
 */
class MainActivity : AppCompatActivity() {
    override fun onStart() {
        super.onStart()
        com.ferlagod.miscuras.ui.AppLock.onStart(get())
    }

    override fun onStop() {
        super.onStop()
        com.ferlagod.miscuras.ui.AppLock.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        com.ferlagod.miscuras.ui.AppLock.onCreate(this, get())
        get<com.ferlagod.miscuras.sync.SyncManager>().start()

        // Diseño inmersivo sin usar enableEdgeToEdge() para evitar warning en Play Console (API 35)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // 5. Dibujar la pantalla con Navegación
        setContent {
            val viewModel: WoundViewModel = koinViewModel()
            val patientViewModel: PatientViewModel = koinViewModel()
            
            val isDarkTheme = when (viewModel.configState.collectAsState().value.currentTheme) {
                "light" -> false
                "dark" -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            
            MisCurasTheme(darkTheme = isDarkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) { com.ferlagod.miscuras.ui.AppLockGate {
                    val navController = rememberNavController()

                    NavHost(navController = navController, startDestination = "dashboard") {
                        composable("dashboard") {
                            DashboardScreen(
                                patientViewModel = patientViewModel,
                                woundViewModel = viewModel,
                                onQuickEvaluationClick = { 
                                    viewModel.resetWizard()
                                    navController.navigate("wound_eval/-1") 
                                },
                                onPatientClick = { patientId ->
                                    navController.navigate("patient_detail/$patientId")
                                },
                                onNavigateToWoundEval = {
                                    navController.navigate("wound_eval/-1")
                                },
                                onNavigateToAgenda = {
                                    navController.navigate("agenda")
                                },
                                onNavigateToSync = {
                                    navController.navigate("sync")
                                },
                                onNavigateToCatalog = {
                                    navController.navigate("catalog")
                                },
                                onNavigateToResvech = {
                                    navController.navigate("resvech")
                                },
                                onNavigateToBraden = {
                                    navController.navigate("braden")
                                },
                                onNavigateToGlossary = {
                                    navController.navigate("glossary")
                                }
                            )
                        }

                        composable("agenda") {
                            com.ferlagod.miscuras.ui.screens.AgendaScreen(
                                patientViewModel = patientViewModel,
                                onBackClick = { navController.popBackStack() },
                                onWoundClick = { woundId -> navController.navigate("wound_detail/$woundId") }
                            )
                        }

                        composable("sync") {
                            com.ferlagod.miscuras.ui.screens.SyncScreen(onBackClick = { navController.popBackStack() })
                        }

                        composable("catalog") {
                            val repository: ApositosRepository = org.koin.compose.koinInject()
                            com.ferlagod.miscuras.ui.screens.CatalogScreen(
                                repository = repository,
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        composable("resvech") {
                            com.ferlagod.miscuras.ui.screens.ResvechScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        composable("braden") {
                            com.ferlagod.miscuras.ui.screens.BradenScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }

                        composable("glossary") {
                            val configState by viewModel.configState.collectAsState()
                            com.ferlagod.miscuras.ui.screens.GlossaryScreen(
                                onBackClick = { navController.popBackStack() },
                                currentLanguage = configState.currentLanguage
                            )
                        }

                        composable("patient_detail/{patientId}") { backStackEntry ->
                            val patientId = backStackEntry.arguments?.getString("patientId")?.toLongOrNull() ?: return@composable
                            PatientDetailScreen(
                                patientId = patientId,
                                patientViewModel = patientViewModel,
                                onBackClick = { navController.popBackStack() },
                                onWoundClick = { woundId ->
                                    navController.navigate("wound_detail/$woundId")
                                }
                            )
                        }

                        composable("wound_detail/{woundId}") { backStackEntry ->
                            val woundId = backStackEntry.arguments?.getString("woundId")?.toLongOrNull() ?: return@composable
                            WoundDetailScreen(
                                woundId = woundId,
                                patientViewModel = patientViewModel,
                                onBackClick = { navController.popBackStack() },
                                onNewEvaluationClick = { wId ->
                                    viewModel.resetWizard(wId)
                                    navController.navigate("wound_eval/$wId")
                                },
                                onEditEvaluationClick = { evaluation ->
                                    viewModel.editEvaluation(evaluation)
                                    navController.navigate("wound_eval/${evaluation.woundId}")
                                }
                            )
                        }

                        composable("wound_eval/{woundId}") { backStackEntry ->
                            val woundId = backStackEntry.arguments?.getString("woundId")?.toLongOrNull() ?: -1L
                            
                            val evaluationState by viewModel.evaluationState.collectAsState()
                            
                            // Si se ha guardado, volver a la pantalla anterior
                            LaunchedEffect(evaluationState.isSaved) {
                                if (evaluationState.isSaved) {
                                    navController.popBackStack()
                                    viewModel.resetSavedState()
                                }
                            }

                            WoundScreen(
                                viewModel = viewModel,
                                woundIdForSave = if (woundId != -1L) woundId else null,
                                onBackToDashboard = { navController.popBackStack("dashboard", false) },
                                // Salir del asistente vuelve a la pantalla de origen (dashboard o detalle de herida)
                                onExit = { navController.popBackStack() }
                            )
                        }
                    }
                } }
            }
        }
    }
}
