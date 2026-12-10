package community.flock.aigentic.systemone.client

import community.flock.aigentic.core.exception.aigenticException
import community.flock.aigentic.core.model.Authentication
import community.flock.aigentic.core.model.LogLevel
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.logging.SIMPLE
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import io.ktor.client.plugins.logging.LogLevel as KtorLogLevel

internal val systemOneJson =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

class SystemOneClient(
    private val apiKey: Authentication.APIKey,
    private val logLevel: LogLevel = LogLevel.NONE,
    private val requestTimeoutMillis: Long = 60_000,
    engine: HttpClientEngine? = null,
) {
    private val configuration: HttpClientConfig<*>.() -> Unit = {
        install(ContentNegotiation) {
            json(systemOneJson)
        }
        install(Logging) {
            logger = Logger.SIMPLE
            level =
                when (logLevel) {
                    LogLevel.NONE -> KtorLogLevel.NONE
                    LogLevel.DEBUG -> KtorLogLevel.ALL
                }
            sanitizeHeader { it == "Authorization" }
        }
        install(HttpRequestRetry) {
            retryOnServerErrors(maxRetries = 1)
            retryOnException(maxRetries = 2, retryOnTimeout = true)
            exponentialDelay()
        }
        install(HttpTimeout) {
            requestTimeoutMillis = this@SystemOneClient.requestTimeoutMillis
        }
    }

    private val ktor = if (engine != null) HttpClient(engine, configuration) else HttpClient(configuration)

    suspend fun decide(
        url: String,
        request: SystemOneRequest,
    ): SystemOneResponse =
        try {
            val response =
                ktor.post(url) {
                    bearerAuth(apiKey.key)
                    contentType(ContentType.Application.Json)
                    setBody(request)
                }
            val body = response.bodyAsText()
            if (!response.status.isSuccess()) {
                aigenticException("Received error response from decision provider, http status: ${response.status}, ${errorDetails(body)}")
            }
            systemOneJson.decodeFromJsonElement(SystemOneResponse.serializer(), unwrapEnvelope(body))
        } catch (e: IOException) {
            aigenticException("Decision request failed: ${e.message ?: e::class.simpleName}", e)
        } catch (e: SerializationException) {
            aigenticException("Could not parse the decision response: ${e.message}", e)
        }

    private fun unwrapEnvelope(body: String): JsonObject {
        val json = systemOneJson.parseToJsonElement(body) as? JsonObject ?: unexpectedResponse(body)
        return when (val result = json["result"]) {
            null -> json
            is JsonObject -> result
            else -> unexpectedResponse(body)
        }
    }

    private fun unexpectedResponse(body: String): Nothing =
        aigenticException("Could not parse the decision response, body: ${body.take(MAX_ERROR_BODY_LENGTH)}")

    private fun errorDetails(body: String): String =
        runCatching {
            systemOneJson
                .parseToJsonElement(body)
                .jsonObject["error"]
                ?.jsonObject
                ?.get("message")
                ?.jsonPrimitive
                ?.content
        }.getOrNull()
            ?.let { "message: $it" }
            ?: "body: ${body.take(MAX_ERROR_BODY_LENGTH)}"

    private companion object {
        const val MAX_ERROR_BODY_LENGTH = 500
    }
}
