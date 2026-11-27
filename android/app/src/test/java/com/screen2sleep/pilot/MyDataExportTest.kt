package com.screen2sleep.pilot

import org.junit.Assert.assertEquals
import org.junit.Test

class MyDataExportTest {
    @Test
    fun csvQuotesOnlyWhatNeedsIt() {
        val text = MyDataExport.csv(listOf("a", "b"), listOf(listOf("plain", null), listOf("x, y", "say \"hi\"")))
        assertEquals("a,b\r\nplain,\r\n\"x, y\",\"say \"\"hi\"\"\"\r\n", text)
    }
}
