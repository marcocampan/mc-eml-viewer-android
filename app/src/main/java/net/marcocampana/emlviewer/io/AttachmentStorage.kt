package net.marcocampana.emlviewer.io

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import net.marcocampana.emlviewer.eml.EmlAttachment
import java.io.File

object AttachmentStorage {

    fun readBytesAndName(context: Context, uri: Uri): Pair<String, ByteArray> {
        val name = queryDisplayName(context, uri)
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "email.eml"
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Impossibile leggere il file selezionato.")
        return name to bytes
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    fun writeAttachmentToUri(context: Context, uri: Uri, attachment: EmlAttachment) {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(attachment.bytes)
        } ?: throw IllegalStateException("Impossibile scrivere nel file di destinazione.")
    }

    fun saveAttachmentToDownloads(context: Context, attachment: EmlAttachment): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, attachment.filename)
                put(MediaStore.Downloads.MIME_TYPE, attachment.mimeType.ifBlank { "application/octet-stream" })
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MC-EML-Viewer")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val inserted = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Impossibile creare il file in Download.")
            resolver.openOutputStream(inserted)?.use { out ->
                out.write(attachment.bytes)
            } ?: throw IllegalStateException("Impossibile scrivere il file in Download.")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(inserted, values, null, null)
            "Download/MC-EML-Viewer/${attachment.filename}"
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "MC-EML-Viewer"
            )
            if (!downloadsDir.exists()) downloadsDir.mkdirs()
            val target = uniqueFile(downloadsDir, attachment.filename)
            target.writeBytes(attachment.bytes)
            target.absolutePath
        }
    }

    fun saveAllToDownloads(context: Context, attachments: List<EmlAttachment>): Int {
        var count = 0
        for (att in attachments) {
            saveAttachmentToDownloads(context, att)
            count++
        }
        return count
    }

    fun openAttachmentWithSystem(context: Context, attachment: EmlAttachment) {
        val cacheDir = File(context.cacheDir, "attachments").apply { mkdirs() }
        val file = File(cacheDir, attachment.filename)
        file.writeBytes(attachment.bytes)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, attachment.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(fallback, "Apri ${attachment.filename} con"))
        }
    }

    fun shareAttachment(context: Context, attachment: EmlAttachment) {
        val cacheDir = File(context.cacheDir, "attachments").apply { mkdirs() }
        val file = File(cacheDir, attachment.filename)
        file.writeBytes(attachment.bytes)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = attachment.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Condividi ${attachment.filename}"))
    }

    private fun uniqueFile(dir: File, filename: String): File {
        val initial = File(dir, filename)
        if (!initial.exists()) return initial
        val dot = filename.lastIndexOf('.')
        val stem = if (dot > 0) filename.substring(0, dot) else filename
        val ext = if (dot > 0) filename.substring(dot) else ""
        for (i in 1..9999) {
            val candidate = File(dir, "$stem ($i)$ext")
            if (!candidate.exists()) return candidate
        }
        return File(dir, "${stem}_copy$ext")
    }
}
