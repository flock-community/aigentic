package community.flock.aigentic.gemini.client.config

import community.flock.aigentic.core.model.Authentication

data class GeminiApiConfig(
    val apiKey: Authentication.APIKey,
    val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta/models",
    val decisionsUrl: String = "https://generativelanguage.googleapis.com/v1beta/decisions",
    val numberOfRetriesOnServerErrors: Int = 1,
    val numberOfRetriesOnNetworkErrors: Int = 2,
    val requestTimeoutMillis: Long = 60_000 * 5,
    val socketTimeoutMillis: Long = requestTimeoutMillis,
)
