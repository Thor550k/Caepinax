package com.caelivern.caepinax.feature.trails

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.MonotonicClock
import com.caelivern.caepinax.core.location.displaySampleOrNull
import com.caelivern.caepinax.core.offline.GeoBounds
import com.caelivern.caepinax.core.trails.data.TrailRepository
import com.caelivern.caepinax.core.trails.engine.TrackPointAcceptancePolicy
import com.caelivern.caepinax.core.trails.engine.TrailRecordingStateMachine
import com.caelivern.caepinax.core.trails.model.RecordingLocationTrust
import com.caelivern.caepinax.core.trails.model.TrackPoint
import com.caelivern.caepinax.core.trails.model.TrackSampleDecision
import com.caelivern.caepinax.core.trails.model.TrailDetail
import com.caelivern.caepinax.core.trails.model.TrailRecordingConfig
import com.caelivern.caepinax.core.trails.model.TrailSession
import com.caelivern.caepinax.core.trails.model.TrailSessionStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

data class TrailRecordingUiState(
    val activeSession: TrailSession? = null,
    val activePoints: List<TrackPoint> = emptyList(),
    val elapsedActiveMs: Long = 0L,
    val locationTrust: RecordingLocationTrust = RecordingLocationTrust.UNAVAILABLE,
    val currentAccuracyMeters: Float? = null,
    val currentAltitudeMeters: Double? = null,
    val lastSampleDecision: TrackSampleDecision = TrackSampleDecision.NONE,
    val rejectedSampleCount: Int = 0,
    val autoPausedInBackground: Boolean = false,
    val interruptedSessions: List<TrailSession> = emptyList(),
    val savedSessions: List<TrailSession> = emptyList(),
    val visibleTrailIds: Set<String> = emptySet(),
    val visibleTrailDetails: Map<String, TrailDetail> = emptyMap(),
    val statusMessage: String? = null
)

/**
 * ViewModel for local, user-initiated, foreground-only trail recording.
 *
 * Guarantees:
 * - Never starts recording automatically.
 * - Immediately pauses when the app leaves the foreground ([onAppBackgrounded]).
 * - Recovers orphaned `RECORDING` sessions on init as `INTERRUPTED` without auto-resuming.
 * - Tracks monotonic active duration using [MonotonicClock].
 */
