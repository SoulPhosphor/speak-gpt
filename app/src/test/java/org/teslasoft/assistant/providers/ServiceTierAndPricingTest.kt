package org.teslasoft.assistant.providers

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.usage.FirstPartyPricing
import org.teslasoft.assistant.usage.PricingSource
import org.teslasoft.assistant.usage.TokenPricingCatalog
import org.teslasoft.assistant.usage.TokenPricingCatalogClient
import org.teslasoft.assistant.usage.TokenPricingSnapshot

class ServiceTierAndPricingTest {

    @Test
    fun `ServiceTierProvider recognizes Google AI Studio and OpenAI only`() {
        val google = ApiEndpointObject(
            label = "Google AI Studio",
            host = "https://generativelanguage.googleapis.com/v1beta/openai/",
            apiKey = "key"
        )
        val openAi = ApiEndpointObject(
            label = "OpenAI",
            host = "https://api.openai.com/v1/",
            apiKey = "key"
        )
        val openRouter = ApiEndpointObject(
            label = "OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "key",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        val custom = ApiEndpointObject(
            label = "Local",
            host = "http://localhost:11434/v1/",
            apiKey = ""
        )

        assertEquals(ServiceTierProvider.GOOGLE_AI_STUDIO, ServiceTierProvider.forEndpoint(google))
        assertEquals(ServiceTierProvider.OPENAI, ServiceTierProvider.forEndpoint(openAi))
        assertNull(ServiceTierProvider.forEndpoint(openRouter))
        assertNull(ServiceTierProvider.forEndpoint(custom))
        assertTrue(ServiceTierProvider.supportsServiceTier(google))
        assertFalse(ServiceTierProvider.supportsServiceTier(openRouter))
        assertEquals(PricingSource.GOOGLE, PricingSource.forEndpoint(google))
    }

    @Test
    fun `ServiceTierRequestSerializer injects flex and priority and omits standard`() {
        val base = """{"model":"gemini-2.5-pro","messages":[{"role":"user","content":"hi"}]}"""

        val flexBody = ServiceTierRequestSerializer.augmentChatBody(base, ServiceTier.FLEX)
        assertEquals("flex", JsonParser.parseString(flexBody).asJsonObject.get("service_tier").asString)

        val priorityBody = ServiceTierRequestSerializer.augmentChatBody(base, ServiceTier.PRIORITY)
        assertEquals("priority", JsonParser.parseString(priorityBody).asJsonObject.get("service_tier").asString)

        val standardFromBase = ServiceTierRequestSerializer.augmentChatBody(base, ServiceTier.STANDARD)
        assertEquals(base, standardFromBase)

        val standardClearsStale = ServiceTierRequestSerializer.augmentChatBody(flexBody, ServiceTier.STANDARD)
        assertFalse(JsonParser.parseString(standardClearsStale).asJsonObject.has("service_tier"))
    }

    @Test
    fun `FirstPartyPricing matches Google models with or without models prefix`() {
        val catalogJson = """
            {
              "data": [
                {
                  "id": "google/gemini-2.5-pro",
                  "pricing": {
                    "prompt": "0.00000125",
                    "completion": "0.00001",
                    "input_cache_read": "0.00000031"
                  }
                }
              ]
            }
        """.trimIndent()

        val plain = FirstPartyPricing.match(catalogJson, "google", "gemini-2.5-pro")
        val prefixed = FirstPartyPricing.match(catalogJson, "google", "models/gemini-2.5-pro")

        assertEquals(0.00000125, plain?.inputPricePerToken ?: -1.0, 1e-12)
        assertEquals(0.00001, plain?.outputPricePerToken ?: -1.0, 1e-12)
        assertEquals(plain, prefixed)
    }

