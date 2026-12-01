package com.forensiccybertech.eagleye.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** One installed application on one host (console "Software Inventory": hostname, display_name, version, publisher, install_date, registry_source). */
data class SoftwareItem(val hostname: String, val name: String, val version: String, val publisher: String, val installDate: String, val source: String)
data class SoftwarePage(val items: List<SoftwareItem>, val total: Int)

/** Console "Vulnerable Applications": an application ranked by exposure across hosts. */
data class VulnApp(
    val name: String, val version: String, val worstSeverity: String, val maxCvss: Double,
    val cves: Int, val open: Int, val patched: Int, val kev: Int, val hosts: Int,
)
data class AppsPage(val apps: List<VulnApp>, val total: Int)

/** Console "Scan Activity": one vulnerability scan of a host. */
data class VulnScan(val hostname: String, val agentId: String, val scannedAt: String, val softwareCount: Int, val changed: Boolean, val trigger: String)

/**
 * Parsers for /api/v1/vulns/inventory ({software, total}), /vulns/apps ({apps, total}) and /vulns/scans (array or {scans}).
 * Field names are the ones the console's own pages read.
 */
object VulnExtraParser {
    private val json = Json { isLenient = true }
    private fun parse(b: String): JsonElement = try { json.parseToJsonElement(b) } catch (e: Exception) { JsonNull }
    private fun JsonElement?.obj() = this as? JsonObject ?: JsonObject(emptyMap())
    private fun JsonElement?.arr(): List<JsonElement> = (this as? JsonArray) ?: emptyList()
    private fun JsonElement?.str() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull.orEmpty()
    private fun JsonElement?.int() = str().replace(",", "").toDoubleOrNull()?.toInt() ?: 0
    private fun JsonElement?.dbl() = str().toDoubleOrNull() ?: 0.0

    /** Publisher is often a certificate subject ("CN=Microsoft Corporation, O=..."): show just the CN, like the console. */
    fun publisherName(s: String): String = Regex("CN=([^,]+)", RegexOption.IGNORE_CASE).find(s)?.groupValues?.get(1)?.trim() ?: s

    fun software(body: String): SoftwarePage {
        val r = parse(body).obj()
        val items = r["software"].arr().map { it.obj() }.map {
            SoftwareItem(it["hostname"].str(), it["display_name"].str(), it["version"].str(), publisherName(it["publisher"].str()),
                it["install_date"].str(), it["registry_source"].str())
        }
        return SoftwarePage(items, if (r["total"] != null) r["total"].int() else items.size)
    }

    fun apps(body: String): AppsPage {
        val r = parse(body).obj()
        val apps = r["apps"].arr().map { it.obj() }.map {
            VulnApp(it["display_name"].str(), it["installed_version"].str(), it["worst_severity"].str().lowercase(), it["max_cvss"].dbl(),
                it["cve_count"].int(), it["open_count"].int(), it["patched_count"].int(), it["kev_count"].int(), it["affected_hosts"].int())
        }
        return AppsPage(apps, if (r["total"] != null) r["total"].int() else apps.size)
    }

    fun scans(body: String): List<VulnScan> {
        val r = parse(body)
        val list = if (r is JsonArray) r else r.obj()["scans"].arr()
        return list.map { it.obj() }.map {
            VulnScan(it["hostname"].str(), it["agent_id"].str(), it["scanned_at"].str(), it["software_count"].int(),
                it["has_changed"].str() == "true", it["trigger"].str())
        }
    }
}
