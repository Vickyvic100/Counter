package com.example.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

sealed interface ScanInsertResult {
    data class Inserted(val scan: Scan) : ScanInsertResult
    data class Duplicate(val existingScan: Scan?) : ScanInsertResult
}

class FoamRepository(
    private val database: AppDatabase,
    private val batchDao: BatchDao,
    private val scanDao: ScanDao
) {

    val allBatches: Flow<List<Batch>> = batchDao.getAllBatches()
    val batchSummaries: Flow<List<BatchSummary>> = batchDao.getBatchSummaries()

    suspend fun insertBatch(batch: Batch): Long = batchDao.insertBatch(batch)
    suspend fun updateBatch(batch: Batch) = batchDao.updateBatch(batch)
    suspend fun renameBatch(batchId: Int, name: String, notes: String) =
        batchDao.renameBatch(batchId, name, notes)
    suspend fun updateBatchStatus(batchId: Int, status: String, completedAt: Long?) =
        batchDao.updateBatchStatus(batchId, status, completedAt)
    suspend fun deleteBatchById(batchId: Int) = batchDao.deleteBatchById(batchId)
    suspend fun getBatchById(id: Int): Batch? = batchDao.getBatchById(id)
    fun observeBatchById(id: Int): Flow<Batch?> = batchDao.observeBatchById(id)
    suspend fun getActiveBatch(): Batch? = batchDao.getActiveBatch()

    fun getScansForBatch(batchId: Int): Flow<List<Scan>> = scanDao.getScansForBatch(batchId)
    fun getAggregationForBatch(batchId: Int): Flow<List<ScanAggregation>> = scanDao.getAggregationForBatch(batchId)
    fun getCountForBatch(batchId: Int): Flow<Int> = scanDao.getCountForBatch(batchId)
    fun getDifferentCodesCountForBatch(batchId: Int): Flow<Int> = scanDao.getDifferentCodesCountForBatch(batchId)
    suspend fun getLatestScanForBatch(batchId: Int): Scan? = scanDao.getLatestScanForBatch(batchId)

    /**
     * Atomically inserts a scan and guarantees duplicates can never exist in the same batch.
     * Uses SQLite's unique index on (batchId, sku) combined with OnConflictStrategy.IGNORE.
     */
    suspend fun tryInsertScan(scan: Scan): ScanInsertResult {
        val rowId = scanDao.insertScan(scan)
        return if (rowId == -1L) {
            val existing = scanDao.getScanBySku(scan.batchId, scan.sku)
            ScanInsertResult.Duplicate(existing)
        } else {
            ScanInsertResult.Inserted(scan.copy(id = rowId.toInt()))
        }
    }

    suspend fun deleteScan(scan: Scan) = scanDao.deleteScan(scan)
    suspend fun deleteScanById(scanId: Int) = scanDao.deleteScanById(scanId)

    suspend fun getAllBatchesSync() = batchDao.getAllBatchesSync()
    suspend fun getAllScansSync() = scanDao.getAllScansSync()

    suspend fun restoreData(batches: List<Batch>, scans: List<Scan>) {
        database.withTransaction {
            scanDao.clearAllScans()
            batchDao.clearAllBatches()
            batchDao.insertAllBatches(batches)
            scanDao.insertAllScans(scans)
        }
    }
}
