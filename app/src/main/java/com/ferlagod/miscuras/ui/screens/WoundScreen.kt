/*
 * Mis Curas
 * Copyright (C) 2026 Fernando Lago (ferlagod)
 *
 * Este programa es software libre: puede redistribuirlo y/o modificarlo
 * bajo los términos de la Licencia Pública General GNU publicada por
 * la Free Software Foundation, ya sea la versión 3 de la Licencia, o
 * (a su elección) cualquier versión posterior.
 */
package com.ferlagod.miscuras.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.MenuBook
import com.ferlagod.miscuras.ui.ClinicalTermMapper
import com.ferlagod.miscuras.ui.screens.GlossaryScreen
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ferlagod.miscuras.data.entities.ApositoEntity
import com.ferlagod.miscuras.ui.WizardState
import com.ferlagod.miscuras.ui.EvaluationState
import com.ferlagod.miscuras.ui.ConfigState
import com.ferlagod.miscuras.ui.WoundViewModel
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.ui.graphics.graphicsLayer
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import java.io.FileOutputStream
import java.io.InputStream
import com.ferlagod.miscuras.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

// ============================================================
// PANTALLA PRINCIPAL — Router entre Selección y Resultados
// ============================================================

private enum class ScreenState {
    Splash, Selection, Results, Glossary, ArMeasure, Braden, Resvech
}

/**
 * Pantalla principal de la aplicación.
 * Orquesta la navegación interna (Splash -> Selección -> Resultados) y gestiona
 * los diálogos de ajustes y descargo de responsabilidad.
 * Pantalla principal del asistente de evaluación de heridas.
 * Orquesta el flujo de pasos (etiología, lecho, exudado, etc.) y muestra las recomendaciones finales.
 */
