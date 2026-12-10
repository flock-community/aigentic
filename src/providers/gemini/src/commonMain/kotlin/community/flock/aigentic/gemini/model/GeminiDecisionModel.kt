package community.flock.aigentic.gemini.model

import community.flock.aigentic.core.agent.Attachment
import community.flock.aigentic.core.decision.Answer
import community.flock.aigentic.core.decision.DecisionInput
import community.flock.aigentic.core.decision.DecisionModel
import community.flock.aigentic.core.decision.DecisionResult
import community.flock.aigentic.core.decision.Question
import community.flock.aigentic.core.decision.toLevelProbabilities
import community.flock.aigentic.core.exception.aigenticException
import community.flock.aigentic.core.message.Base64Content
import community.flock.aigentic.core.message.MimeType
import community.flock.aigentic.core.model.ModelIdentifier
import community.flock.aigentic.core.model.Usage
import community.flock.aigentic.gemini.client.GeminiClient
import community.flock.aigentic.gemini.client.model.DecisionAnswer
import community.flock.aigentic.gemini.client.model.DecisionContent
import community.flock.aigentic.gemini.client.model.DecisionQuestion
import community.flock.aigentic.gemini.client.model.DecisionRequest
import community.flock.aigentic.gemini.client.model.DecisionResponse
import community.flock.aigentic.gemini.client.model.NoulCriteria

sealed class GeminiDecisionModelIdentifier(
    override val stringValue: String,
) : ModelIdentifier {
    data object GeminiDecision1 : GeminiDecisionModelIdentifier("gemini-decision-1")

    data class Custom(
        val identifier: String,
    ) : GeminiDecisionModelIdentifier(identifier)
}

class GeminiDecisionModel(
    val modelIdentifier: GeminiDecisionModelIdentifier,
    private val geminiClient: GeminiClient,
) : DecisionModel {
    override val maxQuestionsPerRequest: Int = MAX_QUESTIONS_PER_REQUEST

    override suspend fun sendDecisionRequest(
        input: DecisionInput,
        questions: List<Question<*>>,
    ): DecisionResult = geminiClient.decide(createDecisionRequest(modelIdentifier, input, questions)).toDecisionResult(questions)

    private companion object {
        const val MAX_QUESTIONS_PER_REQUEST = 1000
    }
}

internal fun createDecisionRequest(
    modelIdentifier: GeminiDecisionModelIdentifier,
    input: DecisionInput,
    questions: List<Question<*>>,
): DecisionRequest =
    DecisionRequest(
        model = modelIdentifier.stringValue,
        input = listOf(DecisionContent.Text(input.text)) + input.attachments.map { it.toDecisionContent() },
        questions = questions.associate { it.name to it.toDecisionQuestion() },
    )

private fun Attachment.toDecisionContent(): DecisionContent =
    when (this) {
        is Attachment.Base64 -> decisionContent(mimeType, data = Base64Content(base64Content).value)
        is Attachment.Url -> decisionContent(mimeType, uri = url)
    }

private fun decisionContent(
    mimeType: MimeType,
    data: String? = null,
    uri: String? = null,
): DecisionContent =
    when (mimeType) {
        MimeType.JPEG, MimeType.PNG, MimeType.WEBP, MimeType.HEIC, MimeType.HEIF -> DecisionContent.Image(data, uri, mimeType.value)
        MimeType.PDF -> DecisionContent.Document(data, uri, mimeType.value)
    }

private fun Question<*>.toDecisionQuestion(): DecisionQuestion =
    when (this) {
        is Question.Noul -> {
            DecisionQuestion.Noul(
                instructions = instructions,
                criteria = if (trueDescription != null || falseDescription != null) NoulCriteria(trueDescription, falseDescription) else null,
            )
        }

        is Question.Choice -> {
            DecisionQuestion.Choice(instructions, options.associate { it.name to it.description.orEmpty() })
        }

        is Question.Score -> {
            DecisionQuestion.Score(instructions, levels)
        }
    }

internal fun DecisionResponse.toDecisionResult(questions: List<Question<*>>): DecisionResult {
    promptFeedback?.blockReason?.let {
        aigenticException("Gemini blocked the decision request, reason: $it${promptFeedback.blockReasonMessage?.let { message -> ", $message" }.orEmpty()}")
    }
    return DecisionResult(
        answers = answers.mapValues { (name, answer) -> answer.toAnswer(questions.levelCount(name)) },
        usage = Usage(inputTokenCount = usage?.totalInputTokens ?: 0, outputTokenCount = usage?.totalOutputTokens ?: 0),
    )
}

private fun List<Question<*>>.levelCount(name: String): Int? = filterIsInstance<Question.Score>().find { it.name == name }?.levels?.size

private fun DecisionAnswer.toAnswer(levelCount: Int?): Answer =
    when (this) {
        is DecisionAnswer.Noul -> Answer.Noul(noul)
        is DecisionAnswer.Choice -> Answer.Choice(choice, probabilities)
        is DecisionAnswer.Score -> Answer.Score(score, probabilities.toLevelProbabilities(levelCount ?: probabilities.size))
        DecisionAnswer.Refusal -> Answer.Refused
    }
