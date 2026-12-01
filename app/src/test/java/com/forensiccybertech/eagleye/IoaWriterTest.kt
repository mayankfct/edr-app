package com.forensiccybertech.eagleye

import com.forensiccybertech.eagleye.data.FieldRegex
import com.forensiccybertech.eagleye.network.IoaWriter
import com.forensiccybertech.eagleye.network.RuleInput
import com.forensiccybertech.eagleye.network.WriteException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class IoaWriterTest {
    private lateinit var server: MockWebServer
    private lateinit var writer: IoaWriter

    @Before fun setUp() {
        server = MockWebServer().also { it.start() }
        val base = server.url("/").toString()
        writer = IoaWriter(OkHttpClient(), base = base, origin = "https://app.example", authBase = base.trimEnd('/'))
    }

    @After fun tearDown() { server.shutdown() }

    private fun body(r: okhttp3.mockwebserver.RecordedRequest) = Json.parseToJsonElement(r.body.readUtf8()) as JsonObject
    private fun ok(body: String = "{}") = server.enqueue(MockResponse().setResponseCode(200).setBody(body))

    @Test fun createGroupSendsBodyAndOrigin() = runBlocking {
        ok()
        writer.createGroup("Finance", "Finance team")
        val r = server.takeRequest()
        assertEquals("POST", r.method)
        assertEquals("/api/v1/custom-rule-groups", r.path)
        assertEquals("https://app.example", r.getHeader("Origin"))
        assertEquals("Finance", (body(r)["name"] as JsonPrimitive).content)
        assertEquals("Finance team", (body(r)["description"] as JsonPrimitive).content)
    }

    @Test fun deleteHasNoBody() = runBlocking {
        ok()
        writer.deleteGroup("g1")
        val r = server.takeRequest()
        assertEquals("DELETE", r.method)
        assertEquals("/api/v1/custom-rule-groups/g1", r.path)
        assertEquals(0L, r.bodySize)
    }

    @Test fun createRuleBodyHasEveryField() = runBlocking {
        ok()
        writer.createRule(RuleInput("T", "D", "process_create", "high", "active", listOf("g1", "g2"), listOf(FieldRegex("process_name", "calc\\.exe"))))
        val b = body(server.takeRequest())
        assertEquals("process_create", (b["event_type"] as JsonPrimitive).content)
        assertEquals(listOf("g1", "g2"), (b["group_ids"] as JsonArray).map { (it as JsonPrimitive).content })
        val c = (b["conditions"] as JsonArray)[0] as JsonObject
        assertEquals("process_name", (c["field"] as JsonPrimitive).content)
        assertEquals("calc\\.exe", (c["regex"] as JsonPrimitive).content)
    }

    @Test fun noGroupsMeansAnEmptyGroupIdsListAndNoExtraFields() = runBlocking {
        ok()
        writer.createRule(RuleInput("T", "", "e", "low", "disable", emptyList(), listOf(FieldRegex("f", "r"))))
        val b = body(server.takeRequest())
        assertEquals(0, (b["group_ids"] as JsonArray).size)
        assertNull(b["auto_action"])
        assertNull(b["exclusions"])
        assertNull(b["group_id"])
        assertEquals("disable", (b["status"] as JsonPrimitive).content)
    }

    @Test fun dscSwitchIsAPartialAutoActionUpdate() = runBlocking {
        ok()
        writer.setAutoAction("r1", "block_storage_only")
        val r = server.takeRequest()
        assertEquals("PUT", r.method)
        assertEquals("/api/v1/custom-rules/r1", r.path)
        assertEquals(setOf("auto_action"), body(r).keys)
    }

    @Test fun usbBlockAllSendsOnlyTheDscFlag() = runBlocking {
        ok()
        writer.usbBlock(null, null, true)
        val b = body(server.takeRequest())
        assertEquals(setOf("dsc_storage_block"), b.keys)
        assertEquals("true", (b["dsc_storage_block"] as JsonPrimitive).content)
    }

    @Test fun usbBlockSpecificSendsBothLists() = runBlocking {
        ok()
        writer.usbBlock(listOf("W1"), listOf("B1", "B2"), false)
        val r = server.takeRequest()
        assertEquals("/api/v1/custom-rules/usb-block", r.path)
        val b = body(r)
        assertEquals(listOf("W1"), (b["whitelist_serials"] as JsonArray).map { (it as JsonPrimitive).content })
        assertEquals(2, (b["blocklist_serials"] as JsonArray).size)
        assertEquals("false", (b["dsc_storage_block"] as JsonPrimitive).content)
    }

    @Test fun regexValidationReadsTheValidFlag() = runBlocking {
        ok("""{"valid":true}""")
        assertEquals(true, writer.validateRegex("a+"))
        ok("""{"valid":false}""")
        assertEquals(false, writer.validateRegex("("))
        server.enqueue(MockResponse().setResponseCode(500))
        assertNull(writer.validateRegex("x"))          // unreachable check -> caller falls back to a local check
    }

    @Test fun assignAndRemoveAgentsUseTheGroupAgentsPath() = runBlocking {
        ok(); ok()
        writer.assignAgents("g1", listOf("a1", "a2")); writer.removeAgents("g1", listOf("a1"))
        val put = server.takeRequest(); val del = server.takeRequest()
        assertEquals("PUT /api/v1/custom-rule-groups/g1/agents", "${put.method} ${put.path}")
        assertEquals(2, (body(put)["agent_ids"] as JsonArray).size)
        assertEquals("DELETE /api/v1/custom-rule-groups/g1/agents", "${del.method} ${del.path}")
        assertEquals(listOf("a1"), (body(del)["agent_ids"] as JsonArray).map { (it as JsonPrimitive).content })
    }

    @Test fun deviceActionsHitTheConsolePaths() = runBlocking {
        repeat(7) { ok() }
        writer.isolate("T1", "h1"); writer.unisolate("T1", "h1"); writer.forceUpdate("T1", "h1")
        writer.restartAgent("a1"); writer.uninstallAgent("a1"); writer.restoreQuarantined("x1", false); writer.deleteActionLog("x1", "quarantine_file")
        val paths = (1..7).map { server.takeRequest().let { r -> "${r.method} ${r.path}" } }
        assertEquals(listOf(
            "POST /api/v1/tenants/T1/hosts/h1/isolate", "POST /api/v1/tenants/T1/hosts/h1/unisolate", "POST /api/v1/tenants/T1/hosts/h1/force-update",
            "POST /api/v1/agents/a1/restart", "POST /api/v1/agents/a1/uninstall", "POST /api/v1/actions/x1/restore", "DELETE /api/v1/actions/x1/quarantine_file",
        ), paths)
    }

    @Test fun bulkActionsSendScopeAll() = runBlocking {
        ok(); ok()
        writer.restartAllAgents(); writer.updateAllAgents("T1")
        val a = server.takeRequest(); val b = server.takeRequest()
        assertEquals("/api/v1/hosts/restart", a.path)
        assertEquals("all", (body(a)["scope"] as JsonPrimitive).content)
        assertEquals("/api/v1/tenants/T1/hosts/force-update", b.path)
        assertEquals("all", (body(b)["scope"] as JsonPrimitive).content)
    }

    @Test fun recipientBodies() = runBlocking {
        ok(); ok()
        writer.addRecipient("T1", "a@b.co", "Ann", 3)
        writer.updateRecipient("r1", "T1", "a@b.co", "Ann", 4, listOf("g1"))
        val add = body(server.takeRequest()); val upd = server.takeRequest()
        assertEquals("T1", (add["tenant_id"] as JsonPrimitive).content)
        assertEquals("3", (add["min_severity"] as JsonPrimitive).content)
        assertEquals("/api/v1/notifications/recipients/r1", upd.path)
        assertEquals(1, (body(upd)["group_ids"] as JsonArray).size)
    }

    @Test fun consentToggle() = runBlocking {
        ok()
        writer.setLiveResponseConsent("T1", false)
        val r = server.takeRequest()
        assertEquals("PUT", r.method)
        assertEquals("/api/v1/tenants/T1/lr/settings", r.path)
        assertEquals("false", (body(r)["require_consent"] as JsonPrimitive).content)
    }

    // ---- error mapping ----
    private fun failure(code: Int, text: String = ""): WriteException = runBlocking {
        server.enqueue(MockResponse().setResponseCode(code).setBody(text))
        try { writer.createGroup("x", ""); fail("expected WriteException"); error("unreachable") } catch (e: WriteException) { e }
    }

    @Test fun serverMessageIsShownFor4xx() {
        val e = failure(409, """{"error":"Group name already exists"}""")
        assertEquals(409, e.code)
        assertEquals("Group name already exists", e.message)
    }

    @Test fun messageFieldAndDetailFieldAreUnderstood() {
        assertEquals("Bad name", failure(400, """{"message":"Bad name"}""").message)
        assertEquals("Too long", failure(422, """{"detail":"Too long"}""").message)
    }

    @Test fun genericMessagesForAuthAndServerErrors() {
        assertEquals("Session expired. Sign in again.", failure(401).message)
        assertEquals("You don't have permission to change this.", failure(403).message)
        assertTrue(failure(500, """{"error":"stack trace secret"}""").message.startsWith("Server error"))
        assertTrue(!failure(500, """{"error":"stack trace secret"}""").message.contains("secret"))
    }

    @Test fun nonJsonErrorBodyDoesNotCrash() {
        assertTrue(failure(400, "<html>oops</html>").message.isNotEmpty())
    }

    // ---- tenant + permissions ----
    @Test fun tenantIdComesFromMeAndIsCached() = runBlocking {
        ok("""{"tenant_id":"T9","email":"x"}""")
        assertEquals("T9", writer.tenantId())
        assertEquals("T9", writer.tenantId())            // second call must not hit the network
        assertEquals(1, server.requestCount)
        assertEquals("/api/me", server.takeRequest().path)
    }

    @Test fun tenantIdIsReadFromTheWrappedDataObject() = runBlocking {
        // The auth server returns {data:{...user}}: the console reads res.data.tenant_id.
        ok("""{"data":{"tenant_id":"T7","email":"x"}}""")
        assertEquals("T7", writer.tenantId())
    }

    @Test fun tenantIdIsNullWhenMeFails() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        assertNull(writer.tenantId())
    }

    @Test fun permissionsAreReadFromTheAuthHost() = runBlocking {
        ok("""{"data":{"permissions":["edr:host_isolate"]}}""")
        assertEquals(setOf("edr:host_isolate"), writer.permissions())
        assertEquals("/api/auth/permissions", server.takeRequest().path)
    }

    @Test fun permissionsFailureMeansDontRestrict() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))
        assertNull(writer.permissions())
    }
}