@Composable
fun WoundScreen(
    viewModel: WoundViewModel,
    woundIdForSave: Long? = null,
    onBackToDashboard: () -> Unit = {},
    onExit: () -> Unit = onBackToDashboard
) {
    val wizardState by viewModel.wizardState.collectAsStateWithLifecycle()
    val evaluationState by viewModel.evaluationState.collectAsStateWithLifecycle()
    val configState by viewModel.configState.collectAsStateWithLifecycle()
    val backupState by viewModel.backupState.collectAsStateWithLifecycle()
    var showSettings by remember { mutableStateOf(false) }
    var context = LocalContext.current

    // Contraseña de la copia cifrada: se pide antes de abrir el selector de archivos
    var backupPasswordMode by remember { mutableStateOf<String?>(null) } // "create" | "restore"
    var pendingBackupPassword by remember { mutableStateOf("") }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        uri?.let { viewModel.createBackup(it, pendingBackupPassword) }
        pendingBackupPassword = ""
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.restoreBackup(it, pendingBackupPassword) }
        pendingBackupPassword = ""
    }

    backupPasswordMode?.let { mode ->
        BackupPasswordDialog(
            isCreate = mode == "create",
            onDismiss = { backupPasswordMode = null },
            onConfirm = { password ->
                pendingBackupPassword = password
                backupPasswordMode = null
                if (mode == "create") {
                    createDocumentLauncher.launch("miscuras_backup.mcbk")
                } else {
                    openDocumentLauncher.launch(arrayOf("application/octet-stream", "application/zip", "application/x-zip-compressed", "multipart/x-zip", "*/*"))
                }
            }
        )
    }

    if (!configState.showSplash && !configState.hasSeenDisclaimer) {
        DisclaimerDialog(
            onAccept = { viewModel.acceptDisclaimer() }
        )
    }

    val currentScreenState = when {
        configState.showSplash -> ScreenState.Splash
        configState.showBraden -> ScreenState.Braden
        configState.showResvech -> ScreenState.Resvech
        configState.showGlossary -> ScreenState.Glossary
        configState.showArMeasure -> ScreenState.ArMeasure
        evaluationState.showResults -> ScreenState.Results
        else -> ScreenState.Selection
    }

    var showExitConfirm by rememberSaveable { mutableStateOf(false) }
    val requestExit = { if (viewModel.hasUnsavedChanges()) showExitConfirm = true else onExit() }

    // Atrás nunca descarta la evaluación en silencio: cierra la herramienta abierta, retrocede un
    // paso o, si se va a salir con datos sin guardar, pide confirmación.
    BackHandler(enabled = currentScreenState != ScreenState.Splash) {
        when (currentScreenState) {
            ScreenState.Braden -> viewModel.hideBraden()
            ScreenState.Resvech -> viewModel.hideResvech()
            ScreenState.Glossary -> viewModel.hideGlossary()
            ScreenState.ArMeasure -> viewModel.hideArMeasure()
            ScreenState.Results -> viewModel.previousStep()
            else -> if (configState.isExpertMode || wizardState.currentWizardStep == com.ferlagod.miscuras.ui.WizardStep.ETIOLOGY) {
                requestExit()
            } else {
                viewModel.previousStep()
            }
        }
    }

    if (showExitConfirm) {
        AlertDialog(
            onDismissRequest = { showExitConfirm = false },
            title = { Text(stringResource(R.string.exit_eval_title)) },
            text = { Text(stringResource(R.string.exit_eval_text)) },
            confirmButton = {
                TextButton(onClick = { showExitConfirm = false; onExit() }) {
                    Text(stringResource(R.string.exit_eval_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                Button(onClick = { showExitConfirm = false }) { Text(stringResource(R.string.exit_eval_stay)) }
            }
        )
    }

    if (showSettings) {
        SettingsDialog(
            currentLanguage = configState.currentLanguage,
            onLanguageChanged = { viewModel.changeLanguage(it) },
            currentTheme = configState.currentTheme,
            onThemeChanged = { viewModel.changeTheme(it) },
            onDismiss = { showSettings = false },
            onSuggestProductClick = { 
                showSettings = false
                viewModel.setAddProductDialogVisibility(true)
            },
            onBackupClick = {
                showSettings = false
                backupPasswordMode = "create"
            },
            onRestoreClick = {
                showSettings = false
                backupPasswordMode = "restore"
            }
        )
    }

    // Backup State handling
    when (backupState) {
        is com.ferlagod.miscuras.domain.BackupState.Loading -> {
            androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
                Box(modifier = Modifier.size(100.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
        is com.ferlagod.miscuras.domain.BackupState.Success -> {
            LaunchedEffect(Unit) {
                android.widget.Toast.makeText(context, context.getString(R.string.backup_success), android.widget.Toast.LENGTH_SHORT).show()
                viewModel.resetBackupState()
            }
        }
        is com.ferlagod.miscuras.domain.BackupState.Error -> {
            LaunchedEffect(Unit) {
                android.widget.Toast.makeText(context, context.getString(R.string.backup_error_prefix, (backupState as com.ferlagod.miscuras.domain.BackupState.Error).message), android.widget.Toast.LENGTH_LONG).show()
                viewModel.resetBackupState()
            }
        }
        else -> {}
    }

    AnimatedContent(
        targetState = currentScreenState,
        transitionSpec = {
            if (initialState == ScreenState.Splash) {
                // Desvanecimiento suave al salir del splash
                fadeIn(animationSpec = tween(600)) togetherWith fadeOut(animationSpec = tween(600))
            } else if (targetState == ScreenState.Results) {
                // Entrada lateral hacia resultados
                (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { -it } + fadeOut())
            } else {
                // Entrada lateral hacia selección
                (slideInHorizontally { -it } + fadeIn()) togetherWith (slideOutHorizontally { it } + fadeOut())
            }
        },
        label = "screen_transition"
    ) { screenState ->
        when (screenState) {
            ScreenState.Splash -> SplashContent()
            ScreenState.Selection -> {
                if (configState.isExpertMode) {
                    ExpertModeView(
                        wizardState = wizardState, evaluationState = evaluationState, configState = configState,
                        onEtiologyChanged = { viewModel.onEtiologyChanged(it) },
                        onLechoChanged = { viewModel.onLechoChanged(it) },
                        onExudadoChanged = { viewModel.onExudadoChanged(it) },
                        onExudateTypeChanged = { viewModel.onExudateTypeChanged(it) },
                        onBordesChanged = { viewModel.onBordesChanged(it) },
                        onPerilesionalChanged = { viewModel.onPerilesionalChanged(it) },
                        onInfeccionChanged = { viewModel.onInfeccionChanged(it) },
                        onInfectionGermChanged = { viewModel.onInfectionGermChanged(it) },
                        onPainLevelChanged = { viewModel.onPainLevelChanged(it) },
                        onWoundLengthChanged = { viewModel.onWoundLengthChanged(it) },
                        onWoundWidthChanged = { viewModel.onWoundWidthChanged(it) },
                        onWoundDepthChanged = { viewModel.onWoundDepthChanged(it) },
                        onHasCavitationChanged = { viewModel.onHasCavitationChanged(it) },
                        onCavitationDetailsChanged = { viewModel.onCavitationDetailsChanged(it) },
                        onSpecialLocationChanged = { viewModel.onSpecialLocationChanged(it) },
                        onFindApositoClick = { viewModel.buscarAposito() },
                        onNextStep = { viewModel.nextStep() },
                        onPreviousStep = { viewModel.previousStep() },
                        onSettingsClick = { showSettings = true },
                        onGlossaryClick = { viewModel.showGlossary() },
                        onArMeasureClick = { viewModel.showArMeasure() },
                        onBradenClick = { viewModel.showBraden() },
                        onToggleExpertMode = { viewModel.toggleExpertMode() }
                    )
                } else {
                    SelectionContent(
                        wizardState = wizardState, evaluationState = evaluationState, configState = configState,
                        onEtiologyChanged = { viewModel.onEtiologyChanged(it) },
                        onLechoChanged = { viewModel.onLechoChanged(it) },
                        onExudadoChanged = { viewModel.onExudadoChanged(it) },
                        onExudateTypeChanged = { viewModel.onExudateTypeChanged(it) },
                        onBordesChanged = { viewModel.onBordesChanged(it) },
                        onPerilesionalChanged = { viewModel.onPerilesionalChanged(it) },
                        onInfeccionChanged = { viewModel.onInfeccionChanged(it) },
                        onInfectionGermChanged = { viewModel.onInfectionGermChanged(it) },
                        onPainLevelChanged = { viewModel.onPainLevelChanged(it) },
                        onWoundLengthChanged = { viewModel.onWoundLengthChanged(it) },
                        onWoundWidthChanged = { viewModel.onWoundWidthChanged(it) },
                        onWoundDepthChanged = { viewModel.onWoundDepthChanged(it) },
                        onHasCavitationChanged = { viewModel.onHasCavitationChanged(it) },
                        onCavitationDetailsChanged = { viewModel.onCavitationDetailsChanged(it) },
                        onSpecialLocationChanged = { viewModel.onSpecialLocationChanged(it) },
                        onFindApositoClick = { viewModel.buscarAposito() },
                        onNextStep = { viewModel.nextStep() },
                        onPreviousStep = { viewModel.previousStep() },
                        onSettingsClick = { showSettings = true },
                        onGlossaryClick = { viewModel.showGlossary() },
                        onArMeasureClick = { viewModel.showArMeasure() },
                        onBradenClick = { viewModel.showBraden() },
                        onToggleExpertMode = { viewModel.toggleExpertMode() },
                        onExit = requestExit
                    )
                }
            }
            ScreenState.Results -> {
                ResultsContent(
                    wizardState = wizardState, evaluationState = evaluationState, configState = configState,
                    onPreviousStep = { viewModel.previousStep() },
                    onStartOver = { 
                        viewModel.resetWizard()
                        onBackToDashboard()
                    },
                    onSaveEvaluation = if (woundIdForSave != null) {
                        { viewModel.saveEvaluation(woundIdForSave) }
                    } else null,
                    onSuggestProductClick = { viewModel.setAddProductDialogVisibility(true) },
                    onCopyProductSummary = { productoNombre -> viewModel.generarResumenEvolutivo(productoNombre, context) },
                    onToggleProductSelection = { codigoCn -> viewModel.toggleProductSelection(codigoCn) },
                    onPhotoPathChanged = { viewModel.setPhotoPath(it) },
                    context = context,
                    onEditStep = { step -> viewModel.goToStep(step) },
                    onOpenBraden = { viewModel.showBraden() },
                    onOpenResvech = { viewModel.showResvech() },
                    onRequestAi = { viewModel.requestAiExplanation() },
                    onDateChanged = { viewModel.onEvaluationDateChanged(it) },
                    onNotesChanged = { viewModel.onNotesChanged(it) }
                )
            }
            ScreenState.Glossary -> {
                GlossaryScreen(
                    onBackClick = { viewModel.hideGlossary() },
                    currentLanguage = configState.currentLanguage
                )
            }
            ScreenState.Braden -> {
                com.ferlagod.miscuras.ui.screens.BradenScreen(
                    onBackClick = { viewModel.hideBraden() },
                    onScoreCalculated = { score -> viewModel.onBradenScoreUpdated(score) },
                    )
            }
            ScreenState.Resvech -> {
                com.ferlagod.miscuras.ui.screens.ResvechScreen(
                    onBackClick = { viewModel.hideResvech() },
                    onScoreCalculated = { score -> viewModel.onResvechScoreUpdated(score) }
                )
            }
            ScreenState.ArMeasure -> {
                com.ferlagod.miscuras.ui.screens.ARMeasureScreen(
                    onBackClick = { viewModel.hideArMeasure() },
                    onMeasured = { length, width -> viewModel.onArMeasured(length, width) }
                )
            }

        }
    }

    ProductSuggestionDialogs(viewModel)
}

/** Formulario para sugerir un producto y su resultado. Compartido por el inicio y la evaluación. */
@Composable
internal fun ProductSuggestionDialogs(viewModel: WoundViewModel) {
    val configState by viewModel.configState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    if (configState.showAddProductDialog) {
        SuggestProductDialog(
            isSubmitting = configState.isFormSubmitting,
            onDismiss = { viewModel.setAddProductDialogVisibility(false) },
            onSubmit = { name, isHealthPro, isLab, product, bed, exudate, other ->
                viewModel.submitProductSuggestion(
                    name = name,
                    isHealthProfessional = isHealthPro,
                    belongsToLaboratory = isLab,
                    productName = product,
                    woundBed = bed,
                    exudateLevel = exudate,
                    otherSuggestions = other,
                    context = context
                    )
            }
        )
    }

    if (configState.formResultMsg != null) {
        AlertDialog(
            onDismissRequest = { viewModel.clearFormResultMsg() },
            title = { Text(stringResource(R.string.results_title)) },
            text = { Text(configState.formResultMsg ?: "") },
            confirmButton = {
                TextButton(onClick = { viewModel.clearFormResultMsg() }) {
                    Text(stringResource(R.string.close_button))
                }
            }
        )
    }
}

/**
 * Componente que muestra la pantalla de carga (Splash) inicial
 * con una breve animación de desvanecimiento y escala.
 *
 * @param strings Textos localizados para el título y subtítulo.
 */
@Composable
private fun SplashContent() {
    val context = LocalContext.current
        var startAnimation by remember { mutableStateOf(false) }
    val alphaAnim by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0f,
        animationSpec = tween(durationMillis = 1000),
        label = "alpha"
    )
    val scaleAnim by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0.8f,
        animationSpec = tween(durationMillis = 1000),
        label = "scale"
    )

    LaunchedEffect(key1 = true) {
        startAnimation = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.graphicsLayer(
                alpha = alphaAnim,
                scaleX = scaleAnim,
                scaleY = scaleAnim
            )
        ) {
            Image(
                painter = painterResource(id = R.drawable.logo),
                contentDescription = stringResource(R.string.cd_logo),
                modifier = Modifier
                    .size(240.dp)
                    .clip(CircleShape)
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.splash_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}


// ============================================================
// PANTALLA DE SELECCIÓN — Formulario de evaluación
// ============================================================

/**
 * Vista del formulario de evaluación clínica.
 * Permite al usuario seleccionar el estado del lecho, el nivel de exudado
 * y si hay presencia de infección.
 *
 * @param uiState Estado actual de la UI con las selecciones.
 * @param strings Textos localizados.
 * @param onLechoChanged Callback cuando se cambia el lecho.
 * @param onExudadoChanged Callback cuando se cambia el exudado.
 * @param onInfeccionChanged Callback cuando se cambia el estado de infección.
 * @param onFindApositoClick Callback para iniciar la búsqueda de apósitos.
 * @param onSettingsClick Callback para abrir el menú de ajustes.
 * @param onGlossaryClick Callback para abrir el glosario.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionContent(
    wizardState: WizardState, evaluationState: EvaluationState, configState: ConfigState,
    onEtiologyChanged: (String) -> Unit,
    onLechoChanged: (String) -> Unit,
    onExudadoChanged: (String) -> Unit,
    onExudateTypeChanged: (String) -> Unit,
    onBordesChanged: (String) -> Unit,
    onPerilesionalChanged: (String) -> Unit,
    onInfeccionChanged: (Boolean) -> Unit,
    onInfectionGermChanged: (String) -> Unit,
    onPainLevelChanged: (Float) -> Unit,
    onWoundLengthChanged: (String) -> Unit,
    onWoundWidthChanged: (String) -> Unit,
    onWoundDepthChanged: (String) -> Unit,
    onHasCavitationChanged: (Boolean) -> Unit,
    onCavitationDetailsChanged: (String) -> Unit,
    onSpecialLocationChanged: (String) -> Unit,
    onFindApositoClick: () -> Unit,
    onNextStep: () -> Unit,
    onPreviousStep: () -> Unit,
    onSettingsClick: () -> Unit,
    onGlossaryClick: () -> Unit,
    onArMeasureClick: () -> Unit,
    onBradenClick: () -> Unit,
    onToggleExpertMode: () -> Unit,
    onExit: () -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    // Gestor de permisos de cámara
    val cameraPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            onArMeasureClick()
        }
    }
    
    
    val context = androidx.compose.ui.platform.LocalContext.current



    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Scaffold(
            containerColor = Color.Transparent,
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = R.drawable.logo),
                                contentDescription = stringResource(R.string.cd_logo),
                                modifier = Modifier.size(36.dp).clip(CircleShape)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.selection_header_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                val stepNames = listOf(
                                    stringResource(R.string.wizard_step_etiology),
                                    stringResource(R.string.wizard_step_size),
                                    stringResource(R.string.wizard_step_exudate),
                                    stringResource(R.string.wizard_step_edges),
                                    stringResource(R.string.wizard_step_infection)
                                )
                                val stepIndex = wizardState.currentWizardStep.ordinal
                                Text(
                                    text = stringResource(R.string.wizard_step_format, stepIndex + 1, stepNames.size, stepNames[stepIndex]),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        if (wizardState.currentWizardStep != com.ferlagod.miscuras.ui.WizardStep.ETIOLOGY) {
                            IconButton(onClick = onPreviousStep) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.wizard_back)
                                )
                            }
                        } else {
                            IconButton(onClick = onExit) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.wizard_exit)
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = onToggleExpertMode) {
                            Icon(
                                imageVector = if (configState.isExpertMode) Icons.Rounded.List else Icons.Rounded.AutoAwesome,
                                contentDescription = stringResource(R.string.expert_mode_title)
                            )
                        }
                        IconButton(onClick = onBradenClick) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = stringResource(R.string.cd_braden)
                            )
                        }
                        IconButton(onClick = onGlossaryClick) {
                            Icon(
                                imageVector = Icons.Rounded.MenuBook,
                                contentDescription = stringResource(R.string.cd_glossary)
                            )
                        }
                        IconButton(onClick = onSettingsClick) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.settings_title)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
                LinearProgressIndicator(
                    progress = { wizardState.currentWizardStep.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer
                )
            }
        },
        bottomBar = {
            val isPielIntacta = wizardState.selectedLecho == "Piel Intacta (Prevención)"
            val showSearchButton = (wizardState.currentWizardStep == com.ferlagod.miscuras.ui.WizardStep.INFECTION) || 
                                   (isPielIntacta && wizardState.currentWizardStep == com.ferlagod.miscuras.ui.WizardStep.ETIOLOGY)
            val showNextButton = when (wizardState.currentWizardStep) {
                com.ferlagod.miscuras.ui.WizardStep.ETIOLOGY -> true
                com.ferlagod.miscuras.ui.WizardStep.SIZE_AND_LOCATION -> true
                com.ferlagod.miscuras.ui.WizardStep.EXUDATE -> true
                com.ferlagod.miscuras.ui.WizardStep.EDGES -> true
                else -> false
            }

            if (!configState.isExpertMode && (showSearchButton || showNextButton)) {
                Surface(
                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.95f),
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        val stepReady = if (showSearchButton) wizardState.isComplete else wizardState.isStepComplete(wizardState.currentWizardStep)
                        if (!stepReady) {
                            Text(
                                text = stringResource(R.string.wizard_incomplete_hint),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                            )
                        }
                        Button(
                            onClick = if (showSearchButton) onFindApositoClick else onNextStep,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(16.dp),
                            enabled = !evaluationState.isLoading &&
                                (if (showSearchButton) wizardState.isComplete else wizardState.isStepComplete(wizardState.currentWizardStep)),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            if (evaluationState.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = if (isPielIntacta) stringResource(R.string.analyzing_prevention) else stringResource(R.string.analyzing_wound),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            } else {
                                if (showSearchButton) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.search_button),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                } else {
                                    Text(
                                        text = stringResource(R.string.next_button),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        val isPielIntacta = wizardState.selectedLecho == "Piel Intacta (Prevención)"
        AnimatedContent(
            targetState = wizardState.currentWizardStep,
            transitionSpec = {
                if (targetState.ordinal > initialState.ordinal) {
                    slideInHorizontally { width -> width } + fadeIn() togetherWith slideOutHorizontally { width -> -width } + fadeOut()
                } else {
                    slideInHorizontally { width -> -width } + fadeIn() togetherWith slideOutHorizontally { width -> width } + fadeOut()
                }
            },
            label = "wizard_animation",
            modifier = Modifier.padding(innerPadding).fillMaxSize()
        ) { step ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                contentPadding = PaddingValues(vertical = 32.dp)
            ) {
                if (wizardState.patientAllergies.isNotBlank()) {
                    item(key = "allergy_banner") {
                        com.ferlagod.miscuras.ui.components.AllergyBanner(wizardState.patientAllergies)
                    }
                }
                if (step == com.ferlagod.miscuras.ui.WizardStep.ETIOLOGY) {
                    if (evaluationState.copiedFrom != null || evaluationState.editingId != null) item(key = "origin_banner") { EvaluationOriginBanner(wizardState, evaluationState, onFindApositoClick) }
                }
                when (step) {
                    com.ferlagod.miscuras.ui.WizardStep.ETIOLOGY -> {
                        item {
                val currentEtiologyTrans = ClinicalTermMapper.translateClinicalTerm(wizardState.selectedEtiology, context)
                val optionsEtiologyTrans = WoundViewModel.opcionesEtiologia.map { ClinicalTermMapper.translateClinicalTerm(it, context) }.sorted()
                
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = stringResource(R.string.welcome_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.welcome_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                
                ChipGroupCard(
                    label = stringResource(R.string.etiology_label),
                    description = stringResource(R.string.etiology_desc),
                    selectedOption = currentEtiologyTrans,
                    options = optionsEtiologyTrans,
                    onOptionSelected = { 
                        onEtiologyChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesEtiologia))
                    },
                    chipType = "etiology",
                    required = true
                )
            }
                        item {
                val currentLechoTrans = if (wizardState.selectedLecho.isEmpty()) "" else ClinicalTermMapper.translateClinicalTerm(wizardState.selectedLecho, context)
                val optionsLechoTrans = WoundViewModel.opcionesLecho.map { ClinicalTermMapper.translateClinicalTerm(it, context) }
                ChipGroupCard(
                    label = stringResource(R.string.bed_state_label),
                    description = stringResource(R.string.bed_state_desc),
                    selectedOption = currentLechoTrans,
                    options = optionsLechoTrans,
                    onOptionSelected = { 
                        onLechoChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesLecho)) 
                    },
                    chipType = "tissue",
                    required = true
                )
            }
                    }
                    com.ferlagod.miscuras.ui.WizardStep.SIZE_AND_LOCATION -> {
                        item {
                    val locationOptionsTrans = listOf(
                        stringResource(R.string.location_none), 
                        context.getString(R.string.location_heel), 
                        context.getString(R.string.location_sacrum)
                    )
                    val currentLocationTrans = when (wizardState.specialLocation) {
                        "Talón" -> context.getString(R.string.location_heel)
                        "Sacro" -> context.getString(R.string.location_sacrum)
                        else -> stringResource(R.string.location_none)
                    }
                    
                    SizeInputCard(
                        lengthValue = wizardState.woundLength,
                        widthValue = wizardState.woundWidth,
                        depthValue = wizardState.woundDepth,
                        hasCavitation = wizardState.hasCavitation,
                        cavitationDetails = wizardState.cavitationDetails,
                        onLengthChange = onWoundLengthChanged,
                        onWidthChange = onWoundWidthChanged,
                        onDepthChange = onWoundDepthChanged,
                        onCavitationChange = onHasCavitationChanged,
                        onCavitationDetailsChange = onCavitationDetailsChanged,
                        locationSelected = currentLocationTrans,
                        locationOptions = locationOptionsTrans,
                        onLocationChange = { transLoc ->
                            val dbLoc = when(transLoc) {
                                context.getString(R.string.location_heel) -> "Talón"
                                context.getString(R.string.location_sacrum) -> "Sacro"
                                else -> "Ninguno"
                            }
                            onSpecialLocationChanged(dbLoc)
                        },
                        onArMeasureClick = {
                            val permission = android.Manifest.permission.CAMERA
                            val isGranted = androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
                            if (isGranted) {
                                onArMeasureClick()
                            } else {
                                cameraPermissionLauncher.launch(permission)
                            }
                        }
                    )
                }
                    }
                    com.ferlagod.miscuras.ui.WizardStep.EXUDATE -> {
                        item {
                val currentExudadoTrans = ClinicalTermMapper.translateClinicalTerm(wizardState.selectedExudado, context)
                val optionsExudadoTrans = WoundViewModel.opcionesExudado.map { ClinicalTermMapper.translateClinicalTerm(it, context) }
                ChipGroupCard(
                    label = stringResource(R.string.exudate_level_label),
                    description = stringResource(R.string.exudate_level_desc),
                    selectedOption = currentExudadoTrans,
                    options = optionsExudadoTrans,
                    onOptionSelected = { 
                        // Sin avance automático: el usuario confirma con "Siguiente"
                        onExudadoChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesExudado))
                    },
                    chipType = "exudate",
                    required = true
                )
            }
                        item {
                    val currentExuTypeTrans = ClinicalTermMapper.translateClinicalTerm(wizardState.selectedExudateType, context)
                    val optionsExuTypeTrans = WoundViewModel.opcionesTipoExudado.map { ClinicalTermMapper.translateClinicalTerm(it, context) }
                    ChipGroupCard(
                        label = stringResource(R.string.exudate_type_label),
                        description = stringResource(R.string.exudate_type_desc),
                        selectedOption = currentExuTypeTrans,
                        options = optionsExuTypeTrans,
                        onOptionSelected = { 
                            onExudateTypeChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesTipoExudado)) 
                        },
                        enabled = wizardState.selectedExudado.isNotEmpty() && wizardState.selectedExudado != "Nulo",
                        chipType = "exudate",
                        required = wizardState.selectedExudado.isNotEmpty() && wizardState.selectedExudado != "Nulo"
                    )
                }
                    }
                    com.ferlagod.miscuras.ui.WizardStep.EDGES -> {
                        item {
                val currentBordesTrans = ClinicalTermMapper.translateClinicalTerm(wizardState.selectedBordes, context)
                val optionsBordesTrans = WoundViewModel.opcionesBordes.map { ClinicalTermMapper.translateClinicalTerm(it, context) }
                ChipGroupCard(
                    label = stringResource(R.string.edges_label),
                    description = stringResource(R.string.edges_desc),
                    selectedOption = currentBordesTrans,
                    options = optionsBordesTrans,
                    onOptionSelected = { 
                        onBordesChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesBordes)) 
                    },
                    chipType = "edge",
                    required = true
                )
            }
                        item {
                val currentPeriTrans = ClinicalTermMapper.translateClinicalTerm(wizardState.selectedPerilesional, context)
                val optionsPeriTrans = WoundViewModel.opcionesPerilesional.map { ClinicalTermMapper.translateClinicalTerm(it, context) }
                ChipGroupCard(
                    label = stringResource(R.string.perilesional_label),
                    description = stringResource(R.string.perilesional_desc),
                    selectedOption = currentPeriTrans,
                    options = optionsPeriTrans,
                    onOptionSelected = { 
                        onPerilesionalChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesPerilesional)) 
                    },
                    
                    chipType = "perilesional",
                    required = true
                )
            }
                    }
                    com.ferlagod.miscuras.ui.WizardStep.INFECTION -> {
                        item {
                InfectionCard(
                    checked = wizardState.selectedInfeccion,
                    onCheckedChange = onInfeccionChanged,
                    enabled = true
                )
            }
                        item {
                    Text(
                        text = stringResource(R.string.infection_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                        if (wizardState.selectedInfeccion) item {
                    val germOptionsTrans = listOf(
                        stringResource(R.string.germ_none),
                        context.getString(R.string.germ_pseudomonas),
                        context.getString(R.string.germ_mrsa),
                        context.getString(R.string.germ_candida),
                        context.getString(R.string.germ_acinetobacter),
                        context.getString(R.string.germ_biofilm)
                    )
                    
                    val currentGermTrans = when(wizardState.infectionGerm) {
                        "Pseudomonas aeruginosa" -> context.getString(R.string.germ_pseudomonas)
                        "MRSA" -> context.getString(R.string.germ_mrsa)
                        "Candida albicans" -> context.getString(R.string.germ_candida)
                        "Acinetobacter" -> context.getString(R.string.germ_acinetobacter)
                        "Biofilm complejo" -> context.getString(R.string.germ_biofilm)
                        else -> stringResource(R.string.germ_none)
                    }
                    
                    GermSelectorCard(
                        germSelected = currentGermTrans,
                        germOptions = germOptionsTrans,
                        onGermChange = { transGerm ->
                            val dbGerm = when(transGerm) {
                                context.getString(R.string.germ_pseudomonas) -> "Pseudomonas aeruginosa"
                                context.getString(R.string.germ_mrsa) -> "MRSA"
                                context.getString(R.string.germ_candida) -> "Candida albicans"
                                context.getString(R.string.germ_acinetobacter) -> "Acinetobacter"
                                context.getString(R.string.germ_biofilm) -> "Biofilm complejo"
                                else -> "Desconocido"
                            }
                            onInfectionGermChanged(dbGerm)
                        },
                        )
                }
                        item {
                PainCard(
                    painLevel = wizardState.painLevel,
                    onPainChange = onPainLevelChanged,
                    enabled = !isPielIntacta
                )
            }
                    }
                }
            }
        }
    }
}
}
// ============================================================
// COMPONENTE — Tarjeta con Dropdown selector
// ============================================================

/** Colores semánticos de cada categoría de chip: (fondo seleccionado, color de acento). */
@Composable
private fun chipCategoryColors(chipType: String): Pair<Color, Color> {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (chipType) {
        "tissue" -> if (dark) com.ferlagod.miscuras.ui.theme.ChipTissueDark to com.ferlagod.miscuras.ui.theme.ChipTissueSelectedDark
                    else com.ferlagod.miscuras.ui.theme.ChipTissue to com.ferlagod.miscuras.ui.theme.ChipTissueSelected
        "exudate" -> if (dark) com.ferlagod.miscuras.ui.theme.ChipExudateDark to com.ferlagod.miscuras.ui.theme.ChipExudateSelectedDark
                     else com.ferlagod.miscuras.ui.theme.ChipExudate to com.ferlagod.miscuras.ui.theme.ChipExudateSelected
        "edge", "perilesional" -> if (dark) com.ferlagod.miscuras.ui.theme.ChipEdgeDark to com.ferlagod.miscuras.ui.theme.ChipEdgeSelectedDark
                                  else com.ferlagod.miscuras.ui.theme.ChipEdge to Color(0xFF9A6700) // ámbar oscuro: contraste AA sobre fondo claro
        "infection" -> if (dark) com.ferlagod.miscuras.ui.theme.ChipInfectionDark to com.ferlagod.miscuras.ui.theme.ChipInfectionSelectedDark
                       else com.ferlagod.miscuras.ui.theme.ChipInfection to com.ferlagod.miscuras.ui.theme.ChipInfectionSelected
        else -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ChipGroupCard(
    label: String,
    description: String,
    selectedOption: String,
    options: List<String>,
    onOptionSelected: (String) -> Unit,
    enabled: Boolean = true,
    chipType: String = "default", // "tissue", "exudate", "edge", "perilesional", "infection", "etiology"
    required: Boolean = false
) {
    val (selectedBg, accent) = chipCategoryColors(chipType)
    val missing = required && enabled && selectedOption.isBlank()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (missing) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = com.ferlagod.miscuras.ui.theme.Dimens.ElevationNone)
    ) {
        Column(modifier = Modifier.padding(com.ferlagod.miscuras.ui.theme.Dimens.CardPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(width = 4.dp, height = 18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (enabled) accent else accent.copy(alpha = 0.4f))
                )
                Spacer(modifier = Modifier.width(com.ferlagod.miscuras.ui.theme.Dimens.SpacingSm))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    modifier = Modifier.weight(1f)
                )
                if (missing) {
                    Text(
                        text = stringResource(R.string.wizard_required_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (description.isNotBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(start = 12.dp, top = 2.dp)
                )
            }
            Spacer(modifier = Modifier.height(com.ferlagod.miscuras.ui.theme.Dimens.SpacingMd))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(com.ferlagod.miscuras.ui.theme.Dimens.SpacingSm),
                verticalArrangement = Arrangement.spacedBy(com.ferlagod.miscuras.ui.theme.Dimens.SpacingSm)
            ) {
                options.forEach { option ->
                    val isSelected = option == selectedOption

                    val interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()
                    val scale by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (isPressed) 0.95f else 1f,
                        label = "scale"
                    )

                    FilterChip(
                        selected = isSelected,
                        onClick = { if (enabled) onOptionSelected(option) },
                        interactionSource = interactionSource,
                        label = {
                            Text(
                                text = option,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) accent else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp)) }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            selectedContainerColor = selectedBg,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        ),
                        border = androidx.compose.foundation.BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            if (isSelected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                        ),
                        shape = CircleShape,
                        enabled = enabled,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).scale(scale)
                    )
                }
            }
        }
    }
}

