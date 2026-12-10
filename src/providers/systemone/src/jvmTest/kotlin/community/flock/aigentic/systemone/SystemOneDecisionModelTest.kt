package community.flock.aigentic.systemone

import community.flock.aigentic.core.agent.Attachment
import community.flock.aigentic.core.decision.Answer
import community.flock.aigentic.core.decision.DecisionInput
import community.flock.aigentic.core.decision.DecisionModel
import community.flock.aigentic.core.decision.DecisionOutcome
import community.flock.aigentic.core.decision.Question
import community.flock.aigentic.core.decision.decide
import community.flock.aigentic.core.dsl.decider
import community.flock.aigentic.core.model.Authentication
import community.flock.aigentic.systemone.client.SystemOneClient
import community.flock.aigentic.systemone.model.SystemOneDecisionModel
import community.flock.aigentic.systemone.model.SystemOneModelIdentifier
import community.flock.aigentic.systemone.model.SystemOneProvider
import io.kotest.core.spec.style.DescribeSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

data class Ticket(
    val urgent: Answer.Noul,
    val team: Answer.Choice,
    val severity: Answer.Score,
)

fun ticketDecider(model: DecisionModel) =
    decider<String, Ticket> {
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
        answers { Ticket(urgent(), team(), severity()) }
    }

fun urgentDecider(model: DecisionModel) =
    decider<String, Answer.Noul> {
        model(model)
        val urgent by noul("Is this urgent?")
        answers { urgent() }
    }

