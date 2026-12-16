package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface ScanEvent {
    data class Success(val scan: Scan) : ScanEvent
    data class Duplicate(val sku: String, val code: String, val originalTimestamp: Long?) : ScanEvent
    data class Error(val message: String) : ScanEvent
    data class Undone(val sku: String, val code: String) : ScanEvent
}

class FoamViewModel(private val repository: FoamRepository) : ViewModel() {

    val batchSummaries: Flow<List<BatchSummary>> = repository.batchSummaries

    private val _activeBatch = MutableStateFlow<Batch?>(null)
    val activeBatch = _activeBatch.asStateFlow()

    private val _scanEvents = MutableSharedFlow<ScanEvent>(extraBufferCapacity = 16)
    val scanEvents = _scanEvents.asSharedFlow()

    private val _lastScan = MutableStateFlow<Scan?>(null)
    val lastScan = _lastScan.asStateFlow()

    private val scanMutex = Mutex()

    fun createBatch(name: String, notes: String, onCreated: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val batch = Batch(
                name = name.trim(),
                date = System.currentTimeMillis(),
                notes = notes.trim(),
                status = "ACTIVE"
            )
            val id = repository.insertBatch(batch).toInt()
            _activeBatch.value = repository.getBatchById(id)
            _lastScan.value = null
            onCreated(id)
        }
    }

    fun loadActiveBatch() {
        viewModelScope.launch {
            val active = repository.getActiveBatch()
            _activeBatch.value = active
            _lastScan.value = active?.let { repository.getLatestScanForBatch(it.id) }
        }
    }

    fun ensureBatchLoaded(batchId: Int) {
        viewModelScope.launch {
            val current = _activeBatch.value
            if (current == null || current.id != batchId) {
                val batch = repository.getBatchById(batchId)
                _activeBatch.value = batch
                _lastScan.value = batch?.let { repository.getLatestScanForBatch(it.id) }
            }
        }
    }

    fun openBatch(batchId: Int, onLoaded: () -> Unit = {}) {
        viewModelScope.launch {
            val batch = repository.getBatchById(batchId)
            _activeBatch.value = batch
            _lastScan.value = batch?.let { repository.getLatestScanForBatch(it.id) }
            onLoaded()
        }
    }

    fun setBatch(batch: Batch) {
        _activeBatch.value = batch
        viewModelScope.launch {
            val fresh = repository.getBatchById(batch.id)
            if (fresh != null) {
                _activeBatch.value = fresh
            }
            _lastScan.value = repository.getLatestScanForBatch(batch.id)
        }
    }

    fun observeBatch(batchId: Int): Flow<Batch?> = repository.observeBatchById(batchId)

    fun processScan(qrText: String) {
        val result = QRParser.parse(qrText)
        if (result == null) {
            viewModelScope.launch {
                _scanEvents.emit(ScanEvent.Error("Invalid QR Code: Missing SKU or Code"))
            }
            return
        }

        viewModelScope.launch {
            scanMutex.withLock {
                val currentBatch = _activeBatch.value ?: return@withLock
                val freshBatch = repository.getBatchById(currentBatch.id) ?: return@withLock
                _activeBatch.value = freshBatch

                if (freshBatch.status == "COMPLETED") {
                    _scanEvents.emit(ScanEvent.Error("Batch is completed. Reopen it to continue scanning."))
                    return@withLock
                }

                val candidate = Scan(
                    batchId = freshBatch.id,
                    sku = result.sku,
                    code = result.code
                )

                when (val insertResult = repository.tryInsertScan(candidate)) {
                    is ScanInsertResult.Inserted -> {
                        _lastScan.value = insertResult.scan
                        _scanEvents.emit(ScanEvent.Success(insertResult.scan))
                    }
                    is ScanInsertResult.Duplicate -> {
                        _scanEvents.emit(
                            ScanEvent.Duplicate(
                                sku = result.sku,
                                code = result.code,
                                originalTimestamp = insertResult.existingScan?.scannedAt
                            )
                        )
                    }
                }
            }
        }
    }

    fun undoLastScan() {
        viewModelScope.launch {
            scanMutex.withLock {
                val batch = _activeBatch.value ?: return@withLock
                val latest = repository.getLatestScanForBatch(batch.id) ?: return@withLock
                repository.deleteScanById(latest.id)
                _lastScan.value = repository.getLatestScanForBatch(batch.id)
                _scanEvents.emit(ScanEvent.Undone(latest.sku, latest.code))
            }
        }
    }

    fun getScans(batchId: Int) = repository.getScansForBatch(batchId)
    fun getAggregation(batchId: Int) = repository.getAggregationForBatch(batchId)
    fun getCount(batchId: Int) = repository.getCountForBatch(batchId)
    fun getDifferentCodesCount(batchId: Int) = repository.getDifferentCodesCountForBatch(batchId)

    fun finishBatch() {
        val batch = _activeBatch.value ?: return
        viewModelScope.launch {
            val completedAt = System.currentTimeMillis()
            repository.updateBatchStatus(batch.id, "COMPLETED", completedAt)
            _activeBatch.value = repository.getBatchById(batch.id)
        }
    }

    fun reopenBatch(batchId: Int, onReopened: () -> Unit = {}) {
        viewModelScope.launch {
            repository.updateBatchStatus(batchId, "ACTIVE", null)
            val reopened = repository.getBatchById(batchId)
            _activeBatch.value = reopened
            _lastScan.value = reopened?.let { repository.getLatestScanForBatch(it.id) }
            onReopened()
        }
    }

    fun renameBatch(batchId: Int, newName: String, newNotes: String) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            repository.renameBatch(batchId, cleanName, newNotes.trim())
            if (_activeBatch.value?.id == batchId) {
                _activeBatch.value = repository.getBatchById(batchId)
            }
        }
    }

    fun deleteBatch(batchId: Int, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteBatchById(batchId)
            if (_activeBatch.value?.id == batchId) {
                val nextActive = repository.getActiveBatch()
                _activeBatch.value = nextActive
                _lastScan.value = nextActive?.let { repository.getLatestScanForBatch(it.id) }
            }
            onDeleted()
        }
    }

    fun deleteScan(scan: Scan) {
        viewModelScope.launch {
            scanMutex.withLock {
                repository.deleteScan(scan)
                if (_activeBatch.value?.id == scan.batchId) {
                    _lastScan.value = repository.getLatestScanForBatch(scan.batchId)
                }
            }
        }
    }

    suspend fun getBackupData(): BackupData {
        return BackupData(
            batches = repository.getAllBatchesSync(),
            scans = repository.getAllScansSync()
        )
    }

    fun restoreBackup(backupData: BackupData) {
        viewModelScope.launch {
            repository.restoreData(backupData.batches, backupData.scans)
            val active = repository.getActiveBatch()
            _activeBatch.value = active
            _lastScan.value = active?.let { repository.getLatestScanForBatch(it.id) }
        }
    }
}

class FoamViewModelFactory(private val repository: FoamRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(FoamViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return FoamViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