// ============================================================
// COMPONENTE — Tarjeta de Infección (Switch)
// ============================================================
// COMPONENTE — Tarjeta de Dolor (TIMERS)
// ============================================================

@Composable
private fun PainCard(
    painLevel: Float,
    onPainChange: (Float) -> Unit,
    enabled: Boolean = true
) {
    val painDescription = when {
        // EVA: 0 sin dolor · 1-3 leve · 4-6 moderado · 7-10 intenso
        painLevel == 0f -> stringResource(R.string.pain_none)
        painLevel <= 3f -> stringResource(R.string.pain_mild)
        painLevel <= 6f -> stringResource(R.string.pain_moderate)
        else -> stringResource(R.string.pain_severe)
    }

    val painColor = when {
        painLevel == 0f -> MaterialTheme.colorScheme.primary
        painLevel <= 3f -> androidx.compose.ui.graphics.Color(0xFF4CAF50)
        painLevel <= 6f -> androidx.compose.ui.graphics.Color(0xFFFF9800)
        else -> MaterialTheme.colorScheme.error
    }

    Card(
        modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.5f).shadow(
            elevation = 16.dp,
            shape = RoundedCornerShape(24.dp),
            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
        ),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.pain_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.pain_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${painLevel.toInt()}/10",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = painColor
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            androidx.compose.material3.Slider(
                value = painLevel,
                onValueChange = { if (enabled) onPainChange(it) },
                valueRange = 0f..10f,
                steps = 9,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = painColor,
                    activeTrackColor = painColor,
                    activeTickColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
            Text(
                text = painDescription,
                style = MaterialTheme.typography.labelLarge,
                color = painColor,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun InfectionCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Card(
        modifier = Modifier.fillMaxWidth().shadow(
            elevation = 16.dp,
            shape = RoundedCornerShape(24.dp),
            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
        ),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (!enabled) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
            } else if (checked) {
                if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) com.ferlagod.miscuras.ui.theme.ChipInfectionDark else com.ferlagod.miscuras.ui.theme.ChipInfection
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (!enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                } else if (checked) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.infection_label),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (!enabled) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    } else if (checked) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
                Text(
                    text = if (checked) stringResource(R.string.infection_detected) else stringResource(R.string.no_infection),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (!enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.error,
                    checkedTrackColor = MaterialTheme.colorScheme.errorContainer
                )
            )
        }
    }
}


