package com.caelivern.caepinax.core.designsystem.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Jetpack DataStore-backed persistence for appearance, typography metadata, motion,
 * units, coordinate format, custom swatches, and saved presets.
 *
 * Uses ReplaceFileCorruptionHandler so flash corruption safely falls back to
 * AMOLED Black + Horizon Blue defaults instead of crashing on launch.
 */
class CaepinaxPreferencesStore(
    private val dataStore: DataStore<Preferences>,
    private val onSurfaceModeSynced: (SurfaceMode) -> Unit = {}
) {
    private val corruptionRecovered = AtomicBoolean(false)

    val snapshotFlow: Flow<CaepinaxPreferencesSnapshot> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                corruptionRecovered.set(true)
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { prefs -> decodeSnapshot(prefs) }

    private fun decodeSnapshot(prefs: Preferences): CaepinaxPreferencesSnapshot {
        val swatches = prefs[KEY_CUSTOM_SWATCHES].orEmpty()
            .mapNotNull { raw -> runCatching { CustomSwatch.decode(raw) }.getOrNull() }
            .take(MAX_CUSTOM_SWATCHES)
            .associateBy { it.id }

        val presets = prefs[KEY_PRESETS].orEmpty()
            .mapNotNull { raw -> runCatching { AppearancePreset.decode(raw) }.getOrNull() }
            .take(MAX_APPEARANCE_PRESETS)
            .associateBy { it.id }

        val fontNames = prefs[KEY_IMPORTED_FONT_NAMES].orEmpty()
            .mapNotNull { entry ->
                val idx = entry.indexOf('|')
                if (idx <= 0 || idx >= entry.lastIndex) null
                else entry.substring(0, idx) to entry.substring(idx + 1)
            }
            .toMap()

        val rawAccent = prefs[KEY_ACCENT_ID]
        val resolvedAccent = when {
            rawAccent != null && rawAccent in swatches -> rawAccent
            else -> BuiltInAccent.fromStoredName(rawAccent).storedName
        }

        val rawFont = prefs[KEY_FONT_ID]
        val resolvedFont = when {
            rawFont != null && rawFont in fontNames -> rawFont
            else -> BuiltInFont.fromStoredName(rawFont).storedName
        }

        return CaepinaxPreferencesSnapshot(
            surfaceMode = SurfaceMode.fromStoredName(prefs[KEY_SURFACE_MODE]),
            accentId = resolvedAccent,
            daylightContrastBoost = prefs[KEY_DAYLIGHT_BOOST] ?: false,
            glassTransparency = (prefs[KEY_GLASS_TRANSPARENCY] ?: 0).coerceIn(0, MAX_GLASS_TRANSPARENCY),
            fontId = resolvedFont,
            screenAnimation = ScreenAnimationChoice.fromStoredName(prefs[KEY_SCREEN_ANIM]),
            tabAnimation = TabAnimationChoice.fromStoredName(prefs[KEY_TAB_ANIM]),
            motionSpeed = MotionSpeedChoice.fromStoredName(prefs[KEY_MOTION_SPEED]),
            reduceMotion = prefs[KEY_REDUCE_MOTION] ?: false,
            unitSystem = UnitSystem.fromStoredName(prefs[KEY_UNIT_SYSTEM]),
            coordinateFormat = CoordinateFormat.fromStoredName(prefs[KEY_COORDINATE_FORMAT]),
            customSwatches = swatches,
            presets = presets,
            importedFontNames = fontNames,
            coldStartBannerDismissed = prefs[KEY_COLD_START_DISMISSED] ?: false,
            corruptedStorageRecovered = corruptionRecovered.get(),
            gpsUpdateProfile = GpsUpdateProfile.fromStoredName(prefs[KEY_GPS_PROFILE]),
            accuracyThresholdMeters = (prefs[KEY_ACCURACY_THRESHOLD] ?: 25)
                .coerceIn(ACCURACY_THRESHOLD_MIN_M, ACCURACY_THRESHOLD_MAX_M),
            liveFreshnessTimeoutSeconds = (prefs[KEY_FRESHNESS_TIMEOUT] ?: 15)
                .coerceIn(FRESHNESS_TIMEOUT_MIN_S, FRESHNESS_TIMEOUT_MAX_S),
            headingReference = HeadingReferencePreference.fromStoredName(prefs[KEY_HEADING_REFERENCE]),
            activeWaypointId = prefs[KEY_ACTIVE_WAYPOINT_ID]?.takeIf { it.isNotBlank() },
            arrivalProximityMeters = (prefs[KEY_ARRIVAL_PROXIMITY_M] ?: ARRIVAL_PROXIMITY_DEFAULT_M)
                .coerceIn(ARRIVAL_PROXIMITY_MIN_M, ARRIVAL_PROXIMITY_MAX_M),
            mapLayers = MapLayerVisibility(
                showSavedWaypoints = prefs[KEY_LAYER_WAYPOINTS] ?: true,
                showWaypointLabels = prefs[KEY_LAYER_WAYPOINT_LABELS] ?: true,
                showUserLocationAndAccuracy = prefs[KEY_LAYER_USER_LOCATION] ?: true,
                showRoadsAndBuildings = prefs[KEY_LAYER_ROADS_BUILDINGS] ?: true,
                showGeographicLabels = prefs[KEY_LAYER_GEO_LABELS] ?: true,
                showWaterAndNatural = prefs[KEY_LAYER_WATER_NATURAL] ?: true,
                showAdminBoundaries = prefs[KEY_LAYER_ADMIN_BOUNDARIES] ?: true,
                showDirectNavigation = prefs[KEY_LAYER_DIRECT_NAV] ?: true,
                showCoordinateGrid = prefs[KEY_LAYER_COORD_GRID] ?: true,
                showRecordedTrails = prefs[KEY_LAYER_RECORDED_TRAILS] ?: true
            ),
            showDemoBasemap = prefs[KEY_SHOW_DEMO_BASEMAP] ?: true,
            mapCartography = MapCartographyConfig(
                preset = CartographicPreset.fromStoredName(prefs[KEY_CARTO_PRESET]),
                labelDensity = MapLabelDensity.fromStoredName(prefs[KEY_CARTO_LABEL_DENSITY]),
                markerScale = MapMarkerScale.fromStoredName(prefs[KEY_CARTO_MARKER_SCALE]),
                roadsOpacity = prefs[KEY_CARTO_ROADS_OPACITY] ?: 1.0f,
                waterOpacity = prefs[KEY_CARTO_WATER_OPACITY] ?: 1.0f,
                landcoverOpacity = prefs[KEY_CARTO_LANDCOVER_OPACITY] ?: 0.90f,
                boundariesOpacity = prefs[KEY_CARTO_BOUNDARIES_OPACITY] ?: 0.90f,
                roadWidthMultiplier = prefs[KEY_CARTO_ROAD_WIDTH] ?: 1.0f,
                highContrastLabels = prefs[KEY_CARTO_HIGH_CONTRAST_LABELS] ?: false
            ).sanitized()
        )
    }

    private suspend fun editDurably(transform: (MutablePreferences) -> Unit) {
        withContext(Dispatchers.IO + NonCancellable) {
            withTimeout(WRITE_TIMEOUT_MS) {
                dataStore.edit { transform(it) }
            }
        }
    }

    suspend fun setSurfaceMode(mode: SurfaceMode) {
        withContext(Dispatchers.IO + NonCancellable) {
            withTimeout(WRITE_TIMEOUT_MS) {
                dataStore.edit { it[KEY_SURFACE_MODE] = mode.storedName }
                onSurfaceModeSynced(mode)
            }
        }
    }

    suspend fun setAccentId(accentId: String) {
        editDurably { prefs ->
            val validSwatches = prefs[KEY_CUSTOM_SWATCHES].orEmpty()
                .mapNotNull { raw -> runCatching { CustomSwatch.decode(raw).id }.getOrNull() }
                .toSet()
            val safe = if (accentId in validSwatches) accentId
            else BuiltInAccent.fromStoredName(accentId).storedName
            prefs[KEY_ACCENT_ID] = safe
        }
    }

    suspend fun setDaylightContrastBoost(enabled: Boolean) {
        editDurably { it[KEY_DAYLIGHT_BOOST] = enabled }
    }

    suspend fun setGlassTransparency(amount: Int) {
        editDurably { it[KEY_GLASS_TRANSPARENCY] = amount.coerceIn(0, MAX_GLASS_TRANSPARENCY) }
    }

    suspend fun setFontId(fontId: String) {
        editDurably { it[KEY_FONT_ID] = fontId }
    }

    suspend fun setScreenAnimation(choice: ScreenAnimationChoice) {
        editDurably { it[KEY_SCREEN_ANIM] = choice.storedName }
    }

    suspend fun setTabAnimation(choice: TabAnimationChoice) {
        editDurably { it[KEY_TAB_ANIM] = choice.storedName }
    }

    suspend fun setMotionSpeed(choice: MotionSpeedChoice) {
        editDurably { it[KEY_MOTION_SPEED] = choice.storedName }
    }

    suspend fun setReduceMotion(enabled: Boolean) {
        editDurably { it[KEY_REDUCE_MOTION] = enabled }
    }

    suspend fun setUnitSystem(units: UnitSystem) {
        editDurably { it[KEY_UNIT_SYSTEM] = units.storedName }
    }

    suspend fun setCoordinateFormat(format: CoordinateFormat) {
        editDurably { it[KEY_COORDINATE_FORMAT] = format.storedName }
    }

    suspend fun setGpsUpdateProfile(profile: GpsUpdateProfile) {
        editDurably { it[KEY_GPS_PROFILE] = profile.storedName }
    }

    suspend fun setAccuracyThresholdMeters(meters: Int) {
        editDurably {
            it[KEY_ACCURACY_THRESHOLD] = meters.coerceIn(ACCURACY_THRESHOLD_MIN_M, ACCURACY_THRESHOLD_MAX_M)
        }
    }

    suspend fun setLiveFreshnessTimeoutSeconds(seconds: Int) {
        editDurably {
            it[KEY_FRESHNESS_TIMEOUT] = seconds.coerceIn(FRESHNESS_TIMEOUT_MIN_S, FRESHNESS_TIMEOUT_MAX_S)
        }
    }

    suspend fun setColdStartBannerDismissed(dismissed: Boolean) {
        editDurably { it[KEY_COLD_START_DISMISSED] = dismissed }
    }

    suspend fun setHeadingReference(reference: HeadingReferencePreference) {
        editDurably { it[KEY_HEADING_REFERENCE] = reference.storedName }
    }

    suspend fun setActiveWaypointId(waypointId: String?) {
        editDurably { prefs ->
            val trimmed = waypointId?.trim()?.takeIf { it.isNotEmpty() }
            if (trimmed == null) {
                prefs.remove(KEY_ACTIVE_WAYPOINT_ID)
            } else {
                prefs[KEY_ACTIVE_WAYPOINT_ID] = trimmed
            }
        }
    }

    suspend fun setArrivalProximityMeters(meters: Int) {
        editDurably {
            it[KEY_ARRIVAL_PROXIMITY_M] = meters.coerceIn(ARRIVAL_PROXIMITY_MIN_M, ARRIVAL_PROXIMITY_MAX_M)
        }
    }

    suspend fun saveCustomSwatch(name: String, rawHex: String, existingId: String? = null): CustomSwatch {
        val hex = requireNotNull(normalizeHex(rawHex)) { "Invalid 6-digit HEX color." }
        val cleanName = name.trim().take(40)
        require(cleanName.isNotBlank()) { "Swatch name cannot be blank." }
        var created: CustomSwatch? = null
        editDurably { prefs ->
            val current = prefs[KEY_CUSTOM_SWATCHES].orEmpty()
                .mapNotNull { runCatching { CustomSwatch.decode(it) }.getOrNull() }
                .associateBy { it.id }
                .toMutableMap()
            val id = existingId?.takeIf { it in current } ?: run {
                require(current.size < MAX_CUSTOM_SWATCHES) { "Maximum of $MAX_CUSTOM_SWATCHES custom colors reached." }
                CUSTOM_ACCENT_PREFIX + UUID.randomUUID().toString()
            }
            val swatch = CustomSwatch(id = id, name = cleanName, hex = hex)
            current[id] = swatch
            prefs[KEY_CUSTOM_SWATCHES] = current.values.map { it.encode() }.toSet()
            created = swatch
        }
        return requireNotNull(created)
    }

    suspend fun removeCustomSwatch(swatchId: String) {
        editDurably { prefs ->
            val remaining = prefs[KEY_CUSTOM_SWATCHES].orEmpty()
                .mapNotNull { runCatching { CustomSwatch.decode(it) }.getOrNull() }
                .filterNot { it.id == swatchId }
            prefs[KEY_CUSTOM_SWATCHES] = remaining.map { it.encode() }.toSet()
            if (prefs[KEY_ACCENT_ID] == swatchId) {
                prefs[KEY_ACCENT_ID] = BuiltInAccent.HORIZON_BLUE.storedName
            }
        }
    }

    suspend fun savePreset(name: String, snapshot: CaepinaxPreferencesSnapshot, existingId: String? = null): AppearancePreset {
        val cleanName = name.trim().take(40)
        require(cleanName.isNotBlank()) { "Preset name cannot be blank." }
        var saved: AppearancePreset? = null
        editDurably { prefs ->
            val current = prefs[KEY_PRESETS].orEmpty()
                .mapNotNull { runCatching { AppearancePreset.decode(it) }.getOrNull() }
                .associateBy { it.id }
                .toMutableMap()
            val id = existingId?.takeIf { it in current } ?: run {
                require(current.size < MAX_APPEARANCE_PRESETS) { "Maximum of $MAX_APPEARANCE_PRESETS presets reached." }
                PRESET_KEY_PREFIX + UUID.randomUUID().toString()
            }
            val preset = AppearancePreset(
                id = id,
                name = cleanName,
                accentId = snapshot.accentId,
                customHex = snapshot.customSwatches[snapshot.accentId]?.hex.orEmpty(),
                surfaceMode = snapshot.surfaceMode,
                daylightContrastBoost = snapshot.daylightContrastBoost,
                glassTransparency = snapshot.glassTransparency,
                fontId = snapshot.fontId,
                screenAnimation = snapshot.screenAnimation,
                tabAnimation = snapshot.tabAnimation,
                motionSpeed = snapshot.motionSpeed,
                reduceMotion = snapshot.reduceMotion
            )
            current[id] = preset
            prefs[KEY_PRESETS] = current.values.map { it.encode() }.toSet()
            saved = preset
        }
        return requireNotNull(saved)
    }

    suspend fun deletePreset(presetId: String) {
        editDurably { prefs ->
            val remaining = prefs[KEY_PRESETS].orEmpty()
                .mapNotNull { runCatching { AppearancePreset.decode(it) }.getOrNull() }
                .filterNot { it.id == presetId }
            prefs[KEY_PRESETS] = remaining.map { it.encode() }.toSet()
        }
    }

    /**
     * Atomically applies an AppearancePreset in a single DataStore edit transaction,
     * falling back gracefully if a custom swatch or imported font is no longer present.
     */
    suspend fun applyPreset(
        preset: AppearancePreset,
        isImportedFontAvailable: (String) -> Boolean
    ): String {
        val notices = mutableListOf<String>()
        withContext(Dispatchers.IO + NonCancellable) {
            withTimeout(WRITE_TIMEOUT_MS) {
                dataStore.edit { prefs ->
                    val swatches = prefs[KEY_CUSTOM_SWATCHES].orEmpty()
                    .mapNotNull { runCatching { CustomSwatch.decode(it) }.getOrNull() }
                    .associateBy { it.id }
                    .toMutableMap()

                val resolvedAccent = when {
                    !preset.accentId.startsWith(CUSTOM_ACCENT_PREFIX) ->
                        BuiltInAccent.fromStoredName(preset.accentId).storedName

                    swatches[preset.accentId]?.hex == preset.customHex ->
                        preset.accentId

                    else -> {
                        val existingByHex = swatches.values.firstOrNull { it.hex == preset.customHex }
                        when {
                            existingByHex != null -> existingByHex.id
                            preset.customHex.isNotBlank() && swatches.size < MAX_CUSTOM_SWATCHES -> {
                                val restoredId = CUSTOM_ACCENT_PREFIX + UUID.randomUUID().toString()
                                swatches[restoredId] = CustomSwatch(restoredId, preset.name, preset.customHex)
                                prefs[KEY_CUSTOM_SWATCHES] = swatches.values.map { it.encode() }.toSet()
                                notices += "Restored preset custom color."
                                restoredId
                            }
                            else -> {
                                notices += "Custom accent unavailable; using Horizon Blue."
                                BuiltInAccent.HORIZON_BLUE.storedName
                            }
                        }
                    }
                }

                val resolvedFont = if (preset.fontId.startsWith(IMPORTED_FONT_PREFIX)) {
                    if (isImportedFontAvailable(preset.fontId)) {
                        preset.fontId
                    } else {
                        notices += "Imported font unavailable; using System Default."
                        BuiltInFont.SYSTEM.storedName
                    }
                } else {
                    BuiltInFont.fromStoredName(preset.fontId).storedName
                }

                prefs[KEY_ACCENT_ID] = resolvedAccent
                prefs[KEY_SURFACE_MODE] = preset.surfaceMode.storedName
                prefs[KEY_DAYLIGHT_BOOST] = preset.daylightContrastBoost
                prefs[KEY_GLASS_TRANSPARENCY] = preset.glassTransparency.coerceIn(0, MAX_GLASS_TRANSPARENCY)
                prefs[KEY_FONT_ID] = resolvedFont
                prefs[KEY_SCREEN_ANIM] = preset.screenAnimation.storedName
                prefs[KEY_TAB_ANIM] = preset.tabAnimation.storedName
                prefs[KEY_MOTION_SPEED] = preset.motionSpeed.storedName
                prefs[KEY_REDUCE_MOTION] = preset.reduceMotion
                }
                onSurfaceModeSynced(preset.surfaceMode)
            }
        }
        return notices.joinToString(" ").ifBlank { "Preset applied." }
    }

    suspend fun upsertImportedFontName(fontId: String, displayName: String) {
        editDurably { prefs ->
            val map = prefs[KEY_IMPORTED_FONT_NAMES].orEmpty()
                .mapNotNull { entry ->
                    val idx = entry.indexOf('|')
                    if (idx <= 0 || idx >= entry.lastIndex) null
                    else entry.substring(0, idx) to entry.substring(idx + 1)
                }
                .toMap()
                .toMutableMap()
            map[fontId] = displayName
            prefs[KEY_IMPORTED_FONT_NAMES] = map.entries.map { "${it.key}|${it.value}" }.toSet()
        }
    }

    suspend fun removeImportedFontName(fontId: String) {
        editDurably { prefs ->
            val map = prefs[KEY_IMPORTED_FONT_NAMES].orEmpty()
                .mapNotNull { entry ->
                    val idx = entry.indexOf('|')
                    if (idx <= 0 || idx >= entry.lastIndex) null
                    else entry.substring(0, idx) to entry.substring(idx + 1)
                }
                .toMap()
                .toMutableMap()
            map.remove(fontId)
            prefs[KEY_IMPORTED_FONT_NAMES] = map.entries.map { "${it.key}|${it.value}" }.toSet()
            if (prefs[KEY_FONT_ID] == fontId) {
                prefs[KEY_FONT_ID] = BuiltInFont.SYSTEM.storedName
            }
        }
    }

    suspend fun setMapLayerVisibility(layers: MapLayerVisibility) {
        editDurably { prefs ->
            prefs[KEY_LAYER_WAYPOINTS] = layers.showSavedWaypoints
            prefs[KEY_LAYER_WAYPOINT_LABELS] = layers.showWaypointLabels
            prefs[KEY_LAYER_USER_LOCATION] = layers.showUserLocationAndAccuracy
            prefs[KEY_LAYER_ROADS_BUILDINGS] = layers.showRoadsAndBuildings
            prefs[KEY_LAYER_GEO_LABELS] = layers.showGeographicLabels
            prefs[KEY_LAYER_WATER_NATURAL] = layers.showWaterAndNatural
            prefs[KEY_LAYER_ADMIN_BOUNDARIES] = layers.showAdminBoundaries
            prefs[KEY_LAYER_DIRECT_NAV] = layers.showDirectNavigation
            prefs[KEY_LAYER_COORD_GRID] = layers.showCoordinateGrid
            prefs[KEY_LAYER_RECORDED_TRAILS] = layers.showRecordedTrails
        }
    }

    suspend fun resetMapLayerDefaults() {
        setMapLayerVisibility(MapLayerVisibility())
    }

    suspend fun setShowDemoBasemap(enabled: Boolean) {
        editDurably { prefs ->
            prefs[KEY_SHOW_DEMO_BASEMAP] = enabled
        }
    }

    suspend fun setMapCartography(config: MapCartographyConfig) {
        val safe = config.sanitized()
        editDurably { prefs ->
            prefs[KEY_CARTO_PRESET] = safe.preset.storedName
            prefs[KEY_CARTO_LABEL_DENSITY] = safe.labelDensity.storedName
            prefs[KEY_CARTO_MARKER_SCALE] = safe.markerScale.storedName
            prefs[KEY_CARTO_ROADS_OPACITY] = safe.roadsOpacity
            prefs[KEY_CARTO_WATER_OPACITY] = safe.waterOpacity
            prefs[KEY_CARTO_LANDCOVER_OPACITY] = safe.landcoverOpacity
            prefs[KEY_CARTO_BOUNDARIES_OPACITY] = safe.boundariesOpacity
            prefs[KEY_CARTO_ROAD_WIDTH] = safe.roadWidthMultiplier
            prefs[KEY_CARTO_HIGH_CONTRAST_LABELS] = safe.highContrastLabels
        }
    }

    suspend fun applyCartographicPreset(preset: CartographicPreset) {
        setMapCartography(MapCartographyConfig.forPreset(preset))
    }

    suspend fun resetMapCartographyDefaults() {
        setMapCartography(MapCartographyConfig())
    }

    suspend fun resetAppearanceDefaults() {
        withContext(Dispatchers.IO + NonCancellable) {
            withTimeout(WRITE_TIMEOUT_MS) {
                dataStore.edit { prefs ->
                    prefs[KEY_SURFACE_MODE] = SurfaceMode.AMOLED_BLACK.storedName
                    prefs[KEY_ACCENT_ID] = BuiltInAccent.HORIZON_BLUE.storedName
                    prefs[KEY_DAYLIGHT_BOOST] = false
                    prefs[KEY_GLASS_TRANSPARENCY] = 0
                    prefs[KEY_FONT_ID] = BuiltInFont.SYSTEM.storedName
                    prefs[KEY_SCREEN_ANIM] = ScreenAnimationChoice.CAEPINAX_FLOW.storedName
                    prefs[KEY_TAB_ANIM] = TabAnimationChoice.DIRECTIONAL_DROP.storedName
                    prefs[KEY_MOTION_SPEED] = MotionSpeedChoice.NORMAL.storedName
                    prefs[KEY_REDUCE_MOTION] = false
                }
                onSurfaceModeSynced(SurfaceMode.AMOLED_BLACK)
            }
        }
    }

    companion object {
        private const val WRITE_TIMEOUT_MS = 5_000L
        const val PREFS_DATASTORE_NAME = "caepinax_prefs"
        const val PREFS_DATASTORE_RELATIVE_PATH = "datastore/caepinax_prefs.preferences_pb"
        const val SPLASH_SYNC_PREFS_NAME = "caepinax_splash_sync"
        const val SPLASH_SYNC_PREFS_FILENAME = "caepinax_splash_sync.xml"
        private const val SPLASH_SURFACE_KEY = "surface_mode"
        const val IMPORTED_FONT_PREFIX = "font1-"

        private val KEY_SURFACE_MODE = stringPreferencesKey("surface_mode")
        private val KEY_ACCENT_ID = stringPreferencesKey("accent_id")
        private val KEY_DAYLIGHT_BOOST = booleanPreferencesKey("daylight_contrast_boost")
        private val KEY_GLASS_TRANSPARENCY = intPreferencesKey("glass_transparency")
        private val KEY_FONT_ID = stringPreferencesKey("font_id")
        private val KEY_SCREEN_ANIM = stringPreferencesKey("screen_animation")
        private val KEY_TAB_ANIM = stringPreferencesKey("tab_animation")
        private val KEY_MOTION_SPEED = stringPreferencesKey("motion_speed")
        private val KEY_REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        private val KEY_UNIT_SYSTEM = stringPreferencesKey("unit_system")
        private val KEY_COORDINATE_FORMAT = stringPreferencesKey("coordinate_format")
        private val KEY_CUSTOM_SWATCHES = stringSetPreferencesKey("custom_swatches")
        private val KEY_PRESETS = stringSetPreferencesKey("appearance_presets")
        private val KEY_IMPORTED_FONT_NAMES = stringSetPreferencesKey("imported_font_names")
        private val KEY_COLD_START_DISMISSED = booleanPreferencesKey("cold_start_banner_dismissed")
        private val KEY_GPS_PROFILE = stringPreferencesKey("gps_update_profile")
        private val KEY_ACCURACY_THRESHOLD = intPreferencesKey("gps_accuracy_threshold_m")
        private val KEY_FRESHNESS_TIMEOUT = intPreferencesKey("gps_freshness_timeout_s")
        private val KEY_HEADING_REFERENCE = stringPreferencesKey("heading_reference")
        private val KEY_ACTIVE_WAYPOINT_ID = stringPreferencesKey("active_waypoint_id")
        private val KEY_ARRIVAL_PROXIMITY_M = intPreferencesKey("arrival_proximity_m")
        private val KEY_LAYER_WAYPOINTS = booleanPreferencesKey("map_layer_waypoints")
        private val KEY_LAYER_WAYPOINT_LABELS = booleanPreferencesKey("map_layer_waypoint_labels")
        private val KEY_LAYER_USER_LOCATION = booleanPreferencesKey("map_layer_user_location")
        private val KEY_LAYER_ROADS_BUILDINGS = booleanPreferencesKey("map_layer_roads_buildings")
        private val KEY_LAYER_GEO_LABELS = booleanPreferencesKey("map_layer_geo_labels")
        private val KEY_LAYER_WATER_NATURAL = booleanPreferencesKey("map_layer_water_natural")
        private val KEY_LAYER_ADMIN_BOUNDARIES = booleanPreferencesKey("map_layer_admin_boundaries")
        private val KEY_LAYER_DIRECT_NAV = booleanPreferencesKey("map_layer_direct_nav")
        private val KEY_LAYER_COORD_GRID = booleanPreferencesKey("map_layer_coord_grid")
        private val KEY_LAYER_RECORDED_TRAILS = booleanPreferencesKey("map_layer_recorded_trails")
        private val KEY_SHOW_DEMO_BASEMAP = booleanPreferencesKey("map_show_demo_basemap")
        private val KEY_CARTO_PRESET = stringPreferencesKey("map_carto_preset")
        private val KEY_CARTO_LABEL_DENSITY = stringPreferencesKey("map_carto_label_density")
        private val KEY_CARTO_MARKER_SCALE = stringPreferencesKey("map_carto_marker_scale")
        private val KEY_CARTO_ROADS_OPACITY = floatPreferencesKey("map_carto_roads_opacity")
        private val KEY_CARTO_WATER_OPACITY = floatPreferencesKey("map_carto_water_opacity")
        private val KEY_CARTO_LANDCOVER_OPACITY = floatPreferencesKey("map_carto_landcover_opacity")
        private val KEY_CARTO_BOUNDARIES_OPACITY = floatPreferencesKey("map_carto_boundaries_opacity")
        private val KEY_CARTO_ROAD_WIDTH = floatPreferencesKey("map_carto_road_width")
        private val KEY_CARTO_HIGH_CONTRAST_LABELS = booleanPreferencesKey("map_carto_hc_labels")

        @Volatile
        private var instance: CaepinaxPreferencesStore? = null

        fun getInstance(context: Context): CaepinaxPreferencesStore {
            return instance ?: synchronized(this) {
                instance ?: run {
                    val appContext = context.applicationContext
                    val corruptionFlag = AtomicBoolean(false)
                    val dataStore = PreferenceDataStoreFactory.create(
                        corruptionHandler = ReplaceFileCorruptionHandler {
                            corruptionFlag.set(true)
                            emptyPreferences()
                        },
                        scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                        produceFile = { appContext.preferencesDataStoreFile(PREFS_DATASTORE_NAME) }
                    )
                    CaepinaxPreferencesStore(
                        dataStore = dataStore,
                        onSurfaceModeSynced = { mode ->
                            // Tiny synchronous mirror solely so Activity.onCreate SplashScreen
                            // can pick Black/Smoky/Light before Compose starts without blocking main thread on DataStore.
                            appContext.getSharedPreferences(SPLASH_SYNC_PREFS_NAME, Context.MODE_PRIVATE)
                                .edit()
                                .putString(SPLASH_SURFACE_KEY, mode.storedName)
                                .apply()
                        }
                    ).also { store ->
                        if (corruptionFlag.get()) {
                            store.corruptionRecovered.set(true)
                        }
                        instance = store
                    }
                }
            }
        }

        fun readSplashSurfaceMode(context: Context): SurfaceMode {
            val stored = context.getSharedPreferences(SPLASH_SYNC_PREFS_NAME, Context.MODE_PRIVATE)
                .getString(SPLASH_SURFACE_KEY, null)
            return SurfaceMode.fromStoredName(stored)
        }
    }
}
