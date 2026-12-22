package com.caelivern.caepinax.feature.location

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.caelivern.caepinax.core.designsystem.components.CaepinaxOptionButton
import com.caelivern.caepinax.core.designsystem.components.CaepinaxStatusPill
import com.caelivern.caepinax.core.designsystem.surface.caepinaxMapHudSurface
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxThemeTokens
import com.caelivern.caepinax.core.designsystem.theme.CoordinateFormat
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.SafeFontScope
import com.caelivern.caepinax.core.designsystem.theme.UnitSystem
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle
import com.caelivern.caepinax.core.location.LocationEnvironment
import com.caelivern.caepinax.core.location.LocationPermissionState
import com.caelivern.caepinax.core.location.LocationPresentation
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.StatusTone
import com.caelivern.caepinax.core.location.UnavailableReason

fun statusToneColor(tone: StatusTone, tokens: CaepinaxThemeTokens): Color = when (tone) {
    StatusTone.LIVE -> tokens.telemetryLive
    StatusTone.WARNING -> tokens.telemetryWarning
    StatusTone.ACQUIRING -> tokens.telemetryAcquiring
    StatusTone.ERROR -> tokens.telemetryError
}

/** Real GPS availability pill. Retained in Immersive Map Mode. Never labels non-live data as live. */
@Composable
fun GpsStatusPill(
    state: LocationState,
    units: UnitSystem,
    modifier: Modifier = Modifier,
    useMapHudSurface: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val tokens = LocalCaepinaxTheme.current
    val presentation = LocationPresentation.status(state, units)
    CaepinaxStatusPill(
        label = presentation.label,
        dotColor = statusToneColor(presentation.tone, tokens),
        useMapHudSurface = useMapHudSurface,
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = "GPS status: ${presentation.label}" }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GpsTelemetryContent(
    state: LocationState,
    units: UnitSystem,
    format: CoordinateFormat,
    modifier: Modifier = Modifier,
    environment: LocationEnvironment = LocalCaepinaxLocationEnvironment.current
) {
    val tokens = LocalCaepinaxTheme.current
    val actions = LocalCaepinaxLocationActions.current
    val presentation = LocationPresentation.status(state, units)
    val view = LocationPresentation.telemetry(state, units, format)
    val toneColor = statusToneColor(presentation.tone, tokens)
    val unavailable = LocationPresentation.UNAVAILABLE

    SafeFontScope {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = presentation.label,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = toneColor,
                modifier = Modifier.testTag("gps_detail_headline")
            )
            Text(
                text = presentation.explanation,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = tokens.secondaryInk,
                modifier = Modifier.testTag("gps_detail_explanation")
            )

            val qualifier = view.qualifier
            Text(
                text = if (qualifier != null) "Position ($qualifier · ${format.code})" else "Position (${format.code})",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.accentText
            )
            Text(
                text = view.coordinate ?: unavailable,
                style = tabularTelemetryStyle(fontSizeSp = 15f, fontWeight = FontWeight.Bold),
                color = tokens.primaryInk,
                modifier = Modifier.testTag("gps_detail_coordinate")
            )

            TelemetryRow("Accuracy", view.accuracy ?: unavailable, "accuracy")
            TelemetryRow("Altitude", view.altitude ?: unavailable, "altitude")
            TelemetryRow("Speed", view.speed ?: unavailable, "speed")
            TelemetryRow("GNSS course (motion)", view.course ?: unavailable, "course")
            Text(
                text = "GNSS course is the direction you are travelling, derived from GNSS movement. It is not the device compass heading.",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = tokens.secondaryInk,
                modifier = Modifier.testTag("gps_course_disclaimer")
            )
            TelemetryRow("Fix age", view.fixAge ?: unavailable, "age")
            TelemetryRow("Satellites", view.satellites ?: unavailable, "satellites")
            TelemetryRow("Source", view.source ?: unavailable, "source")

            val permission = environment.permission
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (state is LocationState.PermissionDenied) {
                    if (state.canAskAgain) {
                        CaepinaxOptionButton(
                            text = "Enable Location",
                            onClick = actions.requestPermission,
                            modifier = Modifier.testTag("gps_action_enable")
                        )
                    } else {
                        CaepinaxOptionButton(
                            text = "App Settings",
                            onClick = actions.openAppSettings,
                            modifier = Modifier.testTag("gps_action_app_settings")
                        )
                    }
                }
                if (state is LocationState.Unavailable && state.reason == UnavailableReason.LOCATION_SERVICES_DISABLED) {
                    CaepinaxOptionButton(
                        text = "Location Settings",
                        onClick = actions.openLocationSettings,
                        modifier = Modifier.testTag("gps_action_location_settings")
                    )
                }
                if (permission == LocationPermissionState.APPROXIMATE_ONLY) {
                    CaepinaxOptionButton(
                        text = "Request Precise",
                        onClick = actions.requestPermission,
                        modifier = Modifier.testTag("gps_action_precise")
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String, key: String) {
    val tokens = LocalCaepinaxTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 24.dp)
            .testTag("telemetry_row_$key"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = tokens.secondaryInk,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = tabularTelemetryStyle(fontSizeSp = 13f, fontWeight = FontWeight.SemiBold),
            color = tokens.primaryInk,
            modifier = Modifier.testTag("telemetry_value_$key")
        )
    }
}

@Composable
fun GpsTelemetryDialog(
    state: LocationState,
    units: UnitSystem,
    format: CoordinateFormat,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .fillMaxWidth()
                .caepinaxMapHudSurface()
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
                .testTag("gps_detail_panel"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GpsTelemetryContent(state = state, units = units, format = format)
            CaepinaxOptionButton(
                text = "Close",
                onClick = onDismiss,
                modifier = Modifier.testTag("gps_detail_close")
            )
        }
    }
}