    @Test
    fun `applyServiceTierPricing scales Flex by half and leaves Priority unguessed`() {
        val google = ApiEndpointObject(
            label = "Google AI Studio",
            host = "https://generativelanguage.googleapis.com/v1beta/openai/",
            apiKey = "key"
        )
        val base = TokenPricingCatalog(
            model = "gemini-2.5-pro",
            modelPricing = TokenPricingSnapshot(
                inputPricePerToken = 2.0e-6,
                outputPricePerToken = 10.0e-6,
                cachedInputPricePerToken = 0.2e-6
            )
        )

        val standard = TokenPricingCatalogClient.applyServiceTierPricing(google, base, ServiceTier.STANDARD)
        assertEquals(2.0e-6, standard?.modelPricing?.inputPricePerToken ?: -1.0, 1e-12)

        val flex = TokenPricingCatalogClient.applyServiceTierPricing(google, base, ServiceTier.FLEX)
        assertEquals(1.0e-6, flex?.modelPricing?.inputPricePerToken ?: -1.0, 1e-12)
        assertEquals(5.0e-6, flex?.modelPricing?.outputPricePerToken ?: -1.0, 1e-12)
        assertEquals(0.1e-6, flex?.modelPricing?.cachedInputPricePerToken ?: -1.0, 1e-12)

        val priority = TokenPricingCatalogClient.applyServiceTierPricing(google, base, ServiceTier.PRIORITY)
        assertNull(priority?.modelPricing)
    }

    @Test
    fun `FavoriteModelObject copies maxTokens and serviceTier accurately`() {
        val original = FavoriteModelObject(
            modelId = "gemini-2.5-pro",
            endpointId = "ep-google",
            maxTokens = 16384,
            serviceTier = ServiceTier.FLEX.serialized
        )
        val cloned = original.copy()
        assertEquals(16384, cloned.maxTokens)
        assertEquals("flex", cloned.serviceTier)
        assertTrue(cloned.hasSamplingParameters())

        val routingTarget = FavoriteModelObject("gemini-2.5-pro", "ep-google")
        original.copyRoutingTo(routingTarget)
        assertEquals("flex", routingTarget.serviceTier)

        val samplingTarget = FavoriteModelObject("gemini-2.5-pro", "ep-google")
        original.copySamplingTo(samplingTarget)
        assertEquals(16384, samplingTarget.maxTokens)
    }

    @Test
    fun `legacy FavoriteModelObject JSON without serviceTier defaults cleanly to standard`() {
        val legacyJson = """{"modelId":"gemini-2.5-pro","endpointId":"ep-google","routingType":"automatic","allowFallbacks":true}"""
        val legacy = com.google.gson.Gson().fromJson(legacyJson, FavoriteModelObject::class.java)
        val standard = FavoriteModelObject("gemini-2.5-pro", "ep-google")
        val flex = FavoriteModelObject("gemini-2.5-pro", "ep-google", serviceTier = ServiceTier.FLEX.serialized)

        assertEquals(FavoriteModelObject.SERVICE_TIER_STANDARD, legacy.copy().serviceTier)
        assertTrue(org.teslasoft.assistant.preferences.ChatModelRouting.sameRouting(legacy, standard))
        assertFalse(org.teslasoft.assistant.preferences.ChatModelRouting.sameRouting(legacy, flex))
    }

    @Test
    fun `GeminiPdfWire preserves flex and priority service_tier as native serviceTier`() {
        val url = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
        fun bodyWithTier(tierField: String?): String {
            val tierPart = tierField?.let { """"service_tier":"$it",""" }.orEmpty()
            return """{
                $tierPart
                "model":"gemini-2.5-pro",
                "messages":[
                    {"role":"user","content":[
                        {"type":"text","text":"Summarize"},
                        {"type":"file","file":{"file_data":"data:application/pdf;base64,JVBERi0xLjQ="}}
                    ]}
                ]
            }""".trimIndent()
        }

        val flexReq = org.teslasoft.assistant.providers.gemini.GeminiPdfWire.prepare(url, bodyWithTier("flex"))
        assertEquals("flex", JsonParser.parseString(flexReq!!.body).asJsonObject.get("serviceTier").asString)

        val priorityReq = org.teslasoft.assistant.providers.gemini.GeminiPdfWire.prepare(url, bodyWithTier("priority"))
        assertEquals("priority", JsonParser.parseString(priorityReq!!.body).asJsonObject.get("serviceTier").asString)

        val standardReq = org.teslasoft.assistant.providers.gemini.GeminiPdfWire.prepare(url, bodyWithTier("standard"))
        assertFalse(JsonParser.parseString(standardReq!!.body).asJsonObject.has("serviceTier"))

        val omittedReq = org.teslasoft.assistant.providers.gemini.GeminiPdfWire.prepare(url, bodyWithTier(null))
        assertFalse(JsonParser.parseString(omittedReq!!.body).asJsonObject.has("serviceTier"))
    }
}
