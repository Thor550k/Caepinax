package com.caelivern.caepinax.feature.waypoints

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.caelivern.caepinax.core.designsystem.components.CaepinaxEmptyStateCard
import com.caelivern.caepinax.core.designsystem.components.CaepinaxOptionButton
import com.caelivern.caepinax.core.designsystem.components.CaepinaxPanel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxScreenHeader
import com.caelivern.caepinax.core.designsystem.components.CaepinaxSectionLabel
import com.caelivern.caepinax.core.designsystem.components.CaepinaxStatusPill
import com.caelivern.caepinax.core.designsystem.components.CaepinaxTextField
import com.caelivern.caepinax.core.designsystem.components.CaepinaxToggleCard
import com.caelivern.caepinax.core.designsystem.icons.CartoGlyph
import com.caelivern.caepinax.core.designsystem.icons.CartoSymbol
import com.caelivern.caepinax.core.designsystem.icons.NexusIconBadge
import com.caelivern.caepinax.core.designsystem.surface.caepinaxCanvas
import com.caelivern.caepinax.core.designsystem.surface.caepinaxMapHudSurface
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxCoordFormat
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxUnits
import com.caelivern.caepinax.core.designsystem.theme.SafeFontScope
import com.caelivern.caepinax.core.designsystem.theme.colorFromHex
import com.caelivern.caepinax.core.designsystem.typography.tabularTelemetryStyle
import com.caelivern.caepinax.core.location.CoordinateFormatterRegistry
import com.caelivern.caepinax.core.location.LocationPresentation
import com.caelivern.caepinax.core.location.LocationState
import com.caelivern.caepinax.core.location.UnitFormatter
import com.caelivern.caepinax.core.location.displaySampleOrNull
import com.caelivern.caepinax.core.waypoints.model.WAYPOINT_COLLECTION_MAX_LENGTH
import com.caelivern.caepinax.core.waypoints.model.WAYPOINT_DESCRIPTION_MAX_LENGTH
import com.caelivern.caepinax.core.waypoints.model.WAYPOINT_NAME_MAX_LENGTH
import com.caelivern.caepinax.core.waypoints.model.WAYPOINT_NOTES_MAX_LENGTH
import com.caelivern.caepinax.core.waypoints.model.Waypoint
import com.caelivern.caepinax.core.waypoints.model.WaypointColor
import com.caelivern.caepinax.core.waypoints.model.WaypointFilterEngine
import com.caelivern.caepinax.core.waypoints.model.WaypointIcon
import com.caelivern.caepinax.core.waypoints.model.WaypointProvenance
import com.caelivern.caepinax.core.waypoints.model.WaypointSortOrder
import com.caelivern.caepinax.feature.location.LocalCaepinaxLocation
import com.caelivern.caepinax.feature.location.statusToneColor
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WaypointsScreen(
    viewModel: WaypointsViewModel,
    bottomContentPaddingDp: Int,
    onNavigateToCompass: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tokens = LocalCaepinaxTheme.current
    val units = LocalCaepinaxUnits.current
    val coordFormat = LocalCaepinaxCoordFormat.current
    val locationState = LocalCaepinaxLocation.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val referenceSample = locationState.displaySampleOrNull()
    LaunchedEffect(referenceSample?.point) {
        viewModel.updateReferencePoint(referenceSample?.point)
    }

    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editorModeName by rememberSaveable { mutableStateOf(WaypointCreationMode.GPS.name) }
    var editingWaypointId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteConfirmId by rememberSaveable { mutableStateOf<String?>(null) }

    val editingWaypoint = remember(editingWaypointId, uiState.allWaypoints) {
        editingWaypointId?.let { id -> uiState.allWaypoints.firstOrNull { it.id == id } }
    }
    val deleteTarget = remember(deleteConfirmId, uiState.allWaypoints) {
        deleteConfirmId?.let { id -> uiState.allWaypoints.firstOrNull { it.id == id } }
    }

    if (editorOpen) {
        WaypointEditorDialog(
            mode = runCatching { WaypointCreationMode.valueOf(editorModeName) }.getOrDefault(WaypointCreationMode.MANUAL),
            editingWaypoint = editingWaypoint,
            locationState = locationState,
            existingCollections = uiState.collections,
            onSwitchMode = { editorModeName = it.name },
            onDismiss = {
                editorOpen = false
                editingWaypointId = null
            },
            onSave = { req ->
                scope.launch {
                    val outcome = if (req.mode == WaypointCreationMode.GPS && req.editingWaypoint == null) {
                        viewModel.saveFromGps(
                            rawName = req.name,
                            rawDescription = req.description,
                            rawNotes = req.notes,
                            rawCollection = req.collection,
                            color = req.color,
                            icon = req.icon,
                            isFavorite = req.isFavorite,
                            locationState = locationState,
                            confirmNonLiveGps = req.confirmNonLiveGps
                        )
                    } else {
                        viewModel.saveManual(
                            editingId = req.editingWaypoint?.id,
                            rawName = req.name,
                            rawDescription = req.description,
                            rawNotes = req.notes,
                            rawCoordinateInput = req.coordinateInput,
                            rawAltitudeInput = req.altitudeInput,
                            rawCollection = req.collection,
                            color = req.color,
                            icon = req.icon,
                            isFavorite = req.isFavorite,
                            existingCreatedAtMs = req.editingWaypoint?.createdAtEpochMs,
                            existingProvenance = req.editingWaypoint?.provenance ?: WaypointProvenance.MANUAL_ENTRY,
                            existingAccuracyMeters = req.editingWaypoint?.horizontalAccuracyMeters
                        )
                    }
                    when (outcome) {
                        is WaypointSaveOutcome.Saved -> {
                            editorOpen = false
                            editingWaypointId = null
                        }
                        is WaypointSaveOutcome.Rejected -> req.onErrors(outcome.errors)
                    }
                }
            }
        )
    }

    if (deleteTarget != null) {
        DeleteWaypointConfirmDialog(
            waypointName = deleteTarget.name,
            onConfirm = {
                viewModel.deleteWaypoint(deleteTarget.id)
                deleteConfirmId = null
            },
            onDismiss = { deleteConfirmId = null }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .caepinaxCanvas()
            .statusBarsPadding()
            .testTag("waypoints_screen"),
        contentPadding = PaddingValues(
            start = 20.dp,
            top = 18.dp,
            end = 20.dp,
            bottom = (bottomContentPaddingDp + 24).dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "wp_header") {
            CaepinaxScreenHeader(
                title = "Waypoints",
                subtitle = "${uiState.allWaypoints.size} saved locally · Offline Room storage"
            )
        }

        item(key = "wp_actions") {
            val locStatus = LocationPresentation.status(locationState, units)
            SafeFontScope {
                CaepinaxPanel(active = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Add Personal Waypoint",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = tokens.primaryInk
                        )
                        CaepinaxStatusPill(
                            label = locStatus.label,
                            dotColor = statusToneColor(locStatus.tone, tokens)
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CaepinaxOptionButton(
                            text = "Save Current GPS",
                            onClick = {
                                editingWaypointId = null
                                editorModeName = WaypointCreationMode.GPS.name
                                editorOpen = true
                            },
                            modifier = Modifier.testTag("wp_add_gps")
                        )
                        CaepinaxOptionButton(
                            text = "Manual Entry",
                            onClick = {
                                editingWaypointId = null
                                editorModeName = WaypointCreationMode.MANUAL.name
                                editorOpen = true
                            },
                            modifier = Modifier.testTag("wp_add_manual")
                        )
                    }
                }
            }
        }

        if (uiState.errorMessage != null) {
            item(key = "wp_error") {
                CaepinaxPanel {
                    Text(
                        text = uiState.errorMessage.orEmpty(),
                        fontSize = 13.sp,
                        color = tokens.telemetryError
                    )
                    CaepinaxOptionButton(
                        text = "Dismiss",
                        onClick = viewModel::clearStatusMessage
                    )
                }
            }
        }

        if (uiState.undoCandidate != null) {
            item(key = "wp_undo") {
                SafeFontScope {
                    CaepinaxPanel(active = true, modifier = Modifier.testTag("wp_undo_banner")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Deleted \"${uiState.undoCandidate?.name.orEmpty()}\"",
                                fontSize = 14.sp,
                                color = tokens.primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            CaepinaxOptionButton(
                                text = "Undo",
                                onClick = viewModel::undoDelete,
                                modifier = Modifier.testTag("wp_undo_button")
                            )
                            CaepinaxOptionButton(
                                text = "Dismiss",
                                onClick = viewModel::dismissUndo
                            )
                        }
                    }
                }
            }
        }

        item(key = "wp_search") {
            SafeFontScope {
                CaepinaxPanel {
                    CaepinaxTextField(
                        label = "Search Waypoints",
                        value = uiState.filter.searchQuery,
                        onValueChange = viewModel::updateSearchQuery,
                        placeholder = "Name, notes, or collection…",
                        modifier = Modifier.testTag("wp_search_input")
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CaepinaxOptionButton(
                            text = if (uiState.filter.favoritesOnly) "Favorites Only ✓" else "Favorites",
                            selected = uiState.filter.favoritesOnly,
                            onClick = viewModel::toggleFavoritesOnly,
                            modifier = Modifier.testTag("wp_filter_favorites")
                        )
                        if (uiState.collections.isNotEmpty()) {
                            CaepinaxOptionButton(
                                text = "All Collections",
                                selected = uiState.filter.collection == null,
                                onClick = { viewModel.selectCollection(null) }
                            )
                            uiState.collections.forEach { collection ->
                                CaepinaxOptionButton(
                                    text = collection,
                                    selected = uiState.filter.collection.equals(collection, ignoreCase = true),
                                    onClick = { viewModel.selectCollection(collection) },
                                    modifier = Modifier.testTag("wp_collection_${collection.lowercase()}")
                                )
                            }
                        }
                    }
                    CaepinaxSectionLabel("Sort Order")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        WaypointSortOrder.entries.forEach { sort ->
                            CaepinaxOptionButton(
                                text = sort.displayLabel,
                                selected = uiState.filter.sortOrder == sort,
                                onClick = { viewModel.selectSortOrder(sort) },
                                modifier = Modifier.testTag("wp_sort_${sort.storedName.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        when {
            uiState.isLoading -> {
                item(key = "wp_loading") {
                    CaepinaxPanel {
                        Text(
                            text = "Loading saved waypoints…",
                            fontSize = 14.sp,
                            color = tokens.secondaryInk
                        )
                    }
                }
            }

            uiState.allWaypoints.isEmpty() -> {
                item(key = "wp_empty") {
                    CaepinaxEmptyStateCard(
                        symbol = CartoSymbol.Waypoints,
                        title = "No Saved Waypoints Yet",
                        description = "Save your current GPS location or enter coordinates manually (DD, DMS, or DDM). All waypoints stay exclusively on your device without an account or internet connection.",
                        actionLabel = "Manual Entry",
                        onAction = {
                            editingWaypointId = null
                            editorModeName = WaypointCreationMode.MANUAL.name
                            editorOpen = true
                        }
                    )
                }
            }

            uiState.filteredWaypoints.isEmpty() -> {
                item(key = "wp_no_matches") {
                    CaepinaxEmptyStateCard(
                        symbol = CartoSymbol.Search,
                        title = "No Matching Waypoints",
                        description = "Adjust your search query or clear active filters to view saved locations.",
                        actionLabel = "Clear Filters",
                        onAction = viewModel::clearFilters
                    )
                }
            }

            else -> {
                items(
                    items = uiState.filteredWaypoints,
                    key = { "wp_${it.id}" }
                ) { waypoint ->
                    val distanceText = referenceSample?.point?.let { ref ->
                        UnitFormatter.formatDistance(
                            WaypointFilterEngine.haversineMeters(ref, waypoint.point),
                            units
                        )
                    }
                    WaypointCard(
                        waypoint = waypoint,
                        isActiveDestination = uiState.activeWaypointId == waypoint.id,
                        coordinateText = CoordinateFormatterRegistry.Default.format(waypoint.point, coordFormat).combined,
                        distanceText = distanceText,
                        onToggleFavorite = { viewModel.toggleFavorite(waypoint) },
                        onNavigate = {
                            if (uiState.activeWaypointId == waypoint.id) {
                                viewModel.setActiveDestination(null)
                            } else {
                                viewModel.setActiveDestination(waypoint.id)
                                onNavigateToCompass()
                            }
                        },
                        onEdit = {
                            editingWaypointId = waypoint.id
                            editorModeName = WaypointCreationMode.MANUAL.name
                            editorOpen = true
                        },
                        onDuplicate = { viewModel.duplicateWaypoint(waypoint.id) },
                        onDelete = { deleteConfirmId = waypoint.id }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaypointCard(
    waypoint: Waypoint,
    isActiveDestination: Boolean,
    coordinateText: String,
    distanceText: String?,
    onToggleFavorite: () -> Unit,
    onNavigate: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    val markerColor = colorFromHex(waypoint.color.hex)

    SafeFontScope {
        CaepinaxPanel(
            active = isActiveDestination,
            modifier = Modifier.testTag("wp_card_${waypoint.id}")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NexusIconBadge(
                    symbol = waypoint.icon.toCartoSymbol(),
                    accentColor = markerColor,
                    tint = tokens.primaryInk,
                    badgeSize = 40.dp,
                    iconSize = 20.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = waypoint.name,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isActiveDestination) tokens.accentHeading else tokens.primaryInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(waypoint.icon.displayLabel)
                            append(" · ")
                            append(waypoint.provenance.displayLabel)
                            waypoint.collection?.let {
                                append(" · ")
                                append(it)
                            }
                        },
                        fontSize = 12.sp,
                        color = tokens.secondaryInk
                    )
                }
                Box(
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onToggleFavorite)
                        .testTag("wp_fav_${waypoint.id}")
                        .semantics {
                            contentDescription = if (waypoint.isFavorite) "Remove favorite" else "Add favorite"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    CartoGlyph(
                        symbol = if (waypoint.isFavorite) CartoSymbol.StarFilled else CartoSymbol.StarOutline,
                        tint = if (waypoint.isFavorite) tokens.accentGraphic else tokens.secondaryInk,
                        size = 20.dp,
                        describe = false
                    )
                }
            }

            if (isActiveDestination) {
                Text(
                    text = "ACTIVE DESTINATION · Direct straight-line bearing",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = tokens.accentText
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = coordinateText,
                    style = tabularTelemetryStyle(fontSizeSp = 12f),
                    color = tokens.accentText,
                    modifier = Modifier.weight(1f)
                )
                if (distanceText != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = distanceText,
                        style = tabularTelemetryStyle(fontSizeSp = 12f, fontWeight = FontWeight.Bold),
                        color = tokens.primaryInk
                    )
                }
            }

            if (waypoint.description.isNotBlank()) {
                Text(
                    text = waypoint.description,
                    fontSize = 13.sp,
                    color = tokens.primaryInk
                )
            }
            if (waypoint.notes.isNotBlank()) {
                Text(
                    text = waypoint.notes,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = tokens.secondaryInk,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                CaepinaxOptionButton(
                    text = if (isActiveDestination) "Stop" else "Navigate",
                    selected = isActiveDestination,
                    onClick = onNavigate,
                    modifier = Modifier.testTag("wp_nav_${waypoint.id}")
                )
                CaepinaxOptionButton(
                    text = "Edit",
                    onClick = onEdit,
                    modifier = Modifier.testTag("wp_edit_${waypoint.id}")
                )
                CaepinaxOptionButton(
                    text = "Duplicate",
                    onClick = onDuplicate,
                    modifier = Modifier.testTag("wp_dup_${waypoint.id}")
                )
                CaepinaxOptionButton(
                    text = "Delete",
                    onClick = onDelete,
                    modifier = Modifier.testTag("wp_del_${waypoint.id}")
                )
            }
        }
    }
}

private data class WaypointSaveRequest(
    val mode: WaypointCreationMode,
    val editingWaypoint: Waypoint?,
    val name: String,
    val description: String,
    val notes: String,
    val coordinateInput: String,
    val altitudeInput: String,
    val collection: String,
    val color: WaypointColor,
    val icon: WaypointIcon,
    val isFavorite: Boolean,
    val confirmNonLiveGps: Boolean,
    val onErrors: (List<String>) -> Unit
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaypointEditorDialog(
    mode: WaypointCreationMode,
    editingWaypoint: Waypoint?,
    locationState: LocationState,
    existingCollections: List<String>,
    onSwitchMode: (WaypointCreationMode) -> Unit,
    onDismiss: () -> Unit,
    onSave: (WaypointSaveRequest) -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    val units = LocalCaepinaxUnits.current
    val coordFormat = LocalCaepinaxCoordFormat.current

    val initialKey = editingWaypoint?.id ?: "new_${mode.name}"
    var name by rememberSaveable(initialKey) { mutableStateOf(editingWaypoint?.name.orEmpty()) }
    var description by rememberSaveable(initialKey) { mutableStateOf(editingWaypoint?.description.orEmpty()) }
    var notes by rememberSaveable(initialKey) { mutableStateOf(editingWaypoint?.notes.orEmpty()) }
    var coordInput by rememberSaveable(initialKey) {
        mutableStateOf(
            editingWaypoint?.let {
                CoordinateFormatterRegistry.Default.format(it.point, coordFormat).combined
            }.orEmpty()
        )
    }
    var altitudeInput by rememberSaveable(initialKey) {
        mutableStateOf(editingWaypoint?.altitudeMeters?.toString().orEmpty())
    }
    var collection by rememberSaveable(initialKey) { mutableStateOf(editingWaypoint?.collection.orEmpty()) }
    var colorName by rememberSaveable(initialKey) {
        mutableStateOf((editingWaypoint?.color ?: WaypointColor.HORIZON_BLUE).storedName)
    }
    var iconName by rememberSaveable(initialKey) {
        mutableStateOf((editingWaypoint?.icon ?: WaypointIcon.GENERAL).storedName)
    }
    var isFavorite by rememberSaveable(initialKey) { mutableStateOf(editingWaypoint?.isFavorite ?: false) }
    var confirmNonLiveGps by rememberSaveable(initialKey) { mutableStateOf(false) }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }

    val selectedColor = WaypointColor.fromStoredName(colorName)
    val selectedIcon = WaypointIcon.fromStoredName(iconName)
    val gpsSample = locationState.displaySampleOrNull()
    val isLiveGps = locationState is LocationState.LiveFix
    val telemetryView = LocationPresentation.telemetry(locationState, units, coordFormat)
    val locStatus = LocationPresentation.status(locationState, units)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SafeFontScope {
            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 20.dp)
                    .fillMaxWidth()
                    .caepinaxMapHudSurface()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("wp_editor_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (editingWaypoint != null) "Edit Waypoint" else "New Waypoint",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.accentHeading
                )

                if (editingWaypoint == null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        CaepinaxOptionButton(
                            text = "Current GPS",
                            selected = mode == WaypointCreationMode.GPS,
                            onClick = {
                                errors = emptyList()
                                onSwitchMode(WaypointCreationMode.GPS)
                            }
                        )
                        CaepinaxOptionButton(
                            text = "Manual Entry",
                            selected = mode == WaypointCreationMode.MANUAL,
                            onClick = {
                                errors = emptyList()
                                onSwitchMode(WaypointCreationMode.MANUAL)
                            }
                        )
                    }
                }

                if (mode == WaypointCreationMode.GPS && editingWaypoint == null) {
                    CaepinaxPanel(active = isLiveGps) {
                        CaepinaxStatusPill(
                            label = locStatus.label,
                            dotColor = statusToneColor(locStatus.tone, tokens)
                        )
                        if (gpsSample != null) {
                            Text(
                                text = telemetryView.coordinate ?: "Unavailable",
                                style = tabularTelemetryStyle(fontSizeSp = 13f, fontWeight = FontWeight.Bold),
                                color = tokens.primaryInk
                            )
                            Text(
                                text = "Accuracy: ${telemetryView.accuracy ?: "Unavailable"} · Age: ${telemetryView.fixAge}",
                                style = tabularTelemetryStyle(fontSizeSp = 12f),
                                color = tokens.secondaryInk
                            )
                            if (!isLiveGps) {
                                Text(
                                    text = "This position is NOT a fresh live GPS fix. Confirm below only if you intentionally want to save this reference coordinate.",
                                    fontSize = 12.sp,
                                    color = tokens.telemetryWarning
                                )
                                CaepinaxToggleCard(
                                    title = "Save Reference Position",
                                    description = "I understand this coordinate is degraded, stale, or cached",
                                    checked = confirmNonLiveGps,
                                    onCheckedChange = { confirmNonLiveGps = it },
                                    modifier = Modifier.testTag("wp_confirm_nonlive_gps")
                                )
                            }
                        } else {
                            Text(
                                text = "No GPS fix is available right now. Wait for a signal or switch to Manual Entry.",
                                fontSize = 13.sp,
                                color = tokens.telemetryWarning
                            )
                        }
                    }
                } else {
                    CaepinaxTextField(
                        label = "Coordinates (DD, DMS, or DDM)",
                        value = coordInput,
                        onValueChange = {
                            coordInput = it
                            errors = emptyList()
                        },
                        limit = 80,
                        placeholder = "37.86510, -119.53833",
                        modifier = Modifier.testTag("wp_input_coords")
                    )
                    val previewPoint = remember(coordInput) {
                        CoordinateFormatterRegistry.Default.parseAny(coordInput)
                    }
                    Text(
                        text = previewPoint?.let {
                            "Parsed: ${CoordinateFormatterRegistry.Default.format(it, coordFormat).combined}"
                        } ?: "Supports DD (37.86, -119.53), DMS, or DDM.",
                        style = tabularTelemetryStyle(fontSizeSp = 12f),
                        color = if (previewPoint != null) tokens.telemetryLive else tokens.secondaryInk
                    )
                    CaepinaxTextField(
                        label = "Altitude (meters, optional)",
                        value = altitudeInput,
                        onValueChange = { altitudeInput = it },
                        limit = 20,
                        placeholder = "e.g., 1842.5"
                    )
                }

                CaepinaxTextField(
                    label = "Name",
                    value = name,
                    onValueChange = {
                        name = it
                        errors = emptyList()
                    },
                    limit = WAYPOINT_NAME_MAX_LENGTH,
                    placeholder = "e.g., North Ridge Camp",
                    modifier = Modifier.testTag("wp_input_name")
                )
                CaepinaxTextField(
                    label = "Description (optional)",
                    value = description,
                    onValueChange = { description = it },
                    limit = WAYPOINT_DESCRIPTION_MAX_LENGTH,
                    modifier = Modifier.testTag("wp_input_description")
                )
                CaepinaxTextField(
                    label = "Notes (optional)",
                    value = notes,
                    onValueChange = { notes = it },
                    limit = WAYPOINT_NOTES_MAX_LENGTH,
                    modifier = Modifier.testTag("wp_input_notes")
                )
                CaepinaxTextField(
                    label = "Collection / Category (optional)",
                    value = collection,
                    onValueChange = { collection = it },
                    limit = WAYPOINT_COLLECTION_MAX_LENGTH,
                    placeholder = "e.g., Sierra Trip",
                    modifier = Modifier.testTag("wp_input_collection")
                )
                if (existingCollections.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        existingCollections.take(6).forEach { col ->
                            CaepinaxOptionButton(
                                text = col,
                                selected = collection.equals(col, ignoreCase = true),
                                onClick = { collection = col }
                            )
                        }
                    }
                }

                CaepinaxSectionLabel("Marker Color")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaypointColor.entries.forEach { color ->
                        val c = colorFromHex(color.hex)
                        val selected = selectedColor == color
                        Box(
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.RadioButton) { colorName = color.storedName }
                                .semantics { contentDescription = color.displayName },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(c)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) tokens.primaryInk else tokens.secondaryInk.copy(alpha = 0.4f),
                                        shape = CircleShape
                                    )
                            )
                        }
                    }
                }

                CaepinaxSectionLabel("Marker Icon")
                Text(
                    text = "Personal marker label — not an independently verified field condition.",
                    fontSize = 11.sp,
                    color = tokens.secondaryInk
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    WaypointIcon.entries.forEach { icon ->
                        CaepinaxOptionButton(
                            text = icon.displayLabel,
                            selected = selectedIcon == icon,
                            onClick = { iconName = icon.storedName }
                        )
                    }
                }

                CaepinaxToggleCard(
                    title = "Favorite",
                    description = "Pin this waypoint near the top when sorting by Favorites",
                    checked = isFavorite,
                    onCheckedChange = { isFavorite = it }
                )

                if (errors.isNotEmpty()) {
                    errors.forEach { err ->
                        Text(text = "• $err", fontSize = 12.sp, color = tokens.telemetryError)
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    CaepinaxOptionButton(text = "Cancel", onClick = onDismiss)
                    Spacer(modifier = Modifier.width(8.dp))
                    val canSaveGps = gpsSample != null && (isLiveGps || confirmNonLiveGps)
                    CaepinaxOptionButton(
                        text = "Save",
                        enabled = if (mode == WaypointCreationMode.GPS && editingWaypoint == null) canSaveGps else true,
                        selected = true,
                        onClick = {
                            onSave(
                                WaypointSaveRequest(
                                    mode = mode,
                                    editingWaypoint = editingWaypoint,
                                    name = name,
                                    description = description,
                                    notes = notes,
                                    coordinateInput = coordInput,
                                    altitudeInput = altitudeInput,
                                    collection = collection,
                                    color = selectedColor,
                                    icon = selectedIcon,
                                    isFavorite = isFavorite,
                                    confirmNonLiveGps = confirmNonLiveGps,
                                    onErrors = { errors = it }
                                )
                            )
                        },
                        modifier = Modifier.testTag("wp_editor_save")
                    )
                }
            }
        }
    }
}

@Composable
private fun DeleteWaypointConfirmDialog(
    waypointName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalCaepinaxTheme.current
    Dialog(onDismissRequest = onDismiss) {
        SafeFontScope {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .caepinaxMapHudSurface()
                    .padding(18.dp)
                    .testTag("wp_delete_confirm_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Delete Waypoint?",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = tokens.primaryInk
                )
                Text(
                    text = "\"$waypointName\" will be removed from local storage. You can undo immediately afterward.",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = tokens.secondaryInk
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    CaepinaxOptionButton(text = "Cancel", onClick = onDismiss)
                    CaepinaxOptionButton(
                        text = "Delete",
                        onClick = onConfirm,
                        modifier = Modifier.testTag("wp_delete_confirm")
                    )
                }
            }
        }
    }
}
