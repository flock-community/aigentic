package community.flock.aigentic.systemone.dsl

import community.flock.aigentic.core.dsl.AgentDSL
import community.flock.aigentic.core.dsl.Config
import community.flock.aigentic.core.dsl.DeciderConfig
import community.flock.aigentic.core.dsl.builderPropertyMissingErrorMessage
import community.flock.aigentic.core.model.Authentication
import community.flock.aigentic.core.model.LogLevel
import community.flock.aigentic.systemone.client.SystemOneClient
import community.flock.aigentic.systemone.model.SystemOneDecisionModel
import community.flock.aigentic.systemone.model.SystemOneModelIdentifier
import community.flock.aigentic.systemone.model.SystemOneProvider

fun <I : Any, O : Any> DeciderConfig<I, O>.systemOneDecisionModel(config: SystemOneDecisionModelConfig.() -> Unit) =
    SystemOneDecisionModelConfig().apply(config).build().also { model(it) }

@AgentDSL
class SystemOneDecisionModelConfig : Config<SystemOneDecisionModel> {
    private var apiKey: String? = null
    private var provider: SystemOneProvider? = null
    private var modelIdentifier: String? = null
    private var logLevel: LogLevel = LogLevel.NONE
    private var requestTimeoutMillis: Long = 60_000

    fun SystemOneDecisionModelConfig.apiKey(apiKey: String) {
        this.apiKey = apiKey
    }

    fun SystemOneDecisionModelConfig.provider(provider: SystemOneProvider) {
        this.provider = provider
    }

    fun SystemOneDecisionModelConfig.modelIdentifier(identifier: String) {
        this.modelIdentifier = identifier
    }

    fun SystemOneDecisionModelConfig.logLevel(level: LogLevel) {
        this.logLevel = level
    }

    fun SystemOneDecisionModelConfig.requestTimeout(timeoutMillis: Long) {
        this.requestTimeoutMillis = timeoutMillis
    }

    override fun build(): SystemOneDecisionModel =
        SystemOneDecisionModel(
            modelIdentifier =
                SystemOneModelIdentifier(
                    checkNotNull(modelIdentifier, builderPropertyMissingErrorMessage("modelIdentifier", "systemOneDecisionModel { modelIdentifier() }")),
                ),
            provider = checkNotNull(provider, builderPropertyMissingErrorMessage("provider", "systemOneDecisionModel { provider() }")),
            client =
                SystemOneClient(
                    apiKey =
                        Authentication.APIKey(
                            checkNotNull(apiKey, builderPropertyMissingErrorMessage("apiKey", "systemOneDecisionModel { apiKey() }")),
                        ),
                    logLevel = logLevel,
                    requestTimeoutMillis = requestTimeoutMillis,
                ),
        )
}
