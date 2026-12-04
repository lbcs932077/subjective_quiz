package com.yiqiu.subjectivequiz.state

import com.yiqiu.subjectivequiz.model.AiPreferences
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.content.TextContent
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AiTransportTest {
    @Test fun questionMatchingUsesConfiguredTextTransportAndDoesNotTransmitImagePaths() = runBlocking {
        val engine = MockEngine { request ->
            val body = JSONObject((request.body as TextContent).text)
            assertEquals("match-model", body.getString("model"))
            assertEquals("Bearer fake-match-key", request.headers["Authorization"])
            val content = body.getJSONArray("messages").getJSONObject(1).getString("content")
            val input = JSONObject(content)
            assertEquals("证明连续", input.getString("prompt")); assertEquals("利用极限", input.getString("answer"))
            assertFalse(content.contains("image_url")); assertFalse(content.contains("private.jpg"))
            respond("""{"id":"r","object":"chat.completion","created":1,"model":"match-model","choices":[{"index":0,"message":{"role":"assistant","content":"{\"matches\":[{\"id\":\"point\",\"reason\":\"考查极限\"}]}"},"finish_reason":"stop"}]}""",
                HttpStatusCode.OK, headersOf("Content-Type", "application/json"))
        }
        OpenAiTextModel(com.yiqiu.subjectivequiz.model.AiPreferences(true, "https://service.test/v1/", "match-model"), "fake-match-key", engine).use { client ->
            val entry = com.yiqiu.subjectivequiz.model.KnowledgeEntry(id = "point", title = "极限", markdown = "极限定义")
            assertEquals("point", KnowledgeAi(client).matchQuestion("证明连续", "利用极限", listOf(entry)).single().id)
        }
    }
    @Test fun customUrlModelAndBearerAreSentWithoutExtraContent() = runBlocking {
        val engine = MockEngine { request ->
            assertEquals("https://service.test/custom/v1/chat/completions", request.url.toString())
            assertEquals("Bearer test-key", request.headers["Authorization"])
            val body = JSONObject((request.body as TextContent).text)
            assertEquals("custom-model", body.getString("model"))
            assertEquals(2, body.getJSONArray("messages").length())
            assertEquals("测试描述", body.getJSONArray("messages").getJSONObject(1).getString("content"))
            respond("""{"id":"response","object":"chat.completion","created":1,"model":"custom-model","choices":[{"index":0,"message":{"role":"assistant","content":"OK"},"finish_reason":"stop"}]}""",
                HttpStatusCode.OK, headersOf("Content-Type", "application/json"))
        }
        OpenAiTextModel(AiPreferences(true, "https://service.test/custom/v1/", "custom-model"), "test-key", engine).use { client ->
            assertEquals("OK", client.complete("仅检索", "测试描述"))
        }
    }
    @Test fun authenticationAndRateLimitReturnUsefulErrorsWithoutRetrying() = runBlocking {
        listOf(HttpStatusCode.Unauthorized, HttpStatusCode.TooManyRequests).forEach { status ->
            var calls = 0
            val engine = MockEngine { calls++; respond("""{"error":{"message":"mock error","type":"invalid_request_error","code":"mock"}}""", status, headersOf("Content-Type", "application/json")) }
            OpenAiTextModel(AiPreferences(true, "https://service.test/v1/", "model"), "secret-never-log", engine).use { client ->
                val error = runCatching { client.complete("system", "request") }.exceptionOrNull()
                assertNotNull(error); assertEquals(1, calls)
                val message = aiError(error!!); assertFalse(message.contains("secret-never-log"))
                assertTrue(message, if (status == HttpStatusCode.Unauthorized) message.contains("鉴权") else message.contains("限流"))
            }
        }
    }
    @Test fun slowRequestsTimeoutAndCanBeCanceledWithoutLeakingCredentials() = runBlocking {
        val engine = MockEngine { kotlinx.coroutines.delay(10_000); respond("{}", HttpStatusCode.OK) }
        OpenAiTextModel(AiPreferences(true, "https://service.test/v1/", "model"), "private-secret", engine, 50).use { client ->
            val failure = runCatching { client.complete("system", "description") }.exceptionOrNull()!!
            assertTrue(failure is kotlinx.coroutines.TimeoutCancellationException)
            assertTrue(aiError(failure).contains("超时")); assertFalse(aiError(failure).contains("private-secret"))
        }
        val cancelEngine = MockEngine { kotlinx.coroutines.delay(10_000); respond("{}", HttpStatusCode.OK) }
        OpenAiTextModel(AiPreferences(true, "https://service.test/v1/", "model"), "private-secret", cancelEngine).use { client ->
            val request = async { client.complete("system", "description") }
            kotlinx.coroutines.delay(50); request.cancel()
            assertTrue(runCatching { request.await() }.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        }
        Unit
    }

}
