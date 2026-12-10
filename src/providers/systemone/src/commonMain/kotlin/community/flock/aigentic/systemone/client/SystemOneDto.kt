package community.flock.aigentic.systemone.client

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class SystemOneRequest(
    val model: String,
    val state: JsonElement,
    val questions: Map<String, SystemOneQuestion>,
    val images: List<String>? = null,
)

@Serializable
sealed interface SystemOneQuestion {
    @Serializable
    @SerialName("noul")
    data class Noul(
        val instructions: String,
        val criteria: NoulCriteria? = null,
    ) : SystemOneQuestion

    @Serializable
    @SerialName("choice")
    data class Choice(
        val instructions: String,
        val criteria: Map<String, String?>,
    ) : SystemOneQuestion

    @Serializable
    @SerialName("score")
    data class Score(
        val instructions: String,
        val criteria: List<String>,
    ) : SystemOneQuestion
}

@Serializable
data class NoulCriteria(
    @SerialName("true") val trueDescription: String? = null,
    @SerialName("false") val falseDescription: String? = null,
)

@Serializable
data class SystemOneResponse(
    val answers: Map<String, SystemOneAnswer>,
    val usage: SystemOneUsage? = null,
)

@Serializable
sealed interface SystemOneAnswer {
    @Serializable
    @SerialName("noul")
    data class Noul(
        val noul: Double,
    ) : SystemOneAnswer

    @Serializable
    @SerialName("choice")
    data class Choice(
        val choice: String,
        val probabilities: Map<String, Double>,
    ) : SystemOneAnswer

    @Serializable
    @SerialName("score")
    data class Score(
        val score: Double,
        val probabilities: Map<String, Double>,
    ) : SystemOneAnswer

    @Serializable
    @SerialName("refusal")
    data object Refusal : SystemOneAnswer
}

@Serializable
data class SystemOneUsage(
    @SerialName("input_tokens") val inputTokens: Int = 0,
    @SerialName("output_tokens") val outputTokens: Int = 0,
)
