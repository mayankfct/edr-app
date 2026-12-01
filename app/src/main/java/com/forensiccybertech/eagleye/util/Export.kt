package com.forensiccybertech.eagleye.util

import android.content.Context
import android.content.Intent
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
