package com.forensiccybertech.eagleye.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class IoaRule(
    val id: String, val title: String, val eventType: String, val severity: String, val autoAction: String,
    val status: String, val groups: List<String>,
    // Detail-only (GET /custom-rules/{id}); empty on list rows.
    val description: String = "", val tactic: String = "", val technique: String = "",
    val conditions: List<String> = emptyList(), val exclusions: List<String> = emptyList(),
    /** Raw {field, regex} pairs, used to pre-fill the edit form. */
    val conditionPairs: List<FieldRegex> = emptyList(), val exclusionPairs: List<FieldRegex> = emptyList(), val groupIds: List<String> = emptyList(),
)
data class FieldRegex(val field: String, val regex: String)
/** Event type from GET /custom-rules/event-types: {event_types:[{key,label}]}. */
data class EventType(val key: String, val label: String)
/** One detection field for an event type, from GET /custom-rules/fields: {fields:[{key,label,hint,placeholder}]}. Each takes one regex. */
data class RuleField(val key: String, val label: String, val hint: String, val placeholder: String)
data class RulesPage(val rules: List<IoaRule>, val total: Int)
data class RuleGroup(val id: String, val name: String, val description: String, val ruleCount: Int, val agentCount: Int, val createdAt: String)
data class ActionLog(
    val id: String, val hostname: String, val actionType: String, val source: String, val target: String, val ruleTitle: String,
    val severity: String, val status: String, val sha256: String, val user: String, val occurredAt: String,
)
data class ActionsPage(val actions: List<ActionLog>, val total: Int)

