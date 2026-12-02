package com.mangi.taotaosign.task.AnswerAI

import okhttp3.Request
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class AnswerAiProtocolTest {
    private fun invoke(name: String, vararg args: String): Any? {
        val type = try { Class.forName("com.mangi.taotaosign.task.AnswerAI.AnswerAiProtocol") } catch (_: ClassNotFoundException) { null }
        assertNotNull("AI protocol support is missing", type)
        return type!!.getMethod(name, *Array(args.size) { String::class.java })
            .invoke(type.getField("INSTANCE").get(null), *args)
    }

    @Test fun openAiUsesChatCompletionsAndBearerAuthentication() {
        val req = invoke("buildRequest", "openai", "https://example.test/v1", "key", "model", "question") as Request
        assertEquals("https://example.test/v1/chat/completions", req.url.toString())
        assertEquals("Bearer key", req.header("Authorization"))
        assertNull(req.header("x-api-key"))
        val b = Buffer(); req.body!!.writeTo(b)
        assertTrue(b.readUtf8().contains("question"))
        assertEquals("answer", invoke("extractText", "openai", "{\"choices\":[{\"message\":{\"content\":\"answer\"}}]}"))
    }

    @Test fun anthropicUsesMessagesApiAndTextBlocks() {
        val req = invoke("buildRequest", "anthropic", "https://example.test/v1/", "key", "model", "question") as Request
        assertEquals("https://example.test/v1/messages", req.url.toString())
        assertEquals("key", req.header("x-api-key"))
        assertEquals("2023-06-01", req.header("anthropic-version"))
        assertNull(req.header("Authorization"))
        val b = Buffer(); req.body!!.writeTo(b)
        val body = b.readUtf8()
        assertTrue(body.contains("max_tokens")); assertTrue(body.contains("question"))
        assertFalse("Anthropic preset model does not accept temperature", body.contains("temperature"))
        assertEquals("answer", invoke("extractText", "anthropic", "{\"content\":[{\"type\":\"text\",\"text\":\"answer\"}]}"))
    }

    @Test fun supportsUserSelectedHttpEndpoint() {
        val req = invoke("buildRequest", "anthropic", "http://example.test/v1", "secret", "model", "question") as Request
        assertEquals("http://example.test/v1/messages", req.url.toString())
    }

    @Test fun credentialsAreNotAutomaticallyRedirected() {
        val client = invoke("createClient") as OkHttpClient
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
    }

    @Test fun httpRequestsReachCustomServerWithoutFollowingRedirects() {
        ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { server ->
            val headers = AtomicReference("")
            val worker = thread {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    val lines = mutableListOf<String>()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        lines.add(line)
                    }
                    headers.set(lines.joinToString("\n"))
                    socket.getOutputStream().write("HTTP/1.1 302 Found\r\nLocation: /leaked\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }
            }
            val client = invoke("createClient") as OkHttpClient
            val req = invoke("buildRequest", "anthropic", "http://127.0.0.1:${server.localPort}/v1", "secret", "model", "question") as Request
            client.newCall(req).execute().use { assertEquals(302, it.code) }
            worker.join(5000)
            assertTrue(headers.get().contains("x-api-key: secret", ignoreCase = true))
        }
    }
}
