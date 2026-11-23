// ---------------------------------------------------------------------
// Copyright (c) 2026 Qualcomm Technologies, Inc. and/or its subsidiaries.
// SPDX-License-Identifier: BSD-3-Clause
// ---------------------------------------------------------------------
package io.github.easongchung.npullm

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.io.File

/**
 * Where GenieX keeps its model store.
 *
 * The preferred root is `Download/LocalDream/llm/geniex`, i.e. inside the
 * same public folder local-dream uses for its own models. Files under
 * `Download/` survive an APK uninstall/reinstall, so the ~1.4 GB NPU
 * package does not have to be downloaded again.
 *
 * Writing there needs All files access on Android 11+ (declared in this
 * build, mirroring local-dream's GitHub build); on Android 10 and below it
 * needs the legacy `WRITE_EXTERNAL_STORAGE` permission. When the permission
 * is missing we fall back to the app-private `filesDir/geniex`, which is
 * still resumable but wiped on uninstall.
 */
object AppStorage {
    private const val PUBLIC_FOLDER = "LocalDream"
    private const val LLM_SUBDIR = "llm/geniex"

    /** Public, uninstall-surviving root. */
    fun publicRoot(context: Context): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        "$PUBLIC_FOLDER/$LLM_SUBDIR",
    )

    /** App-private fallback, same layout as the SDK default. */
    fun internalRoot(context: Context): File = File(context.filesDir, "geniex")

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)

    private fun hasLegacyWrite(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED

    /**
     * True when the public root exists (or can be created) and is writable.
     * The probe file catches cases where the permission bit is set but the
     * volume is read-only or the folder is owned by another app.
     */
    fun publicUsable(context: Context): Boolean {
        if (!hasAllFilesAccess() || !hasLegacyWrite(context)) return false
        return runCatching {
            val dir = publicRoot(context)
            if (!dir.isDirectory && !dir.mkdirs()) {
                false
            } else {
                val probe = File(dir, ".probe")
                probe.writeText("ok")
                probe.delete()
                true
            }
        }.getOrDefault(false)
    }

    /** Public root when usable, internal store otherwise. */
    fun modelRoot(context: Context): File =
        if (publicUsable(context)) publicRoot(context) else internalRoot(context)

    /**
     * Settings pages that grant All files access, best first. Some devices
     * have no per-app page; the list of all apps is the fallback.
     */
    fun allFilesAccessIntents(context: Context): List<Intent> = listOf(
        Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ),
        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
    )
}
