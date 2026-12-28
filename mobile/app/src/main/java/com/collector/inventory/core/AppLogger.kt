package com.collector.inventory.core

import android.util.Log
import com.collector.inventory.BuildConfig
import java.util.UUID

interface LogSink {
    fun debug(tag: String, message: String)
    fun info(tag: String, message: String)
    fun warn(tag: String, message: String)
    fun error(tag: String, message: String, throwable: Throwable? = null)
}

private object AndroidLogSink : LogSink {
    override fun debug(tag: String, message: String) = Unit
    override fun info(tag: String, message: String) { Log.i(tag, message) }
    override fun warn(tag: String, message: String) { Log.w(tag, message) }
    override fun error(tag: String, message: String, throwable: Throwable?) {
        Log.e(tag, message, throwable)
    }
}

/**
 * Structured logcat logger. Only IDs, codes, counts and durations are accepted;
 * never pass names, custom data, URLs, picker URIs or absolute paths.
 */
object AppLogger {
    private const val TAG = "CollectorInventory"

    var sink: LogSink = AndroidLogSink
    var debugEnabled: Boolean = BuildConfig.DEBUG

    fun newOpId(): String = UUID.randomUUID().toString().take(8)

    fun event(
        opId: String,
        action: String,
        outcome: String,
        typeId: Int? = null,
        itemId: Int? = null,
        fieldId: Int? = null,
        viewId: Int? = null,
        errorCode: String? = null,
        count: Long? = null,
        durationMs: Long? = null,
    ) {
        val fields = buildList {
            add("op=$opId")
            add("action=$action")
            add("outcome=$outcome")
            typeId?.let { add("typeId=$it") }
            itemId?.let { add("itemId=$it") }
            fieldId?.let { add("fieldId=$it") }
            viewId?.let { add("viewId=$it") }
            errorCode?.let { add("errorCode=$it") }
            count?.let { add("count=$it") }
            durationMs?.let { add("durationMs=$it") }
        }
        val message = fields.joinToString(" ")
        if (outcome == "success" || outcome == "started") {
            if (debugEnabled) sink.debug(TAG, message)
        } else if (outcome == "error") {
            sink.error(TAG, message)
        } else {
            sink.warn(TAG, message)
        }
    }

    fun error(opId: String, action: String, errorCode: String, throwable: Throwable? = null) {
        sink.error(TAG, "op=$opId action=$action outcome=error errorCode=$errorCode", throwable)
    }
}
