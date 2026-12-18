package com.attendancejournal.app.crash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashHandlerTest {

    @Test
    fun `formatted crash report contains reason stack trace and metadata`() {
        val error = IllegalStateException(
            "boom",
            IllegalArgumentException("root cause")
        )
        val report = CrashHandler.formatReport(
            timestamp = 1_700_000_000_000L,
            thread = Thread.currentThread(),
            error = error,
            deviceInfo = "TestDevice Android 11 (API 30)",
            appInfo = "1.2.3 (9), release, universal"
        )

        assertTrue(report.contains("AttendanceJournal crash report"))
        assertTrue(report.contains("App: 1.2.3 (9), release, universal"))
        assertTrue(report.contains("Reason: java.lang.IllegalStateException: boom"))
        assertTrue(report.contains("Caused by: java.lang.IllegalArgumentException: root cause"))
        assertTrue(report.contains("Stack trace:"))
        assertEquals(
            "java.lang.IllegalStateException: boom",
            CrashHandler.extractReason(report)
        )
    }

    @Test
    fun `extractReason falls back to exception line or first line`() {
        assertEquals(
            "java.lang.RuntimeException: x",
            CrashHandler.extractReason("Header\njava.lang.RuntimeException: x\nat foo()")
        )
        assertEquals("Header", CrashHandler.extractReason("Header\nSecond"))
        assertEquals("Неизвестная ошибка", CrashHandler.extractReason(""))
    }
}
