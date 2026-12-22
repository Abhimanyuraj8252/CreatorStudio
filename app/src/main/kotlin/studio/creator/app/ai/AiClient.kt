package studio.creator.app.ai

import studio.creator.core.model.ai.AiFailover
import studio.creator.core.model.ai.AiProtocol
import studio.creator.core.model.ai.AiProviderConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed interface AiFetchResult {
    data class Success(val models: List<String>, val usedKeyIndex: Int, val attempts: List<String>) : AiFetchResult
    data class Failure(val message: String, val attempts: List<String>) : AiFetchResult
}

/** Minimal HTTP client for provider model lists. Blocking calls; run on an IO dispatcher. */
object AiClient {

    private const val MAX_BODY_CHARS = 2_000_000

    fun fetchModels(
        provider: AiProviderConfig,
        connectTimeoutMs: Int = 15_000,
        readTimeoutMs: Int = 30_000,
    ): AiFetchResult {
        val url = AiProtocol.modelsUrl(provider.baseUrl, provider.style)
        val keys = AiFailover.orderedKeys(provider.keys).ifEmpty { listOf("") }
        val attempts = mutableListOf<String>()
        var lastMessage = "Request failed."

        for ((index, key) in keys.withIndex()) {
            val label = if (key.isEmpty()) "No key" else "Key ${index + 1}"
            val response = try {
                request(url, AiProtocol.headers(provider.style, key), connectTimeoutMs, readTimeoutMs)
            } catch (e: IOException) {
                attempts += "$label: network error (${e.message ?: e.javaClass.simpleName})"
                lastMessage = "Network error. Check the internet connection and the base URL."
                // A network failure affects the whole endpoint, so other keys will not help.
                break
            }
            if (response.status in 200..299) {
                val models = AiProtocol.parseModelIds(provider.style, response.body)
                if (models.isNotEmpty()) {
                    attempts += "$label: OK (${models.size} models)"
                    return AiFetchResult.Success(models, index, attempts)
                }
                val detail = errorDetail(response.body)
                attempts += "$label: HTTP ${response.status} but no models in the reply"
                lastMessage = "The provider replied but no models were found." + if (detail.isNotEmpty()) " $detail" else ""
                break
            }
            val detail = errorDetail(response.body)
            attempts += "$label: HTTP ${response.status}" + if (detail.isNotEmpty()) " — $detail" else ""
            lastMessage = "HTTP ${response.status}" + if (detail.isNotEmpty()) ": $detail" else "."
            if (!AiFailover.shouldTryNextKey(response.status)) break
        }
        return AiFetchResult.Failure(lastMessage, attempts)
    }

    private data class HttpResponse(val status: Int, val body: String)

    private fun request(url: String, headers: Map<String, String>, connectTimeoutMs: Int, readTimeoutMs: Int): HttpResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            headers.forEach { (name, value) -> setRequestProperty(name, value) }
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                val builder = StringBuilder()
                val buffer = CharArray(8192)
                while (true) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    builder.append(buffer, 0, read)
                    if (builder.length >= MAX_BODY_CHARS) break
                }
                builder.toString()
            }.orEmpty()
            return HttpResponse(status, body)
        } finally {
            connection.disconnect()
        }
    }

    /** Pulls a short readable reason out of a provider error body, when one is present. */
    private fun errorDetail(body: String): String {
        if (body.isBlank()) return ""
        val compact = body.replace(Regex("\\s+"), " ").trim()
        return compact.take(160)
    }
}
