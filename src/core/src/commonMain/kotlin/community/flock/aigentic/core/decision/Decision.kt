package community.flock.aigentic.core.decision

import community.flock.aigentic.core.agent.Attachment
import community.flock.aigentic.core.exception.aigenticException
import community.flock.aigentic.core.model.Usage

sealed interface Question<A : Answer> {
    val name: String
    val instructions: String

    data class Noul(
        override val name: String,
        override val instructions: String,
        val trueDescription: String? = null,
        val falseDescription: String? = null,
    ) : Question<Answer.Noul>

    data class Choice(
        override val name: String,
        override val instructions: String,
        val options: List<Option>,
    ) : Question<Answer.Choice>

    data class Score(
        override val name: String,
        override val instructions: String,
        val levels: List<String>,
    ) : Question<Answer.Score>
}

data class Option(
    val name: String,
    val description: String? = null,
)

sealed interface Answer {
    data class Noul(
        val probability: Double,
    ) : Answer

    data class Choice(
        val choice: String,
        val probabilities: Map<String, Double>,
    ) : Answer

    data class Score(
        val score: Double,
        val probabilities: List<Double>,
    ) : Answer

    data object Refused : Answer
}

data class DecisionInput(
    val text: String,
    val attachments: List<Attachment> = emptyList(),
)

data class DecisionResult(
    val answers: Map<String, Answer>,
    val usage: Usage,
)

interface DecisionModel {
    val maxQuestionsPerRequest: Int

    suspend fun sendDecisionRequest(
        input: DecisionInput,
        questions: List<Question<*>>,
    ): DecisionResult
}

fun Map<String, Double>.toLevelProbabilities(levelCount: Int): List<Double> {
    val levels = (0 until levelCount).map { it.toString() }
    val unknown = keys - levels.toSet()
    if (unknown.isNotEmpty()) {
        aigenticException("Score probabilities for unknown levels: ${unknown.joinToString()}")
    }
    return levels.map { this[it] ?: 0.0 }
}
