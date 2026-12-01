package com.forensiccybertech.eagleye

import com.forensiccybertech.eagleye.data.VulnExtraParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VulnExtraParserTest {
    @Test fun software() {
        val p = VulnExtraParser.software("""{"software":[{"hostname":"PC1","display_name":"7-Zip","version":"23.01","publisher":"CN=Igor Pavlov, O=X","install_date":"2024-03-01","registry_source":"HKLM"}],"total":120}""")
        assertEquals(120, p.total)
        assertEquals("Igor Pavlov", p.items[0].publisher)
        assertEquals("7-Zip", p.items[0].name)
    }

    @Test fun softwareToleratesMissingFields() {
        val p = VulnExtraParser.software("""{"software":[{"display_name":"Tool"}]}""")
        assertEquals(1, p.total)
        assertEquals("", p.items[0].hostname)
    }

    @Test fun apps() {
        val p = VulnExtraParser.apps("""{"apps":[{"display_name":"Chrome","installed_version":"1.2","worst_severity":"CRITICAL","max_cvss":9.8,"cve_count":4,"open_count":3,"patched_count":1,"kev_count":1,"affected_hosts":7}],"total":1}""")
        assertEquals("critical", p.apps[0].worstSeverity)
        assertEquals(7, p.apps[0].hosts)
        assertEquals(9.8, p.apps[0].maxCvss, 0.001)
    }

    @Test fun scansAcceptsArrayOrWrapped() {
        val a = """[{"hostname":"PC1","agent_id":"a","scanned_at":"2026-11-30T10:00:00Z","software_count":"1,204","has_changed":true,"trigger":"scheduled"}]"""
        assertEquals(1204, VulnExtraParser.scans(a)[0].softwareCount)
        assertTrue(VulnExtraParser.scans("""{"scans":$a}""")[0].changed)
        assertTrue(VulnExtraParser.scans("garbage").isEmpty())
    }
}
