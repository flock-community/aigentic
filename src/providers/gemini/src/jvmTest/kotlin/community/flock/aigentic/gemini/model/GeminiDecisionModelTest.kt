package community.flock.aigentic.gemini.model

import community.flock.aigentic.core.agent.Attachment
import community.flock.aigentic.core.decision.Answer
import community.flock.aigentic.core.decision.DecisionInput
import community.flock.aigentic.core.decision.DecisionModel
import community.flock.aigentic.core.decision.DecisionOutcome
import community.flock.aigentic.core.decision.Option
import community.flock.aigentic.core.decision.Question
import community.flock.aigentic.core.decision.decide
import community.flock.aigentic.core.dsl.decider
import community.flock.aigentic.core.model.Authentication
import community.flock.aigentic.gemini.client.GeminiClient
import community.flock.aigentic.gemini.client.config.GeminiApiConfig
import community.flock.aigentic.gemini.client.ratelimit.RateLimiter
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.serialization.json.Json

data class Ticket(
    val urgent: Answer.Noul,
    val team: Answer.Choice,
    val severity: Answer.Score,
)

fun ticketDecider(model: DecisionModel) =
    decider<String, Ticket> {
        model(model)
        val urgent by noul("Is this urgent?", falseDescription = "It can wait")
        val team by choice("Which team?") {
            option("billing", "Payments")
            option("technical")
        }
        val severity by score("How severe?") {
            level("None")
            level("Minor")
            level("Major")
        }
        answers { Ticket(urgent(), team(), severity()) }
    }

class GeminiDecisionModelTest :
    DescribeSpec({

        val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
        val noRateLimit =
            object : RateLimiter {
                override suspend fun consume() {}
            }
        val answers =
            """
            {"answers":{
              "urgent":{"type":"noul","noul":0.91,"confidence":0.91},
              "team":{"type":"choice","choice":"billing","probabilities":{"billing":0.8,"technical":0.2},"confidence":0.8},
              "severity":{"type":"score","score":0.3,"legend":{"0":"None","1":"Minor","2":"Major"},"probabilities":{"0":0.7,"1":0.3,"2":0.0},"confidence":0.7}
            },"usage":{"total_input_tokens":80,"total_output_tokens":0,"total_tokens":80}}
            """.trimIndent()

        fun model(engine: MockEngine) =
            GeminiDecisionModel(
                GeminiDecisionModelIdentifier.GeminiDecision1,
                GeminiClient(GeminiApiConfig(Authentication.APIKey("secret")), noRateLimit, engine = engine),
            )

        describe("GeminiDecisionModel") {

            it("should send the input and questions to the decisions endpoint") {
                val engine =
                    MockEngine { request ->
                        request.url.toString() shouldBe "https://generativelanguage.googleapis.com/v1beta/decisions"
                        request.headers["x-goog-api-key"] shouldBe "secret"
                        Json.parseToJsonElement((request.body as TextContent).text) shouldBe
                            Json.parseToJsonElement(
                                """
                                {"model":"gemini-decision-1",
                                 "input":[
                                   {"type":"text","text":"Invoice attached"},
                                   {"type":"document","data":"aGVsbG8=","mime_type":"application/pdf"},
                                   {"type":"image","uri":"https://example.com/a.png","mime_type":"image/png"}
                                 ],
                                 "questions":{
                                   "urgent":{"type":"noul","instructions":"Is this urgent?","criteria":{"false_description":"It can wait"}},
                                   "team":{"type":"choice","instructions":"Which team?","criteria":{"billing":"Payments","technical":""}},
                                   "severity":{"type":"score","instructions":"How severe?","criteria":["None","Minor","Major"]}
                                 }}
                                """.trimIndent(),
                            )
                        respond(answers, headers = jsonHeaders)
                    }

                ticketDecider(model(engine)).decide(
                    "Invoice attached",
                    Attachment.Base64.pdf("aGVsbG8="),
                    Attachment.Url.png("https://example.com/a.png"),
                )

                engine.requestHistory.size shouldBe 1
            }

            it("should map the answers and usage") {
                val run = ticketDecider(model(MockEngine { respond(answers, headers = jsonHeaders) })).decide("state")

                run.outcome shouldBe
                    DecisionOutcome.Finished(
                        Ticket(
                            urgent = Answer.Noul(0.91),
                            team = Answer.Choice("billing", mapOf("billing" to 0.8, "technical" to 0.2)),
                            severity = Answer.Score(0.3, listOf(0.7, 0.3, 0.0)),
                        ),
                    )
                run.tokenUsage().inputTokens shouldBe 80
            }

            it("should map a refusal and keep the other answers") {
                val engine =
                    MockEngine {
                        respond(
                            """{"answers":{"urgent":{"type":"refusal"},"team":{"type":"choice","choice":"billing","probabilities":{"billing":1.0}}}}""",
                            headers = jsonHeaders,
                        )
                    }

                model(engine)
                    .sendDecisionRequest(
                        DecisionInput("state"),
                        listOf(Question.Noul("urgent", "Is this urgent?"), Question.Choice("team", "Which team?", listOf(Option("billing")))),
                    ).answers shouldBe mapOf("urgent" to Answer.Refused, "team" to Answer.Choice("billing", mapOf("billing" to 1.0)))
            }

            it("should give missing score levels a probability of zero") {
                val engine =
                    MockEngine {
                        respond("""{"answers":{"severity":{"type":"score","score":0.6,"probabilities":{"0":0.7,"2":0.3}}}}""", headers = jsonHeaders)
                    }

                model(engine)
                    .sendDecisionRequest(DecisionInput("state"), listOf(Question.Score("severity", "How severe?", listOf("None", "Minor", "Major"))))
                    .answers["severity"] shouldBe Answer.Score(0.6, listOf(0.7, 0.0, 0.3))
            }

            it("should be fatal when Gemini blocks the request") {
                val engine =
                    MockEngine {
                        respond("""{"answers":{},"prompt_feedback":{"block_reason":"safety","block_reason_message":"Unsafe input"}}""", headers = jsonHeaders)
                    }

                ticketDecider(model(engine))
                    .decide("state")
                    .outcome
                    .shouldBeInstanceOf<DecisionOutcome.Fatal>()
                    .message shouldContain "safety, Unsafe input"
            }
        }
    })
