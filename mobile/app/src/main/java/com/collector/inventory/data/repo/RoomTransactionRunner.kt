package com.collector.inventory.data.repo

import androidx.room.withTransaction
import com.collector.inventory.data.db.AppDatabase
import com.collector.inventory.domain.repo.TransactionRunner

class RoomTransactionRunner(private val db: AppDatabase) : TransactionRunner {
    override suspend fun <T> run(block: suspend () -> T): T = db.withTransaction { block() }
}
