package com.forensiccybertech.eagleye.network

import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Query

interface AlertsService {
    /** GET /api/v1/alerts?page=0&size=20&sort_by=@timestamp&sort_order=desc[&severity&process_name&agent_id&event_category&from_ts&to_ts] */
    @GET("api/v1/alerts")
    suspend fun alerts(
        @Query("page") page: Int,
        @Query("size") size: Int,
        @Query("sort_by", encoded = true) sortBy: String = "%40timestamp",
        @Query("sort_order") sortOrder: String = "desc",
        @Query("severity") severity: String? = null,
        @Query("process_name") processName: String? = null,
        @Query("agent_id") agentId: String? = null,
        @Query("event_category") category: String? = null,
        @Query("from_ts") fromTs: String? = null,
        @Query("to_ts") toTs: String? = null,
    ): ResponseBody
    @GET("api/v1/alerts/{id}") suspend fun alert(@retrofit2.http.Path("id") id: String): ResponseBody
    /** CSV export of the newest alerts, as the console's Export button does. */
    @GET("api/v1/alerts?page=0&size=10000&sort_by=%40timestamp&sort_order=desc&format=csv") suspend fun alertsCsv(): ResponseBody
}

interface StatsService {
    @GET("api/v1/stats/summary") suspend fun summary(): ResponseBody
    @GET("api/v1/stats/top") suspend fun top(): ResponseBody
    @GET("api/v1/stats/timeline")
    suspend fun timeline(@Query("period") period: String = "7d", @Query("interval") interval: String = "1h"): ResponseBody
}

interface VulnsService {
    @GET("api/v1/vulns/summary") suspend fun summary(): ResponseBody
    @GET("api/v1/vulns/stats/timeline") suspend fun timeline(@Query("hostname") hostname: String? = null): ResponseBody
    @GET("api/v1/vulns/stats/top-hosts") suspend fun topHosts(@Query("hostname") hostname: String? = null): ResponseBody
    @GET("api/v1/vulns/stats/top-cves") suspend fun topCves(@Query("hostname") hostname: String? = null): ResponseBody
    @GET("api/v1/vulns")
    suspend fun findings(
        @Query("limit") limit: Int, @Query("offset") offset: Int,
        @Query("severity") severity: String? = null, @Query("priority") priority: String? = null,
        @Query("status") status: String? = null, @Query("hostname") hostname: String? = null,
    ): ResponseBody
    /** Software inventory: {software, total}. */
    @GET("api/v1/vulns/inventory")
    suspend fun inventory(
        @Query("limit") limit: Int, @Query("offset") offset: Int,
        @Query("hostname") hostname: String? = null, @Query("search") search: String? = null,
    ): ResponseBody
    /** Vulnerable applications ranked by exposure: {apps, total}. */
    @GET("api/v1/vulns/apps")
    suspend fun apps(@Query("limit") limit: Int, @Query("offset") offset: Int, @Query("hostname") hostname: String? = null): ResponseBody
    /** Recent vulnerability scans across hosts: array or {scans}. */
    @GET("api/v1/vulns/scans") suspend fun scans(@Query("hostname") hostname: String? = null): ResponseBody
}

/** Custom IOA: rules and rule groups (read-only; create/update/delete exist in the console but are not used here). */
interface IoaService {
    @GET("api/v1/custom-rules")
    suspend fun rules(
        @Query("limit") limit: Int, @Query("offset") offset: Int,
        @Query("status") status: String? = null, @Query("event_type") eventType: String? = null, @Query("group_id") groupId: String? = null,
    ): ResponseBody
    @GET("api/v1/custom-rules/event-types") suspend fun eventTypes(): ResponseBody
    @GET("api/v1/custom-rules/{id}") suspend fun rule(@retrofit2.http.Path("id") id: String): ResponseBody
    @GET("api/v1/custom-rule-groups") suspend fun groups(): ResponseBody
    @GET("api/v1/custom-rule-groups/{id}/agents") suspend fun groupAgents(@retrofit2.http.Path("id") id: String): ResponseBody
    @GET("api/v1/custom-rules/fields") suspend fun fields(@Query("event_type") eventType: String): ResponseBody
}

/** Endpoint-security action logs: action_type = quarantine_file | suspend_process | kill_process | delete_registry_value. */
interface ActionsService {
    @GET("api/v1/actions")
    suspend fun actions(
        @Query("offset") offset: Int, @Query("limit") limit: Int, @Query("action_type") actionType: String,
        @Query("sort_by") sortBy: String = "occurred_at", @Query("sort_order") sortOrder: String = "desc",
        @Query("severity") severity: String? = null, @Query("search") search: String? = null,
    ): ResponseBody
}

interface HostsService {
    @GET("api/v1/hosts") suspend fun hosts(): ResponseBody
    @GET("api/v1/hosts?format=csv") suspend fun hostsCsv(): ResponseBody
}

/** Console Settings and "Install Endpoint Agent" (all GET; the writes live in [IoaWriter]). */
interface SettingsService {
    @GET("api/v1/notifications/recipients") suspend fun recipients(@Query("tenant_id") tenantId: String): ResponseBody
    @GET("api/v1/tenants/{tenant}/lr/settings") suspend fun liveResponse(@retrofit2.http.Path("tenant") tenant: String): ResponseBody
    @GET("api/v1/install") suspend fun install(): ResponseBody
}
