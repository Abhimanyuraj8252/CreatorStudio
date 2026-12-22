package studio.creator.core.model.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** How a provider answers HTTP requests. All three styles expose a model list. */
@Serializable
enum class AiApiStyle { OPENAI, GEMINI, ANTHROPIC }

/** Places in the app that can use a model. More tools will join this list. */
enum class AiFeature(val label: String) {
    DEFAULT("Default"),
    SCRIPT("Script"),
    CAPTIONS("Captions"),
    AUTO_EDIT("Auto edit"),
}

data class AiProviderPreset(
    val id: String,
    val name: String,
    val category: String,
    val baseUrl: String,
    val style: AiApiStyle,
    val note: String,
)

/**
 * Known provider presets. The user can edit every field, so a wrong or old URL
 * never locks anyone out. The custom preset starts with an empty URL.
 */
object AiProviderCatalog {
    val presets: List<AiProviderPreset> = listOf(
        AiProviderPreset("gemini", "Google Gemini", "Google", "https://generativelanguage.googleapis.com/v1beta", AiApiStyle.GEMINI, "Gemini models. Free tier available."),
        AiProviderPreset("openai", "OpenAI", "OpenAI", "https://api.openai.com/v1", AiApiStyle.OPENAI, "GPT models. Paid API key."),
        AiProviderPreset("anthropic", "Anthropic Claude", "Anthropic", "https://api.anthropic.com/v1", AiApiStyle.ANTHROPIC, "Claude models. Paid API key."),
        AiProviderPreset("groq", "Groq", "Fast", "https://api.groq.com/openai/v1", AiApiStyle.OPENAI, "Fast open models. Free tier available."),
        AiProviderPreset("cerebras", "Cerebras", "Fast", "https://api.cerebras.ai/v1", AiApiStyle.OPENAI, "Very fast inference."),
        AiProviderPreset("openrouter", "OpenRouter", "Aggregator", "https://openrouter.ai/api/v1", AiApiStyle.OPENAI, "One key for many models."),
        AiProviderPreset("together", "Together AI", "Open", "https://api.together.xyz/v1", AiApiStyle.OPENAI, "Open models."),
        AiProviderPreset("fireworks", "Fireworks AI", "Open", "https://api.fireworks.ai/inference/v1", AiApiStyle.OPENAI, "Open models."),
        AiProviderPreset("mistral", "Mistral AI", "Open", "https://api.mistral.ai/v1", AiApiStyle.OPENAI, "Mistral models."),
        AiProviderPreset("deepseek", "DeepSeek", "Open", "https://api.deepseek.com/v1", AiApiStyle.OPENAI, "DeepSeek models."),
        AiProviderPreset("xai", "xAI Grok", "Other", "https://api.x.ai/v1", AiApiStyle.OPENAI, "Grok models."),
        AiProviderPreset("perplexity", "Perplexity", "Other", "https://api.perplexity.ai", AiApiStyle.OPENAI, "Sonar models."),
        AiProviderPreset("ollama", "Ollama (this device / LAN)", "Local", "http://127.0.0.1:11434/v1", AiApiStyle.OPENAI, "Local server. No key needed."),
        AiProviderPreset("lmstudio", "LM Studio (this device / LAN)", "Local", "http://127.0.0.1:1234/v1", AiApiStyle.OPENAI, "Local server. No key needed."),
        AiProviderPreset("custom", "Custom OpenAI-compatible", "Custom", "", AiApiStyle.OPENAI, "Any server that speaks the OpenAI API."),
    )

    val categories: List<String> = presets.map { it.category }.distinct()

    fun preset(id: String): AiProviderPreset = presets.firstOrNull { it.id == id } ?: presets.last()

    fun presetsIn(category: String): List<AiProviderPreset> = presets.filter { it.category == category }
}

/** URL, header and response parsing rules for each API style. No network code lives here. */
object AiProtocol {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun modelsUrl(baseUrl: String, style: AiApiStyle): String {
        val base = baseUrl.trim().trimEnd('/')
        return "$base/models"
    }

    /** Auth headers for one key. An empty key is allowed for local servers and adds no auth header. */
    fun headers(style: AiApiStyle, apiKey: String): Map<String, String> {
        val key = apiKey.trim()
        val common = mapOf("Accept" to "application/json")
        if (key.isEmpty()) return common
        return when (style) {
            AiApiStyle.OPENAI -> common + mapOf("Authorization" to "Bearer $key")
            AiApiStyle.GEMINI -> common + mapOf("x-goog-api-key" to key)
            AiApiStyle.ANTHROPIC -> common + mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")
        }
    }

