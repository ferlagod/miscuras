/*
 * Mis Curas
 * Copyright (C) Fernando Lago. 2026
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.ferlagod.miscuras.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import kotlinx.coroutines.launch
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ferlagod.miscuras.ui.viewmodels.PatientViewModel
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.ferlagod.miscuras.R
import com.ferlagod.miscuras.data.entities.EvaluationEntity
import java.text.SimpleDateFormat
import java.util.*
import com.patrykandpatrick.vico.compose.axis.horizontal.rememberBottomAxis
import com.patrykandpatrick.vico.compose.axis.vertical.rememberStartAxis
import com.patrykandpatrick.vico.compose.chart.Chart
import com.patrykandpatrick.vico.compose.chart.line.lineChart
import com.patrykandpatrick.vico.core.entry.FloatEntry
import com.patrykandpatrick.vico.core.entry.ChartEntryModelProducer
import coil.compose.AsyncImage
import java.io.File
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay

import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import com.ferlagod.miscuras.domain.PdfReportService
import org.koin.compose.koinInject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WoundDetailScreen(
    woundId: Long,
    patientViewModel: PatientViewModel,
    onBackClick: () -> Unit,
    onNewEvaluationClick: (Long) -> Unit,
    onEditEvaluationClick: (EvaluationEntity) -> Unit = {},
    pdfReportService: PdfReportService = koinInject()
) {
    val currentWoundState by patientViewModel.currentWound.collectAsState()
    val currentEvaluations by patientViewModel.currentWoundEvaluations.collectAsState()
    // Ignorar el estado de una herida abierta anteriormente mientras se carga la actual
    val wound = currentWoundState?.takeIf { it.id == woundId }
    val evaluations = if (wound != null) currentEvaluations.filter { it.woundId == woundId } else emptyList()
    var showDischargeConfirm by remember { mutableStateOf(false) }
    val patients by patientViewModel.patients.collectAsState()

    val currentPatient = remember(wound, patients) {
        patients.find { it.id == wound?.patientId }
    }

    val modelProducer = remember { ChartEntryModelProducer() }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isGeneratingPdf by remember { mutableStateOf(false) }
    var showPhotoCompare by remember { mutableStateOf(false) }
    var evalToDelete by remember { mutableStateOf<EvaluationEntity?>(null) }

    val evaluationsWithPhotos = remember(evaluations) {
        evaluations.filter { !it.photoPath.isNullOrEmpty() && File(it.photoPath).exists() }
    }
        
    LaunchedEffect(woundId) {
        patientViewModel.loadEvaluationsForWound(woundId)
    }

    // Puntos (fecha, área en cm²) de las evaluaciones con medidas válidas
    val areaPoints = remember(evaluations) { areaPointsOf(evaluations) }

    LaunchedEffect(areaPoints) {
        if (areaPoints.isNotEmpty()) {
            // Eje X en días desde la primera medición: la separación refleja el tiempo real
            val t0 = areaPoints.first().first
            modelProducer.setEntries(areaPoints.map { (ts, area) -> FloatEntry(x = daysBetween(t0, ts), y = area) })
        } else {
            modelProducer.setEntries(emptyList<FloatEntry>())
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { 
                    Text(
                        wound?.name ?: stringResource(R.string.wound_detail_title_fallback),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.primary
                ),
                actions = {
                    if (evaluationsWithPhotos.size >= 2) {
                        IconButton(onClick = { showPhotoCompare = true }) {
                            Icon(Icons.Rounded.Compare, contentDescription = stringResource(R.string.cd_compare_photos))
                        }
                    }

                    if (currentPatient != null && wound != null && evaluations.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                isGeneratingPdf = true
                                coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                    val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
                                    val safeName = { t: String -> t.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").take(40) }
                                    val pdfFile = File(reportsDir, "Informe_${safeName(currentPatient.anonymizedName)}_${safeName(wound.name)}.pdf")
                                    val success = pdfReportService.generateWoundReport(
                                        patient = currentPatient,
                                        wound = wound,
                                        evaluations = evaluations,
                                        outputFile = pdfFile,
                                        localizedContext = context
                                    )
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                        isGeneratingPdf = false
                                        if (success && pdfFile.exists()) {
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                pdfFile
                                            )
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "application/pdf"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.share_report_chooser)))
                                        } else {
                                            Toast.makeText(context, context.getString(R.string.pdf_error), Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        ) {
                            if (isGeneratingPdf) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = stringResource(R.string.cd_export_pdf))
                            }
                        }
                    }

                    if (wound?.isDischarged == false) {
                        TextButton(onClick = { showDischargeConfirm = true }) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_discharge_wound))
                        }
                    } else if (wound?.isDischarged == true) {
                        TextButton(onClick = { patientViewModel.reopenWound(wound.id) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_reopen_wound))
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (wound?.isDischarged == false) {
                ExtendedFloatingActionButton(
                    onClick = { onNewEvaluationClick(woundId) },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.evaluate_btn)) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(20.dp)
                )
            }
        }
    ) { paddingValues ->
        if (evaluations.isEmpty()) {
            // === Empty State ===
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    com.ferlagod.miscuras.ui.components.AllergyBanner(
                        currentPatient?.allergies,
                        modifier = Modifier.padding(bottom = 24.dp)
                    )
                    com.ferlagod.miscuras.ui.components.EmptyStateIllustration(icon = Icons.Rounded.Timeline)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.empty_evaluations_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.empty_evaluations_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            // === Content with chart + timeline ===
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                contentPadding = PaddingValues(bottom = 80.dp)
            ) {
                if (!currentPatient?.allergies.isNullOrBlank()) {
                    item(key = "allergy_banner") {
                        com.ferlagod.miscuras.ui.components.AllergyBanner(
                            currentPatient?.allergies,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                    }
                }
                // Chart Card
                item {
                    ChartCard(
                        areaPoints = areaPoints,
                        modelProducer = modelProducer
                    )
                }

                // Timeline Header
                item {
                    Text(
                        stringResource(R.string.eval_history_title),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                // Timeline Evaluations
                val reversedEvals = evaluations.reversed()
                itemsIndexed(reversedEvals, key = { _, e -> e.id }) { index, eval ->
                    var visible by remember { mutableStateOf(false) }
                    LaunchedEffect(eval.id) {
                        delay(index.coerceAtMost(8) * 60L) // retraso acotado en listas largas
                        visible = true
                    }

                    AnimatedVisibility(
                        visible = visible,
                        enter = fadeIn(animationSpec = tween(300)) +
                                slideInVertically(
                                    initialOffsetY = { it / 4 },
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessLow
                                    )
                                )
                    ) {
                        TimelineEvaluationItem(
                            eval = eval,
                            isFirst = index == 0,
                            isLast = index == reversedEvals.lastIndex,
                            onEditClick = { onEditEvaluationClick(eval) },
                            onDeleteClick = { evalToDelete = eval }
                        )
                    }
                }
            }
        }
    }

    if (showPhotoCompare && evaluationsWithPhotos.size >= 2) {
        PhotoCompareDialog(
            evaluationsWithPhotos = evaluationsWithPhotos,
            onDismiss = { showPhotoCompare = false }
        )
    }

    if (showDischargeConfirm && wound != null) {
        AlertDialog(
            onDismissRequest = { showDischargeConfirm = false },
            icon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null) },
            title = { Text(stringResource(R.string.discharge_confirm_title)) },
            text = { Text(stringResource(R.string.discharge_confirm_text)) },
            confirmButton = {
                Button(onClick = {
                    showDischargeConfirm = false
                    patientViewModel.dischargeWound(wound.id)
                    onBackClick()
                }) {
                    Text(stringResource(R.string.action_discharge_wound))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDischargeConfirm = false }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }

    if (evalToDelete != null) {
        AlertDialog(
            onDismissRequest = { evalToDelete = null },
            icon = { Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.delete_eval_title)) },
            text = { Text(stringResource(R.string.delete_eval_text)) },
            confirmButton = {
                Button(
                    onClick = {
                        evalToDelete?.let { patientViewModel.deleteEvaluation(it.id, it.photoPath) }
                        evalToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { evalToDelete = null }) {
                    Text(stringResource(R.string.cancel_button))
                }
            }
        )
    }
}

// ============================================================
// Chart Card — Premium
// ============================================================

@Composable
private fun ChartCard(
    areaPoints: List<Pair<Long, Float>>,
    modelProducer: ChartEntryModelProducer
) {
    if (areaPoints.isEmpty()) return

    val t0 = areaPoints.first().first
    val first = areaPoints.first().second
    val last = areaPoints.last().second
    val changePct = if (first > 0f) (last - first) / first * 100f else 0f
    val fmt = { v: Float -> String.format(Locale.getDefault(), "%.1f", v) }
    val changeColor = when {
        areaPoints.size < 2 -> MaterialTheme.colorScheme.onSurfaceVariant
        changePct < 0f -> MaterialTheme.colorScheme.secondary // reducción = mejoría
        changePct > 0f -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val dayFormat = remember { SimpleDateFormat("dd/MM", Locale.getDefault()) }
    val totalDays = daysBetween(t0, areaPoints.last().first)
    // Espaciado de etiquetas del eje X para no saturarlo (≈5 etiquetas)
    val labelSpacing = (totalDays / 5f).toInt().coerceAtLeast(1)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.AutoMirrored.Rounded.TrendingDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    stringResource(R.string.size_evolution_chart_title),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    stringResource(R.string.chart_area_unit),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (areaPoints.size >= 2) {
                val sign = if (changePct > 0f) "+" else ""
                Text(
                    stringResource(R.string.chart_area_change, fmt(first), fmt(last), "$sign${fmt(changePct)} %"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = changeColor
                )
            } else {
                Text(
                    stringResource(R.string.chart_area_single, fmt(first)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            // Colores del tema de la app (Vico usa por defecto los del sistema)
            com.patrykandpatrick.vico.compose.style.ProvideChartStyle(com.patrykandpatrick.vico.compose.m3.style.m3ChartStyle()) {
            Chart(
                chart = lineChart(),
                chartModelProducer = modelProducer,
                startAxis = rememberStartAxis(),
                bottomAxis = rememberBottomAxis(
                    itemPlacer = remember(labelSpacing) {
                        com.patrykandpatrick.vico.core.axis.AxisItemPlacer.Horizontal.default(spacing = labelSpacing)
                    },
                    valueFormatter = { value, _ ->
                        dayFormat.format(Date(t0 + (value * DAY_MS).toLong()))
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
            )
            }
        }
    }
}

private const val DAY_MS = 24f * 60f * 60f * 1000f

private fun daysBetween(from: Long, to: Long): Float = (to - from) / DAY_MS

/** (timestamp, área cm²) de las evaluaciones con largo y ancho válidos, en orden cronológico. */
private fun areaPointsOf(evaluations: List<EvaluationEntity>): List<Pair<Long, Float>> =
    evaluations.sortedBy { it.timestamp }.mapNotNull { e ->
        val l = e.length.replace(",", ".").toFloatOrNull() ?: 0f
        val w = e.width.replace(",", ".").toFloatOrNull() ?: 0f
        if (l > 0f && w > 0f) e.timestamp to l * w else null
    }

