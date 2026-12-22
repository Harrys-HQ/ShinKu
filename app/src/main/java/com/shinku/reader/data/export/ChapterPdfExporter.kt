package com.shinku.reader.data.export

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.DocumentsContract
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.shinku.reader.core.common.archive.archiveReader
import com.shinku.reader.core.common.util.system.ImageUtil
import com.shinku.reader.data.download.DownloadManager
import com.shinku.reader.data.download.DownloadProvider
import com.shinku.reader.domain.chapter.model.Chapter
import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.util.lang.compareToCaseInsensitiveNaturalOrder
import eu.kanade.tachiyomi.source.Source
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Buffer
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class ChapterPdfExporter(
    private val context: Context,
    private val downloadManager: DownloadManager,
    private val downloadProvider: DownloadProvider,
) {

    suspend fun countChapterPages(
        manga: Manga,
        chapter: Chapter,
        source: Source,
    ): Int {
        return resolvePageStreams(manga, chapter, source).useStreams { it.size }
    }

    suspend fun exportChapter(
        manga: Manga,
        chapter: Chapter,
        source: Source,
        outputUri: Uri,
        onProgress: (current: Int, total: Int) -> Unit,
    ) {
        val resolved = resolvePageStreams(manga, chapter, source)
        val total = resolved.openers.size
        if (total == 0) {
            resolved.close()
            throw IllegalStateException("No downloaded pages found for this chapter.")
        }

        val pdfDocument = PdfDocument()
        try {
            drawTitlePage(pdfDocument, manga.title, chapter.name, total)

            for ((index, openStream) in resolved.openers.withIndex()) {
                currentCoroutineContext().ensureActive()
                onProgress(index + 1, total)

                val bitmap = openStream().use { stream ->
                    val buffer = Buffer().readFrom(stream)
                    ImageUtil.decodeSampledBitmap(buffer, MAX_PDF_BITMAP_DIM)
                } ?: continue

                try {
                    val (pageW, pageH) = calculatePdfPageSize(bitmap.width, bitmap.height)
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 2).create()
                    val page = pdfDocument.startPage(pageInfo)
                    page.canvas.drawColor(Color.WHITE)
                    page.canvas.drawBitmap(bitmap, null, Rect(0, 0, pageW, pageH), null)
                    pdfDocument.finishPage(page)
                } finally {
                    if (!bitmap.isRecycled) {
                        bitmap.recycle()
                    }
                }
            }

            currentCoroutineContext().ensureActive()
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                pdfDocument.writeTo(out)
            } ?: throw IllegalStateException("Could not open destination PDF file.")
        } catch (t: Throwable) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, outputUri) }
            throw t
        } finally {
            resolved.close()
            pdfDocument.close()
        }
    }

    private fun drawTitlePage(
        pdfDocument: PdfDocument,
        mangaTitle: String,
        chapterName: String,
        pageCount: Int,
    ) {
        val pageWidth = DEFAULT_PAGE_WIDTH_PT
        val pageHeight = DEFAULT_PAGE_HEIGHT_PT
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas = page.canvas
        canvas.drawColor(Color.WHITE)

        val margin = 56
        val contentWidth = pageWidth - margin * 2

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 24f
            isFakeBoldText = true
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 16f
        }
        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 12f
        }

        canvas.save()
        canvas.translate(margin.toFloat(), 160f)
        val titleLayout = StaticLayout.Builder
            .obtain(mangaTitle, 0, mangaTitle.length, titlePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        titleLayout.draw(canvas)

        canvas.translate(0f, titleLayout.height + 20f)
        val chapterLayout = StaticLayout.Builder
            .obtain(chapterName, 0, chapterName.length, subtitlePaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        chapterLayout.draw(canvas)

        canvas.translate(0f, chapterLayout.height + 28f)
        val dateText = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        canvas.drawText("Exported: $dateText  •  $pageCount pages", 0f, 0f, metaPaint)
        canvas.restore()

        canvas.drawText(
            "Exported from ShinKu — Document copy (not a library backup)",
            margin.toFloat(),
            (pageHeight - 56).toFloat(),
            metaPaint,
        )

        pdfDocument.finishPage(page)
    }

    private fun resolvePageStreams(
        manga: Manga,
        chapter: Chapter,
        source: Source,
    ): PageStreamCollection {
        val chapterDir = downloadProvider.findChapterDir(
            chapter.name,
            chapter.scanlator,
            chapter.url,
            manga.ogTitle,
            source,
        )
        if (chapterDir?.isFile == true) {
            val reader = chapterDir.archiveReader(context)
            val imageEntries = reader.useEntries { entries ->
                entries
                    .filter { it.isFile && ImageUtil.isImage(it.name) }
                    .map { it.name }
                    .sortedWith { a, b -> a.compareToCaseInsensitiveNaturalOrder(b) }
                    .toList()
            }

            val openers = imageEntries.map { entryName ->
                {
                    reader.getInputStream(entryName)
                        ?: throw IllegalStateException("Missing archive entry: $entryName")
                }
            }
            return PageStreamCollection(openers) { reader.close() }
        }

        val pages = downloadManager.buildPageList(source, manga, chapter)
        val openers = pages.mapNotNull { page ->
            val uri = page.uri ?: return@mapNotNull null
            {
                context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Missing downloaded page: $uri")
            }
        }
        return PageStreamCollection(openers) {}
    }

    private class PageStreamCollection(
        val openers: List<() -> InputStream>,
        private val onClose: () -> Unit,
    ) {
        inline fun <T> useStreams(block: (List<() -> InputStream>) -> T): T {
            return try {
                block(openers)
            } finally {
                close()
            }
        }

        fun close() {
            runCatching { onClose() }
        }
    }

    companion object {
        const val MAX_PDF_BITMAP_DIM = 1600
        private const val DEFAULT_PAGE_WIDTH_PT = 595
        private const val DEFAULT_PAGE_HEIGHT_PT = 842

        fun sanitizeFileName(mangaTitle: String, chapterName: String): String {
            fun clean(s: String) = s
                .replace(Regex("[/\\\\:*?\"<>|]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val parts = listOf(clean(mangaTitle), clean(chapterName)).filter { it.isNotEmpty() }
            val base = parts.joinToString(" - ").ifBlank { "chapter" }.take(120).trim()
            return "$base.pdf"
        }

        fun calculatePdfPageSize(
            bitmapWidth: Int,
            bitmapHeight: Int,
            maxWidthPt: Int = DEFAULT_PAGE_WIDTH_PT,
            maxHeightPt: Int = 1684,
        ): Pair<Int, Int> {
            if (bitmapWidth <= 0 || bitmapHeight <= 0 || maxWidthPt <= 0 || maxHeightPt <= 0) {
                return DEFAULT_PAGE_WIDTH_PT to DEFAULT_PAGE_HEIGHT_PT
            }
            val scaledHeight = (maxWidthPt.toDouble() * bitmapHeight / bitmapWidth).roundToInt().coerceAtLeast(1)
            if (scaledHeight <= maxHeightPt) {
                return maxWidthPt to scaledHeight
            }
            val scaledWidth = (maxHeightPt.toDouble() * bitmapWidth / bitmapHeight).roundToInt().coerceAtLeast(1)
            return scaledWidth to maxHeightPt
        }

        fun estimatePdfSizeMb(pageCount: Int): Double {
            if (pageCount <= 0) return 0.0
            return ((pageCount * 0.35) * 10.0).roundToInt() / 10.0
        }
    }
}