class SystemOneDecisionModelTest :
    DescribeSpec({

        val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
        val answers =
            """
            {"model":"m","answers":{
              "urgent":{"type":"noul","noul":0.93},
              "team":{"type":"choice","choice":"technical","probabilities":{"billing":0.1,"technical":0.9},"confidence":0.8},
              "severity":{"type":"score","score":1.9,"legend":{"0":"None","1":"Minor","2":"Major"},"probabilities":{"2":0.9,"0":0.0,"1":0.1},"confidence":0.8}
            },"usage":{"input_tokens":120,"output_tokens":0}}
            """.trimIndent()

        fun HttpRequestData.json(): JsonObject = Json.parseToJsonElement((body as TextContent).text).jsonObject

        fun model(
            provider: SystemOneProvider,
            engine: MockEngine,
            identifier: String = "d1.2",
        ) = SystemOneDecisionModel(SystemOneModelIdentifier(identifier), provider, SystemOneClient(Authentication.APIKey("secret"), engine = engine))

        describe("SystemOneDecisionModel") {

            it("should send the state, questions and bearer token to the provider url") {
                val engine =
                    MockEngine { request ->
                        request.url.toString() shouldBe "https://api.liquid.ai/decisions/v1/systemone"
                        request.headers[HttpHeaders.Authorization] shouldBe "Bearer secret"
                        request.json() shouldBe
                            Json.parseToJsonElement(
                                """
                                {"model":"d1.2","state":"Checkout is down","questions":{
                                  "urgent":{"type":"noul","instructions":"Is this urgent?","criteria":{"true":"Customers are blocked"}},
                                  "team":{"type":"choice","instructions":"Which team?","criteria":{"billing":"Payments","technical":null}},
                                  "severity":{"type":"score","instructions":"How severe?","criteria":["None","Minor","Major"]}
                                }}
                                """.trimIndent(),
                            )
                        respond(answers, headers = jsonHeaders)
                    }

                ticketDecider(model(SystemOneProvider.LiquidAI, engine)).decide("Checkout is down")

                engine.requestHistory.size shouldBe 1
            }

            it("should map the answers and usage") {
                val run = ticketDecider(model(SystemOneProvider.LiquidAI, MockEngine { respond(answers, headers = jsonHeaders) })).decide("state")

                run.outcome shouldBe
                    DecisionOutcome.Finished(
                        Ticket(
                            urgent = Answer.Noul(0.93),
                            team = Answer.Choice("technical", mapOf("billing" to 0.1, "technical" to 0.9)),
                            severity = Answer.Score(1.9, listOf(0.0, 0.1, 0.9)),
                        ),
                    )
                run.tokenUsage().inputTokens shouldBe 120
            }

            it("should send images in the images field for providers that use it") {
                val engine =
                    MockEngine { request ->
                        val body = request.json()
                        body["state"].toString() shouldBe "\"photo\""
                        body["images"].toString() shouldBe """["data:image/png;base64,aGVsbG8="]"""
                        respond(answers, headers = jsonHeaders)
                    }

                urgentDecider(model(SystemOneProvider.LiquidAI, engine)).decide("photo", Attachment.Base64.png("data:image/png;base64,aGVsbG8="))
            }

            it("should send images as state parts for providers that use them") {
                val engine =
                    MockEngine { request ->
                        val body = request.json()
                        body["images"] shouldBe null
                        body["state"].toString() shouldBe """["photo",{"type":"image_url","image_url":{"url":"data:image/png;base64,aGVsbG8="}}]"""
                        respond(answers, headers = jsonHeaders)
                    }

                urgentDecider(model(SystemOneProvider.Perplexity, engine)).decide("photo", Attachment.Base64.png("aGVsbG8="))
            }

            it("should reject attachments the providers can't read") {
                val engine = MockEngine { respond(answers, headers = jsonHeaders) }

                val decider = urgentDecider(model(SystemOneProvider.LiquidAI, engine))

                decider
                    .decide("doc", Attachment.Base64.pdf("aGVsbG8="))
                    .outcome
                    .shouldBeInstanceOf<DecisionOutcome.Fatal>()
                    .message shouldContain "application/pdf"
                decider
                    .decide("img", Attachment.Url.png("https://example.com/a.png"))
                    .outcome
                    .shouldBeInstanceOf<DecisionOutcome.Fatal>()
                    .message shouldContain "base64"
                engine.requestHistory.size shouldBe 0
            }

            it("should unwrap the Cloudflare result envelope and use the model in the url") {
                val engine =
                    MockEngine { request ->
                        request.url.toString() shouldBe "https://api.cloudflare.com/client/v4/accounts/acc-1/ai/run/@cf/cloudflare/clef"
                        respond("""{"result":$answers,"success":true,"errors":[],"messages":[]}""", headers = jsonHeaders)
                    }

                val run = urgentDecider(model(SystemOneProvider.Cloudflare("acc-1"), engine, identifier = "clef")).decide("state")

                run.outcome shouldBe DecisionOutcome.Finished(Answer.Noul(0.93))
            }

            it("should use the question limit of the provider") {
                val engine = MockEngine { respond(answers, headers = jsonHeaders) }

                model(SystemOneProvider.Cloudflare("acc-1"), engine).maxQuestionsPerRequest shouldBe 64
                model(SystemOneProvider.LiquidAI, engine).maxQuestionsPerRequest shouldBe 128
            }

            it("should map a refusal") {
                val engine = MockEngine { respond("""{"answers":{"urgent":{"type":"refusal"}}}""", headers = jsonHeaders) }

                model(SystemOneProvider.OpenRouter, engine)
                    .sendDecisionRequest(DecisionInput("state"), listOf(Question.Noul("urgent", "Is this urgent?")))
                    .answers["urgent"] shouldBe Answer.Refused
            }

            it("should report an envelope without a result") {
                val engine =
                    MockEngine {
                        respond("""{"success":false,"result":null,"errors":[{"message":"Model overloaded"}]}""", headers = jsonHeaders)
                    }

                urgentDecider(model(SystemOneProvider.OpenRouter, engine))
                    .decide("state")
                    .outcome
                    .shouldBeInstanceOf<DecisionOutcome.Fatal>()
                    .message shouldContain "Model overloaded"
            }

            it("should report the provider's error message") {
                val engine =
                    MockEngine {
                        respond("""{"error":{"message":"Unknown model"}}""", status = HttpStatusCode.BadRequest, headers = jsonHeaders)
                    }

                urgentDecider(model(SystemOneProvider.Perplexity, engine))
                    .decide("state")
                    .outcome
                    .shouldBeInstanceOf<DecisionOutcome.Fatal>()
                    .message shouldContain "Unknown model"
            }
        }
    })
