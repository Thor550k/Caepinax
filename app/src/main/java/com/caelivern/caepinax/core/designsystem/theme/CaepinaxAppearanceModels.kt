package com.caelivern.caepinax.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import org.json.JSONObject

const val CUSTOM_ACCENT_PREFIX = "custom1-"
const val PRESET_KEY_PREFIX = "preset1-"
const val MAX_CUSTOM_SWATCHES = 32
const val MAX_APPEARANCE_PRESETS = 24
const val MAX_GLASS_TRANSPARENCY = 30

enum class SurfaceMode(
    val storedName: String,
    val displayName: String,
    val description: String,
    val isLight: Boolean
) {
    AMOLED_BLACK(
        storedName = "AMOLED_BLACK",
        displayName = "AMOLED Black",
        description = "True black canvas with frosted dark glass and subtle accent rims",
        isLight = false
    ),
    SMOKY_SLATE(
        storedName = "SMOKY_SLATE",
        displayName = "Smoky Slate Glass",
        description = "Neutral charcoal backdrop with elevated smoky-gray panels",
        isLight = false
    ),
    HIGH_CONTRAST_LIGHT(
        storedName = "HIGH_CONTRAST_LIGHT",
        displayName = "High-Contrast Light",
        description = "Matte daylight-readable surface for bright outdoor conditions",
        isLight = true
    );

    companion object {
        fun fromStoredName(name: String?): SurfaceMode =
            entries.firstOrNull { it.storedName == name } ?: AMOLED_BLACK
    }
}

enum class BuiltInAccent(
    val storedName: String,
    val displayName: String,
    val description: String,
    val color: Color
) {
    HORIZON_BLUE(
        storedName = "HORIZON_BLUE",
        displayName = "Horizon Blue",
        description = "Caepinax default — crisp cartographic blue tuned for outdoor contrast",
        color = CaepinaxColors.HorizonBlue
    ),
    SKYSHELL_ICE(
        storedName = "SKYSHELL_ICE",
        displayName = "SkyShell Ice",
        description = "Bright cool blue inspired by SkyShell",
        color = CaepinaxColors.SkyShellIce
    ),
    GLACIER_DEEP(
        storedName = "GLACIER_DEEP",
        displayName = "Glacier Deep",
        description = "Deep alpine blue for calm, low-glare reading",
        color = CaepinaxColors.GlacierDeep
    ),
    ALPINE_PINE(
        storedName = "ALPINE_PINE",
        displayName = "Alpine Pine",
        description = "Woodland green suited to trail and topo layers",
        color = CaepinaxColors.AlpinePine
    ),
    TRAIL_AMBER(
        storedName = "TRAIL_AMBER",
        displayName = "Trail Amber",
        description = "High-visibility expedition instrumentation gold",
        color = CaepinaxColors.TrailAmber
    ),
    NIGHT_VISION_RED(
        storedName = "NIGHT_VISION_RED",
        displayName = "Night-Vision Red",
        description = "Low-glare backcountry red for dark-adapted eyes",
        color = CaepinaxColors.NightVisionRed
    );

    companion object {
        fun fromStoredName(name: String?): BuiltInAccent =
            entries.firstOrNull { it.storedName == name } ?: HORIZON_BLUE
    }
}

enum class BuiltInFont(
    val storedName: String,
    val displayName: String,
    val description: String
) {
    SYSTEM("SYSTEM", "System Default", "Android system sans-serif typeface"),
    INTER("INTER", "Inter Variable", "Clean geometric sans-serif with crisp numerals"),
    MONOSPACE("MONOSPACE", "Monospace", "Fixed-width instrument typography"),
    SERIF("SERIF", "Serif", "Editorial serif lettering for calm readability");

    companion object {
        fun fromStoredName(name: String?): BuiltInFont =
            entries.firstOrNull { it.storedName == name } ?: SYSTEM
    }
}

enum class UnitSystem(
    val storedName: String,
    val displayName: String,
    val summary: String
) {
    METRIC("METRIC", "Metric", "Kilometers, meters, km/h"),
    IMPERIAL("IMPERIAL", "Imperial", "Miles, feet, mph");

    companion object {
        fun fromStoredName(name: String?): UnitSystem =
            entries.firstOrNull { it.storedName == name } ?: METRIC
    }
}

/**
 * v1 coordinate formats (DD, DMS, DDM). Extensible registry hook reserved for future UTM/MGRS.
 */
