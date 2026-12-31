package com.tk.quicksearch.tools.notificationSummary

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.staticCompositionLocalOf
import com.tk.quicksearch.R
import com.tk.quicksearch.appNotifications.AppNotifications.toAppNotification
import com.tk.quicksearch.search.apps.notificationDots.NotificationDotsListenerService
import com.tk.quicksearch.search.apps.notificationDots.NotificationDotsPermission
import com.tk.quicksearch.search.core.QuickAnswerState
import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.tools.quickAnswer.LlmModelSelection
import com.tk.quicksearch.tools.quickAnswer.LlmRequest
import com.tk.quicksearch.tools.quickAnswer.LlmTextModel
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderRegistry
import com.tk.quicksearch.tools.quickAnswer.quickAnswerErrorMessage
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Starts the notification summary, as its alias does. */
internal val LocalNotificationSummaryAction = staticCompositionLocalOf<() -> Unit> { {} }

private const val LISTENER_CHECKS = 10
private const val LISTENER_CHECK_DELAY_MS = 300L

private val skippedCategories =
    setOf(Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SERVICE)

/**
 * Summarizes the posted notifications in the Quick Answer card. Web search is never requested.
 * [activeModel] is the Quick Answer model, used until the user picks one for summaries, and
 * [activeModels] are its provider's models.
 */
internal fun CoroutineScope.launchNotificationSummary(
    context: Context,
    preferences: UserAppPreferences,
    state: MutableStateFlow<QuickAnswerState>,
    query: String,
    activeModel: LlmModelSelection,
    activeModels: List<LlmTextModel>,
): Job =
    launch {
        val base = QuickAnswerState(activeQuery = query, isNotificationSummary = true)

        fun fail(
            message: String?,
            canRetry: Boolean = false,
            needsAccess: Boolean = false,
        ) {
            state.value =
                base.copy(
                    status = QuickAnswerStatus.Error,
                    errorMessage = message,
                    canRetry = canRetry,
                    needsNotificationAccess = needsAccess,
                )
        }

        state.value = base.copy(status = QuickAnswerStatus.Loading)
        if (!withContext(Dispatchers.IO) { NotificationDotsPermission.hasNotificationListenerAccess(context) }) {
            fail(context.getString(R.string.notification_summary_needs_access), canRetry = true, needsAccess = true)
            return@launch
        }

        val settings = preferences.notificationSummary
        // Reads encrypted preferences; keep it off Main.
        val (model, apiKey) =
            withContext(Dispatchers.IO) {
                val picked =
                    settings.getModel()?.let { it to preferences.getLlmApiKey(it.providerId)?.trim() }
                // The picked model's key may have been removed since.
                picked?.takeUnless { it.second.isNullOrEmpty() }
                    ?: (activeModel to preferences.getLlmApiKey(activeModel.providerId)?.trim())
            }
        if (apiKey.isNullOrEmpty()) {
            fail(context.getString(R.string.quick_answer_error_no_key))
            return@launch
        }
        if (model.modelId.isBlank()) {
            fail(context.getString(R.string.ai_error_selected_model_unavailable))
            return@launch
        }

        val posted = readPostedNotifications(context)
        if (posted == null) {
            fail(context.getString(R.string.notification_summary_read_error), canRetry = true)
            return@launch
        }
        val notifications = selectForSummary(posted, withContext(Dispatchers.IO) { settings.getApps() })
        if (notifications.isEmpty()) {
            state.value =
                base.copy(
                    status = QuickAnswerStatus.Success,
                    answer = context.getString(R.string.notification_summary_empty),
                )
            return@launch
        }

        val (provider, request) =
            withContext(Dispatchers.IO) {
                val provider = QuickAnswerLlmProviderRegistry.get(model.providerId, context)
                val models = if (model.providerId == activeModel.providerId) activeModels else provider.fallbackTextModels
                val packageManager = context.packageManager
                val labels = HashMap<String, String>()
                provider to
                    LlmRequest(
                        query =
                            notificationSummaryQuery(notifications, System.currentTimeMillis(), ZoneId.systemDefault()) { app ->
                                labels.getOrPut(app) {
                                    runCatching {
                                        packageManager.getApplicationInfo(app, 0).loadLabel(packageManager).toString()
                                    }.getOrDefault(app)
                                }
                            },
                        modelId = model.modelId,
                        useGroundingWithGoogleSearch = false,
                        useSystemInstruction =
                            models.firstOrNull { it.id == model.modelId }?.supportsSystemInstructions
                                ?: !model.modelId.lowercase(Locale.ROOT).startsWith("gemma-"),
                        systemInstruction =
                            notificationSummaryInstruction(
                                userPrompt =
                                    settings.getSystemPrompt()
                                        ?: context.getString(R.string.notification_summary_default_prompt),
                                languageName = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH),
                            ),
                        sessionId = UUID.randomUUID().toString(),
                    )
            }
        val result = provider.fetchAnswer(apiKey = apiKey, context = context, request = request)
        ensureActive()
        result
            .onSuccess { response ->
                state.value =
                    base.copy(
                        status = QuickAnswerStatus.Success,
                        answer = response.text,
                        usedModelId = model.modelId,
                        llmProviderId = model.providerId,
                    )
            }.onFailure { error ->
                if (error !is CancellationException) fail(quickAnswerErrorMessage(context, error), canRetry = true)
            }
    }

/** Null when the notification listener doesn't connect. */
private suspend fun readPostedNotifications(context: Context): List<SummaryNotification>? =
    withContext(Dispatchers.IO) {
        var posted = NotificationDotsListenerService.postedNotifications()
        if (posted == null) {
            NotificationDotsPermission.requestRebind(context)
            var checks = 0
            while (posted == null && checks < LISTENER_CHECKS) {
                delay(LISTENER_CHECK_DELAY_MS)
                posted = NotificationDotsListenerService.postedNotifications()
                checks++
            }
        }
        posted?.filter { it.isSummarizable(context.packageName) }?.mapNotNull { sbn ->
            ensureActive()
            sbn.toAppNotification()?.let {
                SummaryNotification(
                    packageName = it.packageName,
                    title = it.title,
                    text = it.text,
                    postTime = it.postTime,
                    groupKey = sbn.groupKey,
                    isGroupSummary = sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                )
            }
        }
    }

/** Leaves out Quick Search's own notifications, running services, downloads and media players. */
private fun StatusBarNotification.isSummarizable(ownPackage: String): Boolean {
    val ongoing = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE
    return packageName != ownPackage &&
        notification.flags and ongoing == 0 &&
        notification.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) != true &&
        notification.category !in skippedCategories
}
