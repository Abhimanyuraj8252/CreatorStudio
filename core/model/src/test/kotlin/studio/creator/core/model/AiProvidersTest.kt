package studio.creator.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.creator.core.model.ai.AiApiStyle
import studio.creator.core.model.ai.AiConfigOps
import studio.creator.core.model.ai.AiFailover
import studio.creator.core.model.ai.AiFeature
import studio.creator.core.model.ai.AiProtocol
import studio.creator.core.model.ai.AiProviderCatalog
import studio.creator.core.model.ai.AiProviderConfig
import studio.creator.core.model.ai.AiSettings
import studio.creator.core.model.ai.AiSettingsCodec

class AiProvidersTest {

    private fun provider(id: String = "p1", keys: List<String> = listOf("sk-test-12345678")) = AiProviderConfig(
        id = id,
        presetId = "openai",
        name = "My OpenAI",
        baseUrl = "https://api.openai.com/v1",
        style = AiApiStyle.OPENAI,
        keys = keys,
    )

    @Test
    fun modelsUrlAndHeadersForEachStyle() {
        assertEquals("https://api.openai.com/v1/models", AiProtocol.modelsUrl("https://api.openai.com/v1/", AiApiStyle.OPENAI))
        assertEquals("Bearer sk-1", AiProtocol.headers(AiApiStyle.OPENAI, " sk-1 ")["Authorization"])
        assertEquals("sk-2", AiProtocol.headers(AiApiStyle.GEMINI, "sk-2")["x-goog-api-key"])
        val anthropic = AiProtocol.headers(AiApiStyle.ANTHROPIC, "sk-3")
        assertEquals("sk-3", anthropic["x-api-key"])
        assertEquals("2023-06-01", anthropic["anthropic-version"])
        assertFalse(AiProtocol.headers(AiApiStyle.OPENAI, "").containsKey("Authorization"))
    }

    @Test
    fun parsesOpenAiGeminiAndAnthropicModelLists() {
        val openAi = """{"object":"list","data":[{"id":"gpt-4o-mini"},{"id":"gpt-4.1"},{"id":"gpt-4o-mini"}]}"""
        assertEquals(listOf("gpt-4o-mini", "gpt-4.1"), AiProtocol.parseModelIds(AiApiStyle.OPENAI, openAi))

        val gemini = """{"models":[
            {"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent","countTokens"]},
            {"name":"models/text-embedding-004","supportedGenerationMethods":["embedContent"]},
            {"name":"models/gemini-2.5-pro"}
        ]}"""
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-pro"), AiProtocol.parseModelIds(AiApiStyle.GEMINI, gemini))

        val anthropic = """{"data":[{"id":"claude-sonnet-4-5","type":"model"}],"has_more":false}"""
        assertEquals(listOf("claude-sonnet-4-5"), AiProtocol.parseModelIds(AiApiStyle.ANTHROPIC, anthropic))

        assertTrue(AiProtocol.parseModelIds(AiApiStyle.OPENAI, "not json").isEmpty())
        assertTrue(AiProtocol.parseModelIds(AiApiStyle.OPENAI, """{"error":"bad key"}""").isEmpty())
    }

    @Test
    fun failoverRuleCoversAuthLimitServerAndKeepsKeyOrder() {
        assertTrue(AiFailover.shouldTryNextKey(401))
        assertTrue(AiFailover.shouldTryNextKey(403))
        assertTrue(AiFailover.shouldTryNextKey(429))
        assertTrue(AiFailover.shouldTryNextKey(503))
        assertFalse(AiFailover.shouldTryNextKey(400))
        assertFalse(AiFailover.shouldTryNextKey(200))
        assertEquals(listOf("a", "b"), AiFailover.orderedKeys(listOf(" a ", "", "b", "a")))
    }

    @Test
    fun catalogHasCategoriesAndEditableCustomPreset() {
        assertTrue(AiProviderCatalog.presets.size >= 12)
        assertTrue("Google" in AiProviderCatalog.categories)
        assertTrue("Local" in AiProviderCatalog.categories)
        val custom = AiProviderCatalog.preset("custom")
        assertEquals("", custom.baseUrl)
        assertEquals(AiApiStyle.OPENAI, custom.style)
        assertEquals(custom, AiProviderCatalog.preset("does-not-exist"))
    }

