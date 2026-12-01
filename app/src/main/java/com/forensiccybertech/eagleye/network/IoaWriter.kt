package com.forensiccybertech.eagleye.network

import com.forensiccybertech.eagleye.BuildConfig
import com.forensiccybertech.eagleye.data.FieldRegex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** The server (or the local guard) rejected a change; [message] is safe to show to the user. */
class WriteException(val code: Int, override val message: String) : IOException(message)

/** The console's rule form: title, description, event type, severity, status, groups and one regex per detection field. */
data class RuleInput(
    val title: String, val description: String, val eventType: String, val severity: String, val status: String,
    val groupIds: List<String>, val conditions: List<FieldRegex>,
)

/**
 * Custom IOA rule/group management and the console's device actions: the only write calls in the app (see [isAllowedWrite]).
 * Paths and bodies come from the console's own API client: POST/PUT/DELETE /api/v1/custom-rules[/{id}] and
 * /api/v1/custom-rule-groups[/{id}]. The console sends from the app origin, so we send that Origin header too.
 */
class IoaWriter(
    private val http: OkHttpClient,
    base: String = BuildConfig.BASE_URL,
    private val origin: String = "https://${BuildConfig.APP_HOST}",
    private val authBase: String = "https://${BuildConfig.AUTH_HOST}",
) {
    private val json = "application/json".toMediaType()
    private val base = base.trimEnd('/')

    private suspend fun send(method: String, path: String, body: JsonElement?): String = withContext(Dispatchers.IO) {
        val rb = if (body == null) (if (method == "DELETE") null else "".toRequestBody(json)) else body.toString().toRequestBody(json)
        val req = Request.Builder().url(base + path).header("Origin", origin).method(method, rb).build()
        http.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw WriteException(r.code, explain(r.code, text))
            text
        }
    }

    private fun explain(code: Int, body: String): String {
        val detail = runCatching {
            val o = Json.parseToJsonElement(body) as JsonObject
            listOf("error", "message", "detail").firstNotNullOfOrNull { (o[it] as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content }
        }.getOrNull()
        return when {
            code == 401 -> "Session expired. Sign in again."
            code == 403 -> "You don't have permission to change this."
            code == 405 -> "This change isn't allowed from the app."
            code == 409 -> detail ?: "Already exists."
            code in 400..499 -> detail ?: "The server rejected the request ($code)."
            else -> "Server error ($code). Try again shortly."
        }
    }

    suspend fun createGroup(name: String, description: String) =
        send("POST", "/api/v1/custom-rule-groups", buildJsonObject { put("name", name); put("description", description) })
    suspend fun updateGroup(id: String, name: String, description: String) =
        send("PUT", "/api/v1/custom-rule-groups/$id", buildJsonObject { put("name", name); put("description", description) })
    suspend fun deleteGroup(id: String) = send("DELETE", "/api/v1/custom-rule-groups/$id", null)

    suspend fun createRule(r: RuleInput) = send("POST", "/api/v1/custom-rules", body(r))
    suspend fun updateRule(id: String, r: RuleInput) = send("PUT", "/api/v1/custom-rules/$id", body(r))
    /** DSC switch on the USB Block Rule row: block_storage_only (storage partition only) or block_device (whole device). */
    suspend fun setAutoAction(id: String, action: String) = send("PUT", "/api/v1/custom-rules/$id", buildJsonObject { put("auto_action", action) })
    /** Server-side regex check used by the rule form. Returns null if the check itself couldn't be done (then the caller falls back to a local check). */
    suspend fun validateRegex(regex: String): Boolean? = try {
        val o = Json.parseToJsonElement(send("POST", "/api/v1/custom-rules/validate-regex", buildJsonObject { put("regex", regex) })) as? JsonObject
        (o?.get("valid") as? JsonPrimitive)?.content?.let { it == "true" }
    } catch (e: Exception) { null }
    suspend fun deleteRule(id: String) = send("DELETE", "/api/v1/custom-rules/$id", null)
    // Settings: alert e-mail recipients and the live-response consent switch.
    suspend fun addRecipient(tenant: String, email: String, name: String, minSeverity: Int) =
        send("POST", "/api/v1/notifications/recipients", buildJsonObject {
            put("tenant_id", tenant); put("email", email); put("display_name", name); put("min_severity", minSeverity)
        })
    suspend fun updateRecipient(id: String, tenant: String, email: String, name: String, minSeverity: Int, groupIds: List<String>) =
        send("PUT", "/api/v1/notifications/recipients/$id", buildJsonObject {
            put("tenant_id", tenant); put("email", email); put("display_name", name); put("min_severity", minSeverity)
            put("group_ids", JsonArray(groupIds.map { JsonPrimitive(it) }))
        })
    suspend fun deleteRecipient(id: String) = send("DELETE", "/api/v1/notifications/recipients/$id", null)
    suspend fun setLiveResponseConsent(tenant: String, required: Boolean) =
        send("PUT", "/api/v1/tenants/$tenant/lr/settings", buildJsonObject { put("require_consent", required) })

    // Fleet-wide actions, as in the console's Devices page. The UI asks for an explicit confirmation first.
    suspend fun restartAllAgents() = send("POST", "/api/v1/hosts/restart", buildJsonObject { put("scope", "all") })
    suspend fun updateAllAgents(tenant: String) = send("POST", "/api/v1/tenants/$tenant/hosts/force-update", buildJsonObject { put("scope", "all") })
    suspend fun deleteActionLog(id: String, actionType: String) = send("DELETE", "/api/v1/actions/$id/$actionType", null)

    /** Permission strings of the signed-in user (GET auth /api/auth/permissions), or null if unavailable (then nothing is hidden). */
    suspend fun permissions(): Set<String>? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url("$authBase/api/auth/permissions").get().build()).execute().use { r ->
                if (!r.isSuccessful) null else com.forensiccybertech.eagleye.data.ConsoleParser.permissions(r.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    /** Console "Block USB Devices": block all (only dsc flag) or allow/block specific serials. */
    suspend fun usbBlock(whitelist: List<String>?, blocklist: List<String>?, dscStorageBlock: Boolean) =
        send("POST", "/api/v1/custom-rules/usb-block", buildJsonObject {
            if (whitelist != null) put("whitelist_serials", JsonArray(whitelist.map { JsonPrimitive(it) }))
            if (blocklist != null) put("blocklist_serials", JsonArray(blocklist.map { JsonPrimitive(it) }))
            put("dsc_storage_block", dscStorageBlock)
        })

    /** Put devices into / take devices out of a rule group (same calls as the console's group page). */
    suspend fun assignAgents(groupId: String, agentIds: List<String>) =
        send("PUT", "/api/v1/custom-rule-groups/$groupId/agents", buildJsonObject { put("agent_ids", JsonArray(agentIds.map { JsonPrimitive(it) })) })
    suspend fun removeAgents(groupId: String, agentIds: List<String>) =
        send("DELETE", "/api/v1/custom-rule-groups/$groupId/agents", buildJsonObject { put("agent_ids", JsonArray(agentIds.map { JsonPrimitive(it) })) })

    // Device actions (POST with no body in the console). Each is confirmed by the user in the UI before it is sent.
    suspend fun isolate(tenant: String, host: String) = send("POST", "/api/v1/tenants/$tenant/hosts/$host/isolate", null)
    suspend fun unisolate(tenant: String, host: String) = send("POST", "/api/v1/tenants/$tenant/hosts/$host/unisolate", null)
    suspend fun forceUpdate(tenant: String, host: String) = send("POST", "/api/v1/tenants/$tenant/hosts/$host/force-update", null)
    suspend fun restartAgent(agent: String) = send("POST", "/api/v1/agents/$agent/restart", null)
    suspend fun uninstallAgent(agent: String) = send("POST", "/api/v1/agents/$agent/uninstall", null)
    suspend fun restoreQuarantined(actionId: String, forceOverwrite: Boolean = false) =
        send("POST", "/api/v1/actions/$actionId/restore", buildJsonObject { put("force_overwrite", forceOverwrite) })

    private var tenantCache: String? = null
    /** Tenant id for tenant-scoped calls: from the signed-in session on the auth host (GET /api/me), cached. */
    suspend fun tenantId(): String? = tenantCache ?: withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url("$authBase/api/me").get().build()).execute().use { r ->
                com.forensiccybertech.eagleye.data.ConsoleParser.tenantId(r.body?.string().orEmpty())
            }
        }.getOrNull()?.also { tenantCache = it }
    }

    private fun pairs(l: List<FieldRegex>) = JsonArray(l.map { c -> buildJsonObject { put("field", c.field); put("regex", c.regex) } })

    private fun body(r: RuleInput) = buildJsonObject {
        put("title", r.title); put("description", r.description); put("event_type", r.eventType)
        put("severity", r.severity); put("status", r.status)
        put("group_ids", JsonArray(r.groupIds.map { JsonPrimitive(it) }))
        put("conditions", pairs(r.conditions))
    }
}
