package com.collector.inventory

import com.collector.inventory.core.AppLogger
import com.collector.inventory.core.LogSink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLoggerTest {
    private class FakeSink : LogSink {
        val lines = mutableListOf<String>()
        override fun debug(tag: String, message: String) { lines += message }
        override fun info(tag: String, message: String) { lines += message }
        override fun warn(tag: String, message: String) { lines += message }
        override fun error(tag: String, message: String, throwable: Throwable?) { lines += message }
    }

    private val original = AppLogger.sink

    @After
    fun tearDown() {
        AppLogger.sink = original
    }

    @Test
    fun eventContainsOnlyStructuredFields() {
        val sink = FakeSink()
        AppLogger.sink = sink
        AppLogger.debugEnabled = true
        AppLogger.event(
            opId = "op1",
            action = "item.save",
            outcome = "success",
            typeId = 2,
            itemId = 7,
            count = 1,
            durationMs = 12,
        )
        val line = sink.lines.single()
        assertTrue(line.contains("op=op1"))
        assertTrue(line.contains("action=item.save"))
        assertTrue(line.contains("itemId=7"))
        assertTrue(line.contains("durationMs=12"))
        assertEquals(1, sink.lines.size)
    }
}
