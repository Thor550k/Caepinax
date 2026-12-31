package com.caelivern.caepinax.feature.offline

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.caelivern.caepinax.core.offline.OfflineRegion
import com.caelivern.caepinax.core.offline.OfflineRegionRepository
import com.caelivern.caepinax.core.offline.RegionImportProgress
import com.caelivern.caepinax.core.offline.RegionImportResult
import com.caelivern.caepinax.core.offline.RegionIntegrityCheckResult
import com.caelivern.caepinax.core.offline.StorageSummary
import com.caelivern.caepinax.core.offline.TrustedSigningKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

class OfflineRegionsViewModel(
    private val repository: OfflineRegionRepository
) : ViewModel() {

    val regions: StateFlow<List<OfflineRegion>> = repository.observeRegions()
    val importProgress: StateFlow<RegionImportProgress?> = repository.observeImportProgress()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repository.cleanupStaleStaging()
        }
    }

    fun storageSummary(): StorageSummary = repository.storageSummary()

    fun resolveRegionFile(region: OfflineRegion): File = repository.resolveRegionFile(region)

    fun trustedKeys(): List<TrustedSigningKey> = repository.trustedKeys()

    fun verifyRegion(id: String) {
        _errorMessage.value = null
        _statusMessage.value = null
        viewModelScope.launch {
            when (val res = repository.verifyInstalledRegion(id)) {
                is RegionIntegrityCheckResult.Verified -> {
                    _statusMessage.value = "Integrity OK (${res.state.displayLabel}): ${res.detail}"
                }
                is RegionIntegrityCheckResult.Failed -> {
                    _errorMessage.value = "${res.error.userTitle}: ${res.detail}"
                }
            }
        }
    }

    fun importBundledSignedSample(context: Context) {
        val appCtx = context.applicationContext
        _errorMessage.value = null
        _statusMessage.value = null
        viewModelScope.launch {
            val sizeHint = runCatching {
                appCtx.assets.openFd(SIGNED_SAMPLE_ASSET_PATH).use { it.length }
            }.getOrNull()
            handleResult(
                repository.importFromStream(
                    suggestedName = "Sample Basin (Signed Test)",
                    contentSizeHint = sizeHint,
                    openStream = { appCtx.assets.open(SIGNED_SAMPLE_ASSET_PATH) },
                    isBundledSample = true
                )
            )
        }
    }

    fun importFromSafUri(context: Context, uri: Uri) {
        val resolver = context.contentResolver
        var displayName = "Imported Region"
        var sizeHint: Long? = null
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !c.isNull(nameIdx)) displayName = c.getString(nameIdx)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) sizeHint = c.getLong(sizeIdx)
                }
            }
        }
        _errorMessage.value = null
        _statusMessage.value = null
        viewModelScope.launch {
            handleResult(
                repository.importFromStream(
                    suggestedName = displayName,
                    contentSizeHint = sizeHint,
                    openStream = { resolver.openInputStream(uri) },
                    isBundledSample = false
                )
            )
        }
    }

    fun importBundledSample(context: Context) {
        val appCtx = context.applicationContext
        _errorMessage.value = null
        _statusMessage.value = null
        viewModelScope.launch {
            val sizeHint = runCatching {
                appCtx.assets.openFd(SAMPLE_ASSET_PATH).use { it.length }
            }.getOrNull()
            handleResult(
                repository.importFromStream(
                    suggestedName = "Caepinax Sample Basin (Synthetic)",
                    contentSizeHint = sizeHint,
                    openStream = { appCtx.assets.open(SAMPLE_ASSET_PATH) },
                    isBundledSample = true
                )
            )
        }
    }

    fun cancelImport() {
        repository.cancelActiveImport()
    }

    fun setEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.setEnabled(id, enabled)
        }
    }

    fun rename(id: String, newName: String) {
        viewModelScope.launch {
            if (repository.rename(id, newName)) {
                _statusMessage.value = "Region renamed."
            }
        }
    }

    fun movePriority(id: String, moveUp: Boolean) {
        viewModelScope.launch {
            repository.movePriority(id, moveUp)
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            if (repository.delete(id)) {
                _statusMessage.value = "Region deleted. Waypoints, trails, and map settings were preserved."
            }
        }
    }

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }

    private fun handleResult(result: RegionImportResult) {
        when (result) {
            is RegionImportResult.Success -> {
                _statusMessage.value = "Imported \"${result.region.displayName}\" (${result.region.verificationState.displayLabel}, ${result.region.vectorLayers.size} layers)."
            }
            is RegionImportResult.Cancelled -> {
                _statusMessage.value = "Import cancelled. Existing regions were preserved."
            }
            is RegionImportResult.Failed -> {
                _errorMessage.value = "${result.error.userTitle}: ${result.message}"
            }
        }
    }

    class Factory(
        private val repository: OfflineRegionRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OfflineRegionsViewModel(repository) as T
        }
    }

    companion object {
        const val SAMPLE_ASSET_PATH = "map/sample_offline_region.pmtiles"
        const val SIGNED_SAMPLE_ASSET_PATH = "map/sample_signed_region.caepack"
    }
}
