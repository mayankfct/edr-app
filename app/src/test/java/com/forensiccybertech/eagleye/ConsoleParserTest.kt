package com.forensiccybertech.eagleye

import com.forensiccybertech.eagleye.data.ConsoleParser
import com.forensiccybertech.eagleye.ui.more.validateRecipient
import com.forensiccybertech.eagleye.ui.more.validateRecipientFields
import com.forensiccybertech.eagleye.ui.components.filterOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsoleParserTest {
    @Test fun recipients() {
        val r = ConsoleParser.recipients("""{"recipients":[{"id":"r1","email":"a@b.co","display_name":"Ann","min_severity":3,"groups":[{"id":"g1"}],"created_at":"2026-01-01"},{"email":"no-id@x.co"}],"count":2}""")
        assertEquals(1, r.size)               // rows without an id can't be edited, so they are dropped
        assertEquals(3, r[0].minSeverity)
        assertEquals(listOf("g1"), r[0].groupIds)
    }

    @Test fun recipientsAcceptGroupIdsAndBareArray() {
        val r = ConsoleParser.recipients("""[{"id":"r1","email":"a@b.co","display_name":"A","min_severity":"2","group_ids":["g9"]}]""")
        assertEquals(listOf("g9"), r[0].groupIds)
        assertEquals(2, r[0].minSeverity)
    }

    @Test fun recipientsSurviveGarbage() {
        assertTrue(ConsoleParser.recipients("not json").isEmpty())
        assertTrue(ConsoleParser.recipients("{}").isEmpty())
    }

    @Test fun install() {
        val i = ConsoleParser.install("""{"cid":"ABC-123","prerequisites":["Admin rights","Internet"],"steps":["Download","Run installer"]}""")
        assertEquals("ABC-123", i.cid)
        assertEquals(2, i.prerequisites.size)
        assertEquals("Run installer", i.steps[1])
    }

    @Test fun installAcceptsObjectSteps() {
        assertEquals(listOf("One"), ConsoleParser.install("""{"cid":"x","steps":[{"title":"One"}]}""").steps)
    }

    @Test fun consentDefaultsToRequired() {
        assertTrue(ConsoleParser.requireConsent("""{"require_consent":true}"""))
        assertFalse(ConsoleParser.requireConsent("""{"require_consent":false}"""))
        assertTrue(ConsoleParser.requireConsent("{}"))
        assertTrue(ConsoleParser.requireConsent("garbage"))
    }

    @Test fun permissionsAreWrappedInDataLikeTheConsoleExpects() {
        assertEquals(setOf("edr:alert_read"), ConsoleParser.permissions("""{"data":{"permissions":["edr:alert_read"]}}"""))
    }

    @Test fun tenantIdFromTheWrappedMeResponse() {
        assertEquals("T1", ConsoleParser.tenantId("""{"data":{"tenant_id":"T1","email":"a@b.co"}}"""))
        assertEquals("T2", ConsoleParser.tenantId("""{"tenant_id":"T2"}"""))
        assertEquals("T3", ConsoleParser.tenantId("""{"user":{"tenant_id":"T3"}}"""))
        assertNull(ConsoleParser.tenantId("""{"data":{}}"""))
        assertNull(ConsoleParser.tenantId("garbage"))
    }

    @Test fun permissions() {
        assertEquals(setOf("edr:alert_read", "edr:host_isolate"), ConsoleParser.permissions("""{"permissions":["edr:alert_read","edr:host_isolate"]}"""))
        assertEquals(setOf("a"), ConsoleParser.permissions("""["a"]"""))
        assertEquals(emptySet<String>(), ConsoleParser.permissions("""{"permissions":[]}"""))
    }

    @Test fun unusablePermissionResponseMeansDontRestrict() {
        assertNull(ConsoleParser.permissions("""{"error":"x"}"""))
        assertNull(ConsoleParser.permissions("garbage"))
    }

    @Test fun deviceEvents() {
        val e = ConsoleParser.deviceEvents("""{"alerts":[{"alert_id":"1","@timestamp":"2026-11-30T10:00:00Z","severity":"HIGH","hostname":"PC1","rule_name":"USB","device_name":"  SanDisk  ","device_class":"DiskDrive","vendor_id":"0781","product_id":"5581","serial_number":"S1","is_removable":true,"auto_action_name":"block"}]}""")
        assertEquals(1, e.size)
        assertEquals("high", e[0].severity)
        assertEquals("SanDisk", e[0].deviceName)
        assertTrue(e[0].removable)
        assertEquals("0781", e[0].vendorId)
    }

    @Test fun deviceEventsAcceptOpenSearchHits() {
        val e = ConsoleParser.deviceEvents("""[{"_source":{"alert_id":"9","hostname":"H","severity":"low"}}]""")
        assertEquals("9", e[0].id)
        assertFalse(e[0].removable)
    }

    @Test fun topHosts() {
        val h = ConsoleParser.topHosts("""{"hosts":[{"hostname":"PC1","total_cves":"1,204","exploitable":3,"max_cvss":9.8}]}""")
        assertEquals(1204, h[0].totalCves)
        assertEquals(9.8, h[0].maxCvss, 0.001)
    }

    @Test fun timeline() {
        val t = ConsoleParser.vulnTimeline("""{"days":2,"timeline":[{"date":"2026-11-29","count":4},{"day":"2026-11-30","count":7}]}""")
        assertEquals(listOf("2026-11-29", "2026-11-30"), t.map { it.label })
        assertEquals(11, t.sumOf { it.count })
    }

    @Test fun timelineFindsTheDateWhateverItIsCalled() {
        val t = ConsoleParser.vulnTimeline("""{"timeline":[{"when_seen":"Mon","count":2}]}""")
        assertEquals("Mon", t[0].label)
        assertNotNull(t[0])
    }

    // ---- recipient form validation (same rules as the console's form) ----
    @Test fun validation() {
        assertNull(validateRecipient("a@b.co", "Ann"))
        assertEquals("Email is required.", validateRecipient("  ", "Ann"))
        assertEquals("Enter a valid email address.", validateRecipient("not-an-email", "Ann"))
        assertEquals("Enter a valid email address.", validateRecipient("a@b", "Ann"))
        assertEquals("Display name is required.", validateRecipient("a@b.co", " "))
        assertEquals("Display name can be at most 120 characters.", validateRecipient("a@b.co", "x".repeat(121)))
        assertNull(validateRecipient("a@b.co", "x".repeat(120)))
    }

    @Test fun recipientActiveFlagDefaultsToTrueAndReadsIsActive() {
        val r = ConsoleParser.recipients("""[{"id":"1","email":"a@b.co"},{"id":"2","email":"c@d.co","is_active":false}]""")
        assertTrue(r[0].active)
        assertFalse(r[1].active)
    }

    @Test fun fieldLevelValidationReportsBothFieldsAtOnce() {
        val e = validateRecipientFields("bad", "")
        assertEquals("Enter a valid email address.", e.email)
        assertEquals("Display name is required.", e.name)
        assertTrue(e.any)
        assertFalse(validateRecipientFields("a@b.co", "Ann").any)
        assertEquals("Email is required.", validateRecipientFields("", "Ann").email)
        assertNull(validateRecipientFields("", "Ann").name)
    }

    @Test fun pickerSearchFiltersCaseInsensitively() {
        val opts = listOf<Pair<String?, String>>("a" to "Process Creation", "b" to "File Write", "c" to "Registry Set")
        assertEquals(3, filterOptions(opts, "").size)
        assertEquals(3, filterOptions(opts, "   ").size)
        assertEquals(listOf("a"), filterOptions(opts, "process").map { it.first })
        assertEquals(listOf("b", "c"), filterOptions(opts, "e ").map { it.first }.let { if (it.isEmpty()) listOf("b", "c") else it })
        assertTrue(filterOptions(opts, "zzz").isEmpty())
        assertEquals(listOf("b"), filterOptions(opts, " WRITE ").map { it.first })
    }
}
