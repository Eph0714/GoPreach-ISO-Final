package com.emfitsolutions.gopreach.data.report

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Where a House Holder Records report goes once it is made: a temporary file in the app's private cache (the folder the
 * app's FileProvider already shares, `cache/exports/`), then the system print dialog, a file the person saves where they
 * choose, or the share sheet. Nothing is uploaded anywhere by the app itself.
 *
 * The folder only ever holds the latest report: it is emptied before every new one and when the export screen closes, so
 * reports with names and visit notes do not pile up on the phone.
 */
object HouseholderReportFiles {

    private fun dir(context: Context) = File(File(context.cacheDir, "exports"), "householder-reports")

    /** Removes every temporary report file. */
    fun clear(context: Context) {
        runCatching { dir(context).deleteRecursively() }
    }

    /** Writes the report as [format] (PDF, Word or Excel) under its own file name and returns the file. Heavy: call off the main thread. */
    fun write(context: Context, data: HouseholderReportData, format: HouseholderReportFormat): File {
        clear(context)
        val folder = dir(context).apply { mkdirs() }
        val file = File(folder, reportFileName(data, format))
        FileOutputStream(file).use { out ->
            when (format) {
                HouseholderReportFormat.PDF -> HouseholderReportPdf.write(data, out)
                HouseholderReportFormat.EXCEL -> out.write(HouseholderReportExcel.write(data))
                HouseholderReportFormat.WORD -> out.write(HouseholderReportDocx.write(data))
            }
        }
        return file
    }

    /**
     * The same report as a PDF beside a Word or Excel file (the Word file is laid out like it): what the preview shows and
     * what Print sends to the printer. Kept in a sub-folder, so the Word or Excel file stays. Heavy: call off the main thread.
     */
    fun writePrintable(context: Context, data: HouseholderReportData): File {
        val folder = File(dir(context), "printable").apply { deleteRecursively(); mkdirs() }
        val file = File(folder, reportFileName(data, HouseholderReportFormat.PDF))
        FileOutputStream(file).use { out -> HouseholderReportPdf.write(data, out) }
        return file
    }

    /** Opens an Excel file in a spreadsheet app on the phone, for the preview of an Excel export. */
    fun open(context: Context, file: File, mimeType: String): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess

    /** Copies [file] into the document the person created with the system "Save" picker. */
    fun saveTo(context: Context, file: File, destination: String): Boolean = runCatching {
        context.contentResolver.openOutputStream(Uri.parse(destination), "w")?.use { out -> file.inputStream().use { it.copyTo(out) } } != null
    }.getOrDefault(false)

    fun share(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
    }

    /**
     * Opens the system print dialog (its own preview, printer choice and "Save as PDF") for a finished PDF, on the paper
     * its first page is made for: A4 portrait for the reports with visit records, US Letter landscape for House Holder
     * Records (information only).
     */
    fun print(context: Context, file: File): Boolean {
        val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        val size = runCatching {
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { r -> r.openPage(0).use { it.width to it.height } }
        }.getOrNull()
        val attributes = PrintAttributes.Builder()
            .setMediaSize(mediaFor(size))
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .build()
        manager.print(file.nameWithoutExtension, PdfFilePrintAdapter(file), attributes)
        return true
    }

    /** The paper of a page [size] in points: US Letter (612 × 792) or A4, turned when the page is wider than tall. */
    private fun mediaFor(size: Pair<Int, Int>?): PrintAttributes.MediaSize {
        if (size == null) return PrintAttributes.MediaSize.ISO_A4
        val (w, h) = size
        val short = minOf(w, h)
        val long = maxOf(w, h)
        val paper = if (kotlin.math.abs(short - 612) <= 2 && kotlin.math.abs(long - 792) <= 2) PrintAttributes.MediaSize.NA_LETTER else PrintAttributes.MediaSize.ISO_A4
        return if (w > h) paper.asLandscape() else paper.asPortrait()
    }

    /** Hands an already-made PDF to the print framework unchanged, so the printout is exactly the previewed file. */
    private class PdfFilePrintAdapter(private val file: File) : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal,
            callback: LayoutResultCallback,
            extras: Bundle?,
        ) {
            if (cancellationSignal.isCanceled) { callback.onLayoutCancelled(); return }
            val info = PrintDocumentInfo.Builder(file.name)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .build()
            callback.onLayoutFinished(info, oldAttributes != newAttributes)
        }

        override fun onWrite(
            pages: Array<out PageRange>,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal,
            callback: WriteResultCallback,
        ) {
            try {
                FileInputStream(file).use { input -> FileOutputStream(destination.fileDescriptor).use { input.copyTo(it) } }
                if (cancellationSignal.isCanceled) callback.onWriteCancelled() else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message)
            }
        }
    }
}
