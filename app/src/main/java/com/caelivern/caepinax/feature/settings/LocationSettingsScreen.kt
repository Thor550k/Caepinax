package com.caelivern.caepinax.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caelivern.caepinax.core.designsystem.components.CaepinaxOptionButton
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxRadioCard
import com.caelivern.caepinax.core.designsystem.components.CaepinaxSectionLabel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxSubScreenHeader
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.theme.ACCURACY_THRESHOLD_MAX_M
import com.caelivern.caepinax.core.designsystem.theme.ACCURACY_THRESHOLD_MIN_M
import com.caelivern.caepinax.core.designsystem.theme.ARRIVAL_PROXIMITY_MAX_M
import com.caelivern.caepinax.core.designsystem.theme.ARRIVAL_PROXIMITY_MIN_M
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesSnapshot
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.FRESHNESS_TIMEOUT_MAX_S
import com.caelivern.caepinax.core.designsystem.theme.FRESHNESS_TIMEOUT_MIN_S
import com.caelivern.caepinax.core.designsystem.theme.GpsUpdateProfile
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.location.LocationPermissionState
import com.caelivern.caepinax.feature.location.GpsStatusPill
import com.caelivern.caepinax.feature.location.GpsTelemetryContent
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocationActions
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocationEnvironment
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocationSettingsScreen(
    snapshot: CaepinaxPreferencesSnapshot,
    preferencesStore: CaepinaxPreferencesStore,
    bottomContentPaddingDp: Int,
    onBack: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    val state = LocalCaepinaxLocation.current
    val env = LocalCaepinaxLocationEnvironment.current
    val actions = LocalCaepinaxLocationActions.current
    val scope = rememberCoroutineScope()

    val permissionText = when (env.permission) {
        LocationPermissionState.PRECISE_GRANTED -> "Precise (fine) location granted"
        LocationPermissionState.APPROXIMATE_ONLY -> "Approximate location only"
        LocationPermissionState.DENIED -> "Not granted"
    }
    val servicesText = if (env.locationServicesEnabled) "Enabled" else "Disabled"
    val gnssText = if (env.hasGnssHardware) "Reported by device" else "Not reported"

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("location_settings_page"),
        contentPadding = PaddingValues(
            start = 20.dp,
            top = 18.dp,
            end = 20.dp,
            bottom = (bottomContentPaddingDp + 24).dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            CaepinaxSubScreenHeader(
                title = "Location & GPS",
                subtitle = "Offline GNSS, foreground only",
                onBack = onBack
            )
        }

        item {
            CaepinaxPanel(active = true) {
                Text(
                    text = "Permission & Services",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.accentHeading
                )
                Text("Permission: $permissionText", fontSize = 14.sp, color = tokens.primaryInk,
                    modifier = Modifier.testTag("location_permission_status"))
                Text("Location services: $servicesText", fontSize = 14.sp, color = tokens.primaryInk,
                    modifier = Modifier.testTag("location_services_status"))
                Text("GNSS hardware: $gnssText", fontSize = 14.sp, color = tokens.primaryInk)
                GpsStatusPill(state = state, units = snapshot.unitSystem)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (env.permission != LocationPermissionState.PRECISE_GRANTED) {
                        CaepinaxOptionButton(
                            text = if (env.canAskAgain) "Enable Location" else "App Settings",
                            onClick = if (env.canAskAgain) actions.requestPermission else actions.openAppSettings,
                            modifier = Modifier.testTag("location_settings_enable")
                        )
                    }
                    if (!env.locationServicesEnabled) {
                        CaepinaxOptionButton(
                            text = "Location Settings",
                            onClick = actions.openLocationSettings
                        )
                    }
                }
                Text(
                    text = "Location is used only while Caepinax is open, stays in memory, and is never saved, uploaded, or logged.",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = tokens.secondaryInk
                )
            }
        }

        item {
            CaepinaxPanel {
                Text(
                    text = "Current Telemetry",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                GpsTelemetryContent(
                    state = state,
                    units = snapshot.unitSystem,
                    format = snapshot.coordinateFormat
                )
            }
        }

        item { CaepinaxSectionLabel("GPS Update Profile") }
        items(GpsUpdateProfile.entries, key = { it.storedName }) { profile ->
            CaepinaxRadioCard(
                title = profile.displayName,
                description = profile.description,
                selected = snapshot.gpsUpdateProfile == profile,
                onClick = { scope.launch { preferencesStore.setGpsUpdateProfile(profile) } },
                modifier = Modifier.testTag("gps_profile_${profile.storedName.lowercase()}")
            )
        }

        item {
            var sliderAccuracy by remember(snapshot.accuracyThresholdMeters) {
                mutableFloatStateOf(snapshot.accuracyThresholdMeters.toFloat())
            }
            CaepinaxPanel {
                Text(
                    text = "Accuracy Warning Threshold",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = "Fixes less accurate than ${sliderAccuracy.toInt()} m are shown as Weak GPS, never as Live.",
                    fontSize = 13.sp,
                    color = tokens.secondaryInk,
                    modifier = Modifier.testTag("accuracy_threshold_text")
                )
                Slider(
                    value = sliderAccuracy,
                    onValueChange = { sliderAccuracy = it },
                    onValueChangeFinished = {
                        val commit = sliderAccuracy.toInt()
                        scope.launch { preferencesStore.setAccuracyThresholdMeters(commit) }
                    },
                    valueRange = ACCURACY_THRESHOLD_MIN_M.toFloat()..ACCURACY_THRESHOLD_MAX_M.toFloat(),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Accuracy warning threshold in meters" },
                    colors = SliderDefaults.colors(
                        thumbColor = tokens.accentGraphic,
                        activeTrackColor = tokens.accentGraphic,
                        inactiveTrackColor = tokens.trackColor
                    )
                )
            }
        }

        item {
            var sliderFreshness by remember(snapshot.liveFreshnessTimeoutSeconds) {
                mutableFloatStateOf(snapshot.liveFreshnessTimeoutSeconds.toFloat())
            }
            CaepinaxPanel {
                Text(
                    text = "Live Freshness Timeout",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = "A position older than ${sliderFreshness.toInt()} s is shown as Stale, measured with the device's monotonic clock.",
                    fontSize = 13.sp,
                    color = tokens.secondaryInk,
                    modifier = Modifier.testTag("freshness_timeout_text")
                )
                Slider(
                    value = sliderFreshness,
                    onValueChange = { sliderFreshness = it },
                    onValueChangeFinished = {
                        val commit = sliderFreshness.toInt()
                        scope.launch { preferencesStore.setLiveFreshnessTimeoutSeconds(commit) }
                    },
                    valueRange = FRESHNESS_TIMEOUT_MIN_S.toFloat()..FRESHNESS_TIMEOUT_MAX_S.toFloat(),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Live freshness timeout in seconds" },
                    colors = SliderDefaults.colors(
                        thumbColor = tokens.accentGraphic,
                        activeTrackColor = tokens.accentGraphic,
                        inactiveTrackColor = tokens.trackColor
                    )
                )
            }
        }

        item {
            var sliderArrival by remember(snapshot.arrivalProximityMeters) {
                mutableFloatStateOf(snapshot.arrivalProximityMeters.toFloat())
            }
            CaepinaxPanel {
                Text(
                    text = "Waypoint Arrival Proximity",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = "Mark an active waypoint as Arrived when a live GPS fix is within ${sliderArrival.toInt()} m.",
                    fontSize = 13.sp,
                    color = tokens.secondaryInk,
                    modifier = Modifier.testTag("arrival_proximity_text")
                )
                Slider(
                    value = sliderArrival,
                    onValueChange = { sliderArrival = it },
                    onValueChangeFinished = {
                        val commit = sliderArrival.toInt()
                        scope.launch { preferencesStore.setArrivalProximityMeters(commit) }
                    },
                    valueRange = ARRIVAL_PROXIMITY_MIN_M.toFloat()..ARRIVAL_PROXIMITY_MAX_M.toFloat(),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Waypoint arrival proximity in meters" },
                    colors = SliderDefaults.colors(
                        thumbColor = tokens.accentGraphic,
                        activeTrackColor = tokens.accentGraphic,
                        inactiveTrackColor = tokens.trackColor
                    )
                )
            }
        }
    }
}
