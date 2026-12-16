package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanDao {
    @Query("SELECT * FROM scans WHERE batchId = :batchId ORDER BY scannedAt DESC, id DESC")
    fun getScansForBatch(batchId: Int): Flow<List<Scan>>

    @Query("SELECT * FROM scans WHERE batchId = :batchId ORDER BY scannedAt DESC, id DESC LIMIT 1")
    suspend fun getLatestScanForBatch(batchId: Int): Scan?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertScan(scan: Scan): Long

    @Delete
    suspend fun deleteScan(scan: Scan)

    @Query("DELETE FROM scans WHERE id = :scanId")
    suspend fun deleteScanById(scanId: Int): Int

    @Query("SELECT code, COUNT(*) as quantity FROM scans WHERE batchId = :batchId GROUP BY code ORDER BY code ASC")
    fun getAggregationForBatch(batchId: Int): Flow<List<ScanAggregation>>

    @Query("SELECT COUNT(*) FROM scans WHERE batchId = :batchId")
    fun getCountForBatch(batchId: Int): Flow<Int>

    @Query("SELECT COUNT(DISTINCT code) FROM scans WHERE batchId = :batchId")
    fun getDifferentCodesCountForBatch(batchId: Int): Flow<Int>

    @Query("SELECT * FROM scans WHERE batchId = :batchId AND sku = :sku LIMIT 1")
    suspend fun getScanBySku(batchId: Int, sku: String): Scan?

    @Query("DELETE FROM scans WHERE batchId = :batchId")
    suspend fun deleteAllScansForBatch(batchId: Int)

    @Query("DELETE FROM scans")
    suspend fun clearAllScans()

    @Query("SELECT * FROM scans")
    suspend fun getAllScansSync(): List<Scan>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllScans(scans: List<Scan>)
}
