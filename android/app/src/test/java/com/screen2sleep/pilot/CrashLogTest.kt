package com.screen2sleep.pilot

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogTest {
    @Test
    fun keepsTypesAndCodeLinesButNeverTheMessage() {
        val e = IllegalStateException("opened com.whatsapp at 23:41", IllegalArgumentException("private note"))
        val text = CrashLog.describe(e)
        assertTrue(text.contains("java.lang.IllegalStateException"))
        assertTrue(text.contains("caused by java.lang.IllegalArgumentException"))
        assertTrue(text.contains("  at "))
        assertFalse(text.contains("whatsapp"))
        assertFalse(text.contains("private note"))
    }
}