// ============================================================
// PANTALLA DE RESULTADOS
// ============================================================

/**
 * Pantalla de resultados que muestra los productos recomendados según la evaluación.
 * Maneja tanto el estado de éxito (productos encontrados) como el estado
 * sin coincidencias (no se encontró ninguna regla aplicable).
 *
 * @param uiState Estado de la interfaz con los resultados.
 * @param strings Textos localizados.
 * @param onBack Acción para regresar a la pantalla de selección.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ResultsContent(
    wizardState: WizardState, evaluationState: EvaluationState, configState: ConfigState,
    onPreviousStep: () -> Unit,
    onStartOver: () -> Unit,
    onSaveEvaluation: (() -> Unit)?,
    onSuggestProductClick: () -> Unit,
    onCopyProductSummary: (String) -> String,
    onToggleProductSelection: (String) -> Unit,
    onPhotoPathChanged: (String?) -> Unit,
    context: android.content.Context,
    onEditStep: (com.ferlagod.miscuras.ui.WizardStep) -> Unit = {},
    onOpenBraden: () -> Unit = {},
    onOpenResvech: () -> Unit = {},
    onRequestAi: () -> Unit = {},
    onDateChanged: (Long?) -> Unit = {},
    onNotesChanged: (String) -> Unit = {}
) {
    var selectedProduct by remember { mutableStateOf<ApositoEntity?>(null) }

    // Helpers para fotos
    val photoScope = rememberCoroutineScope()
    // Guardado con rememberSaveable: la app de cámara puede provocar la recreación de la actividad
    // (giro de pantalla o cierre del proceso) y sin la ruta la foto tomada se perdería.
    var currentPhotoPath by rememberSaveable { mutableStateOf<String?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val pending = currentPhotoPath?.let { File(it) }
        if (success && pending != null) {
            val captured = pending
            photoScope.launch {
                com.ferlagod.miscuras.domain.ImageCompressor.compressInPlace(captured)
                onPhotoPathChanged(captured.absolutePath)
            }
        } else {
            // Captura cancelada: algunas apps de cámara dejan un archivo vacío
            pending?.let { f -> if (f.exists()) f.delete() }
        }
        currentPhotoPath = null
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            val photoFile = File(context.filesDir, "photos")
            if (!photoFile.exists()) photoFile.mkdirs()
            val newFile = File(photoFile, "IMG_CAM_${java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())}.jpg")
            currentPhotoPath = newFile.absolutePath
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", newFile)
            takePictureLauncher.launch(uri)
        } else {
            android.widget.Toast.makeText(context, context.getString(R.string.camera_permission_denied), android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            // Copiar la imagen al almacenamiento interno y comprimirla, fuera del hilo principal
            photoScope.launch {
                try {
                    val newFile = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val photoFile = File(context.filesDir, "photos")
                        if (!photoFile.exists()) photoFile.mkdirs()
                        val target = File(photoFile, "IMG_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(target).use { output -> input.copyTo(output) }
                        }
                        target
                    }
                    com.ferlagod.miscuras.domain.ImageCompressor.compressInPlace(newFile)
                    // Propagamos al ViewModel
                    onPhotoPathChanged(newFile.absolutePath)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    // Listas de productos agrupados por uso
    val productosPrimariosAgrupados = remember(evaluationState.productos) { 
        evaluationState.productos.filter { it.usoPrimarioSecundario.contains("Primari", ignoreCase = true) || it.usoPrimarioSecundario.contains("Ambos", ignoreCase = true) }
        .groupBy { it.familiaGenerica } 
    }
    val productosSecundariosAgrupados = remember(evaluationState.productos) { 
        // Los de uso mixto ("Ambos") ya aparecen en primarios con su indicación: no se duplican
        evaluationState.productos.filter { it.usoPrimarioSecundario.contains("Secundari", ignoreCase = true) && !it.usoPrimarioSecundario.contains("Ambos", ignoreCase = true) }
        .groupBy { it.familiaGenerica } 
    }
    
    val prioritizedFamilies = remember(evaluationState.familiaRecomendada, wizardState) {
        com.ferlagod.miscuras.domain.rules.RulesEngine().prioritizeFamilies(
            ClinicalTermMapper.splitFamilies(evaluationState.familiaRecomendada.orEmpty()), wizardState
        )
    }
    // Los productos siguen el mismo orden que las familias recomendadas
    val familyOrder = prioritizedFamilies.withIndex().associate { (i, f) -> f.family to i }
    val familiasPrimariasOrdenadas = remember(productosPrimariosAgrupados, prioritizedFamilies) {
        productosPrimariosAgrupados.keys.sortedWith(compareBy<String>({ familyOrder[it] ?: 999 }, { it }))
    }
    val familiasSecundariasOrdenadas = remember(productosSecundariosAgrupados, prioritizedFamilies) {
        productosSecundariosAgrupados.keys.sortedWith(compareBy<String>({ familyOrder[it] ?: 999 }, { it }))
    }

    // La primera familia (la de mayor prioridad) se muestra desplegada
    var expandedFamiliesPrimary by remember(familiasPrimariasOrdenadas) { mutableStateOf(familiasPrimariasOrdenadas.take(1).toSet()) }
    var expandedFamiliesSecondary by remember(familiasSecundariasOrdenadas) { mutableStateOf(emptySet<String>()) }

    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current


    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.results_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onPreviousStep) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            // Guardar siempre a la vista, sin tener que recorrer toda la lista de productos
            if (onSaveEvaluation != null) {
                Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onSaveEvaluation,
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(androidx.compose.material.icons.Icons.Rounded.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        val selected = evaluationState.selectedTreatmentProducts.size
                        Text(
                            stringResource(if (evaluationState.editingId != null) R.string.save_changes_button else R.string.save_evaluation_button) + if (selected > 0) " ($selected)" else "",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        run {
            // Misma pantalla con o sin productos: la valoración, la foto y el guardado siempre están disponibles
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)
            ) {
                // Alergias del paciente
                if (wizardState.patientAllergies.isNotBlank()) {
                    item {
                        com.ferlagod.miscuras.ui.components.AllergyBanner(wizardState.patientAllergies)
                    }
                }

                // Alertas de Seguridad
                if (evaluationState.safetyAlerts.isNotEmpty()) {
                    item {
                        SafetyAlertsCard(alerts = evaluationState.safetyAlerts)
                    }
                }

                // Alerta Preventiva Braden
                if (evaluationState.bradenScore != null && evaluationState.bradenScore!! <= 12) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.Warning,
                                        contentDescription = stringResource(R.string.cd_alert),
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = String.format(java.util.Locale.US, stringResource(R.string.braden_preventive_alert), evaluationState.bradenScore.toString()),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.braden_high_risk_text),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                // Familia recomendada
                if (evaluationState.noMatchFound) {
                    item {
                        NoMatchContent(
                            modifier = Modifier.fillMaxWidth(),
                            lecho = wizardState.selectedLecho,
                            exudado = wizardState.selectedExudado,
                            infeccion = wizardState.selectedInfeccion,
                        )
                    }
                }
                if (evaluationState.familiaRecomendada != null) item {
                    RecommendedFamilyCard(prioritizedFamilies)
                }

                // Frecuencia de Cura
                if (evaluationState.cureFrequency != null) {
                    item {
                        Spacer(modifier = Modifier.height(8.dp))
                        FrequencyCard(
                            frequency = ClinicalTermMapper.translateClinicalTerm(evaluationState.cureFrequency, context)
                        )
                    }
                }

                // Resumen de la evaluación
                item {
                    EvaluationSummaryCard(
                        wizardState = wizardState,
                        evaluationState = evaluationState,
                        onEditStep = onEditStep,
                        onOpenBraden = onOpenBraden,
                        onOpenResvech = onOpenResvech
                    )
                }

                // Título de la sección de productos
                if (familiasPrimariasOrdenadas.isNotEmpty()) item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.primary_dressing_category),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                familiasPrimariasOrdenadas.forEach { familia ->
                    val isExpanded = expandedFamiliesPrimary.contains(familia)
                    val productosDeFamilia = productosPrimariosAgrupados[familia] ?: emptyList()

                    item {
                        androidx.compose.material3.Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable {
                                    expandedFamiliesPrimary = if (isExpanded) {
                                        expandedFamiliesPrimary - familia
                                    } else {
                                        expandedFamiliesPrimary + familia
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${ClinicalTermMapper.translateClinicalTerm(familia, context)} (${productosDeFamilia.size})",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                androidx.compose.material3.Icon(
                                    imageVector = if (isExpanded) Icons.Rounded.ArrowDropUp else Icons.Rounded.ArrowDropDown,
                                    contentDescription = stringResource(R.string.cd_expand_collapse),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    
                    if (isExpanded) {
                        items(productosDeFamilia) { producto ->
                            ProductCard(
                                producto = producto,
                                isSelected = evaluationState.selectedTreatmentProducts.contains(producto.nombreComercial),
                                onClick = {
                                    selectedProduct = producto
                                },
                                onCopyClick = {
                                    val resumen = onCopyProductSummary(producto.nombreComercial)
                                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(resumen))
                                    android.widget.Toast.makeText(context, context.getString(R.string.copy_summary_toast), android.widget.Toast.LENGTH_SHORT).show()
                                },
                                onSelectClick = {
                                    onToggleProductSelection(producto.nombreComercial)
                                }
                            )
                        }
                    }
                }

                if (familiasSecundariasOrdenadas.isNotEmpty()) item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.secondary_dressing_category),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                familiasSecundariasOrdenadas.forEach { familia ->
                    val isExpanded = expandedFamiliesSecondary.contains(familia)
                    val productosDeFamilia = productosSecundariosAgrupados[familia] ?: emptyList()

                    item {
                        androidx.compose.material3.Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable {
                                    expandedFamiliesSecondary = if (isExpanded) {
                                        expandedFamiliesSecondary - familia
                                    } else {
                                        expandedFamiliesSecondary + familia
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${ClinicalTermMapper.translateClinicalTerm(familia, context)} (${productosDeFamilia.size})",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                androidx.compose.material3.Icon(
                                    imageVector = if (isExpanded) Icons.Rounded.ArrowDropUp else Icons.Rounded.ArrowDropDown,
                                    contentDescription = stringResource(R.string.cd_expand_collapse),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    
                    if (isExpanded) {
                        items(productosDeFamilia) { producto ->
                            ProductCard(
                                producto = producto,
                                isSelected = evaluationState.selectedTreatmentProducts.contains(producto.nombreComercial),
                                onClick = {
                                    selectedProduct = producto
                                },
                                onCopyClick = {
                                    val resumen = onCopyProductSummary(producto.nombreComercial)
                                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(resumen))
                                    android.widget.Toast.makeText(context, context.getString(R.string.copy_summary_toast), android.widget.Toast.LENGTH_SHORT).show()
                                },
                                onSelectClick = {
                                    onToggleProductSelection(producto.nombreComercial)
                                }
                            )
                        }
                    }
                }

                // AI Response
                if (evaluationState.familiaRecomendada != null) item {
                    AiResponseCard(
                        isLoading = evaluationState.isAiLoading,
                        response = evaluationState.aiResponse,
                        offlineText = if (evaluationState.aiFailed) stringResource(
                            R.string.ai_offline_format,
                            ClinicalTermMapper.translateClinicalTerm(wizardState.selectedLecho, context),
                            ClinicalTermMapper.translateClinicalTerm(wizardState.selectedExudado, context),
                            ClinicalTermMapper.translateFamilies(evaluationState.familiaRecomendada.orEmpty(), context)
                        ) else null,
                        onRequest = onRequestAi
                    )
                }

                // Imagen del lecho
                item {
                    val lechoImageResId = when(wizardState.selectedLecho) {
                        "Necrosis" -> R.drawable.img_necrosis
                        "Esfacelo" -> R.drawable.img_esfacelo
                        "Granulación" -> R.drawable.img_granulacion
                        "Epitelización" -> R.drawable.img_epitelial
                        else -> null
                    }
                    if (lechoImageResId != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painter = painterResource(id = lechoImageResId),
                                contentDescription = wizardState.selectedLecho,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
                
                // Sección de Foto (Opcional)
                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = stringResource(R.string.photo_record_optional),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            
                            if (!wizardState.photoPath.isNullOrBlank()) {
                                AsyncImage(
                                    model = File(wizardState.photoPath),
                                    contentDescription = stringResource(R.string.cd_wound_photo),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(200.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                TextButton(onClick = { onPhotoPathChanged(null) }) {
                                    Text(stringResource(R.string.delete_photo_button), color = MaterialTheme.colorScheme.error)
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    Button(
                                        onClick = {
                                            val permission = android.Manifest.permission.CAMERA
                                            val isGranted = androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                            if (isGranted) {
                                                // Create temp file for camera
                                                val photoFile = File(context.filesDir, "photos")
                                                if (!photoFile.exists()) photoFile.mkdirs()
                                                val newFile = File(photoFile, "IMG_CAM_${java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())}.jpg")
                                                currentPhotoPath = newFile.absolutePath
                                                val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", newFile)
                                                takePictureLauncher.launch(uri)
                                            } else {
                                                cameraPermissionLauncher.launch(permission)
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.take_photo_button))
                                    }
                                    
                                    OutlinedButton(
                                        onClick = {
                                            pickMediaLauncher.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        }
                                    ) {
                                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = stringResource(R.string.gallery_button))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.gallery_button))
                                    }
                                }
                            }
                        }
                    }
                }

                // Fecha y notas de la cura
                if (onSaveEvaluation != null) item {
                    EvaluationDateAndNotes(
                        date = wizardState.evaluationDate,
                        notes = wizardState.notes,
                        onDateChanged = onDateChanged,
                        onNotesChanged = onNotesChanged
                    )
                }

                // Botón para sugerir producto
                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = onSuggestProductClick,
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text(stringResource(R.string.suggest_product_button))
                    }
                }
            }
        }
    }

    // Diálogo de detalles del producto
    if (selectedProduct != null) {
        ProductDetailDialog(
            producto = selectedProduct!!,
            onDismiss = { selectedProduct = null }
        )
    }
}

// ============================================================
// COMPONENTE — Resumen de la evaluación
// ============================================================

/**
 * Resumen completo de la evaluación antes de guardar. Cada fila lleva al paso del asistente
 * donde se introdujo el dato para corregirlo; las escalas se abren directamente.
 */
