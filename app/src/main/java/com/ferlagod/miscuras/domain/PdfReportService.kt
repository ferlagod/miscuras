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
package com.ferlagod.miscuras.domain

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import com.ferlagod.miscuras.R
import com.ferlagod.miscuras.data.entities.EvaluationEntity
import com.ferlagod.miscuras.data.entities.PatientEntity
import com.ferlagod.miscuras.data.entities.WoundEntity
import com.ferlagod.miscuras.ui.ClinicalTermMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*

/**
 * Genera el informe de evolución de una herida en PDF (A4), con tantas páginas como necesite:
 * ningún dato clínico se recorta por falta de espacio.
 */
class PdfReportService(private val context: Context) {

    companion object {
        private const val PAGE_W = 595
        private const val PAGE_H = 842
        private const val LEFT = 36f
        private const val RIGHT = 559f
        private const val BOTTOM = 790f
        private const val MAX_PHOTO_PX = 900
        private val PRIMARY = Color.rgb(0, 105, 137)
        private val TEXT = Color.rgb(33, 33, 33)
        private val MUTED = Color.rgb(110, 118, 126)
        private val LINE = Color.rgb(220, 224, 230)
        private val DANGER = Color.rgb(176, 0, 32)
    }

    /**
     * @param localizedContext contexto de la actividad: antes de Android 13 es el único que lleva
     * el idioma elegido en la app.
     */
    suspend fun generateWoundReport(
        patient: PatientEntity,
        wound: WoundEntity,
        evaluations: List<EvaluationEntity>,
        outputFile: File,
        localizedContext: Context = context
    ): Boolean = withContext(Dispatchers.IO) {
        val document = PdfDocument()
        try {
            Report(document, localizedContext).write(patient, wound, evaluations.sortedBy { it.timestamp })
            FileOutputStream(outputFile).use { document.writeTo(it) }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        } finally {
            document.close()
        }
    }

    /** Escribe de arriba abajo y abre una página nueva cuando algo no cabe. */
    private class Report(private val document: PdfDocument, private val ctx: Context) {
        private val dateTime = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        private val dateOnly = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        private val normal = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TEXT; textSize = 9.5f }
        private val bold = Paint(normal).apply { isFakeBoldText = true }
        private val small = Paint(normal).apply { color = MUTED; textSize = 8f }
        private val line = Paint().apply { color = LINE; strokeWidth = 0.7f }
        private var pageNumber = 0
        private var page: PdfDocument.Page = newPage()
        private var y = 40f

        private fun s(id: Int, vararg args: Any) = ctx.getString(id, *args)
        private fun tr(term: String) = ClinicalTermMapper.translateClinicalTerm(term, ctx)