    @Test
    fun validateChecksNameUrlHttpsAndKeys() {
        assertNull(AiConfigOps.validate(provider()))
        assertNotNull(AiConfigOps.validate(provider().copy(name = " ")))
        assertNotNull(AiConfigOps.validate(provider().copy(baseUrl = "api.openai.com")))
        assertNotNull(AiConfigOps.validate(provider().copy(baseUrl = "http://example.com/v1")))
        assertNotNull(AiConfigOps.validate(provider().copy(keys = emptyList())))
        assertNull(AiConfigOps.validate(provider().copy(baseUrl = "http://127.0.0.1:11434/v1", keys = emptyList())))
        assertNull(AiConfigOps.validate(provider().copy(baseUrl = "http://192.168.1.20:1234/v1", keys = emptyList())))
    }

    @Test
    fun featureModelFallsBackToDefaultModel() {
        val config = provider().copy(selectedModel = "gpt-4o-mini", featureModels = mapOf("CAPTIONS" to "gpt-4.1"))
        assertEquals("gpt-4o-mini", config.modelFor(AiFeature.DEFAULT))
        assertEquals("gpt-4.1", config.modelFor(AiFeature.CAPTIONS))
        assertEquals("gpt-4o-mini", config.modelFor(AiFeature.SCRIPT))
    }

    @Test
    fun settingsEditsAssignModelsAndLoadModelList() {
        var settings = AiConfigOps.upsert(AiSettings(), provider())
        assertEquals(1, settings.providers.size)
        settings = AiConfigOps.upsert(settings, provider().copy(name = "Renamed"))
        assertEquals(1, settings.providers.size)
        assertEquals("Renamed", settings.providers.first().name)

        settings = AiConfigOps.assignModel(settings, "p1", AiFeature.DEFAULT, "gpt-4o-mini")
        settings = AiConfigOps.assignModel(settings, "p1", AiFeature.CAPTIONS, "gpt-4.1")
        assertEquals("gpt-4.1", settings.providers.first().modelFor(AiFeature.CAPTIONS))

        settings = AiConfigOps.updateModels(settings, "p1", listOf("m1", "m2", "m1"), 123L)
        assertEquals(listOf("m1", "m2"), settings.providers.first().knownModels)
        assertEquals(123L, settings.providers.first().modelsFetchedAtEpochMs)
        assertEquals("gpt-4o-mini", settings.providers.first().selectedModel)

        val blank = AiConfigOps.updateModels(AiSettings(listOf(provider())), "p1", listOf("first"), 1L)
        assertEquals("first", blank.providers.first().selectedModel)

        settings = AiConfigOps.setEnabled(settings, "p1", false)
        assertFalse(settings.providers.first().enabled)
        settings = AiConfigOps.remove(settings, "p1")
        assertTrue(settings.providers.isEmpty())
    }

    @Test
    fun createIdIsSafeAndUnique() {
        val settings = AiSettings(listOf(provider(id = "my-openai")))
        assertEquals("my-openai-2", AiConfigOps.createId(settings, "My OpenAI"))
        assertEquals("groq", AiConfigOps.createId(settings, "  Groq!!  "))
        assertEquals("provider", AiConfigOps.createId(settings, "!!!"))
    }

    @Test
    fun codecRoundTripsAndToleratesBadText() {
        val settings = AiSettings(
            listOf(
                provider(keys = listOf("k1", "k2")).copy(
                    knownModels = listOf("a", "b"),
                    featureModels = mapOf("SCRIPT" to "a"),
                )
            )
        )
        val text = AiSettingsCodec.encode(settings)
        assertEquals(settings, AiSettingsCodec.decode(text))
        assertEquals(AiSettings(), AiSettingsCodec.decode("broken{"))
        assertTrue(AiSettingsCodec.encode(AiSettings()).contains("providers"))
    }

    @Test
    fun keyHintShowsOnlyTheTail() {
        assertEquals("…5678", provider().keyHint)
        assertEquals("no key", provider(keys = emptyList()).keyHint)
        assertEquals("••••", provider(keys = listOf("short")).keyHint)
    }
}