    /** Parses a model list response into plain model names. Unknown or broken bodies give an empty list. */
    fun parseModelIds(style: AiApiStyle, body: String): List<String> {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return emptyList()
        val ids: List<String?> = when (style) {
            AiApiStyle.GEMINI -> (root["models"] as? JsonArray)?.map { item ->
                val model = item as? JsonObject ?: return@map null
                val methods = (model["supportedGenerationMethods"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                if (methods != null && "generateContent" !in methods) return@map null
                (model["name"] as? JsonPrimitive)?.contentOrNull?.removePrefix("models/")
            } ?: emptyList()
            AiApiStyle.OPENAI, AiApiStyle.ANTHROPIC -> (root["data"] as? JsonArray)?.map { item ->
                ((item as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull
            } ?: emptyList()
        }
        return ids.mapNotNull { it?.trim() }.filter { it.isNotEmpty() }.distinct()
    }
}

/** Rules for moving from one API key to the next key of the same provider. */
object AiFailover {
    fun shouldTryNextKey(httpStatus: Int): Boolean =
        httpStatus == 401 || httpStatus == 403 || httpStatus == 408 || httpStatus == 429 || httpStatus in 500..599

    fun orderedKeys(keys: List<String>): List<String> =
        keys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

@Serializable
data class AiProviderConfig(
    val id: String,
    val presetId: String = "custom",
    val name: String,
    val baseUrl: String = "",
    val style: AiApiStyle = AiApiStyle.OPENAI,
    /** API keys in try order. Kept on the device only. */
    val keys: List<String> = emptyList(),
    val enabled: Boolean = true,
    /** Model used when a feature has no model of its own. */
    val selectedModel: String = "",
    /** Feature name to model name, for example CAPTIONS -> "gemini-2.5-flash". */
    val featureModels: Map<String, String> = emptyMap(),
    /** Last model list loaded from the provider. */
    val knownModels: List<String> = emptyList(),
    val modelsFetchedAtEpochMs: Long = 0L,
) {
    fun modelFor(feature: AiFeature): String =
        if (feature == AiFeature.DEFAULT) selectedModel
        else featureModels[feature.name]?.takeIf { it.isNotBlank() } ?: selectedModel

    /** Last four characters of the first key, for display only. */
    val keyHint: String
        get() = keys.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { key ->
            if (key.length <= 8) "••••" else "…" + key.takeLast(4)
        } ?: "no key"
}

@Serializable
data class AiSettings(val providers: List<AiProviderConfig> = emptyList())

object AiSettingsCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    fun encode(settings: AiSettings): String = json.encodeToString(settings)

    fun decode(text: String): AiSettings =
        runCatching { json.decodeFromString<AiSettings>(text) }.getOrDefault(AiSettings())
}

/** Pure edits on the saved provider list. Every function returns a new list. */
object AiConfigOps {

    fun upsert(settings: AiSettings, provider: AiProviderConfig): AiSettings {
        val others = settings.providers.filter { it.id != provider.id }
        val replaced = settings.providers.map { if (it.id == provider.id) provider else it }
        return settings.copy(providers = if (settings.providers.any { it.id == provider.id }) replaced else others + provider)
    }

    fun remove(settings: AiSettings, id: String): AiSettings =
        settings.copy(providers = settings.providers.filter { it.id != id })

    fun setEnabled(settings: AiSettings, id: String, enabled: Boolean): AiSettings =
        settings.copy(providers = settings.providers.map { if (it.id == id) it.copy(enabled = enabled) else it })

    fun assignModel(settings: AiSettings, providerId: String, feature: AiFeature, model: String): AiSettings =
        settings.copy(providers = settings.providers.map { provider ->
            if (provider.id != providerId) provider
            else if (feature == AiFeature.DEFAULT) provider.copy(selectedModel = model)
            else provider.copy(featureModels = provider.featureModels + (feature.name to model))
        })

    /** Stores a freshly loaded model list. A blank default model is filled with the first model. */
    fun updateModels(settings: AiSettings, providerId: String, models: List<String>, nowMs: Long): AiSettings =
        settings.copy(providers = settings.providers.map { provider ->
            if (provider.id != providerId) provider
            else provider.copy(
                knownModels = models.distinct(),
                modelsFetchedAtEpochMs = nowMs,
                selectedModel = provider.selectedModel.ifBlank { models.firstOrNull().orEmpty() },
            )
        })

    /** Stable, file-safe id from the provider name. A numeric suffix avoids collisions. */
    fun createId(settings: AiSettings, name: String): String {
        val base = name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "provider" }.take(24)
        val taken = settings.providers.map { it.id }.toSet()
        if (base !in taken) return base
        var index = 2
        while ("$base-$index" in taken) index++
        return "$base-$index"
    }

    fun isLocalUrl(baseUrl: String): Boolean {
        val host = runCatching { java.net.URI(baseUrl.trim()).host }.getOrNull()?.lowercase() ?: return false
        return host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2" || host.startsWith("192.168.") || host.startsWith("10.")
    }

    /** Returns a user-facing error, or null when the provider can be saved. */
    fun validate(provider: AiProviderConfig): String? {
        if (provider.name.isBlank()) return "Give the provider a name."
        val url = provider.baseUrl.trim()
        if (!url.startsWith("https://") && !url.startsWith("http://")) return "Base URL must start with https:// or http://."
        val host = runCatching { java.net.URI(url).host }.getOrNull()
        if (host.isNullOrBlank()) return "Base URL is not valid."
        if (url.startsWith("http://") && !isLocalUrl(url)) return "Use https:// for remote servers. http:// is only for local addresses."
        if (AiFailover.orderedKeys(provider.keys).isEmpty() && !isLocalUrl(url)) return "Add at least one API key."
        return null
    }
}
