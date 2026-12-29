package io.creies.keel.bank.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import io.creies.keel.core.language.language
import java.text.Collator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(val id: String, val label: String)

/** Those that can be opened. Android shows no others to Keel, and this list never leaves the phone. */
suspend fun installedApps(context: Context): List<InstalledApp> = withContext(Dispatchers.IO) {
    val manager = context.packageManager
    val order = Collator.getInstance(language.locale)
    manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.ResolveInfoFlags.of(0))
        .map { InstalledApp(it.activityInfo.packageName, it.loadLabel(manager).toString()) }
        .distinctBy { it.id }.filter { it.id != context.packageName }
        .sortedWith { a, b -> order.compare(a.label, b.label) }
}

/** `null` if it was just uninstalled. */
suspend fun iconOf(context: Context, id: String, size: Int): Bitmap? = withContext(Dispatchers.IO) {
    runCatching { context.packageManager.getApplicationIcon(id).toBitmap(size, size) }.getOrNull()
}
