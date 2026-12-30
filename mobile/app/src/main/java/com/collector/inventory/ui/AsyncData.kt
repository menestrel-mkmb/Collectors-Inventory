package com.collector.inventory.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs data work (DB, JSON, files) off the main thread so the UI thread stays free for
 * composition/input. Returns to the caller's dispatcher (Main in ViewModels) for state updates.
 */
internal suspend fun <T> dataCall(block: suspend () -> T): Result<T> = withContext(Dispatchers.IO) {
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }
}
