package com.pulseplayer.app
import org.junit.Assert.*
import org.junit.Test
class PulseUpdatePolicyTest {
    @Test fun selectsNewestNumericVersionAndRejectsDowngrades() {
        assertEquals("pulse-preview-100010", PulseUpdatePolicy.newer(listOf("pulse-preview-100001","pulse-preview-100010","pulse-preview-100009"),100001))
        assertNull(PulseUpdatePolicy.newer(listOf("pulse-preview-100001"),100001))
    }
    @Test fun rejectsUntrustedTagShapes() {
        listOf("v6.1","pulse-preview-000100001","pulse-preview-100001/other","pulse-preview-100000","pulse-preview-9999999999").forEach { assertNull(PulseUpdatePolicy.page(it)) }
        assertEquals("https://github.com/mohd012z/Pulse_Player/releases/tag/pulse-preview-100001",PulseUpdatePolicy.page("pulse-preview-100001"))
    }
    @Test fun dailyCheckAndClockChange() {
        assertTrue(PulseUpdatePolicy.due(100L,0L))
        assertFalse(PulseUpdatePolicy.due(100L,99L))
        assertTrue(PulseUpdatePolicy.due(1L,100L))
        assertTrue(PulseUpdatePolicy.due(86400100L,100L))
    }
}
