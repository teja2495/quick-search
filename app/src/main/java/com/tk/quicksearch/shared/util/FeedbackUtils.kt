package com.tk.quicksearch.shared.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.tk.quicksearch.BuildConfig
import java.security.MessageDigest

object FeedbackUtils {
    private const val FEEDBACK_EMAIL = "tejakarlapudi.apps@gmail.com"

    // SHA-256 of the certificate that signs the APKs published on GitHub (and debug builds).
    // Google Play re-signs with its app signing key and F-Droid signs with its own key, so any
    // other certificate means the build came from a store, told apart by the build flavor.
    private const val DIRECT_APK_CERT_SHA256 =
        "1DAE3513D61C9F65AEEAC71CD09E8945D899ABDEADD937A37F4476B717FC57AC"

    fun launchFeedbackEmail(
        context: Context,
        feedbackText: String?,
    ) {
        val versionName = getVersionName(context)
        val androidVersion = Build.VERSION.RELEASE
        val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}"
        val emailBody = buildFeedbackBody(feedbackText, androidVersion, deviceModel, getInstallSource(context))
        val subject = "Quick Search Feedback - v$versionName (${BuildConfig.VERSION_CODE})"

        val intent =
            Intent(Intent.ACTION_SENDTO).apply {
                data =
                    Uri.parse(
                        "mailto:$FEEDBACK_EMAIL?subject=${Uri.encode(subject)}&body=${Uri.encode(emailBody)}",
                    )
            }

        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            // Handle case where no email app is installed
        }
    }

    fun launchFeedbackEmailWithCrashLog(context: Context) {
        val versionName = getVersionName(context)
        val androidVersion = Build.VERSION.RELEASE
        val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}"
        val emailBody = buildFeedbackBody(null, androidVersion, deviceModel, getInstallSource(context))
        val subject = "Quick Search Logs - v$versionName (${BuildConfig.VERSION_CODE})"

        val crashLogFile = CrashLogManager.getOrCreateLogFile(context)
        val crashLogUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            crashLogFile,
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            // "text/plain" matches the actual crash log file type — "message/rfc822" is
            // for .eml files and causes email clients to ignore EXTRA_STREAM as an attachment
            type = "text/plain"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, emailBody)
            putExtra(Intent.EXTRA_STREAM, crashLogUri)
            // ClipData is required for FLAG_GRANT_READ_URI_PERMISSION to propagate
            // through createChooser to the resolved email app on Android 7+
            clipData = ClipData.newRawUri("", crashLogUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(sendIntent, null))
        } catch (e: Exception) {
            // Handle case where no email app is installed
        }
    }

    private fun getVersionName(context: Context): String =
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "Unknown"
        } catch (e: Exception) {
            "Unknown"
        }

    private fun getInstallSource(context: Context): String {
        val certDigests = getSigningCertDigests(context)
        return when {
            certDigests.isEmpty() -> "Unknown"
            DIRECT_APK_CERT_SHA256 in certDigests -> "APK"
            BuildConfig.FLAVOR == "fdroid" -> "F-Droid"
            else -> "Google Play"
        }
    }

    @Suppress("DEPRECATION")
    private fun getSigningCertDigests(context: Context): Set<String> =
        try {
            val pm = context.packageManager
            val signatures: Array<Signature>? =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val info =
                        pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                            .signingInfo
                    when {
                        info == null -> null
                        info.hasMultipleSigners() -> info.apkContentsSigners
                        else -> info.signingCertificateHistory
                    }
                } else {
                    pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
                }
            signatures.orEmpty().mapTo(mutableSetOf()) { signature ->
                MessageDigest.getInstance("SHA-256")
                    .digest(signature.toByteArray())
                    .joinToString("") { "%02X".format(it) }
            }
        } catch (e: Exception) {
            emptySet()
        }

    private fun buildFeedbackBody(
        feedbackText: String?,
        androidVersion: String,
        deviceModel: String,
        installSource: String,
    ): String {
        val trimmedFeedback = feedbackText?.trim().orEmpty()
        return buildString {
            if (trimmedFeedback.isNotEmpty()) {
                append(trimmedFeedback)
                append("\n\n")
            } else {
                append("\n\n")
            }
            append("---\n")
            append("Android Version: ")
            append(androidVersion)
            append("\nDevice: ")
            append(deviceModel)
            append("\nInstalled From: ")
            append(installSource)
        }
    }
}
