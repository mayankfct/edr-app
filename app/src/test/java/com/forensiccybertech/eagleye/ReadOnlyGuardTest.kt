package com.forensiccybertech.eagleye

import com.forensiccybertech.eagleye.network.ReadOnlyGuard
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadOnlyGuardTest {
    private val body = "{}".toRequestBody("application/json".toMediaType())

    private fun code(client: OkHttpClient, method: String, path: String, server: MockWebServer): Int =
        client.newCall(Request.Builder().url(server.url(path)).method(method, if (method == "GET") null else body).build())
            .execute().use { it.code }

    @Test fun onlyGetAndAuthPostsAreAllowed() {
        MockWebServer().use { s ->
            // Treat the mock server's host as the auth host.
            val client = OkHttpClient.Builder().addInterceptor(ReadOnlyGuard(s.hostName)).build()
            repeat(4) { s.enqueue(MockResponse().setResponseCode(200)) }
            assertEquals(200, code(client, "GET", "/api/v1/alerts", s))
            assertEquals(200, code(client, "POST", "/api/auth/login", s))
            assertEquals(200, code(client, "POST", "/api/refresh", s))
            assertEquals(200, code(client, "POST", "/api/logout", s))
            for (m in listOf("POST", "PUT", "DELETE", "PATCH")) assertEquals(m, 405, code(client, m, "/api/v1/agents/1/isolate", s))
            assertEquals(4, s.requestCount) // blocked calls never hit the network
        }
    }

    @Test fun onlyIoaRuleAndGroupWritesAreAllowedOnTheAppHost() {
        MockWebServer().use { s ->
            // The mock server plays the app host; the auth host is something else.
            val client = OkHttpClient.Builder().addInterceptor(ReadOnlyGuard("auth.invalid", s.hostName)).build()
            repeat(8) { s.enqueue(MockResponse().setResponseCode(200)) }
            assertEquals(200, code(client, "POST", "/api/v1/custom-rules", s))
            assertEquals(200, code(client, "PUT", "/api/v1/custom-rules/abc", s))
            assertEquals(200, code(client, "DELETE", "/api/v1/custom-rules/abc", s))
            assertEquals(200, code(client, "POST", "/api/v1/custom-rule-groups", s))
            assertEquals(200, code(client, "PUT", "/api/v1/custom-rule-groups/abc", s))
            assertEquals(200, code(client, "DELETE", "/api/v1/custom-rule-groups/abc", s))
            val before = s.requestCount
            // Everything else stays blocked: response actions, agent management, the USB shortcut, look-alike prefixes, PATCH.
            for (path in listOf("/api/v1/agents/1/uninstall", "/api/v1/tenants/T1/hosts/h/isolate", "/api/v1/actions/1/restore",
                "/api/v1/custom-rules/usb-block", "/api/v1/custom-rules-evil", "/api/v1/notifications/recipients"))
                assertEquals(path, 405, code(client, "POST", path, s))
            assertEquals(405, code(client, "PATCH", "/api/v1/custom-rules/abc", s))
            assertEquals(before, s.requestCount)
        }
    }

    @Test fun authPostsToOtherHostsAreBlocked() {
        MockWebServer().use { s ->
            val client = OkHttpClient.Builder().addInterceptor(ReadOnlyGuard("auth.invalid")).build()
            assertEquals(405, code(client, "POST", "/api/auth/login", s))
            assertEquals(0, s.requestCount)
        }
    }
}
