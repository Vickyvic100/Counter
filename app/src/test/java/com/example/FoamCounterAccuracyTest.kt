package com.example

import com.example.data.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/**
 * Pure JVM tests verifying atomic duplicate prevention and batch lifecycle operations
 * without requiring network access.
 */
class FoamCounterAccuracyTest {

    private class FakeBatchDao : BatchDao {
        private val batches = MutableStateFlow<List<Batch>>(emptyList())
        private var nextId = 1

        override fun getAllBatches(): Flow<List<Batch>> = batches

        override suspend fun getBatchById(id: Int): Batch? = batches.value.find { it.id == id }

        override fun observeBatchById(id: Int): Flow<Batch?> =
            batches.map { list -> list.find { it.id == id } }

        override suspend fun insertBatch(batch: Batch): Long {
            val assigned = if (batch.id == 0) batch.copy(id = nextId++) else batch
            batches.value = batches.value + assigned
            return assigned.id.toLong()
        }

        override suspend fun updateBatch(batch: Batch) {
            batches.value = batches.value.map { if (it.id == batch.id) batch else it }
        }

        override suspend fun renameBatch(batchId: Int, name: String, notes: String) {
            batches.value = batches.value.map {
                if (it.id == batchId) it.copy(name = name, notes = notes) else it
            }
        }

        override suspend fun updateBatchStatus(batchId: Int, status: String, completedAt: Long?) {
            batches.value = batches.value.map {
                if (it.id == batchId) it.copy(status = status, completedAt = completedAt) else it
            }
        }

        override suspend fun deleteBatch(batch: Batch) {
            batches.value = batches.value.filterNot { it.id == batch.id }
        }

        override suspend fun deleteBatchById(batchId: Int) {
            batches.value = batches.value.filterNot { it.id == batchId }
        }

        override suspend fun getActiveBatch(): Batch? =
            batches.value.lastOrNull { it.status == "ACTIVE" }

        override fun getBatchSummaries(): Flow<List<BatchSummary>> = batches.map { emptyList() }
        override suspend fun clearAllBatches() { batches.value = emptyList() }
        override suspend fun getAllBatchesSync(): List<Batch> = batches.value
        override suspend fun insertAllBatches(batches: List<Batch>) { this.batches.value = batches }
    }

    private class FakeScanDao : ScanDao {
        private val scans = MutableStateFlow<List<Scan>>(emptyList())
        private val mutex = Mutex()
        private var nextId = 1

        override fun getScansForBatch(batchId: Int): Flow<List<Scan>> =
            scans.map { list -> list.filter { it.batchId == batchId }.sortedByDescending { it.id } }

        override suspend fun getLatestScanForBatch(batchId: Int): Scan? =
            scans.value.filter { it.batchId == batchId }.maxByOrNull { it.id }

        // Simulates Room's unique index on (batchId, sku) + OnConflictStrategy.IGNORE
        override suspend fun insertScan(scan: Scan): Long = mutex.withLock {
            val exists = scans.value.any { it.batchId == scan.batchId && it.sku == scan.sku }
            if (exists) {
                -1L
            } else {
                val assigned = scan.copy(id = nextId++)
                scans.value = scans.value + assigned
                assigned.id.toLong()
            }
        }

        override suspend fun deleteScan(scan: Scan) {
            scans.value = scans.value.filterNot { it.id == scan.id }
        }

        override suspend fun deleteScanById(scanId: Int): Int {
            val before = scans.value.size
            scans.value = scans.value.filterNot { it.id == scanId }
            return before - scans.value.size
        }

        override fun getAggregationForBatch(batchId: Int): Flow<List<ScanAggregation>> =
            scans.map { list ->
                list.filter { it.batchId == batchId }
                    .groupBy { it.code }
                    .map { (code, items) -> ScanAggregation(code, items.size) }
            }

        override fun getCountForBatch(batchId: Int): Flow<Int> =
            scans.map { list -> list.count { it.batchId == batchId } }

        override fun getDifferentCodesCountForBatch(batchId: Int): Flow<Int> =
            scans.map { list -> list.filter { it.batchId == batchId }.map { it.code }.distinct().size }

        override suspend fun getScanBySku(batchId: Int, sku: String): Scan? =
            scans.value.firstOrNull { it.batchId == batchId && it.sku == sku }

        override suspend fun deleteAllScansForBatch(batchId: Int) {
            scans.value = scans.value.filterNot { it.batchId == batchId }
        }

        override suspend fun clearAllScans() { scans.value = emptyList() }
        override suspend fun getAllScansSync(): List<Scan> = scans.value
        override suspend fun insertAllScans(scans: List<Scan>) { this.scans.value = scans }
    }

    @Test
    fun `concurrent identical sku scans only insert once`() = runTest {
        val batchDao = FakeBatchDao()
        val scanDao = FakeScanDao()
        val batchId = batchDao.insertBatch(Batch(name = "Batch A", date = 1000L)).toInt()

        val results = (1..20).map {
            async {
                val rowId = scanDao.insertScan(Scan(batchId = batchId, sku = "SKU0001898367", code = "FVS000025"))
                rowId != -1L
            }
        }.awaitAll()

        assertEquals(1, results.count { it })
        assertEquals(19, results.count { !it })
        assertEquals(1, scanDao.getAllScansSync().size)
    }

    @Test
    fun `undo latest scan removes only most recent item and allows rescan`() = runTest {
        val batchDao = FakeBatchDao()
        val scanDao = FakeScanDao()
        val batchId = batchDao.insertBatch(Batch(name = "Batch B", date = 1000L)).toInt()

        scanDao.insertScan(Scan(batchId = batchId, sku = "SKU001", code = "FVS01"))
        scanDao.insertScan(Scan(batchId = batchId, sku = "SKU002", code = "FVS01"))

        val latest = scanDao.getLatestScanForBatch(batchId)
        assertNotNull(latest)
        assertEquals("SKU002", latest!!.sku)

        // Undo SKU002
        scanDao.deleteScanById(latest.id)
        assertEquals("SKU001", scanDao.getLatestScanForBatch(batchId)?.sku)

        // Re-scanning SKU002 now succeeds cleanly
        val rescanRowId = scanDao.insertScan(Scan(batchId = batchId, sku = "SKU002", code = "FVS01"))
        assertTrue(rescanRowId > 0L)
        assertEquals(2, scanDao.getAllScansSync().size)
    }

    @Test
    fun `rename reopen and delete batch update state properly`() = runTest {
        val batchDao = FakeBatchDao()
        val batchId = batchDao.insertBatch(Batch(name = "Old", date = 1000L, status = "COMPLETED", completedAt = 2000L)).toInt()

        batchDao.renameBatch(batchId, "Renamed", "Shelf 3")
        batchDao.updateBatchStatus(batchId, "ACTIVE", null)

        val updated = batchDao.getBatchById(batchId)!!
        assertEquals("Renamed", updated.name)
        assertEquals("Shelf 3", updated.notes)
        assertEquals("ACTIVE", updated.status)
        assertNull(updated.completedAt)

        batchDao.deleteBatchById(batchId)
        assertNull(batchDao.getBatchById(batchId))
    }
}