@Composable
private fun EvaluationSummaryCard(
    wizardState: WizardState,
    evaluationState: EvaluationState,
    onEditStep: (com.ferlagod.miscuras.ui.WizardStep) -> Unit,
    onOpenBraden: () -> Unit,
    onOpenResvech: () -> Unit
) {
    val context = LocalContext.current
    val t = { term: String -> if (term.isBlank()) "—" else ClinicalTermMapper.translateClinicalTerm(term, context) }
    val step = com.ferlagod.miscuras.ui.WizardStep.entries
    val size = if (wizardState.woundLength.isNotBlank() && wizardState.woundWidth.isNotBlank()) {
        buildString {
            append("${wizardState.woundLength} × ${wizardState.woundWidth}")
            if (wizardState.woundDepth.isNotBlank()) append(" × ${wizardState.woundDepth}")
            append(" cm")
        }
    } else stringResource(R.string.rep_unspecified)
    val location = if (wizardState.specialLocation != "Ninguno") " · ${t(wizardState.specialLocation)}" else ""
    val exudate = t(wizardState.selectedExudado) + if (wizardState.selectedExudateType.isNotBlank()) " (${t(wizardState.selectedExudateType)})" else ""
    val infection = if (wizardState.selectedInfeccion) {
        stringResource(R.string.yes) + if (wizardState.infectionGerm != "Desconocido") " · ${t(wizardState.infectionGerm)}" else ""
    } else stringResource(R.string.no)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.evaluation_done),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.summary_tap_to_edit),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!wizardState.isPielIntacta) {
                SummaryRow(stringResource(R.string.etiology_label), t(wizardState.selectedEtiology)) { onEditStep(step[0]) }
            }
            SummaryRow(stringResource(R.string.bed_state_label), t(wizardState.selectedLecho), accent = true) { onEditStep(step[0]) }
            if (!wizardState.isPielIntacta) {
                SummaryRow(stringResource(R.string.wizard_step_size), size + location) { onEditStep(step[1]) }
                SummaryRow(stringResource(R.string.wizard_step_exudate), exudate) { onEditStep(step[2]) }
                SummaryRow(stringResource(R.string.edges_label), t(wizardState.selectedBordes)) { onEditStep(step[3]) }
                SummaryRow(stringResource(R.string.perilesional_label), t(wizardState.selectedPerilesional)) { onEditStep(step[3]) }
                SummaryRow(stringResource(R.string.expert_section_infection), infection, isError = wizardState.selectedInfeccion) { onEditStep(step[4]) }
                SummaryRow(stringResource(R.string.pain_title), "${wizardState.painLevel.toInt()}/10") { onEditStep(step[4]) }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            SummaryRow(
                stringResource(R.string.tool_braden),
                evaluationState.bradenScore?.let { "$it / 23" } ?: stringResource(R.string.summary_scale_not_done),
                trailingIcon = if (evaluationState.bradenScore == null) Icons.Rounded.Add else Icons.Rounded.Edit,
                onClick = onOpenBraden
            )
            SummaryRow(
                stringResource(R.string.tool_resvech),
                evaluationState.resvechScore?.let { "$it / 35" } ?: stringResource(R.string.summary_scale_not_done),
                trailingIcon = if (evaluationState.resvechScore == null) Icons.Rounded.Add else Icons.Rounded.Edit,
                onClick = onOpenResvech
            )
        }
    }
}

