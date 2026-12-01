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

    @Test fun onlyConsoleManagementWritesAreAllowedOnTheAppHost() {
        MockWebServer().use { s ->
            // The mock server plays the app host; the auth host is something else.
            val client = OkHttpClient.Builder().addInterceptor(ReadOnlyGuard("auth.invalid", s.hostName)).build()
            val allowed = listOf(
                "POST" to "/api/v1/custom-rules", "PUT" to "/api/v1/custom-rules/abc", "DELETE" to "/api/v1/custom-rules/abc",
                "POST" to "/api/v1/custom-rules/usb-block",
                "POST" to "/api/v1/custom-rule-groups", "PUT" to "/api/v1/custom-rule-groups/abc", "DELETE" to "/api/v1/custom-rule-groups/abc",
                "PUT" to "/api/v1/custom-rule-groups/abc/agents", "DELETE" to "/api/v1/custom-rule-groups/abc/agents",
                "POST" to "/api/v1/tenants/T1/hosts/h1/isolate", "POST" to "/api/v1/tenants/T1/hosts/h1/unisolate",
                "POST" to "/api/v1/tenants/T1/hosts/h1/force-update", "POST" to "/api/v1/agents/a1/restart",
                "POST" to "/api/v1/agents/a1/uninstall", "POST" to "/api/v1/actions/x1/restore",
                "DELETE" to "/api/v1/actions/x1/quarantine_file", "POST" to "/api/v1/hosts/restart",
                "POST" to "/api/v1/tenants/T1/hosts/force-update", "POST" to "/api/v1/notifications/recipients",
                "PUT" to "/api/v1/notifications/recipients/r1", "DELETE" to "/api/v1/notifications/recipients/r1",
                "PUT" to "/api/v1/tenants/T1/lr/settings",
            )
            repeat(allowed.size) { s.enqueue(MockResponse().setResponseCode(200)) }
            for ((m, p) in allowed) assertEquals("$m $p", 200, code(client, m, p, s))
            val before = s.requestCount
            // Still blocked: force-uninstall, anything that merely looks similar, wrong verbs, extra path segments, PATCH.
            for ((m, p) in listOf(
                "POST" to "/api/v1/agents/a1/force-uninstall", "POST" to "/api/v1/hosts/restart/extra", "POST" to "/api/v1/hosts/force-update",
                "DELETE" to "/api/v1/actions/x1", "PUT" to "/api/v1/actions/x1/restore", "POST" to "/api/v1/notifications/recipients/r1",
                "POST" to "/api/v1/custom-rules-evil", "PUT" to "/api/v1/agents/a1/uninstall", "DELETE" to "/api/v1/tenants/T1/hosts/h1/isolate",
                "PATCH" to "/api/v1/custom-rules/abc", "POST" to "/api/v1/tenants/T1/hosts/h1/isolate/extra",
                "POST" to "/api/v1/tenants/T1/lr/settings", "DELETE" to "/api/v1/tenants/T1/lr/settings", "POST" to "/api/v1/users",
            )) assertEquals("$m $p", 405, code(client, m, p, s))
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
