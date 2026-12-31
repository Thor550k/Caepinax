package com.caelivern.caepinax.feature.offline

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.caelivern.caepinax.core.designsystem.components.CaepinaxEmptyStateCard
import com.caelivern.caepinax.core.designsystem.components.CaepinaxOptionButton
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxScreenHeader
import com.caelivern.caepinax.core.designsystem.components.CaepinaxStatusPill
import com.caelivern.caepinax.core.designsystem.components.CaepinaxTextField
import com.caelivern.caepinax.core.designsystem.components.CaepinaxToggleCard
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.surface.caepinaxMapHudSurface
import com.caelivern.caepinax.core.designsystem.theme.CaepinaxPreferencesStore
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.SafeFontScope
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle
import com.caelivern.caepinax.core.offline.CoverageStatus
import com.caelivern.caepinax.core.offline.OfflineRegion
import com.caelivern.caepinax.core.offline.PackageVerificationState
import com.caelivern.caepinax.core.offline.SigningKeyStatus
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflinePhase1Screen(
    bottomContentPaddingDp: Int,
    modifier: Modifier = Modifier,
    viewModel: OfflineRegionsViewModel? = null,
    preferencesStore: CaepinaxPreferencesStore? = null,
    showDemoBasemap: Boolean = true,
    coverageStatus: CoverageStatus = CoverageStatus.DemoOnly,
    onViewRegionOnMap: (OfflineRegion) -> Unit = {}
) {
    val tokens = LocalCaepinaxTheme.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val regions = viewModel?.regions?.collectAsState()?.value.orEmpty()
    val importProgress = viewModel?.importProgress?.collectAsState()?.value
    val statusMsg = viewModel?.statusMessage?.collectAsState()?.value
    val errorMsg = viewModel?.errorMessage?.collectAsState()?.value
    val storage = viewModel?.storageSummary()

    var renameTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameDraft by rememberSaveable { mutableStateOf("") }
    var deleteTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var showTrustedKeys by rememberSaveable { mutableStateOf(false) }

    if (showTrustedKeys && viewModel != null) {
        val keys = viewModel.trustedKeys()
        Dialog(onDismissRequest = { showTrustedKeys = false }) {
            SafeFontScope {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .caepinaxMapHudSurface()
                        .padding(16.dp)
                        .testTag("offline_trusted_keys_dialog"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Trusted Signing Keys",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.accentHeading
                    )
                    Text(
                        text = "Local Ed25519 public keys used to verify signed .caepack manifests. Production release keys are not configured in Phase 6B.",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = tokens.secondaryInk
                    )
                    keys.forEach { key ->
                        CaepinaxPanel(active = key.status == SigningKeyStatus.ACTIVE) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = key.keyId,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.primaryInk,
                                    modifier = Modifier.weight(1f)
                                )
                                CaepinaxStatusPill(
                                    label = key.status.displayLabel,
                                    dotColor = when (key.status) {
                                        SigningKeyStatus.ACTIVE -> tokens.telemetryLive
                                        SigningKeyStatus.ROTATING_GRACE -> tokens.telemetryWarning
                                        SigningKeyStatus.REVOKED -> tokens.telemetryError
                                    }
                                )
                            }
                            Text(
                                text = key.scope.displayLabel,
                                fontSize = 11.sp,
                                color = tokens.accentText
                            )
                            Text(
                                text = "FP: ${key.fingerprintSha256Hex.take(20)}…",
                                style = tabularTelemetryStyle(fontSizeSp = 10f),
                                color = tokens.secondaryInk
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        CaepinaxOptionButton(
                            text = "Close",
                            selected = true,
                            onClick = { showTrustedKeys = false },
                            modifier = Modifier.testTag("offline_trusted_keys_close")
                        )
                    }
                }
            }
        }
    }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && viewModel != null) {
            viewModel.importFromSafUri(context, uri)
        }
    }

    val renameTarget = renameTargetId?.let { id -> regions.firstOrNull { it.id == id } }
    if (renameTarget != null && viewModel != null) {
        Dialog(onDismissRequest = { renameTargetId = null }) {
            SafeFontScope {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .caepinaxMapHudSurface()
                        .padding(16.dp)
                        .testTag("offline_rename_dialog"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Rename Region",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.accentHeading
                    )
                    CaepinaxTextField(
                        label = "Display Name",
                        value = renameDraft,
                        onValueChange = { renameDraft = it },
                        limit = 64,
                        modifier = Modifier.testTag("offline_rename_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        CaepinaxOptionButton(text = "Cancel", onClick = { renameTargetId = null })
                        CaepinaxOptionButton(
                            text = "Save",
                            selected = true,
                            onClick = {
                                viewModel.rename(renameTarget.id, renameDraft)
                                renameTargetId = null
                            },
                            modifier = Modifier.testTag("offline_rename_save")
                        )
                    }
                }
            }
        }
    }

    val deleteTarget = deleteTargetId?.let { id -> regions.firstOrNull { it.id == id } }
    if (deleteTarget != null && viewModel != null) {
        Dialog(onDismissRequest = { deleteTargetId = null }) {
            SafeFontScope {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .caepinaxMapHudSurface()
                        .padding(16.dp)
                        .testTag("offline_delete_dialog"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Delete Offline Region?",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.primaryInk
                    )
                    Text(
                        text = "\"${deleteTarget.displayName}\" will be removed from local storage. Personal waypoints, recorded trails, and map settings will NOT be modified or deleted.",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = tokens.secondaryInk
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        CaepinaxOptionButton(text = "Cancel", onClick = { deleteTargetId = null })
                        CaepinaxOptionButton(
                            text = "Delete",
                            onClick = {
                                viewModel.delete(deleteTarget.id)
                                deleteTargetId = null
                            },
                            modifier = Modifier.testTag("offline_delete_confirm")
                        )
                    }
                }
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("offline_screen"),
        contentPadding = PaddingValues(
            start = 20.dp,
            top = 18.dp,
            end = 20.dp,
            bottom = (bottomContentPaddingDp + 24).dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "offline_header") {
            CaepinaxScreenHeader(
                title = "Map Regions",
                subtitle = "${regions.size} local PMTiles pack${if (regions.size == 1) "" else "s"} · Offline SAF imports"
            )
        }

        item(key = "offline_storage") {
            SafeFontScope {
                CaepinaxPanel(active = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Offline Storage",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = tokens.accentHeading
                        )
                        Text(
                            text = storage?.let { formatBytes(it.usedByRegionsBytes) + " used" } ?: "0 B used",
                            style = tabularTelemetryStyle(fontSizeSp = 13f, fontWeight = FontWeight.Bold),
                            color = tokens.primaryInk
                        )
                    }
                    val total = (storage?.usedByRegionsBytes ?: 0L) + (storage?.availableDeviceBytes ?: 1L)
                    val frac = if (total > 0L) ((storage?.usedByRegionsBytes ?: 0L).toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(tokens.trackColor)
                    ) {
                        if (frac > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(frac)
                                    .height(8.dp)
                                    .background(tokens.accentGraphic)
                            )
                        }
                    }
                    Text(
                        text = buildString {
                            if (storage != null) {
                                append("Available: ${formatBytes(storage.availableDeviceBytes)} · ")
                                append("Enabled: ${storage.enabledCount}/${storage.regionCount}")
                            } else {
                                append("Local storage excluded from cloud backups.")
                            }
                        },
                        style = tabularTelemetryStyle(fontSizeSp = 12f),
                        color = tokens.secondaryInk
                    )
                    val coverageText = when (coverageStatus) {
                        is CoverageStatus.CoveredByRegions ->
                            "Current map view covered by: ${coverageStatus.regionNames.joinToString(", ")}"
                        CoverageStatus.DemoOnly ->
                            "Current map view: Synthetic demonstration map only (no imported PMTiles coverage)"
                        CoverageStatus.MissingCoverage ->
                            "Missing geographic coverage at current map center"
                    }
                    Text(
                        text = coverageText,
                        fontSize = 12.sp,
                        color = if (coverageStatus is CoverageStatus.MissingCoverage) tokens.telemetryWarning else tokens.accentText,
                        modifier = Modifier.testTag("offline_coverage_status")
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CaepinaxOptionButton(
                            text = "Import Pack (SAF)",
                            selected = true,
                            enabled = viewModel != null && importProgress == null,
                            onClick = { safLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.testTag("offline_import_saf_button")
                        )
                        CaepinaxOptionButton(
                            text = "Load Signed Sample",
                            enabled = viewModel != null && importProgress == null,
                            onClick = { viewModel?.importBundledSignedSample(context) },
                            modifier = Modifier.testTag("offline_import_signed_sample_button")
                        )
                        CaepinaxOptionButton(
                            text = "Load Sample Region",
                            enabled = viewModel != null && importProgress == null,
                            onClick = { viewModel?.importBundledSample(context) },
                            modifier = Modifier.testTag("offline_import_sample_button")
                        )
                        CaepinaxOptionButton(
                            text = "Trusted Keys",
                            enabled = viewModel != null,
                            onClick = { showTrustedKeys = true },
                            modifier = Modifier.testTag("offline_trusted_keys_button")
                        )
                    }
                }
            }
        }

        if (importProgress != null) {
            item(key = "offline_import_progress") {
                SafeFontScope {
                    CaepinaxPanel(active = true, modifier = Modifier.testTag("offline_import_progress")) {
                        Text(
                            text = importProgress.stage.label,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = tokens.accentHeading
                        )
                        Text(
                            text = formatBytes(importProgress.bytesCopied) +
                                (importProgress.totalBytes?.let { " / ${formatBytes(it)}" } ?: ""),
                            style = tabularTelemetryStyle(fontSizeSp = 12f),
                            color = tokens.secondaryInk
                        )
                        CaepinaxOptionButton(
                            text = "Cancel Import",
                            onClick = viewModel::cancelImport,
                            modifier = Modifier.testTag("offline_import_cancel")
                        )
                    }
                }
            }
        }

        if (statusMsg != null) {
            item(key = "offline_status_msg") {
                CaepinaxPanel(modifier = Modifier.testTag("offline_status_message")) {
                    Text(text = statusMsg, fontSize = 13.sp, color = tokens.telemetryLive)
                    CaepinaxOptionButton(text = "Dismiss", onClick = viewModel::clearMessages)
                }
            }
        }

        if (errorMsg != null) {
            item(key = "offline_error_msg") {
                CaepinaxPanel(modifier = Modifier.testTag("offline_import_error")) {
                    Text(text = errorMsg, fontSize = 13.sp, color = tokens.telemetryError)
                    CaepinaxOptionButton(text = "Dismiss", onClick = viewModel::clearMessages)
                }
            }
        }

        item(key = "offline_demo_option") {
            SafeFontScope {
                CaepinaxToggleCard(
                    title = "Synthetic Demonstration Map",
                    description = "Clearly labeled offline demo basemap (not real geographic navigation data)",
                    checked = showDemoBasemap,
                    onCheckedChange = { checked ->
                        if (preferencesStore != null) {
                            scope.launch { preferencesStore.setShowDemoBasemap(checked) }
                        }
                    },
                    modifier = Modifier.testTag("offline_demo_toggle")
                )
            }
        }

        if (regions.isEmpty()) {
            item(key = "offline_empty") {
                CaepinaxEmptyStateCard(
                    symbol = CartoSymbol.Offline,
                    title = "No Offline Map Regions Yet",
                    description = "Import a local PMTiles v3 (.pmtiles) vector package using Android's file picker — zero internet connection or broad storage permission required. You can also load the bundled synthetic sample region to verify offline rendering and layer controls."
                )
            }
        } else {
            val ordered = regions.sortedBy { it.priority }
            items(items = ordered, key = { "region_${it.id}" }) { region ->
                SafeFontScope {
                    CaepinaxPanel(
                        active = region.enabled,
                        modifier = Modifier.testTag("offline_region_card_${region.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = region.displayName,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (region.enabled) tokens.accentHeading else tokens.secondaryInk,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(region.format.displayName)
                                        append(" · ")
                                        append(formatBytes(region.fileSizeBytes))
                                        append(" · Z${region.minZoom}–${region.maxZoom}")
                                        if (region.packageVersion != null) append(" · v${region.packageVersion}")
                                        if (region.isBundledSample) append(" · SAMPLE")
                                    },
                                    style = tabularTelemetryStyle(fontSizeSp = 11f),
                                    color = tokens.secondaryInk
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val trustColor = when (region.verificationState) {
                                PackageVerificationState.VERIFIED_SIGNED -> tokens.telemetryLive
                                PackageVerificationState.UNSIGNED_LEGACY -> tokens.telemetryWarning
                                PackageVerificationState.VERIFICATION_FAILED -> tokens.telemetryError
                            }
                            CaepinaxStatusPill(
                                label = region.verificationState.displayLabel,
                                dotColor = trustColor,
                                modifier = Modifier.testTag("offline_region_trust_${region.id}")
                            )
                            if (region.signingKeyId != null) {
                                Text(
                                    text = "Key: ${region.signingKeyId}",
                                    style = tabularTelemetryStyle(fontSizeSp = 10f),
                                    color = tokens.secondaryInk
                                )
                            }
                        }
                        if (region.verificationState == PackageVerificationState.VERIFICATION_FAILED &&
                            !region.verificationDetail.isNullOrBlank()
                        ) {
                            Text(
                                text = region.verificationDetail,
                                fontSize = 11.sp,
                                color = tokens.telemetryError
                            )
                        }

                        Text(
                            text = "Bounds: ${region.bounds.formatCompact()}",
                            style = tabularTelemetryStyle(fontSizeSp = 11f),
                            color = tokens.accentText
                        )
                        if (region.vectorLayers.isNotEmpty()) {
                            Text(
                                text = "Layers: ${region.vectorLayers.joinToString(", ")}",
                                fontSize = 11.sp,
                                color = tokens.secondaryInk,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (region.attribution.isNotBlank()) {
                            Text(
                                text = region.attribution,
                                fontSize = 11.sp,
                                color = tokens.secondaryInk
                            )
                        }
                        if (region.sha256Hex.isNotBlank()) {
                            Text(
                                text = "SHA-256: ${region.sha256Hex.take(16)}…",
                                style = tabularTelemetryStyle(fontSizeSp = 10f),
                                color = tokens.secondaryInk
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            CaepinaxOptionButton(
                                text = if (region.enabled) "Enabled ✓" else "Enable",
                                selected = region.enabled,
                                onClick = { viewModel?.setEnabled(region.id, !region.enabled) },
                                modifier = Modifier.testTag("offline_region_toggle_${region.id}")
                            )
                            CaepinaxOptionButton(
                                text = "View on Map",
                                onClick = { onViewRegionOnMap(region) },
                                modifier = Modifier.testTag("offline_region_focus_${region.id}")
                            )
                            CaepinaxOptionButton(
                                text = "Verify",
                                onClick = { viewModel?.verifyRegion(region.id) },
                                modifier = Modifier.testTag("offline_region_verify_${region.id}")
                            )
                            CaepinaxOptionButton(
                                text = "Rename",
                                onClick = {
                                    renameDraft = region.displayName
                                    renameTargetId = region.id
                                },
                                modifier = Modifier.testTag("offline_region_rename_${region.id}")
                            )
                            if (ordered.size > 1) {
                                CaepinaxOptionButton(
                                    text = "Up",
                                    onClick = { viewModel?.movePriority(region.id, moveUp = true) }
                                )
                                CaepinaxOptionButton(
                                    text = "Down",
                                    onClick = { viewModel?.movePriority(region.id, moveUp = false) }
                                )
                            }
                            CaepinaxOptionButton(
                                text = "Delete",
                                onClick = { deleteTargetId = region.id },
                                modifier = Modifier.testTag("offline_region_delete_${region.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
