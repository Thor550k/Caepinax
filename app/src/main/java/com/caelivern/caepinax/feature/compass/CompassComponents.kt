package com.caelivern.caepinax.feature.compass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.caelivern.caepinax.core.designsystem.components.CaepinaxOptionButton
import com.caelivern.caepinax.core.designsystem.components.CaepinaxStatusPill
import com.caelivern.caepinax.core.designsystem.surface.CaepinaxSurfaceDefaults
import com.caelivern.caepinax.core.designsystem.surface.caepinaxMapHudSurface
import com.caelivern.caepinax.core.designsystem.theme.HeadingReferencePreference
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.SafeFontScope
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle
import com.caelivern.caepinax.core.orientation.CompassPresentation
import com.caelivern.caepinax.core.orientation.CompassState
import com.caelivern.caepinax.feature.location.statusToneColor

@Composable
fun CompassQualityPill(
    state: CompassState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current
    val presentation = CompassPresentation.status(state)
    CaepinaxStatusPill(
        label = presentation.label,
        dotColor = statusToneColor(presentation.tone, tokens),
        onClick = onClick,
        modifier = modifier.semantics {
            contentDescription = "Compass quality: ${presentation.label}"
        }
    )
}

/**
 * Compact Map HUD heading pill (retained in both Standard and Immersive Map modes).
 * Displays standalone Magnetic or declination-adjusted True heading with >= 48.dp touch target.
 */
@Composable
fun MapHeadingHudPill(
    compassState: CompassState,
    preference: HeadingReferencePreference,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current
    val status = CompassPresentation.status(compassState)
    val readout = CompassPresentation.readout(compassState, preference)
    val refCode = CompassPresentation.hudReferenceCode(compassState, preference)
    val toneColor = statusToneColor(status.tone, tokens)
    val showHeading = compassState !is CompassState.Unavailable && compassState !is CompassState.Initializing

    SafeFontScope {
        Column(
            modifier = modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .caepinaxMapHudSurface(shape = CaepinaxSurfaceDefaults.HudShape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .semantics {
                    contentDescription = if (showHeading) {
                        "Device heading ${readout.primaryDegreesText} ${readout.cardinalText} $refCode. ${status.label}. Tap to open Compass."
                    } else {
                        "Compass ${status.label}. Tap to open Compass."
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (showHeading) "$refCode ▲" else "N ▲",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (compassState is CompassState.Reliable) tokens.accentText else toneColor
            )
            Text(
                text = if (showHeading) readout.primaryDegreesText else "---°",
                style = tabularTelemetryStyle(fontSizeSp = 12f, fontWeight = FontWeight.Bold),
                color = tokens.primaryInk
            )
        }
    }
}

@Composable
fun CompassCalibrationAdvisoryDialog(
    state: CompassState,
    onDismiss: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    val status = CompassPresentation.status(state)
    val toneColor = statusToneColor(status.tone, tokens)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SafeFontScope {
            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 24.dp)
                    .fillMaxWidth()
                    .caepinaxMapHudSurface()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("compass_calibration_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = status.label,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = toneColor
                )
                Text(
                    text = status.explanation,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = tokens.primaryInk
                )
                if (state !is CompassState.Unavailable) {
                    Text(
                        text = "Advisory Calibration Guidance",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.accentHeading
                    )
                    Text(
                        text = CompassPresentation.ADVISORY_CALIBRATION_TEXT,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = tokens.secondaryInk,
                        modifier = Modifier.testTag("compass_calibration_advisory_text")
                    )
                }
                CaepinaxOptionButton(
                    text = "Close",
                    onClick = onDismiss,
                    modifier = Modifier.testTag("compass_calibration_close")
                )
            }
        }
    }
}
