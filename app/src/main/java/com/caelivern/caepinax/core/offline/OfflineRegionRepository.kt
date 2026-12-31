package com.caelivern.caepinax.core.offline

import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.InputStream

interface AvailableSpaceProvider {
    fun usableSpaceBytes(dir: File): Long
}

interface OfflineRegionRepository {
    fun observeRegions(): StateFlow<List<OfflineRegion>>
    fun observeImportProgress(): StateFlow<RegionImportProgress?>
    fun storageSummary(): StorageSummary
    suspend fun importFromStream(
        suggestedName: String,
        contentSizeHint: Long?,
        openStream: () -> InputStream?,
        isBundledSample: Boolean = false
    ): RegionImportResult
    fun cancelActiveImport()
    suspend fun setEnabled(id: String, enabled: Boolean): Boolean
    suspend fun rename(id: String, newName: String): Boolean
    suspend fun movePriority(id: String, moveUp: Boolean): Boolean
    suspend fun delete(id: String): Boolean
    fun resolveRegionFile(region: OfflineRegion): File
    suspend fun cleanupStaleStaging()
    fun trustedKeys(): List<TrustedSigningKey>
    suspend fun verifyInstalledRegion(id: String): RegionIntegrityCheckResult
}