@Composable
private fun SummaryRow(
    label: String,
    value: String,
    accent: Boolean = false,
    isError: Boolean = false,
    trailingIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.Edit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (accent || isError) FontWeight.Bold else FontWeight.Medium,
            color = when {
                isError -> MaterialTheme.colorScheme.error
                accent -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.weight(0.58f)
        )
        Icon(
            trailingIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun SummaryChip(label: String, isError: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isError) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        tonalElevation = 0.dp
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (isError) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

// ============================================================
// COMPONENTE — Tarjeta de familia recomendada
// ============================================================

/** Las familias más adecuadas para el problema dominante, con su motivo; el resto, plegado. */
@Composable
private fun RecommendedFamilyCard(families: List<com.ferlagod.miscuras.domain.rules.FamilyReason>) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val top = families.take(3)
    val others = families.drop(3)
    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(if (others.isEmpty()) (if (top.size > 1) R.string.recommended_family_plural else R.string.recommended_family_singular) else R.string.families_top_title),
                style = MaterialTheme.typography.labelLarge
            )
            top.forEach { (family, reason) ->
                Row {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(top = 2.dp).size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = ClinicalTermMapper.translateClinicalTerm(family, context),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(text = stringResource(reason), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (others.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.families_more_format, others.size),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.cd_expand_collapse)
                    )
                }
                if (expanded) {
                    others.forEach { (family, reason) ->
                        Text(
                            text = "${ClinicalTermMapper.translateClinicalTerm(family, context)}: ${stringResource(reason)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FrequencyCard(frequency: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.LocalHospital,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(
                    text = stringResource(R.string.cure_frequency_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = frequency,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }
    }
}

// ============================================================
// COMPONENTE — Tarjeta de producto
// ============================================================

@Composable
private fun ProductCard(
    producto: ApositoEntity,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onCopyClick: () -> Unit,
    onSelectClick: (() -> Unit)? = null
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
        border = if (isSelected) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
            // Miniatura del producto cargada con Coil
            Surface(
                modifier = Modifier.size(52.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                tonalElevation = 1.dp
            ) {
                val context = LocalContext.current
        val imageResId: Int = remember(producto.imagenUrl) {
                    val id = context.resources.getIdentifier(producto.imagenUrl, "drawable", context.packageName)
                    if (id != 0) id else R.drawable.logo
                }
                AsyncImage(
                    model = imageResId,
                    contentDescription = producto.nombreComercial,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = painterResource(id = R.drawable.logo),
                    error = painterResource(id = R.drawable.logo)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = producto.nombreComercial,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = producto.fabricante,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (producto.usoPrimarioSecundario.contains("Ambos", ignoreCase = true)) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.product_use_both),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                // Dimensiones debajo del nombre para evitar comprimir el texto
                Spacer(modifier = Modifier.height(6.dp))
                val dimensionesList = producto.dimensiones.split("/").map { it.trim() }
                if (dimensionesList.size > 1) {
                    // Múltiples medidas: mostrar cada una en su propia línea
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        dimensionesList.forEach { dim ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = dim,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                } else {
                    // Una sola medida: badge inline
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = producto.dimensiones,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onSelectClick != null) {
                    Button(
                        onClick = onSelectClick,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    ) {
                        Icon(
                            imageVector = if (isSelected) androidx.compose.material.icons.Icons.Rounded.CheckCircle else androidx.compose.material.icons.Icons.Outlined.AddCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isSelected) stringResource(R.string.added_button) else stringResource(R.string.add_button))
                    }
                }

                OutlinedButton(
                    onClick = onCopyClick,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.copy_summary_button))
                }
            }
        }
    }
}

/**
 * Diálogo flotante que muestra la información detallada de un producto (apósito).
 * Incluye imagen ampliada, código CN, medidas, indicaciones e interacciones.
 *
 * @param producto Entidad de la base de datos con los detalles del producto.
 * @param strings Textos localizados.
 * @param onDismiss Acción a ejecutar al cerrar el diálogo.
 */
