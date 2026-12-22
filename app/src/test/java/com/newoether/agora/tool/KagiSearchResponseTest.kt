package com.newoether.agora.tool

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class KagiSearchResponseTest {
    @Test
    fun requestCallsTheMcpSearchToolAndClampsLimit() {
        val request = Json.parseToJsonElement(
            kagiMcpSearchRequestBody(query = "compose markdown", numResults = 42)
        ).jsonObject

        assertEquals("2.0", request.getValue("jsonrpc").jsonPrimitive.content)
        assertEquals("tools/call", request.getValue("method").jsonPrimitive.content)
        val params = request.getValue("params").jsonObject
        assertEquals("kagi_search_fetch", params.getValue("name").jsonPrimitive.content)
        val arguments = params.getValue("arguments").jsonObject
        assertEquals("compose markdown", arguments.getValue("query").jsonPrimitive.content)
        assertEquals("search", arguments.getValue("workflow").jsonPrimitive.content)
        assertEquals(10, arguments.getValue("limit").jsonPrimitive.content.toInt())
    }

    @Test
    fun kagiSearchNeverTargetsTheBilledRestEndpoint() {
        assertEquals("https://mcp.kagi.com/mcp", KAGI_MCP_URL)
    }

    @Test
    fun responseUnwrapsContentTextAndHonorsRequestedLimit() {
        val payload = """
            {
              "search": [
                {"url": "https://example.com/one", "title": "One", "snippet": "First"},
                {"url": "https://example.com/two", "title": "Two", "snippet": "Second"}
              ],
              "video": [{"url": "https://example.com/video", "title": "Ignored", "snippet": ""}]
            }
        """.trimIndent()
        val response = Json.encodeToString(
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", 1)
                put(
                    "result",
                    buildJsonObject {
                        put(
                            "content",
                            buildJsonArray {
                                add(
                                    buildJsonObject {
                                        put("type", "text")
                                        put("text", payload)
                                    }
                                )
                            }
                        )
                        put("isError", false)
                    }
                )
            }
        )

        val normalized = Json.parseToJsonElement(
            normalizeKagiSearchResponse(response, query = "example", numResults = 1)
        ).jsonObject
        val results = normalized.getValue("results").jsonArray

        assertEquals("web_search", normalized.getValue("type").jsonPrimitive.content)
        assertEquals("example", normalized.getValue("query").jsonPrimitive.content)
        assertEquals(1, results.size)
        assertEquals("One", results[0].jsonObject.getValue("title").jsonPrimitive.content)
        assertEquals(
            "https://example.com/one",
            results[0].jsonObject.getValue("url").jsonPrimitive.content,
        )
        assertEquals(
            "First",
            results[0].jsonObject.getValue("description").jsonPrimitive.content,
        )
    }

    @Test
    fun responseWithoutUsableSearchResultsReturnsNoResults() {
        val response = Json.encodeToString(
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", 1)
                put(
                    "result",
                    buildJsonObject {
                        put(
                            "content",
                            buildJsonArray {
                                add(
                                    buildJsonObject {
                                        put("type", "text")
                                        put("text", "{\"search\":[]}")
                                    }
                                )
                            }
                        )
                    }
                )
            }
        )

        val normalized = Json.parseToJsonElement(
            normalizeKagiSearchResponse(response, query = "missing", numResults = 5)
        ).jsonObject

        assertEquals("no_results", normalized.getValue("error").jsonPrimitive.content)
    }

    @Test
    fun jsonRpcErrorBecomesSearchError() {
        val response =
            """{"jsonrpc":"2.0","id":1,"error":{"code":-32000,"message":"invalid token"}}"""

        val normalized = Json.parseToJsonElement(
            normalizeKagiSearchResponse(response, query = "anything", numResults = 5)
        ).jsonObject

        assertEquals("search_error", normalized.getValue("error").jsonPrimitive.content)
        assertEquals("invalid token", normalized.getValue("message").jsonPrimitive.content)
    }

    @Test
    fun nonJsonChallengeBodyBecomesNoResults() {
        val normalized = Json.parseToJsonElement(
            normalizeKagiSearchResponse("<html>captcha</html>", query = "blocked", numResults = 3)
        ).jsonObject

        assertEquals("no_results", normalized.getValue("error").jsonPrimitive.content)
    }
}
