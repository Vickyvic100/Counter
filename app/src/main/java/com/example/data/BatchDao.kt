package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface BatchDao {
    @Query("SELECT * FROM batches ORDER BY date DESC, id DESC")
    fun getAllBatches(): Flow<List<Batch>>

    @Query("SELECT * FROM batches WHERE id = :id")
    suspend fun getBatchById(id: Int): Batch?

    @Query("SELECT * FROM batches WHERE id = :id")
    fun observeBatchById(id: Int): Flow<Batch?>

    @Insert
    suspend fun insertBatch(batch: Batch): Long

    @Update
    suspend fun updateBatch(batch: Batch)

    @Query("UPDATE batches SET name = :name, notes = :notes WHERE id = :batchId")
    suspend fun renameBatch(batchId: Int, name: String, notes: String)

    @Query("UPDATE batches SET status = :status, completedAt = :completedAt WHERE id = :batchId")
    suspend fun updateBatchStatus(batchId: Int, status: String, completedAt: Long?)

    @Delete
    suspend fun deleteBatch(batch: Batch)

    @Query("DELETE FROM batches WHERE id = :batchId")
    suspend fun deleteBatchById(batchId: Int)

    @Query("SELECT * FROM batches WHERE status = 'ACTIVE' ORDER BY date DESC, id DESC LIMIT 1")
    suspend fun getActiveBatch(): Batch?

    @Query("""
        SELECT b.id, b.name, b.date, b.notes, b.status, b.completedAt,
               COUNT(s.id) as totalScanned, 
               COUNT(DISTINCT s.code) as differentCodes
        FROM batches b
        LEFT JOIN scans s ON b.id = s.batchId
        GROUP BY b.id
        ORDER BY b.date DESC, b.id DESC
    """)
    fun getBatchSummaries(): Flow<List<BatchSummary>>

    @Query("DELETE FROM batches")
    suspend fun clearAllBatches()

    @Query("SELECT * FROM batches")
    suspend fun getAllBatchesSync(): List<Batch>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBatches(batches: List<Batch>)
}
