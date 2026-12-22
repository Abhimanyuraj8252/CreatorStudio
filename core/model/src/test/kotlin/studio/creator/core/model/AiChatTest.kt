package studio.creator.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.creator.core.model.ai.AiApiStyle
import studio.creator.core.model.ai.AiChat
import studio.creator.core.model.ai.AiConfigOps
import studio.creator.core.model.ai.AiFeature
import studio.creator.core.model.ai.AiPrompts
import studio.creator.core.model.ai.AiProviderConfig
import studio.creator.core.model.ai.AiProviderPick
import studio.creator.core.model.ai.AiSettings

class AiChatTest {

    private fun provider(
        id: String,
        name: String = id,
        style: AiApiStyle = AiApiStyle.OPENAI,
        baseUrl: String = "https://api.openai.com/v1",
        keys: List<String> = listOf("sk-test-12345678"),
        enabled: Boolean = true,
        selectedModel: String = "gpt-4o-mini",
        featureModels: Map<String, String> = emptyMap(),
    ) = AiProviderConfig(
        id = id,
        name = name,
        baseUrl = baseUrl,
        style = style,
        keys = keys,
        enabled = enabled,
        selectedModel = selectedModel,
        featureModels = featureModels,
    )

    @Test
    fun chatUrlPerStyleStripsModelsPrefix() {
        assertEquals("https://api.openai.com/v1/chat/completions", AiChat.url("https://api.openai.com/v1/", AiApiStyle.OPENAI, "gpt-4o-mini"))
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
            AiChat.url("https://generativelanguage.googleapis.com/v1beta", AiApiStyle.GEMINI, "models/gemini-2.5-flash"),
        )
        assertEquals("https://api.anthropic.com/v1/messages", AiChat.url("https://api.anthropic.com/v1", AiApiStyle.ANTHROPIC, "claude-sonnet-4-5"))
    }

    @Test
    fun openAiBodyHasModelSystemAndUserMessages() {
        val body = Json.parseToJsonElement(AiChat.body(AiApiStyle.OPENAI, "gpt-4o-mini", "sys", "hello", maxTokens = 300)).jsonObject
        assertEquals("gpt-4o-mini", body["model"]!!.jsonPrimitive.content)
        assertEquals("300", body["max_tokens"]!!.jsonPrimitive.content)
        val messages = body["messages"]!!.jsonArray
        assertEquals(2, messages.size)
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("hello", messages[1].jsonObject["content"]!!.jsonPrimitive.content)
    }

    @Test
    fun geminiBodyUsesSystemInstructionAndGenerationConfig() {
        val body = Json.parseToJsonElement(AiChat.body(AiApiStyle.GEMINI, "models/gemini-2.5-flash", "sys", "hello", maxTokens = 500)).jsonObject
        assertFalse(body.containsKey("model"))
        val system = body["system_instruction"]!!.jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertEquals("sys", system)
        val user = body["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertEquals("hello", user)
        assertEquals("500", body["generationConfig"]!!.jsonObject["maxOutputTokens"]!!.jsonPrimitive.content)
    }

    @Test
    fun anthropicBodyHasSystemAndSingleUserMessage() {
        val body = Json.parseToJsonElement(AiChat.body(AiApiStyle.ANTHROPIC, "claude-sonnet-4-5", "sys", "hello")).jsonObject
        assertEquals("claude-sonnet-4-5", body["model"]!!.jsonPrimitive.content)
        assertEquals("sys", body["system"]!!.jsonPrimitive.content)
        val messages = body["messages"]!!.jsonArray
        assertEquals(1, messages.size)
        assertEquals("user", messages[0].jsonObject["role"]!!.jsonPrimitive.content)

        val noSystem = Json.parseToJsonElement(AiChat.body(AiApiStyle.ANTHROPIC, "claude-sonnet-4-5", " ", "hello")).jsonObject
        assertFalse(noSystem.containsKey("system"))
    }

    @Test
    fun parsesOpenAiGeminiAndAnthropicReplies() {
        val openAi = """{"choices":[{"message":{"role":"assistant","content":"Line one\nLine two"}}]}"""
        assertEquals("Line one\nLine two", AiChat.parseText(AiApiStyle.OPENAI, openAi))

        // Newer OpenAI-compatible replies can send content as a list of text parts.
        val parts = """{"choices":[{"message":{"content":[{"type":"text","text":"A"},{"type":"text","text":"B"}]}}]}"""
        assertEquals("AB", AiChat.parseText(AiApiStyle.OPENAI, parts))

        val gemini = """{"candidates":[{"content":{"parts":[{"text":"Hello "},{"text":"world"}]}}]}"""
        assertEquals("Hello world", AiChat.parseText(AiApiStyle.GEMINI, gemini))

        val anthropic = """{"content":[{"type":"text","text":"Hi "},{"type":"text","text":"there"}]}"""
        assertEquals("Hi there", AiChat.parseText(AiApiStyle.ANTHROPIC, anthropic))

        assertEquals("", AiChat.parseText(AiApiStyle.OPENAI, "not json"))
        assertEquals("", AiChat.parseText(AiApiStyle.GEMINI, """{"error":{"message":"bad"}}"""))
        assertEquals("", AiChat.parseText(AiApiStyle.ANTHROPIC, """{"content":[]}"""))
    }

    @Test
    fun replyParsingNeverThrowsOnOddJson() {
        assertEquals("", AiChat.parseText(AiApiStyle.OPENAI, """{"choices":[]}"""))
        assertEquals("", AiChat.parseText(AiApiStyle.OPENAI, """{"choices":[{"message":{"content":null}}]}"""))
        assertEquals("", AiChat.parseText(AiApiStyle.GEMINI, """{"candidates":[{"content":{}}]}"""))
        assertEquals("", AiChat.parseText(AiApiStyle.ANTHROPIC, """{"content":[{"type":"thinking","thinking":"x"}]}"""))
    }

    @Test
    fun pickPrefersExplicitFeatureModelThenFirstEnabledProvider() {
        val first = provider("first", selectedModel = "gpt-4o-mini")
        val second = provider("second", style = AiApiStyle.GEMINI, baseUrl = "https://generativelanguage.googleapis.com/v1beta", selectedModel = "gemini-2.5-pro")
        val settings = AiSettings(listOf(first, second))

        val normal = AiProviderPick.pick(settings, AiFeature.SCRIPT)
        assertEquals("first", normal?.provider?.id)
        assertEquals("gpt-4o-mini", normal?.model)
        assertEquals(false, normal?.explicit)

        val explicitPhotos = AiConfigOps.assignModel(settings, "second", AiFeature.SCRIPT, "gemini-2.5-flash")
        val explicit = AiProviderPick.pick(explicitPhotos, AiFeature.SCRIPT)
        assertEquals("second", explicit?.provider?.id)
        assertEquals("gemini-2.5-flash", explicit?.model)
        assertEquals(true, explicit?.explicit)
    }

    @Test
    fun pickSkipsDisabledInvalidAndModellessProviders() {
        val disabled = provider("off", enabled = false)
        val badUrl = provider("bad", baseUrl = "http://example.com/v1")
        val noKey = provider("nokey", keys = emptyList())
        val noModel = provider("nomodel", selectedModel = " ")
        val good = provider("good", style = AiApiStyle.GEMINI, baseUrl = "https://generativelanguage.googleapis.com/v1beta", selectedModel = "gemini-2.5-flash")
        val settings = AiSettings(listOf(disabled, badUrl, noKey, noModel, good))
        val pick = AiProviderPick.pick(settings, AiFeature.SCRIPT)
        assertEquals("good", pick?.provider?.id)
        assertNull(AiProviderPick.pick(AiSettings(listOf(disabled, badUrl, noKey, noModel)), AiFeature.SCRIPT))
        assertNull(AiProviderPick.pick(AiSettings(), AiFeature.DEFAULT))

        // Local provider with no key is valid and can be picked.
        val local = provider("local", baseUrl = "http://127.0.0.1:11434/v1", keys = emptyList(), selectedModel = "llama3")
        assertEquals("local", AiProviderPick.pick(AiSettings(listOf(local)), AiFeature.SCRIPT)?.provider?.id)
    }

    @Test
    fun scriptPromptIncludesTopicDurationAndWordHint() {
        val prompt = AiPrompts.script("  Healthy breakfast  ", 30)
        assertTrue(prompt.system.contains("video script"))
        assertTrue(prompt.user.contains("Topic: Healthy breakfast"))
        assertTrue(prompt.user.contains("30 seconds"))
        assertTrue(prompt.user.contains("60 spoken words"))
        // Duration is clamped to a safe range.
        assertTrue(AiPrompts.script("x", 1).user.contains("5 seconds"))
        assertTrue(AiPrompts.script("x", 99_999).user.contains("600 seconds"))
    }
}
