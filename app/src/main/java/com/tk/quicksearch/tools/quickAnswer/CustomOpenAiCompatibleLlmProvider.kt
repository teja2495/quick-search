package com.tk.quicksearch.tools.quickAnswer

import android.content.Context
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.localNetwork.LocalNetworkAccess
import java.io.IOException

data class CustomLlmProviderConfig(
    val id: String,
    val baseUrl: String,
    val apiKey: String,
    val modelId: String,
    val groundingEnabled: Boolean = true,
    val advancedPayload: String? = null,
    val advancedPayloadEnabled: Boolean = false,
)

class CustomOpenAiCompatibleLlmProvider(
    override val id: QuickAnswerLlmProviderId,
    context: Context,
) : QuickAnswerLlmProvider {
    private val userPreferences = UserAppPreferences(context.applicationContext)
    private val config: CustomLlmProviderConfig? = userPreferences.getCustomLlmProvider(id)

    override val defaultModelId: String = config?.modelId.orEmpty()
    override val fallbackTextModels: List<LlmTextModel> =
        defaultModelId.takeIf { it.isNotBlank() }?.let { modelId ->
            listOf(
                LlmTextModel(
                    id = modelId,
                    displayName = modelId,
                    supportsSystemInstructions = true,
                    supportsGrounding = false,
                ),
            )
        }.orEmpty()

    /** Asks for local network access when this provider's server needs it. False means it's blocked. */
    suspend fun requestLocalNetworkAccess(context: Context): Boolean {
        val baseUrl = config?.baseUrl ?: return true
        if (!isSecureAiEndpoint(baseUrl)) return true // Report the URL error before requesting access.
        return !LocalNetworkAccess.isNeededForServer(context, baseUrl) || LocalNetworkAccess.request(context)
    }

    private fun localNetworkError(context: Context) =
        IOException(context.getString(R.string.error_local_network_permission))

    override suspend fun fetchAvailableTextModels(
        apiKey: String,
        context: Context,
    ): Result<List<LlmTextModel>> {
        val providerConfig =
            config
                ?: return Result.failure(IllegalStateException("Custom provider is no longer available"))
        if (!isSecureAiEndpoint(providerConfig.baseUrl)) {
            return Result.failure(IOException(context.getString(R.string.settings_custom_provider_base_url_hint)))
        }
        // Also runs in background refreshes, so this only reports missing access and never asks.
        if (LocalNetworkAccess.isNeededForServer(context, providerConfig.baseUrl)) {
            return Result.failure(localNetworkError(context))
        }
        return OpenAiClient
            .fetchAvailableTextModels(
                apiKey = apiKey,
                context = context,
                baseUrl = providerConfig.baseUrl,
                filterForOpenAiPicker = false,
                trustUserCertificates = true,
            )
            .map { models ->
                val allModels =
                    models.map {
                        it.copy(
                            supportsSystemInstructions = true,
                            supportsGrounding = false,
                        )
                    }
                allModels.distinctBy { it.id }.sortedBy { it.displayName.lowercase() }
            }
    }

    override suspend fun fetchAnswer(
        apiKey: String,
        context: Context,
        request: LlmRequest,
    ): Result<LlmResponse> {
        val providerConfig =
            config
                ?: return Result.failure(IllegalStateException("Custom provider is no longer available"))
        if (!isSecureAiEndpoint(providerConfig.baseUrl)) {
            return Result.failure(IOException(context.getString(R.string.settings_custom_provider_base_url_hint)))
        }
        if (!requestLocalNetworkAccess(context)) return Result.failure(localNetworkError(context))
        val client =
            OpenAiClient(
                apiKey = apiKey,
                context = context,
                baseUrl = providerConfig.baseUrl,
                trustUserCertificates = true,
            )
        return client.fetchAnswer(
            query = request.query,
            personalContext = request.personalContext,
            modelId = request.modelId,
            useGroundingWithGoogleSearch = false,
            useSystemInstruction = request.useSystemInstruction,
            systemInstruction = request.systemInstruction,
            history = request.history,
            advancedPayloadJson =
                request.advancedPayloadJson
                    ?: providerConfig
                        .advancedPayload
                        ?.takeIf { providerConfig.advancedPayloadEnabled },
        ).map(::LlmResponse)
    }
}
