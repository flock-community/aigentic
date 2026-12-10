package community.flock.aigentic.gemini.dsl

import community.flock.aigentic.core.dsl.AgentDSL
import community.flock.aigentic.core.dsl.Config
import community.flock.aigentic.core.dsl.DeciderConfig
import community.flock.aigentic.core.dsl.builderPropertyMissingErrorMessage
import community.flock.aigentic.core.model.Authentication
import community.flock.aigentic.core.model.LogLevel
import community.flock.aigentic.gemini.model.GeminiDecisionModel
import community.flock.aigentic.gemini.model.GeminiDecisionModelIdentifier
import community.flock.aigentic.gemini.model.GeminiModel

fun <I : Any, O : Any> DeciderConfig<I, O>.geminiDecisionModel(config: GeminiDecisionModelConfig.() -> Unit) =
    GeminiDecisionModelConfig().apply(config).build().also { model(it) }

@AgentDSL
class GeminiDecisionModelConfig : Config<GeminiDecisionModel> {
    private var apiKey: String? = null
    private var modelIdentifier: GeminiDecisionModelIdentifier = GeminiDecisionModelIdentifier.GeminiDecision1
    private var logLevel: LogLevel = LogLevel.NONE

    fun GeminiDecisionModelConfig.apiKey(apiKey: String) {
        this.apiKey = apiKey
    }

    fun GeminiDecisionModelConfig.modelIdentifier(identifier: GeminiDecisionModelIdentifier) {
        this.modelIdentifier = identifier
    }

    fun GeminiDecisionModelConfig.logLevel(level: LogLevel) {
        this.logLevel = level
    }

    override fun build(): GeminiDecisionModel =
        GeminiDecisionModel(
            modelIdentifier = modelIdentifier,
            geminiClient =
                GeminiModel.defaultGeminiClient(
                    apiKeyAuthentication =
                        Authentication.APIKey(
                            checkNotNull(apiKey, builderPropertyMissingErrorMessage("apiKey", "geminiDecisionModel { apiKey() }")),
                        ),
                    logLevel = logLevel,
                ),
        )
}
