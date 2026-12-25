package com.tk.quicksearch.search.fileConversion

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.IntentCompat
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.intentHelpers.FileIntents
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.util.AppLanguageManager

/** Opens or shares a converted file. */
internal object ConversionOutputActions {
    fun open(
        context: Context,
        output: ConversionOutput,
    ) = FileIntents.openFile(
        context.applicationContext as android.app.Application,
        output.toDeviceFile(),
        onShowToast(context),
    )

    fun share(
        context: Context,
        output: ConversionOutput,
    ) {
        if (output.folderName == null) {
            FileIntents.shareFile(context, output.toDeviceFile(), onShowToast(context))
            return
        }
        val intent =
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = output.mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(output.uris))
                clipData =
                    ClipData.newUri(context.contentResolver, output.displayName, output.uris.first()).apply {
                        output.uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                    }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        val chooser = Intent.createChooser(intent, null)
        if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
            .onFailure { onShowToast(context)(R.string.common_error_unable_to_open, output.displayName) }
    }

    private fun onShowToast(context: Context): (Int, String?) -> Unit =
        { message, argument -> AppMessages.show(context, context.getString(message, argument.orEmpty())) }

    /** Several files are opened as the folder they are in. */
    private fun ConversionOutput.toDeviceFile(): DeviceFile {
        val folderPath = "${Environment.DIRECTORY_DOWNLOADS}/$folderName"
        return DeviceFile(
            uri =
                if (folderName == null) {
                    uris.first()
                } else {
                    DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$folderPath")
                },
            displayName = displayName,
            mimeType = if (folderName == null) mimeType else DocumentsContract.Document.MIME_TYPE_DIR,
            lastModified = 0L,
            isDirectory = folderName != null,
            relativePath = if (folderName == null) "${Environment.DIRECTORY_DOWNLOADS}/" else folderPath,
        )
    }
}

/** Runs the done notification's Open and Share, which a notification can only do through an activity. */
class FileConversionActionActivity : Activity() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguageManager.wrapContext(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = IntentCompat.getParcelableArrayListExtra(intent, EXTRA_URIS, Uri::class.java).orEmpty()
        if (uris.isNotEmpty()) {
            val output =
                ConversionOutput(
                    uris = uris,
                    displayName = intent.getStringExtra(EXTRA_NAME).orEmpty(),
                    mimeType = intent.getStringExtra(EXTRA_MIME_TYPE) ?: "*/*",
                    folderName = intent.getStringExtra(EXTRA_FOLDER),
                )
            if (intent.action == ACTION_SHARE) {
                ConversionOutputActions.share(this, output)
            } else {
                ConversionOutputActions.open(this, output)
            }
            // Action buttons don't close their notification.
            val jobId = intent.getLongExtra(EXTRA_JOB_ID, 0L)
            FileConversionNotifications.cancelResult(this, jobId)
            FileConversionManager.jobs.value
                .firstOrNull { it.id == jobId && (it.state as? FileConversionState.Done)?.output?.uris?.first() == uris.first() }
                ?.let { FileConversionManager.dismiss(it.id) }
        }
        finish()
    }

    companion object {
        const val ACTION_OPEN = "com.tk.quicksearch.fileConversion.OPEN"
        const val ACTION_SHARE = "com.tk.quicksearch.fileConversion.SHARE"
        private const val EXTRA_JOB_ID = "job_id"
        private const val EXTRA_URIS = "uris"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_MIME_TYPE = "mime_type"
        private const val EXTRA_FOLDER = "folder"

        /** Keeps the intent well under Android's 1 MB limit; only a PDF with more pages than this reaches it. */
        private const val MAX_URIS = 500

        internal fun intent(
            context: Context,
            action: String,
            jobId: Long,
            output: ConversionOutput,
        ): Intent =
            Intent(context, FileConversionActionActivity::class.java)
                .setAction(action)
                .putExtra(EXTRA_JOB_ID, jobId)
                .putParcelableArrayListExtra(EXTRA_URIS, ArrayList(output.uris.take(MAX_URIS)))
                .putExtra(EXTRA_NAME, output.displayName)
                .putExtra(EXTRA_MIME_TYPE, output.mimeType)
                .putExtra(EXTRA_FOLDER, output.folderName)
    }
}