        private fun newPage(): PdfDocument.Page {
            pageNumber++
            return document.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create())
        }

        private fun finishPage() {
            page.canvas.drawLine(LEFT, 806f, RIGHT, 806f, line)
            page.canvas.drawText(s(R.string.pdf_disclaimer), LEFT, 820f, small)
            val number = s(R.string.pdf_page, pageNumber)
            page.canvas.drawText(number, RIGHT - small.measureText(number), 820f, small)
            document.finishPage(page)
        }

        private fun ensure(height: Float) {
            if (y + height <= BOTTOM) return
            finishPage()
            page = newPage()
            y = 40f
        }

        private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
            val result = mutableListOf<String>()
            text.split("\n").forEach { paragraph ->
                var current = ""
                paragraph.split(" ").forEach { word ->
                    val candidate = if (current.isEmpty()) word else "$current $word"
                    if (paint.measureText(candidate) <= maxWidth) {
                        current = candidate
                    } else {
                        if (current.isNotEmpty()) result.add(current)
                        // Palabras más largas que el ancho disponible: cortar a la fuerza
                        var rest = word
                        while (paint.measureText(rest) > maxWidth && rest.length > 1) {
                            val n = paint.breakText(rest, true, maxWidth, null).coerceAtLeast(1)
                            result.add(rest.take(n))
                            rest = rest.drop(n)
                        }
                        current = rest
                    }
                }
                if (current.isNotEmpty()) result.add(current)
            }
            return result
        }

        private fun section(title: String) {
            ensure(50f)
            y += 16f
            page.canvas.drawText(title, LEFT, y, Paint(bold).apply { color = PRIMARY; textSize = 12f })
            y += 6f
            page.canvas.drawLine(LEFT, y, RIGHT, y, line)
            y += 14f
        }

        private fun field(label: String, value: String, valueColor: Int = TEXT) {
            if (value.isBlank()) return
            val valueX = LEFT + 130f
            val paint = Paint(normal).apply { color = valueColor }
            wrap(value, paint, RIGHT - valueX).forEachIndexed { i, text ->
                ensure(13f)
                if (i == 0) page.canvas.drawText(label, LEFT, y, bold)
                page.canvas.drawText(text, valueX, y, paint)
                y += 13f
            }
        }

        private fun size(e: EvaluationEntity): String =
            if (e.length.isBlank() || e.width.isBlank()) "" else
                listOf(e.length, e.width, e.depth).filter { it.isNotBlank() }.joinToString(" × ") + " cm"

        private fun infection(e: EvaluationEntity): String =
            if (!e.infection) s(R.string.no)
            else s(R.string.yes) + if (e.infectionGerm.isNotBlank() && e.infectionGerm != "Desconocido") " (${tr(e.infectionGerm)})" else ""

        fun write(patient: PatientEntity, wound: WoundEntity, evaluations: List<EvaluationEntity>) {
            page.canvas.drawRoundRect(LEFT, y, RIGHT, y + 48f, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PRIMARY })
            page.canvas.drawText("Mis Curas", LEFT + 14f, y + 20f, Paint(bold).apply { color = Color.WHITE; textSize = 10f })
            page.canvas.drawText(s(R.string.pdf_title), LEFT + 14f, y + 38f, Paint(bold).apply { color = Color.WHITE; textSize = 15f })
            val issued = s(R.string.pdf_issued, dateTime.format(Date()))
            val issuedPaint = Paint(normal).apply { color = Color.WHITE; textSize = 8.5f }
            page.canvas.drawText(issued, RIGHT - 14f - issuedPaint.measureText(issued), y + 20f, issuedPaint)
            y += 52f

            section(s(R.string.pdf_section_patient))
            field(s(R.string.pdf_patient), patient.anonymizedName)
            field(s(R.string.pdf_room), patient.roomNumber)
            field(s(R.string.pdf_wound), wound.name)
            field(
                s(R.string.pdf_status),
                if (wound.isDischarged) s(R.string.pdf_status_discharged, wound.dischargedAt?.let { dateOnly.format(Date(it)) } ?: "—")
                else s(R.string.pdf_status_active)
            )
            // «No registradas» no equivale a «sin alergias»: la app no sabe si se han preguntado
            val allergies = patient.allergies?.takeIf { it.isNotBlank() }
            field(s(R.string.pdf_allergies), allergies ?: s(R.string.pdf_not_recorded), if (allergies != null) DANGER else TEXT)
            field(s(R.string.pdf_medication), patient.medication?.takeIf { it.isNotBlank() } ?: s(R.string.pdf_not_recorded))
            field(s(R.string.pdf_history), patient.medicalHistory?.takeIf { it.isNotBlank() } ?: s(R.string.pdf_not_recorded_m))

            evaluations.lastOrNull()?.let { latest(it) }
            if (evaluations.isNotEmpty()) history(evaluations)
            signature() // antes de las fotos, para que no quede sola en otra página
            photos(evaluations)
            finishPage()
        }

        private fun latest(e: EvaluationEntity) {
            section(s(R.string.pdf_section_latest, dateTime.format(Date(e.timestamp))))
            field(s(R.string.etiology_label), tr(e.etiology))
            field(s(R.string.lbl_bed), tr(e.bedState))
            field(s(R.string.lbl_size), size(e).ifBlank { s(R.string.rep_unspecified) })
            if (e.hasCavitation) field(s(R.string.lbl_cavity), e.cavitationDetails.ifBlank { s(R.string.yes) })
            e.specialLocation?.takeIf { it != "Ninguno" }?.let { field(s(R.string.lbl_location), tr(it)) }
            field(s(R.string.lbl_exudate), tr(e.exudateLevel) + if (e.exudateType.isNotBlank()) " (${tr(e.exudateType)})" else "")
            field(s(R.string.lbl_edges), tr(e.edges))
            field(s(R.string.lbl_skin), tr(e.perilesional))
            field(s(R.string.lbl_infection), infection(e), if (e.infection) DANGER else TEXT)
            field(s(R.string.lbl_pain), "${e.painLevel.toInt()}/10")
            field(
                s(R.string.lbl_scales),
                listOfNotNull(e.bradenScore?.let { "Braden $it/23" }, e.resvechScore?.let { "RESVECH $it/35" }).joinToString(" · ")
            )
            y += 5f
            val (families, schedule) = ClinicalTermMapper.translateTreatment(e.recommendedTreatment, ctx)
            field(s(R.string.pdf_treatment), families)
            field(s(R.string.pdf_schedule), schedule)
            field(s(R.string.pdf_products), e.selectedProducts.orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", "))
            field(s(R.string.lbl_notes), e.notes.orEmpty())
        }

        private fun history(evaluations: List<EvaluationEntity>) {
            val columns = listOf(LEFT, 100f, 200f, 300f, 365f, 455f, 490f)
            fun widthOf(i: Int) = (columns.getOrNull(i + 1) ?: RIGHT) - columns[i] - 6f
            fun row(cells: List<String>, paint: Paint) {
                val wrapped = cells.mapIndexed { i, text -> wrap(text, paint, widthOf(i)) }
                val height = wrapped.maxOf { it.size } * 10.5f + 6f
                ensure(height)
                wrapped.forEachIndexed { i, lines ->
                    lines.forEachIndexed { n, text -> page.canvas.drawText(text, columns[i], y + n * 10.5f, paint) }
                }
                y += height
                page.canvas.drawLine(LEFT, y - 11f, RIGHT, y - 11f, line)
            }
            section(s(R.string.pdf_section_history))
            row(
                listOf(R.string.lbl_date, R.string.lbl_size, R.string.lbl_bed, R.string.lbl_exudate, R.string.lbl_infection, R.string.lbl_pain, R.string.lbl_edges).map { s(it) },
                Paint(bold).apply { textSize = 8.5f; color = PRIMARY }
            )
            val cell = Paint(normal).apply { textSize = 8.5f }
            evaluations.asReversed().forEach { e ->
                row(
                    listOf(
                        dateOnly.format(Date(e.timestamp)), size(e).ifBlank { "—" }, tr(e.bedState), tr(e.exudateLevel),
                        infection(e), "${e.painLevel.toInt()}/10", tr(e.edges)
                    ),
                    cell
                )
            }
            // Las notas de curas anteriores, completas (las de la última ya están arriba)
            evaluations.dropLast(1).asReversed().filter { !it.notes.isNullOrBlank() }.forEach { e ->
                field("${s(R.string.lbl_notes)} ${dateOnly.format(Date(e.timestamp))}", e.notes.orEmpty())
            }
        }

        private fun photos(evaluations: List<EvaluationEntity>) {
            val withPhoto = evaluations.filter { e -> !e.photoPath.isNullOrBlank() && File(e.photoPath).exists() }
            // La primera y las más recientes bastan para ver la evolución sin disparar el tamaño
            val selected = (withPhoto.take(1) + withPhoto.takeLast(5)).distinctBy { it.id }
            if (selected.isEmpty()) return
            val cellW = (RIGHT - LEFT - 12f) / 2
            val cellH = 190f
            section(s(R.string.pdf_section_photos))
            selected.chunked(2).forEach { pair ->
                ensure(cellH + 22f)
                pair.forEachIndexed { i, e ->
                    val x = LEFT + i * (cellW + 12f)
                    page.canvas.drawText(dateTime.format(Date(e.timestamp)), x, y, small)
                    decode(File(e.photoPath!!))?.let { bitmap ->
                        val scale = minOf(cellW / bitmap.width, cellH / bitmap.height)
                        page.canvas.drawBitmap(
                            bitmap, null,
                            RectF(x, y + 6f, x + bitmap.width * scale, y + 6f + bitmap.height * scale),
                            Paint(Paint.FILTER_BITMAP_FLAG)
                        )
                        bitmap.recycle()
                    }
                }
                y += cellH + 22f
            }
        }

        private fun decode(file: File): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_PHOTO_PX) sample *= 2
            return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }

        private fun signature() {
            ensure(70f)
            y += 50f
            page.canvas.drawLine(RIGHT - 190f, y, RIGHT, y, Paint(line).apply { color = MUTED })
            page.canvas.drawText(s(R.string.pdf_signature), RIGHT - 190f, y + 12f, small)
        }
    }
}
