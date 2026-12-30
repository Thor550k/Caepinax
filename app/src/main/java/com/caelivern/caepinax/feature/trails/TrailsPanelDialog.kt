package com.caelivern.caepinax.feature.trails

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.caelivern.caepinax.core.designsystem.components.CaepinaxEmptyStateCard
import com.caelivern.caepinax.core.designsystem.components.CaepinaxOptionButton
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxStatusPill
import com.caelivern.caepinax.core.designsystem.components.CaepinaxTextField
import com.caelivern.caepinax.core.designsystem.icons.CartoGlyph
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.surface.caepinaxMapHudSurface
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxUnits
import com.caelivern.caepinax.core.designsystem.theme.SafeFontScope
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle
import com.caelivern.caepinax.core.location.UnitFormatter
import com.caelivern.caepinax.core.trails.engine.TrailDistanceCalculator
import com.caelivern.caepinax.core.trails.model.RecordingLocationTrust
import com.caelivern.caepinax.core.trails.model.TrailSession
import com.caelivern.caepinax.core.trails.model.TrailSessionStatus
import com.caelivern.caepinax.core.trails.model.TrailValidationConstants

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrailsPanelDialog(
    uiState: TrailRecordingUiState,
    onStartRecording: (String) -> Unit,
    onPauseRecording: () -> Unit,
    onResumeRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onResumeInterrupted: (String) -> Unit,
    onFinishInterrupted: (String) -> Unit,
    onToggleTrailOnMap: (String) -> Unit,
    onDeleteTrail: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    val units = LocalCaepinaxUnits.current
    var activeTab by rememberSaveable { mutableStateOf("recorder") }
    var nameInput by rememberSaveable { mutableStateOf("") }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }

    val pendingDeleteSession = pendingDeleteId?.let { id ->
        uiState.savedSessions.firstOrNull { it.id == id }
            ?: uiState.activeSession?.takeIf { it.id == id }
    }

    if (pendingDeleteSession != null) {
        Dialog(onDismissRequest = { pendingDeleteId = null }) {
            SafeFontScope {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .caepinaxMapHudSurface()
                        .padding(16.dp)
                        .testTag("trail_delete_confirm_dialog"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Delete Trail?",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.accentHeading
                    )
                    Text(
                        text = "Remove \"${pendingDeleteSession.name}\" and its recorded points from local storage? This cannot be undone.",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = tokens.secondaryInk
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        CaepinaxOptionButton(
                            text = "Cancel",
                            onClick = { pendingDeleteId = null },
                            modifier = Modifier.testTag("trail_delete_confirm_cancel")
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CaepinaxOptionButton(
                            text = "Delete",
                            selected = true,
                            onClick = {
                                onDeleteTrail(pendingDeleteSession.id)
                                pendingDeleteId = null
                            },
                            modifier = Modifier.testTag("trail_delete_confirm_yes")
                        )
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SafeFontScope {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 20.dp)
                    .heightIn(max = 620.dp)
                    .caepinaxMapHudSurface()
                    .padding(16.dp)
                    .testTag("trails_panel_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CartoGlyph(
                            symbol = CartoSymbol.Trail,
                            tint = tokens.accentGraphic,
                            size = 20.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Local Trail Recorder",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = tokens.accentHeading
                        )
                    }
                    CaepinaxOptionButton(
                        text = "Close",
                        onClick = onDismiss,
                        modifier = Modifier.testTag("trails_panel_close")
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CaepinaxOptionButton(
                        text = "Recorder",
                        selected = activeTab == "recorder",
                        onClick = { activeTab = "recorder" },
                        modifier = Modifier.testTag("trails_tab_recorder")
                    )
                    CaepinaxOptionButton(
                        text = "History (${uiState.savedSessions.size})",
                        selected = activeTab == "history",
                        onClick = { activeTab = "history" },
                        modifier = Modifier.testTag("trails_tab_history")
                    )
                }

                if (activeTab == "recorder") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CaepinaxStatusPill(
                            label = "Foreground-only · Stored locally · Never auto-recorded",
                            dotColor = tokens.accentText
                        )

                        // Interrupted session recovery cards
                        uiState.interruptedSessions.forEach { interrupted ->
                            CaepinaxPanel(
                                active = true,
                                modifier = Modifier.testTag("trail_interrupted_card_${interrupted.id}")
                            ) {
                                Text(
                                    text = "Interrupted Recording Found",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.telemetryWarning
                                )
                                Text(
                                    text = "${interrupted.name} · ${interrupted.pointCount} pts · ${
                                        UnitFormatter.formatDistance(interrupted.distanceMeters, units) ?: "0 m"
                                    }",
                                    style = tabularTelemetryStyle(fontSizeSp = 12f),
                                    color = tokens.primaryInk
                                )
                                Text(
                                    text = "Paused automatically after interruption. Choose Resume (starts a new segment) or Finish & Save.",
                                    fontSize = 12.sp,
                                    color = tokens.secondaryInk
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CaepinaxOptionButton(
                                        text = "Resume",
                                        selected = uiState.activeSession == null,
                                        enabled = uiState.activeSession == null,
                                        onClick = { onResumeInterrupted(interrupted.id) },
                                        modifier = Modifier.testTag("trail_recover_resume_${interrupted.id}")
                                    )
                                    CaepinaxOptionButton(
                                        text = "Finish & Save",
                                        onClick = { onFinishInterrupted(interrupted.id) },
                                        modifier = Modifier.testTag("trail_recover_finish_${interrupted.id}")
                                    )
                                    CaepinaxOptionButton(
                                        text = "Delete",
                                        onClick = { pendingDeleteId = interrupted.id },
                                        modifier = Modifier.testTag("trail_delete_${interrupted.id}")
                                    )
                                }
                            }
                        }

                        // Measured vs Derived Telemetry Card
                        CaepinaxPanel {
                            Text(
                                text = "GNSS & Sample Quality",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = tokens.primaryInk
                            )
                            val trustTint = when (uiState.locationTrust) {
                                RecordingLocationTrust.LIVE_READY -> tokens.telemetryLive
                                RecordingLocationTrust.DEGRADED_NOT_RECORDED,
                                RecordingLocationTrust.STALE_NOT_RECORDED -> tokens.telemetryWarning
                                RecordingLocationTrust.ACQUIRING -> tokens.accentText
                                RecordingLocationTrust.UNAVAILABLE,
                                RecordingLocationTrust.PERMISSION_DENIED -> tokens.telemetryError
                            }
                            CaepinaxStatusPill(
                                label = uiState.locationTrust.label,
                                dotColor = trustTint
                            )
                            val accText = uiState.currentAccuracyMeters?.let {
                                UnitFormatter.formatAccuracy(it, units)
                            } ?: "—"
                            val altText = uiState.currentAltitudeMeters?.let {
                                UnitFormatter.formatAltitude(it, units)
                            } ?: "—"
                            Text(
                                text = "Measured · Accuracy: $accText · Altitude: $altText",
                                style = tabularTelemetryStyle(fontSizeSp = 12f),
                                color = tokens.secondaryInk
                            )
                            if (uiState.activeSession != null) {
                                Text(
                                    text = "Last sample: ${uiState.lastSampleDecision.label} (skipped: ${uiState.rejectedSampleCount})",
                                    fontSize = 11.sp,
                                    color = tokens.secondaryInk,
                                    modifier = Modifier.testTag("trail_last_sample_decision")
                                )
                            }
                        }

                        val active = uiState.activeSession
                        if (active == null) {
                            CaepinaxPanel {
                                Text(
                                    text = "Start New Trail",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.accentHeading
                                )
                                CaepinaxTextField(
                                    label = "Trail Name (optional)",
                                    value = nameInput,
                                    onValueChange = { nameInput = it },
                                    placeholder = "Morning Ridge Loop",
                                    limit = TrailValidationConstants.TRAIL_NAME_MAX_LENGTH,
                                    modifier = Modifier.testTag("trail_name_input")
                                )
                                Text(
                                    text = "Only fresh, accurate live GNSS fixes are recorded. Leaving the app automatically pauses recording.",
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = tokens.secondaryInk
                                )
                                CaepinaxOptionButton(
                                    text = "Start Recording",
                                    selected = true,
                                    onClick = {
                                        onStartRecording(nameInput)
                                        nameInput = ""
                                    },
                                    modifier = Modifier.testTag("trail_start_button")
                                )
                            }
                        } else {
                            val isRecording = active.status == TrailSessionStatus.RECORDING
                            val distText = UnitFormatter.formatDistance(active.distanceMeters, units) ?: "0 m"
                            val gainText = active.elevationGainMeters?.let {
                                UnitFormatter.formatAltitude(it, units)
                            } ?: "—"

                            CaepinaxPanel(active = true) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = active.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.accentHeading,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    CaepinaxStatusPill(
                                        label = active.status.displayLabel,
                                        dotColor = if (isRecording) tokens.telemetryLive else tokens.telemetryWarning
                                    )
                                }

                                if (uiState.autoPausedInBackground) {
                                    Text(
                                        text = "Auto-paused when Caepinax left the foreground. Tap Resume to start a new segment.",
                                        fontSize = 12.sp,
                                        color = tokens.telemetryWarning,
                                        modifier = Modifier.testTag("trail_autopaused_notice")
                                    )
                                }

                                Text(
                                    text = TrailDistanceCalculator.formatDuration(uiState.elapsedActiveMs),
                                    style = tabularTelemetryStyle(fontSizeSp = 28f, fontWeight = FontWeight.Bold),
                                    color = tokens.primaryInk,
                                    modifier = Modifier.testTag("trail_elapsed_readout")
                                )
                                Text(
                                    text = "Derived · Distance: $distText · Gain: $gainText",
                                    style = tabularTelemetryStyle(fontSizeSp = 12f),
                                    color = tokens.accentText,
                                    modifier = Modifier.testTag("trail_distance_readout")
                                )
                                Text(
                                    text = "Points: ${active.pointCount} · Segments: ${active.segmentCount}",
                                    style = tabularTelemetryStyle(fontSizeSp = 12f),
                                    color = tokens.secondaryInk,
                                    modifier = Modifier.testTag("trail_points_readout")
                                )

                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (isRecording) {
                                        CaepinaxOptionButton(
                                            text = "Pause",
                                            onClick = onPauseRecording,
                                            modifier = Modifier.testTag("trail_pause_button")
                                        )
                                    } else {
                                        CaepinaxOptionButton(
                                            text = "Resume",
                                            selected = true,
                                            onClick = onResumeRecording,
                                            modifier = Modifier.testTag("trail_resume_button")
                                        )
                                    }
                                    CaepinaxOptionButton(
                                        text = "Stop & Save",
                                        selected = isRecording,
                                        onClick = onStopRecording,
                                        modifier = Modifier.testTag("trail_stop_button")
                                    )
                                }
                            }
                        }

                        uiState.statusMessage?.let { msg ->
                            Text(
                                text = msg,
                                fontSize = 11.sp,
                                color = tokens.secondaryInk
                            )
                        }
                    }
                } else {
                    if (uiState.savedSessions.isEmpty()) {
                        CaepinaxEmptyStateCard(
                            symbol = CartoSymbol.Trail,
                            title = "No Recorded Trails",
                            description = "Start a foreground recording on the Recorder tab to save a local trail on this device.",
                            modifier = Modifier.testTag("trail_history_empty")
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .testTag("trail_history_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = uiState.savedSessions,
                                key = { "trail_${it.id}" }
                            ) { session ->
                                TrailHistoryCard(
                                    session = session,
                                    isVisibleOnMap = session.id in uiState.visibleTrailIds,
                                    onToggleMap = { onToggleTrailOnMap(session.id) },
                                    onResumeInterrupted = { onResumeInterrupted(session.id) },
                                    onFinishInterrupted = { onFinishInterrupted(session.id) },
                                    onDelete = { pendingDeleteId = session.id },
                                    canResumeInterrupted = uiState.activeSession == null
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrailHistoryCard(
    session: TrailSession,
    isVisibleOnMap: Boolean,
    onToggleMap: () -> Unit,
    onResumeInterrupted: () -> Unit,
    onFinishInterrupted: () -> Unit,
    onDelete: () -> Unit,
    canResumeInterrupted: Boolean
) {
    val tokens = LocalCaepinaxTheme.current
    val units = LocalCaepinaxUnits.current
    val distText = UnitFormatter.formatDistance(session.distanceMeters, units) ?: "0 m"
    val durText = TrailDistanceCalculator.formatDuration(session.activeDurationMs)
    val gainText = session.elevationGainMeters?.let { UnitFormatter.formatAltitude(it, units) } ?: "—"
    val statusTint = when (session.status) {
        TrailSessionStatus.RECORDING -> tokens.telemetryLive
        TrailSessionStatus.PAUSED,
        TrailSessionStatus.INTERRUPTED -> tokens.telemetryWarning
        TrailSessionStatus.COMPLETED -> tokens.accentText
    }

    CaepinaxPanel(
        active = isVisibleOnMap,
        modifier = Modifier.testTag("trail_history_card_${session.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = session.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = tokens.accentHeading,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            CaepinaxStatusPill(label = session.status.displayLabel, dotColor = statusTint)
        }
        Text(
            text = "$distText · $durText · ${session.pointCount} pts · ${session.segmentCount} seg · Gain: $gainText",
            style = tabularTelemetryStyle(fontSizeSp = 11f),
            color = tokens.secondaryInk
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CaepinaxOptionButton(
                text = if (isVisibleOnMap) "Hide on Map" else "Show on Map",
                selected = isVisibleOnMap,
                onClick = onToggleMap,
                modifier = Modifier.testTag("trail_toggle_map_${session.id}")
            )
            if (session.status == TrailSessionStatus.INTERRUPTED) {
                CaepinaxOptionButton(
                    text = "Resume",
                    enabled = canResumeInterrupted,
                    onClick = onResumeInterrupted,
                    modifier = Modifier.testTag("trail_history_resume_${session.id}")
                )
                CaepinaxOptionButton(
                    text = "Finish",
                    onClick = onFinishInterrupted,
                    modifier = Modifier.testTag("trail_history_finish_${session.id}")
                )
            }
            CaepinaxOptionButton(
                text = "Delete",
                onClick = onDelete,
                modifier = Modifier.testTag("trail_delete_${session.id}")
            )
        }
    }
}