@Composable
private fun ProductDetailDialog(
    producto: ApositoEntity,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Imagen de gran tamaño con Coil
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    val context = LocalContext.current
        val imageResId: Int = remember(producto.imagenUrl) {
                        val id = context.resources.getIdentifier(producto.imagenUrl, "drawable", context.packageName)
                        if (id != 0) id else R.drawable.logo
                    }
                    AsyncImage(
                        model = imageResId,
                        contentDescription = producto.nombreComercial,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp),
                        placeholder = painterResource(id = R.drawable.logo),
                        error = painterResource(id = R.drawable.logo)
                    )
                }

                // Cabecera del producto
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = producto.nombreComercial,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.product_manufacturer, producto.fabricante),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Badges clínicos
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "CN ${producto.codigoCn}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = producto.dimensiones,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        val usageTrans = when (producto.usoPrimarioSecundario) {
                            "Primario" -> stringResource(R.string.primary_use_label)
                            "Secundario" -> stringResource(R.string.secondary_use_label)
                            else -> "${stringResource(R.string.primary_use_label)} / ${stringResource(R.string.secondary_use_label)}"
                        }
                        Text(
                            text = usageTrans,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // Descripción
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.clinical_mechanism),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = producto.descripcion,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Interacciones
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.precautions_title),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    Text(
                        text = producto.interacciones,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }

                // Botón Cerrar
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(
                        text = stringResource(R.string.close_button),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

// ============================================================
// COMPONENTE — Sin coincidencia
// ============================================================

@Composable
private fun NoMatchContent(
    modifier: Modifier = Modifier,
    lecho: String,
    exudado: String,
    infeccion: Boolean,
    ) {
    val context = LocalContext.current
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            modifier = Modifier.size(80.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.SearchOff,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.no_match_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.no_match_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val lang = if (stringResource(R.string.language_label) == "Idioma") "es" else if (stringResource(R.string.language_label) == "Language") "en" else "pt"
            SummaryChip(label = ClinicalTermMapper.translateClinicalTerm(lecho, context))
            SummaryChip(label = ClinicalTermMapper.translateClinicalTerm(exudado, context))
            if (infeccion) {
                SummaryChip(label = stringResource(R.string.infection_chip), isError = true)
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.no_match_subtitle2),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.outline,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Diálogo de descargo de responsabilidad legal.
 * Debe ser aceptado por el usuario la primera vez que ingresa a la aplicación.
 *
 * @param strings Textos localizados.
 * @param onAccept Acción a ejecutar cuando el usuario acepta el descargo.
 */
@Composable
private fun DisclaimerDialog(onAccept: () -> Unit) {
    AlertDialog(
        onDismissRequest = { /* No dismiss by clicking outside */ },
        confirmButton = {
            Button(
                onClick = onAccept,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Text(
                    text = stringResource(R.string.accept_button),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
        },
        icon = {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = stringResource(R.string.cd_alert),
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(36.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.disclaimer_title),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.disclaimer_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp
    )
}

/**
 * Menú flotante (Dialog) para configurar los ajustes de la aplicación.
 * Permite cambiar el tema visual (Claro, Oscuro, Sistema) y el idioma, además de
 * mostrar información de la versión y enlaces del desarrollador.
 *
 * @param currentLanguage Idioma actual seleccionado.
 * @param onLanguageChanged Función para actualizar el idioma.
 * @param currentTheme Tema visual actual.
 * @param onThemeChanged Función para actualizar el tema.
 * @param onDismiss Acción al cerrar el diálogo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    currentLanguage: String,
    onLanguageChanged: (String) -> Unit,
    currentTheme: String,
    onThemeChanged: (String) -> Unit,
    onDismiss: () -> Unit,
    onSuggestProductClick: () -> Unit,
    onBackupClick: () -> Unit = {},
    onRestoreClick: () -> Unit = {},
    onSyncClick: (() -> Unit)? = null
) {
        val uriHandler = LocalUriHandler.current
    var showDeveloperInfo by remember { mutableStateOf(false) }

    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle() }
    ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // --- TEMA ---
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.theme_label),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("light" to stringResource(R.string.theme_light), "dark" to stringResource(R.string.theme_dark), "system" to stringResource(R.string.theme_system)).forEach { (mode, label) ->
                            val selected = currentTheme == mode
                            FilterChip(
                                selected = selected,
                                onClick = { onThemeChanged(mode) },
                                label = { Text(label) },
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // --- IDIOMA ---
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.language_label),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("es" to stringResource(R.string.language_es), "en" to stringResource(R.string.language_en), "pt" to stringResource(R.string.language_pt)).forEach { (lang, label) ->
                            val selected = currentLanguage == lang
                            FilterChip(
                                selected = selected,
                                onClick = { onLanguageChanged(lang) },
                                label = { Text(label) },
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // --- SUGERENCIAS ---
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_suggest_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = stringResource(R.string.settings_suggest_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onSuggestProductClick,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.suggest_product_button))
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // --- SINCRONIZACIÓN ---
                if (onSyncClick != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.sync_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = stringResource(R.string.sync_settings_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onSyncClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Text(stringResource(R.string.sync_open))
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                // --- COPIAS DE SEGURIDAD ---
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_backup_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = stringResource(R.string.settings_backup_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onBackupClick,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.settings_backup_export))
                        }
                        Button(
                            onClick = onRestoreClick,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.settings_backup_restore))
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // --- INFORMACIÓN ---
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.app_version_label),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = com.ferlagod.miscuras.BuildConfig.VERSION_NAME,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = stringResource(R.string.settings_developer),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Button(
                        onClick = { showDeveloperInfo = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.developer_label))
                    }

                    if (showDeveloperInfo) {
                        DeveloperInfoDialog(onDismiss = { showDeveloperInfo = false })
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = stringResource(R.string.donations_label),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Button(
                        onClick = { uriHandler.openUri("https://liberapay.com/ferlagod./") },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.donation_button_text))
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = stringResource(R.string.source_code_label),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    OutlinedButton(
                        onClick = { uriHandler.openUri("https://github.com/ferlagod") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("GitHub")
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = stringResource(R.string.settings_privacy),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    OutlinedButton(
                        onClick = { uriHandler.openUri("https://ferlagod.github.io/miscuras/") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.settings_privacy_view))
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(
                        text = stringResource(R.string.close_button),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
}

// ============================================================
// COMPONENTE — Diálogo para Sugerir Producto
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SuggestProductDialog(
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, Boolean, Boolean, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var isHealthPro by remember { mutableStateOf(false) }
    var isLab by remember { mutableStateOf(false) }
    var productName by remember { mutableStateOf("") }
    var woundBed by remember { mutableStateOf("") }
    var exudateLevel by remember { mutableStateOf("") }
    var otherSuggestions by remember { mutableStateOf("") }

    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle() }
    ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.suggest_product_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name_field_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(checked = isHealthPro, onCheckedChange = { isHealthPro = it })
                    Text(stringResource(R.string.is_health_pro_label), style = MaterialTheme.typography.bodyMedium)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(checked = isLab, onCheckedChange = { isLab = it })
                    Text(stringResource(R.string.is_lab_label), style = MaterialTheme.typography.bodyMedium)
                }

                OutlinedTextField(
                    value = productName,
                    onValueChange = { productName = it },
                    label = { Text(stringResource(R.string.product_name_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = woundBed,
                    onValueChange = { woundBed = it },
                    label = { Text(stringResource(R.string.product_bed_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = exudateLevel,
                    onValueChange = { exudateLevel = it },
                    label = { Text(stringResource(R.string.product_exudate_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = otherSuggestions,
                    onValueChange = { otherSuggestions = it },
                    label = { Text(stringResource(R.string.other_suggestions_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    maxLines = 3
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isSubmitting
                    ) {
                        Text(stringResource(R.string.cancel_button))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSubmit(name, isHealthPro, isLab, productName, woundBed, exudateLevel, otherSuggestions)
                        },
                        enabled = !isSubmitting && name.isNotBlank() && productName.isNotBlank()
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.form_sending_msg))
                        } else {
                            Text(stringResource(R.string.send_button))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(32.dp))
        }
}

// ============================================================
// COMPONENTE — Tarjeta de Tamaño y Ubicación
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SizeInputCard(
    lengthValue: String,
    widthValue: String,
    depthValue: String,
    hasCavitation: Boolean,
    cavitationDetails: String,
    onLengthChange: (String) -> Unit,
    onWidthChange: (String) -> Unit,
    onDepthChange: (String) -> Unit,
    onCavitationChange: (Boolean) -> Unit,
    onCavitationDetailsChange: (String) -> Unit,
    locationSelected: String,
    locationOptions: List<String>,
    onLocationChange: (String) -> Unit,
    onArMeasureClick: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    Card(
        modifier = Modifier.fillMaxWidth().shadow(
            elevation = 16.dp,
            shape = RoundedCornerShape(24.dp),
            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
        ),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.wound_size_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.wound_size_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = lengthValue,
                    onValueChange = { 
                        if (it.isEmpty() || it.matches(Regex("^\\d*[,.]?\\d*\$"))) onLengthChange(it) 
                    },
                    label = { Text(stringResource(R.string.wound_length_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )
                OutlinedTextField(
                    value = widthValue,
                    onValueChange = { 
                        if (it.isEmpty() || it.matches(Regex("^\\d*[,.]?\\d*\$"))) onWidthChange(it) 
                    },
                    label = { Text(stringResource(R.string.wound_width_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )
                OutlinedTextField(
                    value = depthValue,
                    onValueChange = { 
                        if (it.isEmpty() || it.matches(Regex("^\\d*[,.]?\\d*\$"))) onDepthChange(it) 
                    },
                    label = { Text(stringResource(R.string.wound_depth_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )
                IconButton(
                    onClick = onArMeasureClick,
                    modifier = Modifier
                        .size(56.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp))
                ) {
                    Icon(
                        imageVector = androidx.compose.material.icons.Icons.Rounded.CameraAlt,
                        contentDescription = stringResource(R.string.cd_measure_ar),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onCavitationChange(!hasCavitation) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.cavitation_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.cavitation_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = hasCavitation,
                    onCheckedChange = onCavitationChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        checkedTrackColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
            }

            androidx.compose.animation.AnimatedVisibility(visible = hasCavitation) {
                Column {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = cavitationDetails,
                        onValueChange = onCavitationDetailsChange,
                        label = { Text(stringResource(R.string.cavitation_details_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = stringResource(R.string.special_location_label),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.special_location_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            
            var expanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it }
            ) {
                OutlinedTextField(
                    value = locationSelected,
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    locationOptions.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option,
                                    fontWeight = if (option == locationSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                onLocationChange(option)
                                expanded = false
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                            trailingIcon = {
                                if (option == locationSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

// ============================================================
// COMPONENTE — Tarjeta de Selección de Germen
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GermSelectorCard(
    germSelected: String,
    germOptions: List<String>,
    onGermChange: (String) -> Unit,
    ) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.germ_label),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = stringResource(R.string.germ_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.height(10.dp))
            
            var expanded by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it }
            ) {
                OutlinedTextField(
                    value = germSelected,
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.error,
                        unfocusedBorderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.5f),
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    germOptions.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option,
                                    fontWeight = if (option == germSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                onGermChange(option)
                                expanded = false
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                            trailingIcon = {
                                if (option == germSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

// ============================================================
// COMPONENTE — AI Response Card
// ============================================================
/** Avisa de que los datos vienen de otra evaluación y permite ir directamente al resultado. */
@Composable
private fun EvaluationOriginBanner(wizardState: WizardState, evaluationState: EvaluationState, onSeeResult: () -> Unit) {
    val editing = evaluationState.editingId != null
    val date = (if (editing) wizardState.evaluationDate else evaluationState.copiedFrom) ?: return
    val dateStr = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(date))
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                stringResource(if (editing) R.string.eval_editing_banner else R.string.copied_banner_title, dateStr),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            if (!editing) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(stringResource(R.string.copied_banner_text), style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(
                onClick = onSeeResult,
                enabled = wizardState.isComplete && !evaluationState.isLoading,
                modifier = Modifier.align(Alignment.End)
            ) { Text(stringResource(R.string.copied_banner_button), fontWeight = FontWeight.Bold) }
        }
    }
}

/** Fecha de la cura (por defecto, ahora) y observaciones libres. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EvaluationDateAndNotes(
    date: Long?,
    notes: String,
    onDateChanged: (Long?) -> Unit,
    onNotesChanged: (String) -> Unit
) {
    val context = LocalContext.current
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickedDay by rememberSaveable { mutableStateOf<Long?>(null) } // medianoche UTC del día elegido

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.eval_date_label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    date?.let { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(it)) } ?: stringResource(R.string.eval_date_now),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = { pickingDate = true }) { Text(stringResource(R.string.eval_date_change)) }
        }
        OutlinedTextField(
            value = notes,
            onValueChange = onNotesChanged,
            label = { Text(stringResource(R.string.notes_label)) },
            placeholder = { Text(stringResource(R.string.notes_hint)) },
            minLines = 3,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
    }

    // El selector de fecha trabaja en UTC: el día elegido se combina después con la hora local
    val current = remember(date, pickingDate) { java.util.Calendar.getInstance().apply { date?.let { timeInMillis = it } } }
    if (pickingDate) {
        val utcDay = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).run {
            clear()
            set(current.get(java.util.Calendar.YEAR), current.get(java.util.Calendar.MONTH), current.get(java.util.Calendar.DAY_OF_MONTH))
            timeInMillis
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = utcDay)
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = { pickedDay = state.selectedDateMillis; pickingDate = false }) { Text(stringResource(R.string.eval_date_next)) }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text(stringResource(R.string.cancel_button)) } }
        ) { DatePicker(state = state) }
    }
    pickedDay?.let { day ->
        val time = rememberTimePickerState(current.get(java.util.Calendar.HOUR_OF_DAY), current.get(java.util.Calendar.MINUTE), is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickedDay = null },
            text = { TimePicker(state = time) },
            confirmButton = {
                TextButton(onClick = {
                    val utc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = day }
                    val chosen = java.util.Calendar.getInstance().run {
                        clear()
                        set(utc.get(java.util.Calendar.YEAR), utc.get(java.util.Calendar.MONTH), utc.get(java.util.Calendar.DAY_OF_MONTH), time.hour, time.minute)
                        timeInMillis
                    }
                    if (chosen > System.currentTimeMillis()) {
                        android.widget.Toast.makeText(context, context.getString(R.string.eval_date_future), android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        onDateChanged(chosen)
                        pickedDay = null
                    }
                }) { Text(stringResource(R.string.eval_date_ok)) }
            },
            dismissButton = { TextButton(onClick = { pickedDay = null }) { Text(stringResource(R.string.cancel_button)) } }
        )
    }
}

/** Alertas agrupadas por gravedad: las informativas van plegadas para no tapar las críticas. */
@Composable
private fun SafetyAlertsCard(alerts: List<com.ferlagod.miscuras.domain.rules.SafetyAlert>) {
    val groups = alerts.distinct().groupBy { it.severity }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        com.ferlagod.miscuras.domain.rules.AlertSeverity.entries.forEach { severity ->
            groups[severity]?.let { AlertGroupCard(severity, it) }
        }
    }
}

@Composable
private fun AlertGroupCard(
    severity: com.ferlagod.miscuras.domain.rules.AlertSeverity,
    alerts: List<com.ferlagod.miscuras.domain.rules.SafetyAlert>
) {
    val context = LocalContext.current
    val collapsible = severity == com.ferlagod.miscuras.domain.rules.AlertSeverity.INFO
    var expanded by rememberSaveable(severity) { mutableStateOf(!collapsible) }
    val scheme = MaterialTheme.colorScheme
    val (container, content, titleRes) = when (severity) {
        com.ferlagod.miscuras.domain.rules.AlertSeverity.CRITICAL -> Triple(scheme.errorContainer, scheme.onErrorContainer, R.string.alerts_critical_title)
        com.ferlagod.miscuras.domain.rules.AlertSeverity.WARNING -> Triple(scheme.tertiaryContainer, scheme.onTertiaryContainer, R.string.alerts_warning_title)
        com.ferlagod.miscuras.domain.rules.AlertSeverity.INFO -> Triple(scheme.surfaceVariant, scheme.onSurfaceVariant, R.string.alerts_info_title)
    }
    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (collapsible) Modifier.clickable { expanded = !expanded } else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (collapsible) Icons.Rounded.Info else Icons.Rounded.Warning,
                contentDescription = null,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${stringResource(titleRes)} (${alerts.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (collapsible) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.cd_expand_collapse)
                )
            }
        }
        if (expanded) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                alerts.forEach { alert ->
                    Row {
                        Text(text = "•", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
                        Text(text = alert.text(context), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun AiResponseCard(isLoading: Boolean, response: String?, offlineText: String?, onRequest: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocalHospital,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.ai_assistant_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            if (isLoading) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp)
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            } else if (response == null) {
                // Solo se consulta a la IA si el profesional lo pide
                Text(
                    text = offlineText?.let { stringResource(R.string.ai_offline_title) + "\n\n" + it } ?: stringResource(R.string.ai_request_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = onRequest, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(if (offlineText != null) R.string.ai_retry_button else R.string.ai_request_button),
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = parseSimpleMarkdown(response),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.padding(16.dp).fillMaxWidth()
                    )
                }
            }
        }
    }
}

private fun parseSimpleMarkdown(text: String): androidx.compose.ui.text.AnnotatedString {
    val builder = androidx.compose.ui.text.AnnotatedString.Builder()
    val regex = Regex("\\*\\*(.*?)\\*\\*|\\*(.*?)\\*")
    var lastIndex = 0
    regex.findAll(text).forEach { matchResult ->
        builder.append(text.substring(lastIndex, matchResult.range.first))
        if (matchResult.groups[1] != null) {
            builder.withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)) {
                append(matchResult.groups[1]!!.value)
            }
        } else if (matchResult.groups[2] != null) {
            // Check if it's not a bullet point at the start of a line
            val inner = matchResult.groups[2]!!.value
            if (inner.trim().isEmpty() || inner.contains("\n")) {
                builder.append(matchResult.value)
            } else {
                builder.withStyle(androidx.compose.ui.text.SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) {
                    append(inner)
                }
            }
        }
        lastIndex = matchResult.range.last + 1
    }
    builder.append(text.substring(lastIndex, text.length))
    return builder.toAnnotatedString()
}