enum class CoordinateFormat(
    val storedName: String,
    val code: String,
    val displayName: String,
    val example: String
) {
    DD("DD", "DD", "Decimal Degrees", "37.86510° N, 119.53833° W"),
    DMS("DMS", "DMS", "Degrees, Minutes, Seconds", "37°51'54.4\" N, 119°32'18.0\" W"),
    DDM("DDM", "DDM", "Degrees, Decimal Minutes", "37°51.906' N, 119°32.300' W");

    companion object {
        fun fromStoredName(name: String?): CoordinateFormat =
            entries.firstOrNull { it.storedName == name } ?: DD
    }
}

const val ACCURACY_THRESHOLD_MIN_M = 10
const val ACCURACY_THRESHOLD_MAX_M = 100
const val FRESHNESS_TIMEOUT_MIN_S = 5
const val FRESHNESS_TIMEOUT_MAX_S = 60
const val ARRIVAL_PROXIMITY_MIN_M = 5
const val ARRIVAL_PROXIMITY_MAX_M = 500
const val ARRIVAL_PROXIMITY_DEFAULT_M = 25

enum class GpsUpdateProfile(
    val storedName: String,
    val displayName: String,
    val description: String,
    val minTimeMs: Long,
    val minDistanceMeters: Float
) {
    BALANCED("BALANCED", "Balanced", "Update about every 2 s or 2 m of movement", 2000L, 2f),
    HIGH_ACCURACY_TRAIL("HIGH_ACCURACY_TRAIL", "High-Accuracy Trail", "Update every second for trail navigation (higher battery use)", 1000L, 0f),
    BATTERY_SAVER("BATTERY_SAVER", "Battery Saver", "Update about every 5 s or 5 m (lower battery use)", 5000L, 5f);

    companion object {
        fun fromStoredName(name: String?): GpsUpdateProfile =
            entries.firstOrNull { it.storedName == name } ?: BALANCED
    }
}

enum class HeadingReferencePreference(
    val storedName: String,
    val displayName: String,
    val description: String
) {
    MAGNETIC(
        storedName = "MAGNETIC",
        displayName = "Magnetic North",
        description = "Display heading relative to Magnetic North (standalone, no GPS needed)"
    ),
    TRUE_NORTH(
        storedName = "TRUE_NORTH",
        displayName = "True North (when position known)",
        description = "Apply offline geomagnetic declination when a position exists; falls back to Magnetic North otherwise"
    );

    companion object {
        fun fromStoredName(name: String?): HeadingReferencePreference =
            entries.firstOrNull { it.storedName == name } ?: MAGNETIC
    }
}

data class CustomSwatch(
    val id: String,
    val name: String,
    val hex: String
) {
    init {
        require(id.startsWith(CUSTOM_ACCENT_PREFIX))
        require(name.isNotBlank() && name.length <= 40)
        require(normalizeHex(hex) == hex)
    }

    fun encode(): String = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("hex", hex)
        .toString()

    companion object {
        fun decode(raw: String): CustomSwatch = with(JSONObject(raw)) {
            CustomSwatch(
                id = getString("id"),
                name = getString("name").trim().take(40),
                hex = requireNotNull(normalizeHex(getString("hex")))
            )
        }
    }
}

