package community.flock.aigentic.core.decision

import community.flock.aigentic.core.dsl.decider
import community.flock.aigentic.core.exception.AigenticException
import community.flock.aigentic.core.model.Usage
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.Serializable

data class TicketAnswers(
    val isUrgent: Boolean,
    val team: String,
    val severity: Double,
)

@Serializable
data class Ticket(
    val subject: String,
)

data class UnserializableTicket(
    val subject: String,
)

class FakeDecisionModel(
    override val maxQuestionsPerRequest: Int = 100,
    val answer: (Question<*>) -> Answer = {
        when (it) {
            is Question.Noul -> Answer.Noul(0.9)
            is Question.Choice -> Answer.Choice("billing", mapOf("billing" to 0.7, "technical" to 0.3))
            is Question.Score -> Answer.Score(1.2, listOf(0.1, 0.6, 0.3))
        }
    },
) : DecisionModel {
    val requests = mutableListOf<Pair<DecisionInput, List<Question<*>>>>()

    override suspend fun sendDecisionRequest(
        input: DecisionInput,
        questions: List<Question<*>>,
    ): DecisionResult {
        requests += input to questions
        return DecisionResult(questions.associate { it.name to answer(it) }, Usage(inputTokenCount = 10, outputTokenCount = 0))
    }
}

fun ticketDecider(model: DecisionModel) =
    decider<String, TicketAnswers> {
        model(model)

        val urgent by noul("Is this urgent?", trueDescription = "Customers are blocked")
        val team by choice("Which team?") {
            option("billing", "Payments")
            option("technical")
        }
        val severity by score("How severe?") {
            level("None")
            level("Minor")
            level("Major")
        }

        answers { TicketAnswers(isUrgent = urgent().probability > 0.8, team = team().choice, severity = severity().score) }
    }

class DeciderTest :
    DescribeSpec({

        describe("decider") {

            it("should name the questions after their variables") {
                val model = FakeDecisionModel()

                ticketDecider(model).decide("Checkout is down")

                model.requests.single().second shouldBe
                    listOf(
                        Question.Noul("urgent", "Is this urgent?", trueDescription = "Customers are blocked"),
                        Question.Choice("team", "Which team?", listOf(Option("billing", "Payments"), Option("technical"))),
                        Question.Score("severity", "How severe?", listOf("None", "Minor", "Major")),
                    )
            }

            it("should map the answers to the response") {
                val run = ticketDecider(FakeDecisionModel()).decide("Checkout is down")

                run.outcome shouldBe DecisionOutcome.Finished(TicketAnswers(isUrgent = true, team = "billing", severity = 1.2))
                run.tokenUsage().inputTokens shouldBe 10
            }

            it("should send a string input as text and other input as json") {
                val model = FakeDecisionModel()
                val ticketDecider =
                    decider<Ticket, Boolean> {
                        model(model)
                        val urgent by noul("Is this urgent?")
                        answers { urgent().probability > 0.5 }
                    }

                ticketDecider.decide(Ticket("Checkout is down"))
                ticketDecider(model).decide("Checkout is down")

                model.requests.map { it.first.text } shouldBe listOf("""{"subject":"Checkout is down"}""", "Checkout is down")
            }

            it("should split questions over requests and add up the usage") {
                val model = FakeDecisionModel(maxQuestionsPerRequest = 2)

                val run = ticketDecider(model).decide("Checkout is down")

                model.requests.map { it.second.size } shouldBe listOf(2, 1)
                run.tokenUsage().inputTokens shouldBe 20
                run.outcome.shouldBeInstanceOf<DecisionOutcome.Finished<TicketAnswers>>()
            }

            it("should be fatal when the model refuses a question") {
                val run = ticketDecider(FakeDecisionModel(answer = { Answer.Refused })).decide("Checkout is down")

                run.outcome.shouldBeInstanceOf<DecisionOutcome.Fatal>().message shouldBe "The model refused to answer: urgent, team, severity"
            }

            it("should be fatal when a question is not answered") {
                val model =
                    object : DecisionModel by FakeDecisionModel() {
                        override suspend fun sendDecisionRequest(
                            input: DecisionInput,
                            questions: List<Question<*>>,
                        ) = DecisionResult(mapOf("urgent" to Answer.Noul(0.9)), Usage.EMPTY)
                    }

                ticketDecider(model)
                    .decide("Checkout is down")
                    .outcome
                    .shouldBeInstanceOf<DecisionOutcome.Fatal>()
                    .message shouldBe
                    "No answer for: team, severity"
            }

            it("should be fatal when the model request fails") {
                val model =
                    object : DecisionModel by FakeDecisionModel() {
                        override suspend fun sendDecisionRequest(
                            input: DecisionInput,
                            questions: List<Question<*>>,
                        ): DecisionResult = error("Provider is down")
                    }

                ticketDecider(model).decide("Checkout is down").outcome shouldBe DecisionOutcome.Fatal("Provider is down")
            }

            it("should be fatal when the input can't be serialized") {
                val model = FakeDecisionModel()
                val ticketDecider =
                    decider<UnserializableTicket, Boolean> {
                        model(model)
                        val urgent by noul("Is this urgent?")
                        answers { urgent().probability > 0.5 }
                    }

                ticketDecider.decide(UnserializableTicket("Checkout is down")).outcome.shouldBeInstanceOf<DecisionOutcome.Fatal>()
                model.requests shouldBe emptyList()
            }

            it("should order score probabilities by level and fill in missing levels") {
                mapOf("2" to 0.3, "0" to 0.7).toLevelProbabilities(3) shouldBe listOf(0.7, 0.0, 0.3)
            }

            it("should reject score probabilities for unknown levels") {
                shouldThrow<AigenticException> { mapOf("None" to 1.0).toLevelProbabilities(3) }.message shouldContain "None"
            }

            it("should reject a decider without questions") {
                shouldThrow<AigenticException> {
                    decider<String, Unit> {
                        model(FakeDecisionModel())
                        answers { }
                    }
                }.message shouldContain "no questions"
            }

            it("should reject questions with the same name") {
                shouldThrow<AigenticException> {
                    decider<String, Unit> {
                        model(FakeDecisionModel())
                        repeat(2) {
                            val urgent by noul("Is this urgent?")
                        }
                        answers { }
                    }
                }.message shouldContain "duplicates: urgent"
            }

            it("should require answers") {
                shouldThrow<IllegalStateException> {
                    decider<String, Unit> {
                        model(FakeDecisionModel())
                        val urgent by noul("Is this urgent?")
                    }
                }.message shouldContain "answers {}"
            }
        }
    })