@Composable
fun DeveloperInfoDialog(onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close_button))
            }
        },
        title = { Text(stringResource(R.string.developer_label)) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Surface(
                    shape = androidx.compose.foundation.shape.CircleShape,
                    modifier = Modifier.size(120.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                ) {
                    androidx.compose.foundation.Image(
                        painter = painterResource(id = com.ferlagod.miscuras.R.drawable.perfil_rrss),
                        contentDescription = stringResource(R.string.cd_developer_photo),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                    )
                }
                Text(
                    text = stringResource(R.string.developer_name_line),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.developer_bio),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        }
    )
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpertModeView(
    wizardState: WizardState, evaluationState: EvaluationState, configState: ConfigState,
    onEtiologyChanged: (String) -> Unit,
    onLechoChanged: (String) -> Unit,
    onExudadoChanged: (String) -> Unit,
    onExudateTypeChanged: (String) -> Unit,
    onBordesChanged: (String) -> Unit,
    onPerilesionalChanged: (String) -> Unit,
    onInfeccionChanged: (Boolean) -> Unit,
    onInfectionGermChanged: (String) -> Unit,
    onPainLevelChanged: (Float) -> Unit,
    onWoundLengthChanged: (String) -> Unit,
    onWoundWidthChanged: (String) -> Unit,
    onWoundDepthChanged: (String) -> Unit,
    onHasCavitationChanged: (Boolean) -> Unit,
    onCavitationDetailsChanged: (String) -> Unit,
    onSpecialLocationChanged: (String) -> Unit,
    onFindApositoClick: () -> Unit,
    onNextStep: () -> Unit,
    onPreviousStep: () -> Unit,
    onSettingsClick: () -> Unit,
    onGlossaryClick: () -> Unit,
    onArMeasureClick: () -> Unit,
    onBradenClick: () -> Unit,
    onToggleExpertMode: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val cameraPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) onArMeasureClick()
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.expert_mode_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onToggleExpertMode) {
                        Icon(imageVector = Icons.Rounded.Close, contentDescription = stringResource(R.string.expert_mode_close))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.95f),
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.padding(16.dp)) {
                    Button(
                        onClick = onFindApositoClick,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = RoundedCornerShape(16.dp),
                        enabled = !evaluationState.isLoading && wizardState.isComplete,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        if (evaluationState.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        } else {
                            Icon(imageVector = Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.generate_recommendation), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            if (wizardState.patientAllergies.isNotBlank()) {
                item(key = "allergy_banner") {
                    com.ferlagod.miscuras.ui.components.AllergyBanner(wizardState.patientAllergies)
                }
            }
            if (evaluationState.copiedFrom != null || evaluationState.editingId != null) item(key = "origin_banner") { EvaluationOriginBanner(wizardState, evaluationState, onFindApositoClick) }
            // ETIOLOGY
            item {
                val optionsEtiologyTrans = WoundViewModel.opcionesEtiologia.map { ClinicalTermMapper.translateClinicalTerm(it, context) }.sorted()
                val currentEtiologyTrans = ClinicalTermMapper.translateClinicalTerm(wizardState.selectedEtiology, context)
                ExpertExpandableSection(stringResource(R.string.etiology_label), currentEtiologyTrans) {
                    ChipGroupCard(label = stringResource(R.string.etiology_label), description = "", options = optionsEtiologyTrans, selectedOption = currentEtiologyTrans, onOptionSelected = {
                        onEtiologyChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesEtiologia))
                    }, chipType = "etiology", required = true)
                }
            }
            // SIZE & LOCATION
            item {
                val currentLocationTrans = when (wizardState.specialLocation) {
                    "Talón" -> context.getString(R.string.location_heel)
                    "Sacro" -> context.getString(R.string.location_sacrum)
                    else -> stringResource(R.string.location_none)
                }
                ExpertExpandableSection(stringResource(R.string.wizard_step_size), listOfNotNull(
                    if (wizardState.woundLength.isNotBlank() && wizardState.woundWidth.isNotBlank()) "${wizardState.woundLength} × ${wizardState.woundWidth} cm" else null,
                    currentLocationTrans.takeIf { wizardState.specialLocation != "Ninguno" }
                ).joinToString(" · ")) {
                    SizeInputCard(
                        lengthValue = wizardState.woundLength,
                        widthValue = wizardState.woundWidth,
                        depthValue = wizardState.woundDepth,
                        hasCavitation = wizardState.hasCavitation,
                        cavitationDetails = wizardState.cavitationDetails,
                        onLengthChange = onWoundLengthChanged,
                        onWidthChange = onWoundWidthChanged,
                        onDepthChange = onWoundDepthChanged,
                        onCavitationChange = onHasCavitationChanged,
                        onCavitationDetailsChange = onCavitationDetailsChanged,
                        locationSelected = currentLocationTrans,
                        locationOptions = listOf(stringResource(R.string.location_none), context.getString(R.string.location_heel), context.getString(R.string.location_sacrum)),
                        onLocationChange = { transLoc ->
                            val dbLoc = when(transLoc) {
                                context.getString(R.string.location_heel) -> "Talón"
                                context.getString(R.string.location_sacrum) -> "Sacro"
                                else -> "Ninguno"
                            }
                            onSpecialLocationChanged(dbLoc)
                        },
                        onArMeasureClick = {
                            val permission = android.Manifest.permission.CAMERA
                            if (androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                onArMeasureClick()
                            } else {
                                cameraPermissionLauncher.launch(permission)
                            }
                        }
                    )
                }
            }
            // LECHO
            item {
                val currentLechoTrans = ClinicalTermMapper.translateClinicalTerm(wizardState.selectedLecho, context)
                val optionsLechoTrans = WoundViewModel.opcionesLecho.map { ClinicalTermMapper.translateClinicalTerm(it, context) }
                ExpertExpandableSection(stringResource(R.string.expert_section_bed), currentLechoTrans) {
                    ChipGroupCard(label = stringResource(R.string.bed_state_label), description = "", options = optionsLechoTrans, selectedOption = currentLechoTrans, onOptionSelected = {
                        onLechoChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesLecho))
                    }, chipType = "tissue", required = true)
                }
            }
            // EXUDATE
            item {
                if (wizardState.selectedLecho != "Piel Intacta (Prevención)") {
                    val currentExudadoTrans = ClinicalTermMapper.translateClinicalTerm(wizardState.selectedExudado, context)
                    val optionsExudadoTrans = WoundViewModel.opcionesExudado.map { ClinicalTermMapper.translateClinicalTerm(it, context) }
                    ExpertExpandableSection(stringResource(R.string.wizard_step_exudate), currentExudadoTrans) {
                        ChipGroupCard(label = stringResource(R.string.exudate_level_label), description = "", options = optionsExudadoTrans, selectedOption = currentExudadoTrans, onOptionSelected = {
                            onExudadoChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesExudado))
                        }, chipType = "exudate", required = true)
                        
                        val currentTypeTrans = ClinicalTermMapper.translateClinicalTerm(wizardState.selectedExudateType, context)
                        val optionsTypeTrans = WoundViewModel.opcionesTipoExudado.map { ClinicalTermMapper.translateClinicalTerm(it, context) }
                        ChipGroupCard(label = stringResource(R.string.exudate_type_label), description = "", options = optionsTypeTrans, selectedOption = currentTypeTrans, onOptionSelected = {
                            onExudateTypeChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesTipoExudado))
                        }, chipType = "exudate", enabled = wizardState.selectedExudado.isNotEmpty() && wizardState.selectedExudado != "Nulo", required = wizardState.selectedExudado.isNotEmpty() && wizardState.selectedExudado != "Nulo")
                    }
                }
            }
            // BORDES Y DOLOR
            item {
                if (wizardState.selectedLecho != "Piel Intacta (Prevención)") {
                    val currentBordesTrans = ClinicalTermMapper.translateClinicalTerm(wizardState.selectedBordes, context)
                    val optionsBordesTrans = WoundViewModel.opcionesBordes.map { ClinicalTermMapper.translateClinicalTerm(it, context) }
                    val currentPeriTrans = ClinicalTermMapper.translateClinicalTerm(wizardState.selectedPerilesional, context)
                    val optionsPeriTrans = WoundViewModel.opcionesPerilesional.map { ClinicalTermMapper.translateClinicalTerm(it, context) }
                    ExpertExpandableSection(stringResource(R.string.wizard_step_edges), listOf(currentBordesTrans, currentPeriTrans).filter { it.isNotBlank() }.joinToString(" · ")) {
                        PainCard(painLevel = wizardState.painLevel, onPainChange = onPainLevelChanged)
                        ChipGroupCard(label = stringResource(R.string.perilesional_label), description = "", options = optionsPeriTrans, selectedOption = currentPeriTrans, onOptionSelected = {
                            onPerilesionalChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesPerilesional))
                        }, chipType = "perilesional", required = true)
                        ChipGroupCard(label = stringResource(R.string.edges_label), description = "", options = optionsBordesTrans, selectedOption = currentBordesTrans, onOptionSelected = {
                            onBordesChanged(ClinicalTermMapper.mapToDbTerm(it, context, WoundViewModel.opcionesBordes))
                        }, chipType = "edge", required = true)
                    }
                }
            }
            // INFECTION
            item {
                if (wizardState.selectedLecho != "Piel Intacta (Prevención)") {
                    val isInfected = if (wizardState.selectedInfeccion) stringResource(R.string.yes) else stringResource(R.string.no)
                    ExpertExpandableSection(stringResource(R.string.expert_section_infection), isInfected) {
                        InfectionCard(checked = wizardState.selectedInfeccion, onCheckedChange = onInfeccionChanged, enabled = true)
                        if (wizardState.selectedInfeccion) {
                            val germOptionsTrans = listOf(
                                stringResource(R.string.germ_none), context.getString(R.string.germ_pseudomonas), context.getString(R.string.germ_mrsa),
                                context.getString(R.string.germ_candida), context.getString(R.string.germ_acinetobacter), context.getString(R.string.germ_biofilm)
                            )
                            val currentGermTrans = when(wizardState.infectionGerm) {
                                "Pseudomonas aeruginosa" -> context.getString(R.string.germ_pseudomonas)
                                "MRSA" -> context.getString(R.string.germ_mrsa)
                                "Candida albicans" -> context.getString(R.string.germ_candida)
                                "Acinetobacter" -> context.getString(R.string.germ_acinetobacter)
                                "Biofilm complejo" -> context.getString(R.string.germ_biofilm)
                                else -> stringResource(R.string.germ_none)
                            }
                            GermSelectorCard(germSelected = currentGermTrans, germOptions = germOptionsTrans, onGermChange = { transGerm ->
                                val dbGerm = when(transGerm) {
                                    context.getString(R.string.germ_pseudomonas) -> "Pseudomonas aeruginosa"
                                    context.getString(R.string.germ_mrsa) -> "MRSA"
                                    context.getString(R.string.germ_candida) -> "Candida albicans"
                                    context.getString(R.string.germ_acinetobacter) -> "Acinetobacter"
                                    context.getString(R.string.germ_biofilm) -> "Biofilm complejo"
                                    else -> "Desconocido"
                                }
                                onInfectionGermChanged(dbGerm)
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExpertExpandableSection(title: String, summary: String, content: @Composable () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    if (!expanded && summary.isNotBlank()) {
                        Text(text = summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Icon(imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            if (expanded) {
                // Column (no Box): las secciones con varias tarjetas se dibujaban unas sobre otras
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * Diálogo para introducir la contraseña de cifrado de la copia de seguridad.
 * En creación exige confirmación y longitud mínima; en restauración admite vacío (copias antiguas sin cifrar).
 */
@Composable
internal fun BackupPasswordDialog(
    isCreate: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val minLen = com.ferlagod.miscuras.domain.BackupService.MIN_PASSWORD_LENGTH
    val tooShort = isCreate && password.length < minLen
    val mismatch = isCreate && password != confirm

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_password_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(if (isCreate) R.string.backup_password_create_text else R.string.backup_password_restore_text),
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.backup_password_hint)) },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = tooShort && password.isNotEmpty(),
                    supportingText = if (tooShort && password.isNotEmpty()) {
                        { Text(stringResource(R.string.backup_password_too_short)) }
                    } else null,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isCreate) {
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it },
                        label = { Text(stringResource(R.string.backup_password_confirm_hint)) },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        isError = mismatch && confirm.isNotEmpty(),
                        supportingText = if (mismatch && confirm.isNotEmpty()) {
                            { Text(stringResource(R.string.backup_password_mismatch)) }
                        } else null,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(password) }, enabled = !tooShort && !mismatch) {
                Text(stringResource(R.string.confirm_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_button)) }
        }
    )
}