data class AppearancePreset(
    val id: String,
    val name: String,
    val accentId: String = BuiltInAccent.HORIZON_BLUE.storedName,
    val customHex: String = "",
    val surfaceMode: SurfaceMode = SurfaceMode.AMOLED_BLACK,
    val daylightContrastBoost: Boolean = false,
    val glassTransparency: Int = 0,
    val fontId: String = BuiltInFont.SYSTEM.storedName,
    val screenAnimation: ScreenAnimationChoice = ScreenAnimationChoice.CAEPINAX_FLOW,
    val tabAnimation: TabAnimationChoice = TabAnimationChoice.DIRECTIONAL_DROP,
    val motionSpeed: MotionSpeedChoice = MotionSpeedChoice.NORMAL,
    val reduceMotion: Boolean = false
) {
    init {
        require(name.isNotBlank() && name.length <= 40)
        require(glassTransparency in 0..MAX_GLASS_TRANSPARENCY)
        require(!accentId.startsWith(CUSTOM_ACCENT_PREFIX) || normalizeHex(customHex) == customHex)
    }

    fun encode(): String = JSONObject()
        .put("version", 1)
        .put("id", id)
        .put("name", name)
        .put("accentId", accentId)
        .put("customHex", customHex)
        .put("surfaceMode", surfaceMode.storedName)
        .put("daylightContrastBoost", daylightContrastBoost)
        .put("glassTransparency", glassTransparency)
        .put("fontId", fontId)
        .put("screenAnimation", screenAnimation.storedName)
        .put("tabAnimation", tabAnimation.storedName)
        .put("motionSpeed", motionSpeed.storedName)
        .put("reduceMotion", reduceMotion)
        .toString()

    companion object {
        fun decode(raw: String): AppearancePreset = with(JSONObject(raw)) {
            require(getInt("version") == 1)
            AppearancePreset(
                id = getString("id"),
                name = getString("name"),
                accentId = getString("accentId"),
                customHex = optString("customHex", ""),
                surfaceMode = SurfaceMode.fromStoredName(optString("surfaceMode")),
                daylightContrastBoost = optBoolean("daylightContrastBoost", false),
                glassTransparency = optInt("glassTransparency", 0).coerceIn(0, MAX_GLASS_TRANSPARENCY),
                fontId = optString("fontId", BuiltInFont.SYSTEM.storedName),
                screenAnimation = ScreenAnimationChoice.fromStoredName(optString("screenAnimation")),
                tabAnimation = TabAnimationChoice.fromStoredName(optString("tabAnimation")),
                motionSpeed = MotionSpeedChoice.fromStoredName(optString("motionSpeed")),
                reduceMotion = optBoolean("reduceMotion", false)
            )
        }
    }
}

data class MapLayerVisibility(
    val showSavedWaypoints: Boolean = true,
    val showWaypointLabels: Boolean = true,
    val showUserLocationAndAccuracy: Boolean = true,
    val showRoadsAndBuildings: Boolean = true,
    val showGeographicLabels: Boolean = true,
    val showWaterAndNatural: Boolean = true,
    val showAdminBoundaries: Boolean = true,
    val showDirectNavigation: Boolean = true,
    val showCoordinateGrid: Boolean = true,
    val showRecordedTrails: Boolean = true
)

enum class CartographicPreset(
    val storedName: String,
    val displayName: String,
    val description: String
) {
    STANDARD("STANDARD", "Standard", "Balanced contrast and feature density"),
    OUTDOOR_HIGH_CONTRAST("OUTDOOR_HIGH_CONTRAST", "Outdoor High-Contrast", "Bold roads, crisp halos, high-visibility labels"),
    MINIMAL_NIGHT("MINIMAL_NIGHT", "Minimal Night", "Dimmed fills and subtle borders for dark-adapted eyes"),
    TOPO_FOCUS("TOPO_FOCUS", "Topo Focus", "Emphasized water, landcover, boundaries, and grid");

    companion object {
        fun fromStoredName(name: String?): CartographicPreset =
            entries.firstOrNull { it.storedName == name } ?: STANDARD
    }
}

enum class MapLabelDensity(
    val storedName: String,
    val displayName: String,
    val textPaddingDp: Float
) {
    SPARSE("SPARSE", "Sparse", 14f),
    BALANCED("BALANCED", "Balanced", 6f),
    DENSE("DENSE", "Dense", 1f);

    companion object {
        fun fromStoredName(name: String?): MapLabelDensity =
            entries.firstOrNull { it.storedName == name } ?: BALANCED
    }
}

enum class MapMarkerScale(
    val storedName: String,
    val displayName: String,
    val factor: Float
) {
    COMPACT("COMPACT", "Compact", 0.85f),
    NORMAL("NORMAL", "Normal", 1.0f),
    LARGE("LARGE", "Large", 1.25f);

    companion object {
        fun fromStoredName(name: String?): MapMarkerScale =
            entries.firstOrNull { it.storedName == name } ?: NORMAL
    }
}

