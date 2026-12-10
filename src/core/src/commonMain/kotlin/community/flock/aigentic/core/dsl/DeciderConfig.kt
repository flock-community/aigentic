package community.flock.aigentic.core.dsl

import community.flock.aigentic.core.decision.Answer
import community.flock.aigentic.core.decision.Answers
import community.flock.aigentic.core.decision.Decider
import community.flock.aigentic.core.decision.DecisionModel
import community.flock.aigentic.core.decision.Option
import community.flock.aigentic.core.decision.Question
import community.flock.aigentic.core.exception.aigenticException
import kotlin.properties.PropertyDelegateProvider
import kotlin.properties.ReadOnlyProperty

fun <I : Any, O : Any> decider(deciderConfig: DeciderConfig<I, O>.() -> Unit): Decider<I, O> = DeciderConfig<I, O>().apply(deciderConfig).build()

typealias QuestionDelegate<A> = PropertyDelegateProvider<Any?, ReadOnlyProperty<Any?, Question<A>>>

@AgentDSL
class DeciderConfig<I : Any, O : Any> : Config<Decider<I, O>> {
    private var model: DecisionModel? = null
    private val questions = mutableListOf<Question<*>>()
    private var answers: (Answers.() -> O)? = null

    fun DeciderConfig<I, O>.model(model: DecisionModel) {
        this.model = model
    }

    fun DeciderConfig<I, O>.noul(
        instructions: String,
        trueDescription: String? = null,
        falseDescription: String? = null,
    ): QuestionDelegate<Answer.Noul> = question { name -> Question.Noul(name, instructions, trueDescription, falseDescription) }

    fun DeciderConfig<I, O>.choice(
        instructions: String,
        options: ChoiceConfig.() -> Unit,
    ): QuestionDelegate<Answer.Choice> = question { name -> Question.Choice(name, instructions, ChoiceConfig().apply(options).options.toList()) }

    fun DeciderConfig<I, O>.score(
        instructions: String,
        levels: ScoreConfig.() -> Unit,
    ): QuestionDelegate<Answer.Score> = question { name -> Question.Score(name, instructions, ScoreConfig().apply(levels).levels.toList()) }

    fun DeciderConfig<I, O>.answers(answers: Answers.() -> O) {
        this.answers = answers
    }

    override fun build(): Decider<I, O> {
        if (questions.isEmpty()) aigenticException("Cannot build Decider, it has no questions, please use 'val name by noul(...)' to add one")
        questions
            .groupBy { it.name }
            .filterValues { it.size > 1 }
            .keys
            .takeIf { it.isNotEmpty() }
            ?.let { aigenticException("Cannot build Decider, question names must be unique, duplicates: ${it.joinToString()}") }
        return Decider(
            model = checkNotNull(model, builderPropertyMissingErrorMessage("model", "model()")),
            questions = questions.toList(),
            answers = checkNotNull(answers, builderPropertyMissingErrorMessage("answers", "answers {}")),
        )
    }

    private fun <A : Answer> question(create: (String) -> Question<A>): QuestionDelegate<A> =
        PropertyDelegateProvider { _, property ->
            val question = create(property.name).also { questions += it }
            ReadOnlyProperty { _, _ -> question }
        }
}

@AgentDSL
class ChoiceConfig {
    internal val options = mutableListOf<Option>()

    fun option(
        name: String,
        description: String? = null,
    ) {
        options += Option(name, description)
    }
}

@AgentDSL
class ScoreConfig {
    internal val levels = mutableListOf<String>()

    fun level(description: String) {
        levels += description
    }
}
