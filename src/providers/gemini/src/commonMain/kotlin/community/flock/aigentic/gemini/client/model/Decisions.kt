package community.flock.aigentic.gemini.client.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DecisionRequest(
    val model: String,
    val input: List<DecisionContent>,
    val questions: Map<String, DecisionQuestion>,
)

@Serializable
sealed interface DecisionContent {
    @Serializable
    @SerialName("text")
    data class Text(
        val text: String,
    ) : DecisionContent

    @Serializable
    @SerialName("image")
    data class Image(
        val data: String? = null,
        val uri: String? = null,
        @SerialName("mime_type") val mimeType: String,
    ) : DecisionContent

    @Serializable
    @SerialName("document")
    data class Document(
        val data: String? = null,
        val uri: String? = null,
        @SerialName("mime_type") val mimeType: String,
    ) : DecisionContent
}

@Serializable
sealed interface DecisionQuestion {
    @Serializable
    @SerialName("noul")
    data class Noul(
        val instructions: String,
        val criteria: NoulCriteria? = null,
    ) : DecisionQuestion

    @Serializable
    @SerialName("choice")
    data class Choice(
        val instructions: String,
        val criteria: Map<String, String>,
    ) : DecisionQuestion

    @Serializable
    @SerialName("score")
    data class Score(
        val instructions: String,
        val criteria: List<String>,
    ) : DecisionQuestion
}

@Serializable
data class NoulCriteria(
    @SerialName("true_description") val trueDescription: String? = null,
    @SerialName("false_description") val falseDescription: String? = null,
)

@Serializable
data class DecisionResponse(
    val answers: Map<String, DecisionAnswer> = emptyMap(),
    val usage: DecisionUsage? = null,
    @SerialName("prompt_feedback") val promptFeedback: DecisionPromptFeedback? = null,
)

@Serializable
sealed interface DecisionAnswer {
    @Serializable
    @SerialName("noul")
    data class Noul(
        val noul: Double,
    ) : DecisionAnswer

    @Serializable
    @SerialName("choice")
    data class Choice(
        val choice: String,
        val probabilities: Map<String, Double>,
    ) : DecisionAnswer

    @Serializable
    @SerialName("score")
    data class Score(
        val score: Double,
        val probabilities: Map<String, Double>,
    ) : DecisionAnswer

    @Serializable
    @SerialName("refusal")
    data object Refusal : DecisionAnswer
}

@Serializable
data class DecisionUsage(
    @SerialName("total_input_tokens") val totalInputTokens: Int = 0,
    @SerialName("total_output_tokens") val totalOutputTokens: Int = 0,
)

@Serializable
data class DecisionPromptFeedback(
    @SerialName("block_reason") val blockReason: String? = null,
    @SerialName("block_reason_message") val blockReasonMessage: String? = null,
)
