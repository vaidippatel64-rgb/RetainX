package com.curveguard.app.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiApiClientTest {

    private val client = GeminiApiClient()
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun recommendedModels_startWithLatestGemini4And38Models() {
        assertEquals(
            listOf(
                "gemini-4-hydrogen",
                "gemini-4-neon",
                "gemini-3.8-flash",
                "gemini-3.5-flash-lite"
            ),
            GeminiApiClient.RECOMMENDED_MODELS
        )
    }

    @Test
    fun buildGeneratePayload_forGemini4HydrogenChat_usesLowThinkingAndOmitsTemperature() {
        val raw = client.buildGeneratePayload(
            model = "gemini-4-hydrogen",
            prompt = "hello",
            isPdfMode = false,
            temperature = 0.2
        )
        val genConfig = json.parseToJsonElement(raw).jsonObject["generationConfig"]!!.jsonObject
        assertEquals("application/json", genConfig["responseMimeType"]?.jsonPrimitive?.content)
        assertEquals(
            "low",
            genConfig["thinkingConfig"]?.jsonObject?.get("thinkingLevel")?.jsonPrimitive?.content
        )
        assertFalse(genConfig.containsKey("temperature"))
    }

    @Test
    fun buildGeneratePayload_forGemini4NeonPdf_usesMediumThinkingAndOmitsTemperature() {
        val raw = client.buildGeneratePayload(
            model = "gemini-4-neon",
            prompt = "hello",
            isPdfMode = true,
            temperature = 0.2
        )
        val genConfig = json.parseToJsonElement(raw).jsonObject["generationConfig"]!!.jsonObject
        assertEquals(
            "medium",
            genConfig["thinkingConfig"]?.jsonObject?.get("thinkingLevel")?.jsonPrimitive?.content
        )
        assertFalse(genConfig.containsKey("temperature"))
    }

    @Test
    fun buildGeneratePayload_forGemini38Flash_setsLowThinkingAndKeepsTemperature() {
        val raw = client.buildGeneratePayload(
            model = "gemini-3.8-flash",
            prompt = "hello",
            isPdfMode = false,
            temperature = 0.2
        )
        val genConfig = json.parseToJsonElement(raw).jsonObject["generationConfig"]!!.jsonObject
        assertEquals(
            "low",
            genConfig["thinkingConfig"]?.jsonObject?.get("thinkingLevel")?.jsonPrimitive?.content
        )
        assertTrue(genConfig.containsKey("temperature"))
    }

    @Test
    fun buildModelChain_forGemini4Hydrogen_skipsPaidNeonInFallback() {
        assertEquals(
            listOf(
                "gemini-4-hydrogen",
                "gemini-3.8-flash",
                "gemini-3.5-flash-lite"
            ),
            client.buildModelChain("gemini-4-hydrogen")
        )
    }

    @Test
    fun buildModelChain_forGemini4Neon_triesNeonFirstThenFreeFallbacks() {
        assertEquals(
            listOf(
                "gemini-4-neon",
                "gemini-4-hydrogen",
                "gemini-3.8-flash",
                "gemini-3.5-flash-lite"
            ),
            client.buildModelChain("gemini-4-neon")
        )
    }

    @Test
    fun buildGeneratePayload_forGemini35FlashLiteChat_usesMinimalThinkingAndKeepsTemperature() {
        val raw = client.buildGeneratePayload(
            model = "gemini-3.5-flash-lite",
            prompt = "hello",
            isPdfMode = false,
            temperature = 0.2
        )
        val genConfig = json.parseToJsonElement(raw).jsonObject["generationConfig"]!!.jsonObject
        assertEquals(
            "minimal",
            genConfig["thinkingConfig"]?.jsonObject?.get("thinkingLevel")?.jsonPrimitive?.content
        )
        assertTrue(genConfig.containsKey("temperature"))
    }

    @Test
    fun extractCandidateText_ignoresThoughtPartsAndUnwrapsMarkdownFences() {
        val rawResponse = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {"thought": true, "text": "internal chain of thought"},
                      {"text": "```json\n{\"reply\":\"Done\"}\n```"}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val extracted = client.extractCandidateText(rawResponse)
        assertEquals("{\"reply\":\"Done\"}", extracted)
    }
}
