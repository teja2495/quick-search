package com.tk.quicksearch.search.files

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.tk.quicksearch.search.core.intentHelpers.FileIntents
import com.tk.quicksearch.search.models.DeviceFile
import java.io.File

/** Reads the launcher icon packaged inside an APK file. Call off the main thread. */
internal object ApkIconLoader {
    fun load(
        context: Context,
        deviceFile: DeviceFile,
        sizePx: Int,
    ): ImageBitmap? {
        val path = FileIntents.absolutePath(context, deviceFile) ?: return null
        if (!File(path).canRead()) return null

        val packageManager = context.packageManager
        val packageInfo =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageArchiveInfo(path, 0)
            } ?: return null
        val applicationInfo = packageInfo.applicationInfo ?: return null
        // Archive infos don't point at their own file, so resources can't load without this.
        applicationInfo.sourceDir = path
        applicationInfo.publicSourceDir = path

        return applicationInfo
            .loadIcon(packageManager)
            .toBitmap(width = sizePx, height = sizePx)
            .asImageBitmap()
    }
}
