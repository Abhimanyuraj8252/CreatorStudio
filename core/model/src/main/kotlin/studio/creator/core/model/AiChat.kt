package studio.creator.core.model.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** URL, request body and reply parsing for one chat request. No network code lives here. */
object AiChat {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun url(baseUrl: String, style: AiApiStyle, model: String): String {
        val base = baseUrl.trim().trimEnd('/')
        val name = model.trim().removePrefix("models/")
        return when (style) {
            AiApiStyle.OPENAI -> "$base/chat/completions"
            AiApiStyle.GEMINI -> "$base/models/$name:generateContent"
            AiApiStyle.ANTHROPIC -> "$base/messages"
        }
    }

    /** Builds the JSON request body for the provider's chat endpoint. */
    fun body(
        style: AiApiStyle,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 1200,
        temperature: Double = 0.7,
    ): String {
        val cleanModel = model.trim().removePrefix("models/")
        val body: JsonObject = when (style) {
            AiApiStyle.OPENAI -> buildJsonObject {
                put("model", cleanModel)
                put("max_tokens", maxTokens)
                put("temperature", temperature)
                putJsonArray("messages") {
                    add(buildJsonObject { put("role", "system"); put("content", systemPrompt) })
                    add(buildJsonObject { put("role", "user"); put("content", userPrompt) })
                }
            }
            AiApiStyle.GEMINI -> buildJsonObject {
                if (systemPrompt.isNotBlank()) {
                    putJsonObject("system_instruction") {
                        putJsonArray("parts") { add(buildJsonObject { put("text", systemPrompt) }) }
                    }
                }
                putJsonArray("contents") {
                    add(
                        buildJsonObject {
                            put("role", "user")
                            putJsonArray("parts") { add(buildJsonObject { put("text", userPrompt) }) }
                        }
                    )
                }
                putJsonObject("generationConfig") {
                    put("maxOutputTokens", maxTokens)
                    put("temperature", temperature)
                }
            }
            AiApiStyle.ANTHROPIC -> buildJsonObject {
                put("model", cleanModel)
                put("max_tokens", maxTokens)
                put("temperature", temperature)
                if (systemPrompt.isNotBlank()) put("system", systemPrompt)
                putJsonArray("messages") {
                    add(buildJsonObject { put("role", "user"); put("content", userPrompt) })
                }
            }
        }
        return body.toString()
    }

    /** Pulls the plain reply text out of a chat response. Unknown or broken bodies give an empty string. */
    fun parseText(style: AiApiStyle, body: String): String {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return ""
        val text = when (style) {
            AiApiStyle.OPENAI -> {
                val message = ((root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("message") as? JsonObject
                textOf(message?.get("content"))
            }
            AiApiStyle.GEMINI -> {
                val parts = (((root["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject)
                    ?.get("content") as? JsonObject)?.get("parts") as? JsonArray
                parts?.mapNotNull { part -> (part as? JsonObject)?.get("text")?.let { textOf(it) } }
                    ?.filter { it.isNotEmpty() }
                    ?.joinToString("")
                    .orEmpty()
            }
            AiApiStyle.ANTHROPIC -> {
                val content = root["content"] as? JsonArray
                content?.mapNotNull { item ->
                    val obj = item as? JsonObject ?: return@mapNotNull null
                    val type = (obj["type"] as? JsonPrimitive)?.contentOrNull
                    if (type != null && type != "text") return@mapNotNull null
                    textOf(obj["text"])
                }?.filter { it.isNotEmpty() }?.joinToString("").orEmpty()
            }
        }
        return text.trim()
    }

    /** A reply content value is either one string or a list of text parts. */
    private fun textOf(value: Any?): String = when (value) {
        is JsonPrimitive -> value.contentOrNull.orEmpty()
        is JsonArray -> value.mapNotNull { part ->
            val obj = part as? JsonObject ?: return@mapNotNull null
            textOf(obj["text"])
        }.joinToString("")
        else -> ""
    }
}

/** The provider and model that an AI tool will call. */
data class AiPick(val provider: AiProviderConfig, val model: String, val explicit: Boolean)

object AiProviderPick {
    /**
     * Chooses the provider for one feature. A provider with a model assigned to this feature wins;
     * otherwise the first enabled provider with any usable model is used.
     */
    fun pick(settings: AiSettings, feature: AiFeature): AiPick? {
        val usable = settings.providers.filter { provider ->
            provider.enabled && provider.modelFor(feature).isNotBlank() && AiConfigOps.validate(provider) == null
        }
        val explicit = usable.firstOrNull { provider ->
            feature != AiFeature.DEFAULT && provider.featureModels[feature.name]?.isNotBlank() == true
        }
        val chosen = explicit ?: usable.firstOrNull() ?: return null
        return AiPick(chosen, chosen.modelFor(feature), explicit != null)
    }
}

data class AiPrompt(val system: String, val user: String)

/** Prompt text for the built-in AI tools. Pure string builders. */
object AiPrompts {

    const val SCRIPT_SYSTEM =
        "You are a short-form video script writer. Write clear, natural spoken lines. " +
            "Use short sentences that are easy to say out loud. Do not add a title block, markdown tables or code. " +
            "Number each line. After each line, add a short visual direction in square brackets."

    fun script(topic: String, durationSeconds: Int): AiPrompt {
        val seconds = durationSeconds.coerceIn(5, 600)
        val words = seconds * 2
        val user = buildString {
            append("Topic: ").append(topic.trim()).append('\n')
            append("Target length: about ").append(seconds).append(" seconds (about ").append(words).append(" spoken words).\n")
            append("Write a script with a strong first line, a simple middle and a clear ending.\n")
            append("Write in the same language as the topic. Keep each line short enough to read on screen.")
        }
        return AiPrompt(SCRIPT_SYSTEM, user)
    }
}
