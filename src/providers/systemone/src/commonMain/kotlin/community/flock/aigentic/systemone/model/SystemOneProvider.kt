package community.flock.aigentic.systemone.model

import community.flock.aigentic.core.model.ModelIdentifier

data class SystemOneModelIdentifier(
    override val stringValue: String,
) : ModelIdentifier

enum class ImageEncoding {
    IMAGES_FIELD,
    STATE_PARTS,
}

sealed class SystemOneProvider(
    val imageEncoding: ImageEncoding,
    val maxQuestionsPerRequest: Int,
) {
    abstract fun url(modelIdentifier: SystemOneModelIdentifier): String

    data object LiquidAI : SystemOneProvider(ImageEncoding.IMAGES_FIELD, maxQuestionsPerRequest = 128) {
        override fun url(modelIdentifier: SystemOneModelIdentifier) = "https://api.liquid.ai/decisions/v1/systemone"
    }

    data object Perplexity : SystemOneProvider(ImageEncoding.STATE_PARTS, maxQuestionsPerRequest = Int.MAX_VALUE) {
        override fun url(modelIdentifier: SystemOneModelIdentifier) = "https://api.perplexity.ai/v1/decisions"
    }

    data object OpenRouter : SystemOneProvider(ImageEncoding.STATE_PARTS, maxQuestionsPerRequest = Int.MAX_VALUE) {
        override fun url(modelIdentifier: SystemOneModelIdentifier) = "https://openrouter.ai/api/alpha/decisions"
    }

    data class Cloudflare(
        val accountId: String,
    ) : SystemOneProvider(ImageEncoding.IMAGES_FIELD, maxQuestionsPerRequest = 64) {
        override fun url(modelIdentifier: SystemOneModelIdentifier) =
            "https://api.cloudflare.com/client/v4/accounts/$accountId/ai/run/@cf/cloudflare/${modelIdentifier.stringValue}"
    }

    data class Custom(
        val url: String,
        private val encoding: ImageEncoding,
        private val maxQuestions: Int = Int.MAX_VALUE,
    ) : SystemOneProvider(encoding, maxQuestions) {
        override fun url(modelIdentifier: SystemOneModelIdentifier) = url
    }
}