data class MapCartographyConfig(
    val preset: CartographicPreset = CartographicPreset.STANDARD,
    val labelDensity: MapLabelDensity = MapLabelDensity.BALANCED,
    val markerScale: MapMarkerScale = MapMarkerScale.NORMAL,
    val roadsOpacity: Float = 1.0f,
    val waterOpacity: Float = 1.0f,
    val landcoverOpacity: Float = 0.90f,
    val boundariesOpacity: Float = 0.90f,
    val roadWidthMultiplier: Float = 1.0f,
    val highContrastLabels: Boolean = false
) {
    fun sanitized(): MapCartographyConfig {
        fun clampOpacity(v: Float, fallback: Float): Float =
            if (v.isFinite()) v.coerceIn(0.15f, 1.0f) else fallback
        fun clampWidth(v: Float): Float =
            if (v.isFinite()) v.coerceIn(0.6f, 1.8f) else 1.0f
        return copy(
            roadsOpacity = clampOpacity(roadsOpacity, 1.0f),
            waterOpacity = clampOpacity(waterOpacity, 1.0f),
            landcoverOpacity = clampOpacity(landcoverOpacity, 0.90f),
            boundariesOpacity = clampOpacity(boundariesOpacity, 0.90f),
            roadWidthMultiplier = clampWidth(roadWidthMultiplier)
        )
    }

    companion object {
        fun forPreset(preset: CartographicPreset): MapCartographyConfig = when (preset) {
            CartographicPreset.STANDARD -> MapCartographyConfig(preset = preset)
            CartographicPreset.OUTDOOR_HIGH_CONTRAST -> MapCartographyConfig(
                preset = preset,
                labelDensity = MapLabelDensity.BALANCED,
                markerScale = MapMarkerScale.LARGE,
                roadsOpacity = 1.0f,
                waterOpacity = 1.0f,
                landcoverOpacity = 0.95f,
                boundariesOpacity = 1.0f,
                roadWidthMultiplier = 1.35f,
                highContrastLabels = true
            )
            CartographicPreset.MINIMAL_NIGHT -> MapCartographyConfig(
                preset = preset,
                labelDensity = MapLabelDensity.SPARSE,
                markerScale = MapMarkerScale.NORMAL,
                roadsOpacity = 0.65f,
                waterOpacity = 0.60f,
                landcoverOpacity = 0.45f,
                boundariesOpacity = 0.50f,
                roadWidthMultiplier = 0.85f,
                highContrastLabels = false
            )
            CartographicPreset.TOPO_FOCUS -> MapCartographyConfig(
                preset = preset,
                labelDensity = MapLabelDensity.DENSE,
                markerScale = MapMarkerScale.NORMAL,
                roadsOpacity = 0.75f,
                waterOpacity = 1.0f,
                landcoverOpacity = 1.0f,
                boundariesOpacity = 1.0f,
                roadWidthMultiplier = 0.90f,
                highContrastLabels = true
            )
        }
    }
}

data class CaepinaxPreferencesSnapshot(
    val surfaceMode: SurfaceMode = SurfaceMode.AMOLED_BLACK,
    val accentId: String = BuiltInAccent.HORIZON_BLUE.storedName,
    val daylightContrastBoost: Boolean = false,
    val glassTransparency: Int = 0,
    val fontId: String = BuiltInFont.SYSTEM.storedName,
    val screenAnimation: ScreenAnimationChoice = ScreenAnimationChoice.CAEPINAX_FLOW,
    val tabAnimation: TabAnimationChoice = TabAnimationChoice.DIRECTIONAL_DROP,
    val motionSpeed: MotionSpeedChoice = MotionSpeedChoice.NORMAL,
    val reduceMotion: Boolean = false,
    val unitSystem: UnitSystem = UnitSystem.METRIC,
    val coordinateFormat: CoordinateFormat = CoordinateFormat.DD,
    val customSwatches: Map<String, CustomSwatch> = emptyMap(),
    val presets: Map<String, AppearancePreset> = emptyMap(),
    val importedFontNames: Map<String, String> = emptyMap(),
    val coldStartBannerDismissed: Boolean = false,
    val corruptedStorageRecovered: Boolean = false,
    val gpsUpdateProfile: GpsUpdateProfile = GpsUpdateProfile.BALANCED,
    val accuracyThresholdMeters: Int = 25,
    val liveFreshnessTimeoutSeconds: Int = 15,
    val headingReference: HeadingReferencePreference = HeadingReferencePreference.MAGNETIC,
    val activeWaypointId: String? = null,
    val arrivalProximityMeters: Int = ARRIVAL_PROXIMITY_DEFAULT_M,
    val mapLayers: MapLayerVisibility = MapLayerVisibility(),
    val showDemoBasemap: Boolean = true,
    val mapCartography: MapCartographyConfig = MapCartographyConfig()
)
