package community.flock.aigentic.core.decision

import community.flock.aigentic.core.agent.Attachment
import community.flock.aigentic.core.agent.TokenUsage
import community.flock.aigentic.core.dsl.AgentDSL
import community.flock.aigentic.core.model.Usage
import kotlinx.serialization.json.Json
import kotlin.coroutines.cancellation.CancellationException

class Decider<I : Any, O : Any> internal constructor(
    internal val model: DecisionModel,
    internal val questions: List<Question<*>>,
    internal val answers: Answers.() -> O,
)

data class DecisionRun<O : Any>(
    val outcome: DecisionOutcome<O>,
    private val usage: TokenUsage,
) {
    fun tokenUsage(): TokenUsage = usage
}

sealed interface DecisionOutcome<out O : Any> {
    data class Finished<O : Any>(
        val response: O,
    ) : DecisionOutcome<O>

    data class Fatal(
        val message: String,
    ) : DecisionOutcome<Nothing>
}

@AgentDSL
class Answers internal constructor(
    private val answers: Map<String, Answer>,
) {
    @Suppress("UNCHECKED_CAST")
    operator fun <A : Answer> Question<A>.invoke(): A = answers.getValue(name) as A
}

suspend inline fun <reified I : Any, O : Any> Decider<I, O>.decide(
    input: I,
    vararg attachments: Attachment,
): DecisionRun<O> = execute { DecisionInput(if (input is String) input else Json.encodeToString(input), attachments.toList()) }

@PublishedApi
internal suspend fun <O : Any> Decider<*, O>.execute(createInput: () -> DecisionInput): DecisionRun<O> {
    var usage = Usage.EMPTY
    val outcome =
        try {
            val input = createInput()
            val answers =
                questions
                    .chunked(model.maxQuestionsPerRequest)
                    .map { model.sendDecisionRequest(input, it).also { result -> usage += result.usage } }
                    .flatMap { it.answers.entries }
                    .associate { it.key to it.value }
            unansweredReason(answers)?.let { DecisionOutcome.Fatal(it) }
                ?: DecisionOutcome.Finished(Answers(answers).answers())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DecisionOutcome.Fatal(e.message ?: e::class.simpleName ?: "Unknown error")
        }
    return DecisionRun(outcome, usage.toTokenUsage())
}

private fun Decider<*, *>.unansweredReason(answers: Map<String, Answer>): String? {
    val refused = questions.filter { answers[it.name] == Answer.Refused }.map { it.name }
    val missing = questions.filterNot { it.name in answers }.map { it.name }
    val mismatched = questions.filter { answers[it.name]?.let { answer -> answer != Answer.Refused && !it.accepts(answer) } == true }.map { it.name }
    return listOfNotNull(
        refused.takeIf { it.isNotEmpty() }?.let { "The model refused to answer: ${it.joinToString()}" },
        missing.takeIf { it.isNotEmpty() }?.let { "No answer for: ${it.joinToString()}" },
        mismatched.takeIf { it.isNotEmpty() }?.let { "Answer of the wrong type for: ${it.joinToString()}" },
    ).takeIf { it.isNotEmpty() }?.joinToString(". ")
}

private fun Question<*>.accepts(answer: Answer): Boolean =
    when (this) {
        is Question.Noul -> answer is Answer.Noul
        is Question.Choice -> answer is Answer.Choice
        is Question.Score -> answer is Answer.Score
    }

private operator fun Usage.plus(other: Usage) =
    Usage(
        inputTokenCount = inputTokenCount + other.inputTokenCount,
        outputTokenCount = outputTokenCount + other.outputTokenCount,
        thinkingOutputTokenCount = thinkingOutputTokenCount + other.thinkingOutputTokenCount,
        cachedInputTokenCount = cachedInputTokenCount + other.cachedInputTokenCount,
    )

private fun Usage.toTokenUsage() =
    TokenUsage(
        inputTokens = inputTokenCount,
        outputTokens = outputTokenCount,
        thinkingOutputTokens = thinkingOutputTokenCount,
        cachedInputTokens = cachedInputTokenCount,
    )
