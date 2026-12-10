package community.flock.aigentic.systemone.model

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
import community.flock.aigentic.core.model.Usage
import community.flock.aigentic.systemone.client.NoulCriteria
import community.flock.aigentic.systemone.client.SystemOneAnswer
import community.flock.aigentic.systemone.client.SystemOneClient
import community.flock.aigentic.systemone.client.SystemOneQuestion
import community.flock.aigentic.systemone.client.SystemOneRequest
import community.flock.aigentic.systemone.client.SystemOneResponse
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

class SystemOneDecisionModel(
    val modelIdentifier: SystemOneModelIdentifier,
    val provider: SystemOneProvider,
    private val client: SystemOneClient,
) : DecisionModel {
    override val maxQuestionsPerRequest: Int = provider.maxQuestionsPerRequest

    override suspend fun sendDecisionRequest(
        input: DecisionInput,
        questions: List<Question<*>>,
    ): DecisionResult =
        client
            .decide(provider.url(modelIdentifier), createSystemOneRequest(modelIdentifier, provider.imageEncoding, input, questions))
            .toDecisionResult(questions)
}

private val supportedImageTypes = setOf(MimeType.JPEG, MimeType.PNG, MimeType.WEBP)

internal fun createSystemOneRequest(
    modelIdentifier: SystemOneModelIdentifier,
    imageEncoding: ImageEncoding,
    input: DecisionInput,
    questions: List<Question<*>>,
): SystemOneRequest {
    val images = input.attachments.map { it.toDataUrl() }
    return SystemOneRequest(
        model = modelIdentifier.stringValue,
        state =
            when {
                images.isEmpty() || imageEncoding == ImageEncoding.IMAGES_FIELD -> JsonPrimitive(input.text)
                else -> JsonArray(listOf(JsonPrimitive(input.text)) + images.map { it.toImageUrlPart() })
            },
        questions = questions.associate { it.name to it.toSystemOneQuestion() },
        images = images.takeIf { it.isNotEmpty() && imageEncoding == ImageEncoding.IMAGES_FIELD },
    )
}

private fun Attachment.toDataUrl(): String =
    when (this) {
        is Attachment.Base64 -> {
            if (mimeType !in supportedImageTypes) {
                aigenticException("Decision models accept JPEG, PNG and WebP images only, got ${mimeType.value}")
            }
            "data:${mimeType.value};base64,${Base64Content(base64Content).value}"
        }

        is Attachment.Url -> {
            aigenticException("Decision models accept base64 images only, got url $url")
        }
    }

private fun String.toImageUrlPart(): JsonElement =
    buildJsonObject {
        put("type", "image_url")
        putJsonObject("image_url") { put("url", this@toImageUrlPart) }
    }

private fun Question<*>.toSystemOneQuestion(): SystemOneQuestion =
    when (this) {
        is Question.Noul -> {
            SystemOneQuestion.Noul(
                instructions = instructions,
                criteria = if (trueDescription != null || falseDescription != null) NoulCriteria(trueDescription, falseDescription) else null,
            )
        }

        is Question.Choice -> {
            SystemOneQuestion.Choice(instructions, options.associate { it.name to it.description })
        }

        is Question.Score -> {
            SystemOneQuestion.Score(instructions, levels)
        }
    }

internal fun SystemOneResponse.toDecisionResult(questions: List<Question<*>>): DecisionResult =
    DecisionResult(
        answers = answers.mapValues { (name, answer) -> answer.toAnswer(questions.levelCount(name)) },
        usage = Usage(inputTokenCount = usage?.inputTokens ?: 0, outputTokenCount = usage?.outputTokens ?: 0),
    )

private fun List<Question<*>>.levelCount(name: String): Int? = filterIsInstance<Question.Score>().find { it.name == name }?.levels?.size

private fun SystemOneAnswer.toAnswer(levelCount: Int?): Answer =
    when (this) {
        is SystemOneAnswer.Noul -> Answer.Noul(noul)
        is SystemOneAnswer.Choice -> Answer.Choice(choice, probabilities)
        is SystemOneAnswer.Score -> Answer.Score(score, probabilities.toLevelProbabilities(levelCount ?: probabilities.size))
        SystemOneAnswer.Refusal -> Answer.Refused
    }