// ============================================================
// Timeline Evaluation Item
// ============================================================

@Composable
private fun TimelineEvaluationItem(
    eval: EvaluationEntity,
    isFirst: Boolean,
    isLast: Boolean,
    onEditClick: () -> Unit,
    onDeleteClick: (() -> Unit)? = null
) {
    val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(eval.timestamp))
    val timelineColor = MaterialTheme.colorScheme.primary
    val dotColor = if (isFirst) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp)
    ) {
        // Timeline line + dot
        Box(
            modifier = Modifier.width(32.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(32.dp)
            ) {
                val dotRadius = 6.dp.toPx()
                val centerX = size.width / 2
                val dotCenterY = dotRadius + 16.dp.toPx()

                // Line above dot
                if (!isFirst) {
                    drawLine(
                        color = timelineColor.copy(alpha = 0.3f),
                        start = Offset(centerX, 0f),
                        end = Offset(centerX, dotCenterY - dotRadius),
                        strokeWidth = 2.dp.toPx()
                    )
                }

                // Dot
                drawCircle(
                    color = dotColor,
                    radius = dotRadius,
                    center = Offset(centerX, dotCenterY)
                )

                // Line below dot
                if (!isLast) {
                    drawLine(
                        color = timelineColor.copy(alpha = 0.3f),
                        start = Offset(centerX, dotCenterY + dotRadius),
                        end = Offset(centerX, size.height),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }
        }

        // Evaluation Card
        Card(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = 12.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                // Date header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        Icons.Rounded.CalendarToday,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = dateStr,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (isFirst) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.latest_evaluation),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    IconButton(onClick = onEditClick, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.cd_edit_eval),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (onDeleteClick != null) {
                        IconButton(
                            onClick = onDeleteClick,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete_eval),
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Clinical chips (FlowRow: no se cortan cuando hay muchos)
                val chipContext = LocalContext.current
                val tr = { term: String -> com.ferlagod.miscuras.ui.ClinicalTermMapper.translateClinicalTerm(term, chipContext) }
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    EvalChip(
                        text = tr(eval.bedState),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        textColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    if (eval.exudateLevel.isNotBlank()) {
                        EvalChip(
                            text = tr(eval.exudateLevel),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            textColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    if (eval.infection) {
                        EvalChip(
                            text = "⚠ ${tr(eval.infectionGerm)}",
                            color = MaterialTheme.colorScheme.errorContainer,
                            textColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    eval.bradenScore?.let {
                        EvalChip(
                            text = "Braden $it",
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            textColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                    eval.resvechScore?.let {
                        EvalChip(
                            text = "RESVECH $it/35",
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            textColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }

                // Size info
                if (eval.length.isNotEmpty() && eval.width.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = String.format(
                            stringResource(R.string.eval_size_format),
                            eval.length, eval.width,
                            if (eval.depth.isNotEmpty()) "x ${eval.depth}" else ""
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Resto de la valoración, plegado para que el historial siga siendo fácil de recorrer
                var showDetails by androidx.compose.runtime.saveable.rememberSaveable(eval.id) { mutableStateOf(false) }
                if (showDetails) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val exudate = tr(eval.exudateLevel) + if (eval.exudateType.isNotBlank()) " (${tr(eval.exudateType)})" else ""
                    listOf(
                        R.string.etiology_label to tr(eval.etiology),
                        R.string.lbl_exudate to exudate,
                        R.string.lbl_edges to tr(eval.edges),
                        R.string.lbl_skin to tr(eval.perilesional),
                        R.string.lbl_pain to "${eval.painLevel.toInt()}/10",
                        R.string.lbl_cavity to if (eval.hasCavitation) eval.cavitationDetails.ifBlank { stringResource(R.string.yes) } else "",
                        R.string.lbl_location to eval.specialLocation?.takeIf { it != "Ninguno" }?.let(tr).orEmpty()
                    ).filter { it.second.isNotBlank() }.forEach { (label, value) ->
                        Text(
                            "${stringResource(label)}: $value",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = { showDetails = !showDetails }, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(if (showDetails) R.string.history_details_hide else R.string.history_details_show))
                }

                if (!eval.notes.isNullOrBlank()) {
                    Text(
                        "${stringResource(R.string.lbl_notes)}: ${eval.notes}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Treatment
                val (families, schedule) = com.ferlagod.miscuras.ui.ClinicalTermMapper.translateTreatment(eval.recommendedTreatment, chipContext)
                Text(
                    text = stringResource(R.string.eval_treatment_format, families) +
                        if (schedule.isNotBlank()) "\n" + stringResource(R.string.frequency_format, schedule) else "",
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                // Selected products
                if (!eval.selectedProducts.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    val productsList = eval.selectedProducts.split(",")
                    productsList.forEach { product ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = product.trim(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Photo
                if (eval.photoPath != null && eval.photoPath.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    AsyncImage(
                        model = File(eval.photoPath),
                        contentDescription = stringResource(R.string.photo_evolution_desc),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }
    }
}

// ============================================================
// Evaluation Chip
// ============================================================

@Composable
private fun EvalChip(
    text: String,
    color: Color,
    textColor: Color
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
