package com.forensiccybertech.eagleye.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Alert e-mail recipient (console Settings). minSeverity: 0 all, 1 low+, 2 medium+, 3 high+, 4 critical only. */
data class Recipient(val id: String, val email: String, val displayName: String, val minSeverity: Int, val groupIds: List<String>, val createdAt: String, val active: Boolean = true)

/** GET /api/v1/install: customer id plus the steps the console shows in "Install Endpoint Agent". */
data class InstallInfo(val cid: String, val prerequisites: List<String>, val steps: List<String>)

/** One removable-device event (an alert with event_category=device_connect), flat fields as the console reads them. */
data class DeviceEvent(
    val id: String, val timestamp: String, val severity: String, val hostname: String, val ruleName: String,
    val deviceName: String, val deviceClass: String, val deviceType: String, val vendorId: String, val productId: String,
    val serial: String, val manufacturer: String, val removable: Boolean, val autoAction: String, val autoActionTarget: String,
)

data class TopHost(val hostname: String, val totalCves: Int, val exploitable: Int, val maxCvss: Double)
data class TimelinePoint(val label: String, val count: Int)

/** Tolerant parsers for the console's Settings, install, removable-device and vulnerability-stats endpoints. */
object ConsoleParser {
    private val json = Json { isLenient = true }
    private fun parse(b: String): JsonElement = try { json.parseToJsonElement(b) } catch (e: Exception) { JsonNull }
    private fun JsonElement?.obj() = this as? JsonObject ?: JsonObject(emptyMap())
    private fun JsonElement?.arr(): List<JsonElement> = (this as? JsonArray) ?: emptyList()
    private fun JsonElement?.str() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull.orEmpty()
    private fun JsonElement?.int() = str().replace(",", "").toDoubleOrNull()?.toInt() ?: 0
    private fun JsonElement?.dbl() = str().toDoubleOrNull() ?: 0.0
    private fun JsonElement?.bool() = str().let { it == "true" || it == "1" }

    /** {recipients:[{id,email,display_name,min_severity,group_ids|groups:[{id}],created_at}], count} */
    fun recipients(body: String): List<Recipient> {
        val r = parse(body)
        val list = if (r is JsonArray) r else r.obj()["recipients"].arr()
        return list.map { it.obj() }.map {
            Recipient(
                it["id"].str(), it["email"].str(), it["display_name"].str(), it["min_severity"].int(),
                it["group_ids"].arr().map { g -> g.str() }.ifEmpty { it["groups"].arr().map { g -> g.obj()["id"].str() } }.filter { g -> g.isNotEmpty() },
                it["created_at"].str(),
                active = it["is_active"].let { a -> if (a == null || a is JsonNull) true else a.bool() },   // the console shows Active/Inactive from is_active
            )
        }.filter { it.id.isNotEmpty() }
    }

    fun install(body: String): InstallInfo {
        val o = parse(body).obj()
        return InstallInfo(o["cid"].str(), o["prerequisites"].arr().map { it.str() }.filter { it.isNotEmpty() },
            o["steps"].arr().map { s -> if (s is JsonObject) s["text"].str().ifEmpty { s["title"].str() } else s.str() }.filter { it.isNotEmpty() })
    }

    /** {require_consent: bool}; defaults to true (the console's own default) when missing. */
    fun requireConsent(body: String): Boolean = parse(body).obj()["require_consent"].let { if (it == null || it is JsonNull) true else it.bool() }

    /** Permission strings from {permissions:[...]} (or a bare array). Null when the response is unusable, which means "don't restrict". */
    fun permissions(body: String): Set<String>? {
        val r = parse(body)
        val o = r.obj()
        // The console reads res.data.permissions, so the real response is {data:{permissions:[...]}}; flatter shapes are accepted too.
        val list = (if (r is JsonArray) r else null) ?: (o["permissions"] as? JsonArray) ?: (o["data"].obj()["permissions"] as? JsonArray) ?: (o["data"] as? JsonArray) ?: return null
        return list.map { it.str() }.filter { it.isNotEmpty() }.toSet()
    }

    /** Tenant id from GET auth /api/me. The console reads res.data.tenant_id, i.e. {data:{tenant_id}}; also accepts {tenant_id} and {user:{tenant_id}}. */
    fun tenantId(body: String): String? {
        val o = parse(body).obj()
        return listOf(o["data"].obj()["tenant_id"], o["tenant_id"], o["user"].obj()["tenant_id"], o["data"].obj()["user"].obj()["tenant_id"])
            .map { it.str() }.firstOrNull { it.isNotEmpty() }
    }

    fun deviceEvents(body: String): List<DeviceEvent> {
        val r = parse(body)
        val docs = if (r is JsonArray) r.map { it.obj() } else listOf("alerts", "data", "items", "results").firstNotNullOfOrNull { k ->
            r.obj()[k].let { if (it is JsonArray) it.map { d -> d.obj() } else null }
        } ?: emptyList()
        return docs.map { o -> (o["_source"] as? JsonObject) ?: o }.map {
            DeviceEvent(
                it["alert_id"].str(), it["@timestamp"].str(), it["severity"].str().lowercase(), it["hostname"].str(), it["rule_name"].str(),
                it["device_name"].str().trim(), it["device_class"].str(), it["device_type"].str(), it["vendor_id"].str(), it["product_id"].str(),
                it["serial_number"].str(), it["manufacturer"].str(), it["is_removable"].bool(),
                it["auto_action_name"].str(), it["auto_action_target"].str(),
            )
        }
    }

    /** {hosts:[{hostname,total_cves,exploitable,max_cvss}]} */
    fun topHosts(body: String): List<TopHost> = parse(body).obj()["hosts"].arr().map { it.obj() }.map {
        TopHost(it["hostname"].str(), it["total_cves"].int(), it["exploitable"].int(), it["max_cvss"].dbl())
    }

    /** {timeline:[{<date key>, count}], days}. The date key name isn't fixed in the console code, so the first text field is used. */
    fun vulnTimeline(body: String): List<TimelinePoint> = parse(body).obj()["timeline"].arr().map { it.obj() }.map { o ->
        val label = listOf("date", "day", "timestamp", "ts", "label", "bucket").map { o[it].str() }.firstOrNull { it.isNotEmpty() }
            ?: o.entries.firstOrNull { it.key != "count" && it.value.str().isNotEmpty() }?.value.str()
        TimelinePoint(label, o["count"].int())
    }
}