/** Tolerant parsers for the Custom IOA and endpoint-action endpoints. Shapes taken from the console's frontend code. */
object IoaParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private fun parse(b: String): JsonElement = try { json.parseToJsonElement(b) } catch (e: Exception) { JsonNull }
    private fun JsonElement?.obj() = this as? JsonObject ?: JsonObject(emptyMap())
    private fun JsonElement?.arr(): List<JsonElement> = (this as? JsonArray) ?: emptyList()
    private fun JsonElement?.str() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull.orEmpty()
    private fun JsonElement?.int() = str().replace(",", "").toDoubleOrNull()?.toInt() ?: 0

    /** A condition object is shown as one readable line, whatever its keys are. */
    private fun cond(e: JsonElement): String {
        if (e is JsonPrimitive) return e.str()
        val o = e.obj()
        val field = o["field"].str()
        // The console shows {field, regex}; fall back to operator/value for other shapes.
        val rx = o["regex"].str()
        if (field.isNotEmpty() && rx.isNotEmpty()) return "$field ~ $rx"
        val op = o["operator"].str().ifEmpty { o["op"].str() }; val v = o["value"].str()
        return if (field.isNotEmpty()) "$field $op $v".trim() else o.entries.joinToString(", ") { "${it.key}=${it.value.str()}" }
    }

    fun rule(o: JsonObject) = IoaRule(
        id = o["id"].str(), title = o["title"].str().ifEmpty { o["name"].str() }, eventType = o["event_type"].str(),
        severity = o["severity"].str().lowercase(), autoAction = o["auto_action"].str(), status = o["status"].str().lowercase(),
        groups = o["groups"].arr().map { it.obj()["name"].str() }.filter { it.isNotEmpty() },
        description = o["description"].str(),
        tactic = o["mitre_tactic_id"].str().let { id -> if (id.isEmpty()) "" else "$id — ${o["mitre_tactic"].str()}" },
        technique = o["mitre_technique_id"].str().let { id -> if (id.isEmpty()) "" else "$id — ${o["mitre_technique"].str()}" },
        conditions = o["conditions"].arr().map(::cond), exclusions = o["exclusions"].arr().map(::cond),
        conditionPairs = o["conditions"].arr().map(::pair), exclusionPairs = o["exclusions"].arr().map(::pair),
        groupIds = (o["groups"].arr().map { it.obj()["id"].str() } + o["group_id"].str()).filter { it.isNotEmpty() }.distinct(),
    )

    private fun pair(e: JsonElement) = e.obj().let { FieldRegex(it["field"].str(), it["regex"].str()) }

    /** Fields valid for an event type: {fields:[{key,label,hint,placeholder}]} (bare strings are accepted too). */
    fun fields(body: String): List<RuleField> {
        val r = parse(body)
        val list = if (r is JsonArray) r else r.obj()["fields"].arr().ifEmpty { r.obj()["data"].arr() }
        return list.map {
            if (it is JsonObject) {
                val key = it["key"].str().ifEmpty { it["name"].str() }.ifEmpty { it["field"].str() }
                RuleField(key, it["label"].str().ifEmpty { key }, it["hint"].str(), it["placeholder"].str())
            } else RuleField(it.str(), it.str(), "", "")
        }.filter { it.key.isNotEmpty() }.distinctBy { it.key }
    }

    /** Agent ids assigned to a group: {agents:[{id|agent_id,...}|"id"]}, {agent_ids:[...]} or a bare array. */
    fun agentIds(body: String): List<String> {
        val r = parse(body)
        val list = if (r is JsonArray) r else r.obj()["agents"].arr().ifEmpty { r.obj()["agent_ids"].arr() }
        return list.map { if (it is JsonObject) it["id"].str().ifEmpty { it["agent_id"].str() } else it.str() }.filter { it.isNotEmpty() }.distinct()
    }

    fun rules(body: String): RulesPage {
        val r = parse(body)
        val list = if (r is JsonArray) r else r.obj()["rules"].arr()
        val rules = list.map { rule(it.obj()) }
        return RulesPage(rules, r.obj()["total"].int().takeIf { it > 0 } ?: rules.size)
    }

    /** Detail response may be the rule itself or wrapped in {rule: {...}}. */
    fun ruleDetail(body: String): IoaRule {
        val o = parse(body).obj()
        return rule(o["rule"] as? JsonObject ?: o)
    }

    /** {event_types:[{key,label}]}; plain strings are accepted and used as both key and label. */
    fun eventTypes(body: String): List<EventType> {
        val r = parse(body)
        val list = if (r is JsonArray) r else r.obj()["event_types"].arr().ifEmpty { r.obj()["data"].arr() }
        return list.map {
            if (it is JsonObject) {
                val key = it["key"].str().ifEmpty { it["value"].str() }.ifEmpty { it["name"].str() }
                EventType(key, it["label"].str().ifEmpty { key })
            } else EventType(it.str(), it.str())
        }.filter { it.key.isNotEmpty() }
    }

    fun groups(body: String): List<RuleGroup> {
        val r = parse(body)
        val list = if (r is JsonArray) r else r.obj()["groups"].arr().ifEmpty { r.obj()["data"].arr() }
        return list.map {
            val o = it.obj()
            RuleGroup(o["id"].str(), o["name"].str(), o["description"].str(), o["rule_count"].int(), o["agent_count"].int(), o["created_at"].str())
        }
    }

    fun actions(body: String): ActionsPage {
        val r = parse(body)
        val list = if (r is JsonArray) r else r.obj()["actions"].arr()
        val actions = list.map {
            val o = it.obj()
            ActionLog(
                id = o["id"].str(), hostname = o["hostname"].str().ifEmpty { o["agent_id"].str() }, actionType = o["action_type"].str(),
                source = o["source"].str(),
                target = o["target_file"].str().ifEmpty { o["target_process"].str() }.ifEmpty { o["action_target"].str() },
                ruleTitle = o["rule_title"].str(), severity = o["severity"].str().lowercase(), status = o["status"].str().lowercase(),
                sha256 = o["file_sha256"].str(), user = o["file_user"].str(), occurredAt = o["occurred_at"].str(),
            )
        }
        return ActionsPage(actions, r.obj()["total"].int().takeIf { it > 0 } ?: actions.size)
    }
}
