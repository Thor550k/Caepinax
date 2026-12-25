package com.caelivern.caepinax.feature.waypoints

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.location.CoordinateFormatterRegistry
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.displaySampleOrNull
import com.caelivern.caepinax.core.waypoints.data.WaypointRepository
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointColor
import com.caelivern.caepinax.core.waypoints.model.WaypointFilter
import com.caelivern.caepinax.core.waypoints.model.WaypointFilterEngine
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import com.caelivern.caepinax.core.waypoints.model.WaypointSortOrder
import com.caelivern.caepinax.core.waypoints.model.WaypointValidationResult
import com.caelivern.caepinax.core.waypoints.model.WaypointValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface WaypointSaveOutcome {
    data class Saved(val waypoint: Waypoint) : WaypointSaveOutcome
    data class Rejected(val errors: List<String>) : WaypointSaveOutcome
}

private data class LocalUiOverrides(
    val undoCandidate: Waypoint? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class WaypointsViewModel(
    private val repository: WaypointRepository,
    private val preferencesStore: CaepinaxPreferencesStore,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() }
) : ViewModel() {

    private val filterFlow = MutableStateFlow(WaypointFilter())
    private val referencePointFlow = MutableStateFlow<GeoPoint?>(null)
    private val overridesFlow = MutableStateFlow(LocalUiOverrides())

    private val activeIdFlow = preferencesStore.snapshotFlow
        .map { it.activeWaypointId }
        .distinctUntilChanged()

    private val baseDataFlow = combine(
        repository.observeWaypoints()
            .catch { error ->
                overridesFlow.update { it.copy(errorMessage = error.message ?: "Unable to read local waypoints.") }
                emit(emptyList())
            },
        repository.observeCollections()
            .catch { emit(emptyList()) },
        activeIdFlow
    ) { waypoints, collections, activeId ->
        Triple(waypoints, collections, activeId)
    }

    val uiState: StateFlow<WaypointsUiState> = combine(
        baseDataFlow,
        filterFlow,
        referencePointFlow,
        overridesFlow
    ) { (waypoints, collections, activeId), filter, refPoint, overrides ->
        val validActiveId = activeId?.takeIf { id -> waypoints.any { it.id == id } }
        WaypointsUiState(
            isLoading = false,
            allWaypoints = waypoints,
            filteredWaypoints = WaypointFilterEngine.apply(waypoints, filter, refPoint),
            collections = collections,
            filter = filter,
            activeWaypointId = validActiveId,
            undoCandidate = overrides.undoCandidate,
            statusMessage = overrides.statusMessage,
            errorMessage = overrides.errorMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = WaypointsUiState(isLoading = true)
    )

    fun updateReferencePoint(point: GeoPoint?) {
        referencePointFlow.value = point
    }

    fun updateSearchQuery(query: String) {
        filterFlow.update { it.copy(searchQuery = query) }
    }

    fun selectCollection(collection: String?) {
        filterFlow.update { it.copy(collection = collection) }
    }

    fun selectIconFilter(icon: WaypointIcon?) {
        filterFlow.update { it.copy(icon = icon) }
    }

    fun toggleFavoritesOnly() {
        filterFlow.update { it.copy(favoritesOnly = !it.favoritesOnly) }
    }

    fun selectSortOrder(sortOrder: WaypointSortOrder) {
        filterFlow.update { it.copy(sortOrder = sortOrder) }
    }

    fun clearFilters() {
        filterFlow.value = WaypointFilter()
    }

    suspend fun saveFromGps(
        rawName: String,
        rawDescription: String,
        rawNotes: String,
        rawCollection: String,
        color: WaypointColor,
        icon: WaypointIcon,
        isFavorite: Boolean,
        locationState: LocationState,
        confirmNonLiveGps: Boolean
    ): WaypointSaveOutcome {
        val sample = locationState.displaySampleOrNull()
            ?: return WaypointSaveOutcome.Rejected(
                listOf("No GPS position is currently available. Wait for a fix or use Manual Entry.")
            )
        val isLive = locationState is LocationState.LiveFix
        if (!isLive && !confirmNonLiveGps) {
            return WaypointSaveOutcome.Rejected(
                listOf("Confirm that you want to save this degraded, stale, or cached location.")
            )
        }
        val ts = nowMs()
        val result = WaypointValidator.validateDraft(
            id = idGenerator(),
            rawName = rawName,
            rawDescription = rawDescription,
            rawNotes = rawNotes,
            latitude = sample.point.latitude,
            longitude = sample.point.longitude,
            altitudeMeters = sample.altitudeMeters,
            horizontalAccuracyMeters = sample.accuracyMeters,
            provenance = WaypointProvenance.GPS_CAPTURED,
            createdAtEpochMs = ts,
            updatedAtEpochMs = ts,
            color = color,
            icon = icon,
            rawCollection = rawCollection,
            isFavorite = isFavorite
        )
        return persistValidationResult(result, "Saved waypoint")
    }

    suspend fun saveManual(
        editingId: String?,
        rawName: String,
        rawDescription: String,
        rawNotes: String,
        rawCoordinateInput: String,
        rawAltitudeInput: String,
        rawCollection: String,
        color: WaypointColor,
        icon: WaypointIcon,
        isFavorite: Boolean,
        existingCreatedAtMs: Long? = null,
        existingProvenance: WaypointProvenance = WaypointProvenance.MANUAL_ENTRY,
        existingAccuracyMeters: Float? = null
    ): WaypointSaveOutcome {
        val parsedPoint = CoordinateFormatterRegistry.Default.parseAny(rawCoordinateInput)
            ?: return WaypointSaveOutcome.Rejected(
                listOf("Enter valid coordinates in DD, DMS, or DDM format (e.g., 37.86510, -119.53833).")
            )

        val altText = rawAltitudeInput.trim()
        val parsedAltitude: Double? = if (altText.isEmpty()) {
            null
        } else {
            val value = altText.toDoubleOrNull()
            if (value == null || !value.isFinite()) {
                return WaypointSaveOutcome.Rejected(listOf("Altitude must be a valid finite number in meters."))
            }
            value
        }

        val ts = nowMs()
        val createdAt = existingCreatedAtMs ?: ts
        val result = WaypointValidator.validateDraft(
            id = editingId ?: idGenerator(),
            rawName = rawName,
            rawDescription = rawDescription,
            rawNotes = rawNotes,
            latitude = parsedPoint.latitude,
            longitude = parsedPoint.longitude,
            altitudeMeters = parsedAltitude,
            horizontalAccuracyMeters = if (editingId != null) existingAccuracyMeters else null,
            provenance = if (editingId != null) existingProvenance else WaypointProvenance.MANUAL_ENTRY,
            createdAtEpochMs = createdAt,
            updatedAtEpochMs = ts,
            color = color,
            icon = icon,
            rawCollection = rawCollection,
            isFavorite = isFavorite
        )
        val message = if (editingId != null) "Updated waypoint" else "Saved waypoint"
        return persistValidationResult(result, message)
    }

    private suspend fun persistValidationResult(
        result: WaypointValidationResult,
        label: String
    ): WaypointSaveOutcome = when (result) {
        is WaypointValidationResult.Invalid -> WaypointSaveOutcome.Rejected(result.errors)
        is WaypointValidationResult.Valid -> {
            runCatching {
                repository.save(result.waypoint)
            }.fold(
                onSuccess = { saved ->
                    overridesFlow.update { it.copy(statusMessage = "$label \"${saved.name}\".", errorMessage = null) }
                    WaypointSaveOutcome.Saved(saved)
                },
                onFailure = { error ->
                    val msg = error.message ?: "Failed to save waypoint locally."
                    overridesFlow.update { it.copy(errorMessage = msg) }
                    WaypointSaveOutcome.Rejected(listOf(msg))
                }
            )
        }
    }

    fun duplicateWaypoint(id: String) {
        viewModelScope.launch {
            runCatching {
                repository.duplicate(id, nowMs = nowMs())
            }.onSuccess { copy ->
                if (copy != null) {
                    overridesFlow.update { it.copy(statusMessage = "Duplicated as \"${copy.name}\".", errorMessage = null) }
                }
            }.onFailure { error ->
                overridesFlow.update { it.copy(errorMessage = error.message ?: "Unable to duplicate waypoint.") }
            }
        }
    }

    fun toggleFavorite(waypoint: Waypoint) {
        viewModelScope.launch {
            runCatching {
                repository.setFavorite(waypoint.id, !waypoint.isFavorite, nowMs = nowMs())
            }.onFailure { error ->
                overridesFlow.update { it.copy(errorMessage = error.message ?: "Unable to update favorite status.") }
            }
        }
    }

    fun deleteWaypoint(id: String) {
        viewModelScope.launch {
            runCatching {
                val deleted = repository.delete(id)
                if (deleted != null) {
                    if (preferencesStore.snapshotFlow.first().activeWaypointId == id) {
                        preferencesStore.setActiveWaypointId(null)
                    }
                    overridesFlow.update {
                        it.copy(
                            undoCandidate = deleted,
                            statusMessage = "Deleted \"${deleted.name}\".",
                            errorMessage = null
                        )
                    }
                }
            }.onFailure { error ->
                overridesFlow.update { it.copy(errorMessage = error.message ?: "Unable to delete waypoint.") }
            }
        }
    }

    fun undoDelete() {
        val candidate = overridesFlow.value.undoCandidate ?: return
        viewModelScope.launch {
            runCatching {
                repository.restore(candidate)
            }.onSuccess { restored ->
                overridesFlow.update {
                    it.copy(
                        undoCandidate = null,
                        statusMessage = "Restored \"${restored.name}\".",
                        errorMessage = null
                    )
                }
            }.onFailure { error ->
                overridesFlow.update { it.copy(errorMessage = error.message ?: "Unable to restore waypoint.") }
            }
        }
    }

    fun dismissUndo() {
        overridesFlow.update { it.copy(undoCandidate = null) }
    }

    fun clearStatusMessage() {
        overridesFlow.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun setActiveDestination(waypointId: String?) {
        viewModelScope.launch {
            runCatching {
                preferencesStore.setActiveWaypointId(waypointId)
            }.onFailure { error ->
                overridesFlow.update { it.copy(errorMessage = error.message ?: "Unable to update active destination.") }
            }
        }
    }

    class Factory(
        private val repository: WaypointRepository,
        private val preferencesStore: CaepinaxPreferencesStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(WaypointsViewModel::class.java))
            return WaypointsViewModel(repository, preferencesStore) as T
        }
    }
}
