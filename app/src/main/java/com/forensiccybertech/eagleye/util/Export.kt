package com.forensiccybertech.eagleye.util

import android.content.Context
import android.content.ContentValues
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/** Saves [csv] to the app cache and opens the Android share sheet. Old exports are removed first. */
suspend fun shareCsv(ctx: Context, baseName: String, csv: String) {
    val file = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        File(dir, "$baseName-${LocalDate.now()}.csv").apply { writeText(csv) }
    }
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Export $baseName").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * Saves the CSV straight into the device's Downloads folder (no app picker), like the console's download button.
 * Returns the file name, or null when the device can't do it without a storage permission (Android 8-9), in which case
 * the caller falls back to [shareCsv].
 */
suspend fun saveCsvToDownloads(ctx: Context, baseName: String, csv: String): String? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    return withContext(Dispatchers.IO) {
        val name = "$baseName-${LocalDate.now()}-${System.currentTimeMillis() % 100000}.csv"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/csv")
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/EaglEye")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) } ?: return@withContext null
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            "Download/EaglEye/$name"
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }
}
