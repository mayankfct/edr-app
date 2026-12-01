package com.forensiccybertech.eagleye

import com.forensiccybertech.eagleye.data.IoaParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IoaParserTest {
    private val rule = """{"id":"r1","title":"Calc","event_type":"process_create","severity":"HIGH","auto_action":"kill_process","status":"Active",
        "groups":[{"id":"g1","name":"Finance"}],"description":"d","mitre_tactic_id":"TA0002","mitre_tactic":"Execution",
        "conditions":[{"field":"process_name","regex":"calc\\.exe"}],"exclusions":[{"field":"user","regex":"admin"}]}"""

    @Test fun rulesList() {
        val p = IoaParser.rules("""{"rules":[$rule],"total":42}""")
        assertEquals(42, p.total)
        val r = p.rules[0]
        assertEquals("high", r.severity)
        assertEquals("active", r.status)
        assertEquals(listOf("Finance"), r.groups)
        assertEquals(listOf("g1"), r.groupIds)
    }

    @Test fun ruleDetailKeepsEditablePairs() {
        val r = IoaParser.ruleDetail(rule)
        assertEquals("process_name", r.conditionPairs[0].field)
        assertEquals("calc\\.exe", r.conditionPairs[0].regex)
        assertEquals("process_name ~ calc\\.exe", r.conditions[0])
        assertEquals("user", r.exclusionPairs[0].field)
        assertEquals("TA0002 — Execution", r.tactic)
    }

    @Test fun ruleDetailMayBeWrapped() {
        assertEquals("Calc", IoaParser.ruleDetail("""{"rule":$rule}""").title)
    }

    @Test fun totalFallsBackToListSize() {
        assertEquals(1, IoaParser.rules("""{"rules":[$rule]}""").total)
        assertEquals(1, IoaParser.rules("[$rule]").total)
    }

    @Test fun garbageGivesEmptyResults() {
        assertTrue(IoaParser.rules("nope").rules.isEmpty())
        assertTrue(IoaParser.groups("nope").isEmpty())
        assertTrue(IoaParser.actions("nope").actions.isEmpty())
        assertTrue(IoaParser.fields("nope").isEmpty())
    }

    @Test fun groups() {
        val g = IoaParser.groups("""[{"id":"g1","name":"Finance","description":"d","rule_count":3,"agent_count":"1,200","created_at":"2026-01-01"}]""")
        assertEquals(1200, g[0].agentCount)
        assertEquals(3, g[0].ruleCount)
    }

    @Test fun eventTypesUseKeyAndLabelLikeTheConsole() {
        val t = IoaParser.eventTypes("""{"event_types":[{"key":"process_create","label":"Process Creation"},{"key":"file_write","label":"File Write"}]}""")
        assertEquals(listOf("process_create", "file_write"), t.map { it.key })
        assertEquals("Process Creation", t[0].label)
    }

    @Test fun eventTypesAlsoAcceptPlainStrings() {
        val t = IoaParser.eventTypes("""{"event_types":["a","b"]}""")
        assertEquals(listOf("a", "b"), t.map { it.key })
        assertEquals("a", t[0].label)
    }

    @Test fun detectionFieldsFromTheConsoleShape() {
        val f = IoaParser.fields("""{"fields":[{"key":"process_name","label":"Process Name","hint":"Image file name","placeholder":"calc\\.exe"},{"key":"user","label":"User"}]}""")
        assertEquals(listOf("process_name", "user"), f.map { it.key })
        assertEquals("Process Name", f[0].label)
        assertEquals("Image file name", f[0].hint)
        assertEquals("", f[1].hint)
    }

    @Test fun fieldsDropDuplicatesAndAcceptBareStrings() {
        assertEquals(listOf("a"), IoaParser.fields("""["a","a"]""").map { it.key })
    }

    @Test fun groupAgentIdsFromAnyOfTheKnownShapes() {
        assertEquals(listOf("a1", "a2"), IoaParser.agentIds("""{"agents":[{"id":"a1"},{"agent_id":"a2"}]}"""))
        assertEquals(listOf("a1"), IoaParser.agentIds("""{"agent_ids":["a1","a1"]}"""))
        assertEquals(listOf("x"), IoaParser.agentIds("""["x"]"""))
        assertTrue(IoaParser.agentIds("nope").isEmpty())
    }

    @Test fun actions() {
        val p = IoaParser.actions("""{"actions":[{"id":"a1","hostname":"PC1","action_type":"quarantine_file","target_file":"C:\\x.exe","rule_title":"R","severity":"CRITICAL","status":"success","file_sha256":"ab","occurred_at":"2026-11-30T10:00:00Z"}],"total":9}""")
        assertEquals(9, p.total)
        assertEquals("critical", p.actions[0].severity)
        assertEquals("C:\\x.exe", p.actions[0].target)
    }
}