class TrailRecordingViewModel(
    private val repository: TrailRepository,
    private val clock: MonotonicClock,
    private val wallClockMs: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() }
) : ViewModel() {

    private val machine = TrailRecordingStateMachine(clock)
    private var lastLocationState: LocationState = LocationState.Unavailable(
        com.caelivern.caepinax.core.location.UnavailableReason.COLD_START_NO_FIX,
        null
    )
    private var tickerJob: Job? = null

    private val _uiState = MutableStateFlow(TrailRecordingUiState())
    val uiState: StateFlow<TrailRecordingUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val recovered = repository.recoverInterruptedSessions(wallClockMs())
            if (recovered > 0) {
                _uiState.update {
                    it.copy(statusMessage = "Previous recording interrupted and paused safely.")
                }
            }
        }
        viewModelScope.launch {
            repository.observeSessions().collect { sessions ->
                val activeId = machine.currentSession()?.id
                val interrupted = sessions.filter { it.status == TrailSessionStatus.INTERRUPTED && it.id != activeId }
                val saved = sessions.filter { it.id != activeId }
                val validIds = sessions.map { it.id }.toSet()
                _uiState.update { current ->
                    val retainedVisible = current.visibleTrailIds.intersect(validIds)
                    val retainedDetails = current.visibleTrailDetails.filterKeys { it in retainedVisible }
                    current.copy(
                        interruptedSessions = interrupted,
                        savedSessions = saved,
                        visibleTrailIds = retainedVisible,
                        visibleTrailDetails = retainedDetails
                    )
                }
            }
        }
    }

    fun updateConfig(accuracyThresholdMeters: Int) {
        machine.updateConfig(
            TrailRecordingConfig(
                maxAccuracyMeters = accuracyThresholdMeters.coerceIn(10, 100).toFloat()
            )
        )
    }

    fun onLocationStateChanged(state: LocationState) {
        lastLocationState = state
        val trust = TrackPointAcceptancePolicy.classifyLocationTrust(state)
        val liveSample = (state as? LocationState.LiveFix)?.sample
        val fallbackSample = state.displaySampleOrNull()

        val active = machine.currentSession()
        if (active?.status == TrailSessionStatus.RECORDING) {
            val accepted = machine.evaluateAndAppend(state, wallClockMs())
            if (accepted != null) {
                viewModelScope.launch {
                    repository.appendPointAndUpdateSession(accepted.point, accepted.updatedSession)
                }
            }
            syncMachineToUi(
                locationTrust = trust,
                accuracyMeters = liveSample?.accuracyMeters ?: fallbackSample?.accuracyMeters,
                altitudeMeters = liveSample?.altitudeMeters ?: fallbackSample?.altitudeMeters
            )
        } else {
            _uiState.update {
                it.copy(
                    locationTrust = trust,
                    currentAccuracyMeters = liveSample?.accuracyMeters ?: fallbackSample?.accuracyMeters,
                    currentAltitudeMeters = liveSample?.altitudeMeters ?: fallbackSample?.altitudeMeters
                )
            }
        }
    }

    fun startRecording(nameInput: String = "") {
        if (machine.currentSession() != null) return
        val created = machine.startNew(
            id = idGenerator(),
            nameInput = nameInput,
            nowEpochMs = wallClockMs()
        )
        viewModelScope.launch {
            repository.createSession(created)
        }
        startTicker()
        syncMachineToUi(statusMessage = "Recording started (foreground-only)")
        // Evaluate current state immediately only if a fresh LiveFix is already available.
        if (lastLocationState is LocationState.LiveFix) {
            onLocationStateChanged(lastLocationState)
        }
    }

    fun pauseRecording(fromBackground: Boolean = false) {
        val paused = machine.pause(wallClockMs(), fromBackground = fromBackground) ?: return
        stopTicker()
        viewModelScope.launch {
            repository.updateSession(paused)
        }
        syncMachineToUi(
            statusMessage = if (fromBackground) {
                "Auto-paused when leaving foreground. Resume explicitly when ready."
            } else {
                "Recording paused"
            }
        )
    }

    fun resumeRecording() {
        val resumed = machine.resume(wallClockMs()) ?: return
        viewModelScope.launch {
            repository.updateSession(resumed)
        }
        startTicker()
        syncMachineToUi(statusMessage = "Recording resumed — new segment started")
    }

    fun stopRecording() {
        val finished = machine.stop(wallClockMs()) ?: return
        stopTicker()
        viewModelScope.launch {
            repository.updateSession(finished)
            val detail = repository.getTrailDetail(finished.id)
            if (detail != null && detail.points.size >= 2) {
                _uiState.update { cur ->
                    cur.copy(
                        visibleTrailIds = cur.visibleTrailIds + finished.id,
                        visibleTrailDetails = cur.visibleTrailDetails + (finished.id to detail)
                    )
                }
            }
        }
        syncMachineToUi(statusMessage = "Saved trail: ${finished.name}")
    }

    fun resumeInterruptedSession(trailId: String) {
        if (machine.currentSession() != null) return
        viewModelScope.launch {
            val detail = repository.getTrailDetail(trailId) ?: return@launch
            val resumed = machine.resumeInterrupted(detail, wallClockMs())
            repository.updateSession(resumed)
            startTicker()
            syncMachineToUi(statusMessage = "Resumed interrupted trail — new segment started")
        }
    }

    fun finishInterruptedSession(trailId: String) {
        viewModelScope.launch {
            val detail = repository.getTrailDetail(trailId) ?: return@launch
            val finished = detail.session.copy(
                status = TrailSessionStatus.COMPLETED,
                updatedAtEpochMs = wallClockMs(),
                endedAtEpochMs = wallClockMs()
            )
            repository.updateSession(finished)
            _uiState.update { it.copy(statusMessage = "Saved interrupted trail: ${finished.name}") }
        }
    }

    fun toggleTrailVisibleOnMap(trailId: String, onBoundsLoaded: (GeoBounds) -> Unit = {}) {
        val currentlyVisible = trailId in _uiState.value.visibleTrailIds
        if (currentlyVisible) {
            _uiState.update { cur ->
                cur.copy(
                    visibleTrailIds = cur.visibleTrailIds - trailId,
                    visibleTrailDetails = cur.visibleTrailDetails - trailId
                )
            }
        } else {
            viewModelScope.launch {
                val detail = repository.getTrailDetail(trailId) ?: return@launch
                _uiState.update { cur ->
                    cur.copy(
                        visibleTrailIds = cur.visibleTrailIds + trailId,
                        visibleTrailDetails = cur.visibleTrailDetails + (trailId to detail)
                    )
                }
                detail.boundsOrNull()?.let(onBoundsLoaded)
            }
        }
    }

    fun deleteTrail(trailId: String) {
        val wasActive = machine.currentSession()?.id == trailId
        if (wasActive) {
            stopTicker()
            machine.clearIfMatches(trailId)
        }
        viewModelScope.launch {
            repository.deleteTrail(trailId)
            _uiState.update { cur ->
                cur.copy(
                    activeSession = if (wasActive) null else cur.activeSession,
                    activePoints = if (wasActive) emptyList() else cur.activePoints,
                    elapsedActiveMs = if (wasActive) 0L else cur.elapsedActiveMs,
                    visibleTrailIds = cur.visibleTrailIds - trailId,
                    visibleTrailDetails = cur.visibleTrailDetails - trailId,
                    statusMessage = "Trail deleted"
                )
            }
        }
    }

    fun onAppBackgrounded() {
        if (machine.currentSession()?.status == TrailSessionStatus.RECORDING) {
            pauseRecording(fromBackground = true)
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (isActive && machine.currentSession()?.status == TrailSessionStatus.RECORDING) {
                delay(1000L)
                _uiState.update {
                    it.copy(elapsedActiveMs = machine.currentElapsedActiveMs())
                }
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun syncMachineToUi(
        locationTrust: RecordingLocationTrust? = null,
        accuracyMeters: Float? = _uiState.value.currentAccuracyMeters,
        altitudeMeters: Double? = _uiState.value.currentAltitudeMeters,
        statusMessage: String? = _uiState.value.statusMessage
    ) {
        _uiState.update { cur ->
            cur.copy(
                activeSession = machine.currentSession(),
                activePoints = machine.currentPoints(),
                elapsedActiveMs = machine.currentElapsedActiveMs(),
                locationTrust = locationTrust ?: cur.locationTrust,
                currentAccuracyMeters = accuracyMeters,
                currentAltitudeMeters = altitudeMeters,
                lastSampleDecision = machine.lastSampleDecision,
                rejectedSampleCount = machine.rejectedSampleCount,
                autoPausedInBackground = machine.autoPausedInBackground,
                statusMessage = statusMessage
            )
        }
    }

    override fun onCleared() {
        stopTicker()
        super.onCleared()
    }

    class Factory(
        private val repository: TrailRepository,
        private val clock: MonotonicClock
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TrailRecordingViewModel(repository, clock) as T
        }
    }
}
