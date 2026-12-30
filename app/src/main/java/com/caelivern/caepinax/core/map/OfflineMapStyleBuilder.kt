package com.caelivern.caepinax.core.map

import com.caelivern.caepinax.core.designsystem.theme.CartographicPreset
import com.caelivern.caepinax.core.designsystem.theme.MapCartographyConfig
import com.caelivern.caepinax.core.designsystem.theme.MapLayerVisibility
import com.caelivern.caepinax.core.location.GeoPoint
import com.caelivern.caepinax.core.offline.CoverageStatus
import com.caelivern.caepinax.core.offline.OfflineRegion
import org.json.JSONArray
import org.json.JSONObject

data class EnabledRegionSource(
    val region: OfflineRegion,
    val absoluteFilePath: String
)

enum class MapLayerCategory {
    WATER_NATURAL,
    ROADS_BUILDINGS,
    ADMIN_BOUNDARIES,
    GEO_LABELS,
    COORDINATE_GRID
}

data class ResolvedRegionSchema(
    val landcover: String?,
    val park: String?,
    val landuse: String?,
    val water: String?,
    val waterway: String?,
    val roads: String?,
    val buildings: String?,
    val boundaries: String?,
    val places: String?,
    val pois: String?
)

data class BuiltOfflineStyle(
    val json: String,
    val layerIdsByCategory: Map<MapLayerCategory, List<String>>,
    val waterFillLayerIds: List<String> = emptyList(),
    val waterLineLayerIds: List<String> = emptyList(),
    val landcoverFillLayerIds: List<String> = emptyList(),
    val roadLineLayerIds: List<String> = emptyList(),
    val buildingFillLayerIds: List<String> = emptyList(),
    val boundaryLineLayerIds: List<String> = emptyList()
)

/**
 * Resolves actual vector-layer names across OpenMapTiles, Protomaps Basemaps, Shortbread,
 * and common aliases so styles degrade gracefully when a package omits layers.
 */
object VectorSchemaResolver {
    fun resolve(vectorLayers: List<String>): ResolvedRegionSchema {
        val byLower = vectorLayers.associateBy { it.lowercase() }
        fun firstMatch(vararg candidates: String): String? =
            candidates.firstNotNullOfOrNull { byLower[it] }

        return ResolvedRegionSchema(
            landcover = firstMatch("landcover", "land", "earth", "natural"),
            park = firstMatch("park", "parks", "protected_area", "forest"),
            landuse = firstMatch("landuse", "land_use"),
            water = firstMatch("water", "ocean", "lakes"),
            waterway = firstMatch("waterway", "water_lines", "rivers"),
            roads = firstMatch("transportation", "roads", "road", "streets"),
            buildings = firstMatch("building", "buildings"),
            boundaries = firstMatch("boundary", "boundaries", "admin", "admin_boundaries"),
            places = firstMatch("place", "places", "place_label"),
            pois = firstMatch("poi", "pois", "poi_label")
        )
    }
}

/**
 * Pure-Kotlin MapLibre Style Spec v8 generator supporting:
 * - Zero remote URLs (only `asset://` and `pmtiles://file://` URIs).
 * - Persistent cartographic presets, label density, high-contrast labels, opacity & road width.
 * - Deterministic priority ordering for overlapping PMTiles regions.
 * - Categorized layer IDs for zero-reload in-place visibility & opacity updates.
 */
object OfflineMapStyleBuilder {

    fun validateStyleJson(json: String): Boolean {
        if (json.contains("http://", ignoreCase = true) || json.contains("https://", ignoreCase = true)) {
            return false
        }
        return runCatching {
            val root = JSONObject(json)
            root.optInt("version", -1) == 8 &&
                root.optJSONObject("sources") != null &&
                root.optJSONArray("layers") != null
        }.getOrDefault(false)
    }

    fun computeCoverageStatus(
        center: GeoPoint,
        enabledRegions: List<OfflineRegion>,
        demoBasemapEnabled: Boolean
    ): CoverageStatus {
        val covering = enabledRegions
            .filter { it.enabled && it.bounds.contains(center) }
            .sortedByDescending { it.priority }
            .map { it.displayName }
        return when {
            covering.isNotEmpty() -> CoverageStatus.CoveredByRegions(covering)
            demoBasemapEnabled -> CoverageStatus.DemoOnly
            else -> CoverageStatus.MissingCoverage
        }
    }

    fun buildStyle(
        theme: MapStyleTheme,
        enabledRegions: List<EnabledRegionSource>,
        includeDemoBasemap: Boolean,
        visibility: MapLayerVisibility,
        cartography: MapCartographyConfig = MapCartographyConfig()
    ): BuiltOfflineStyle {
        val safeCarto = cartography.sanitized()
        val preset = safeCarto.preset
        val haloWidth = if (safeCarto.highContrastLabels || preset == CartographicPreset.OUTDOOR_HIGH_CONTRAST) 2.4 else 1.6
        val labelBoost = if (safeCarto.highContrastLabels || preset == CartographicPreset.OUTDOOR_HIGH_CONTRAST) 1 else 0
        val gridOpacity = if (preset == CartographicPreset.TOPO_FOCUS) 0.30 else if (preset == CartographicPreset.MINIMAL_NIGHT) 0.12 else 0.18
        val widthMult = safeCarto.roadWidthMultiplier.toDouble()

        val palette = when (theme) {
            MapStyleTheme.AMOLED_DARK -> StylePalette(
                bg = "#000000",
                land = if (preset == CartographicPreset.MINIMAL_NIGHT) "#040806" else "#07110C",
                park = if (preset == CartographicPreset.TOPO_FOCUS) "#133020" else "#0D1E15",
                landuse = "#111A16",
                water = if (preset == CartographicPreset.OUTDOOR_HIGH_CONTRAST) "#134970" else "#0E334F",
                waterLine = if (preset == CartographicPreset.OUTDOOR_HIGH_CONTRAST) "#6FCBFF" else "#4FB8FF",
                road = if (preset == CartographicPreset.OUTDOOR_HIGH_CONTRAST) "#9BB0C4" else "#586A7D",
                building = "#1C2733",
                boundary = if (preset == CartographicPreset.TOPO_FOCUS) "#6FCBFF" else "#4FB8FF",
                label = if (safeCarto.highContrastLabels) "#FFFFFF" else "#DCEAF7",
                labelHalo = "#000000",
                grid = "#4FB8FF"
            )
            MapStyleTheme.SMOKY_SLATE -> StylePalette(
                bg = "#12161C",
                land = "#182420",
                park = if (preset == CartographicPreset.TOPO_FOCUS) "#243D2F" else "#1F3026",
                landuse = "#1B222A",
                water = if (preset == CartographicPreset.OUTDOOR_HIGH_CONTRAST) "#1D5A85" else "#164669",
                waterLine = "#6FCBFF",
                road = if (preset == CartographicPreset.OUTDOOR_HIGH_CONTRAST) "#B0C4D8" else "#728599",
                building = "#2A3440",
                boundary = "#6FCBFF",
                label = if (safeCarto.highContrastLabels) "#FFFFFF" else "#EAF2FA",
                labelHalo = "#12161C",
                grid = "#6FCBFF"
            )
            MapStyleTheme.HIGH_CONTRAST_LIGHT -> StylePalette(
                bg = "#F4F7FA",
                land = "#DCEAD8",
                park = if (preset == CartographicPreset.TOPO_FOCUS) "#BDDDB3" else "#CFE5C8",
                landuse = "#E6E9ED",
                water = "#9ACDF2",
                waterLine = if (preset == CartographicPreset.OUTDOOR_HIGH_CONTRAST) "#0E4C7A" else "#1E74B3",
                road = if (preset == CartographicPreset.OUTDOOR_HIGH_CONTRAST) "#2E3A46" else "#52606D",
                building = "#C8D0D8",
                boundary = "#0E5A8A",
                label = if (safeCarto.highContrastLabels) "#000000" else "#111A24",
                labelHalo = "#FFFFFF",
                grid = "#1E5B85"
            )
        }

        val sources = JSONObject()
        val layers = JSONArray()
        val categoryMap = MapLayerCategory.entries.associateWith { mutableListOf<String>() }
        val waterFillIds = mutableListOf<String>()
        val waterLineIds = mutableListOf<String>()
        val landcoverFillIds = mutableListOf<String>()
        val roadLineIds = mutableListOf<String>()
        val buildingFillIds = mutableListOf<String>()
        val boundaryLineIds = mutableListOf<String>()

        fun vis(enabled: Boolean): String = if (enabled) "visible" else "none"

        fun addLayer(category: MapLayerCategory?, layer: JSONObject) {
            layers.put(layer)
            if (category != null) {
                categoryMap.getValue(category) += layer.getString("id")
            }
        }

        addLayer(
            null,
            JSONObject()
                .put("id", "caepinax-bg")
                .put("type", "background")
                .put("paint", JSONObject().put("background-color", palette.bg))
        )

        if (includeDemoBasemap) {
            sources.put(
                "demo_basin",
                JSONObject()
                    .put("type", "geojson")
                    .put("data", "asset://map/demo_basin.geojson")
            )
            addLayer(
                MapLayerCategory.WATER_NATURAL,
                JSONObject()
                    .put("id", "demo-forest")
                    .put("type", "fill")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","subtype"],"forest"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                    .put("paint", JSONObject().put("fill-color", palette.land).put("fill-opacity", safeCarto.landcoverOpacity.toDouble()))
            )
            landcoverFillIds += "demo-forest"

            addLayer(
                MapLayerCategory.WATER_NATURAL,
                JSONObject()
                    .put("id", "demo-meadow")
                    .put("type", "fill")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","subtype"],"meadow"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                    .put("paint", JSONObject().put("fill-color", palette.park).put("fill-opacity", safeCarto.landcoverOpacity.toDouble()))
            )
            landcoverFillIds += "demo-meadow"

            addLayer(
                MapLayerCategory.WATER_NATURAL,
                JSONObject()
                    .put("id", "demo-contour")
                    .put("type", "line")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"contour_zone"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                    .put("paint", JSONObject().put("line-color", palette.waterLine).put("line-width", if (preset == CartographicPreset.TOPO_FOCUS) 1.5 else 1.0).put("line-opacity", (0.35 * safeCarto.landcoverOpacity).toDouble()))
            )
            addLayer(
                MapLayerCategory.COORDINATE_GRID,
                JSONObject()
                    .put("id", "demo-graticule")
                    .put("type", "line")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"graticule"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showCoordinateGrid)))
                    .put("paint", JSONObject().put("line-color", palette.grid).put("line-width", if (preset == CartographicPreset.TOPO_FOCUS) 0.9 else 0.7).put("line-opacity", gridOpacity))
            )
            addLayer(
                MapLayerCategory.WATER_NATURAL,
                JSONObject()
                    .put("id", "demo-water")
                    .put("type", "fill")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"water"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                    .put("paint", JSONObject().put("fill-color", palette.water).put("fill-outline-color", palette.waterLine).put("fill-opacity", safeCarto.waterOpacity.toDouble()))
            )
            waterFillIds += "demo-water"

            addLayer(
                MapLayerCategory.WATER_NATURAL,
                JSONObject()
                    .put("id", "demo-waterway")
                    .put("type", "line")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"waterway"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                    .put("paint", JSONObject().put("line-color", palette.waterLine).put("line-width", 2.0).put("line-opacity", safeCarto.waterOpacity.toDouble()))
            )
            waterLineIds += "demo-waterway"

            addLayer(
                MapLayerCategory.ROADS_BUILDINGS,
                JSONObject()
                    .put("id", "demo-road")
                    .put("type", "line")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"road"]"""))
                    .put("layout", JSONObject().put("line-cap", "round").put("line-join", "round").put("visibility", vis(visibility.showRoadsAndBuildings)))
                    .put("paint", JSONObject().put("line-color", palette.road).put("line-width", 3.4 * widthMult).put("line-opacity", safeCarto.roadsOpacity.toDouble()))
            )
            roadLineIds += "demo-road"

            addLayer(
                MapLayerCategory.ROADS_BUILDINGS,
                JSONObject()
                    .put("id", "demo-trail")
                    .put("type", "line")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"trail"]"""))
                    .put("layout", JSONObject().put("line-cap", "round").put("line-join", "round").put("visibility", vis(visibility.showRoadsAndBuildings)))
                    .put("paint", JSONObject().put("line-color", "#D4A359").put("line-width", 2.0 * widthMult).put("line-dasharray", JSONArray(listOf(2.2, 1.8))).put("line-opacity", safeCarto.roadsOpacity.toDouble()))
            )
            roadLineIds += "demo-trail"

            addLayer(
                MapLayerCategory.GEO_LABELS,
                JSONObject()
                    .put("id", "demo-landmark-dot")
                    .put("type", "circle")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"landmark"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showGeographicLabels)))
                    .put("paint", JSONObject().put("circle-radius", 4.2).put("circle-color", palette.waterLine).put("circle-stroke-color", palette.labelHalo).put("circle-stroke-width", 1.4))
            )
            addLayer(
                MapLayerCategory.GEO_LABELS,
                JSONObject()
                    .put("id", "demo-landmark-label")
                    .put("type", "symbol")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"landmark"]"""))
                    .put(
                        "layout",
                        JSONObject()
                            .put("text-field", JSONArray("""["get","name"]"""))
                            .put("text-font", JSONArray(listOf("Inter Regular")))
                            .put("text-size", 12 + labelBoost)
                            .put("text-padding", safeCarto.labelDensity.textPaddingDp.toDouble())
                            .put("text-offset", JSONArray(listOf(0, 1.2)))
                            .put("text-anchor", "top")
                            .put("visibility", vis(visibility.showGeographicLabels))
                    )
                    .put("paint", JSONObject().put("text-color", palette.label).put("text-halo-color", palette.labelHalo).put("text-halo-width", haloWidth))
            )
        }

        val ordered = enabledRegions
            .filter { it.region.enabled }
            .sortedBy { it.region.priority }

        ordered.forEach { src ->
            val r = src.region
            val sourceId = "pmtiles_${r.id}"
            sources.put(
                sourceId,
                JSONObject()
                    .put("type", "vector")
                    .put("url", "pmtiles://file://${src.absoluteFilePath}")
            )
            val schema = VectorSchemaResolver.resolve(r.vectorLayers)

            schema.landcover?.let { sl ->
                val id = "${sourceId}_landcover"
                addLayer(
                    MapLayerCategory.WATER_NATURAL,
                    JSONObject().put("id", id).put("type", "fill").put("source", sourceId).put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                        .put("paint", JSONObject().put("fill-color", palette.land).put("fill-opacity", safeCarto.landcoverOpacity.toDouble()))
                )
                landcoverFillIds += id
            }
            schema.park?.let { sl ->
                val id = "${sourceId}_park"
                addLayer(
                    MapLayerCategory.WATER_NATURAL,
                    JSONObject().put("id", id).put("type", "fill").put("source", sourceId).put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                        .put("paint", JSONObject().put("fill-color", palette.park).put("fill-opacity", safeCarto.landcoverOpacity.toDouble()))
                )
                landcoverFillIds += id
            }
            schema.landuse?.let { sl ->
                val id = "${sourceId}_landuse"
                addLayer(
                    MapLayerCategory.WATER_NATURAL,
                    JSONObject().put("id", id).put("type", "fill").put("source", sourceId).put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                        .put("paint", JSONObject().put("fill-color", palette.landuse).put("fill-opacity", (safeCarto.landcoverOpacity * 0.8f).toDouble()))
                )
                landcoverFillIds += id
            }
            schema.water?.let { sl ->
                val id = "${sourceId}_water"
                addLayer(
                    MapLayerCategory.WATER_NATURAL,
                    JSONObject().put("id", id).put("type", "fill").put("source", sourceId).put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                        .put("paint", JSONObject().put("fill-color", palette.water).put("fill-outline-color", palette.waterLine).put("fill-opacity", safeCarto.waterOpacity.toDouble()))
                )
                waterFillIds += id
            }
            schema.waterway?.let { sl ->
                val id = "${sourceId}_waterway"
                addLayer(
                    MapLayerCategory.WATER_NATURAL,
                    JSONObject().put("id", id).put("type", "line").put("source", sourceId).put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                        .put("paint", JSONObject().put("line-color", palette.waterLine).put("line-width", 2.0).put("line-opacity", safeCarto.waterOpacity.toDouble()))
                )
                waterLineIds += id
            }
            schema.buildings?.let { sl ->
                val id = "${sourceId}_building"
                addLayer(
                    MapLayerCategory.ROADS_BUILDINGS,
                    JSONObject().put("id", id).put("type", "fill").put("source", sourceId).put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showRoadsAndBuildings)))
                        .put("paint", JSONObject().put("fill-color", palette.building).put("fill-opacity", (safeCarto.roadsOpacity * 0.85f).toDouble()))
                )
                buildingFillIds += id
            }
            schema.roads?.let { sl ->
                val id = "${sourceId}_roads"
                addLayer(
                    MapLayerCategory.ROADS_BUILDINGS,
                    JSONObject().put("id", id).put("type", "line").put("source", sourceId).put("source-layer", sl)
                        .put("layout", JSONObject().put("line-cap", "round").put("line-join", "round").put("visibility", vis(visibility.showRoadsAndBuildings)))
                        .put("paint", JSONObject().put("line-color", palette.road).put("line-width", 2.6 * widthMult).put("line-opacity", safeCarto.roadsOpacity.toDouble()))
                )
                roadLineIds += id
            }
            schema.boundaries?.let { sl ->
                val id = "${sourceId}_boundary"
                addLayer(
                    MapLayerCategory.ADMIN_BOUNDARIES,
                    JSONObject().put("id", id).put("type", "line").put("source", sourceId).put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showAdminBoundaries)))
                        .put("paint", JSONObject().put("line-color", palette.boundary).put("line-width", 1.5).put("line-dasharray", JSONArray(listOf(4.0, 2.0))).put("line-opacity", safeCarto.boundariesOpacity.toDouble()))
                )
                boundaryLineIds += id
            }
            schema.places?.let { sl ->
                addLayer(
                    MapLayerCategory.GEO_LABELS,
                    JSONObject().put("id", "${sourceId}_places").put("type", "symbol").put("source", sourceId).put("source-layer", sl)
                        .put(
                            "layout",
                            JSONObject()
                                .put("text-field", JSONArray("""["coalesce",["get","name"],""]"""))
                                .put("text-font", JSONArray(listOf("Inter Regular")))
                                .put("text-size", 13 + labelBoost)
                                .put("text-padding", safeCarto.labelDensity.textPaddingDp.toDouble())
                                .put("visibility", vis(visibility.showGeographicLabels))
                        )
                        .put("paint", JSONObject().put("text-color", palette.label).put("text-halo-color", palette.labelHalo).put("text-halo-width", haloWidth))
                )
            }
            schema.pois?.let { sl ->
                addLayer(
                    MapLayerCategory.GEO_LABELS,
                    JSONObject().put("id", "${sourceId}_pois").put("type", "symbol").put("source", sourceId).put("source-layer", sl)
                        .put(
                            "layout",
                            JSONObject()
                                .put("text-field", JSONArray("""["coalesce",["get","name"],""]"""))
                                .put("text-font", JSONArray(listOf("Inter Regular")))
                                .put("text-size", 11 + labelBoost)
                                .put("text-padding", safeCarto.labelDensity.textPaddingDp.toDouble())
                                .put("visibility", vis(visibility.showGeographicLabels))
                        )
                        .put("paint", JSONObject().put("text-color", palette.label).put("text-halo-color", palette.labelHalo).put("text-halo-width", haloWidth))
                )
            }
        }

        val root = JSONObject()
            .put("version", 8)
            .put("name", "Caepinax Offline Style (${theme.name}/${preset.name})")
            .put("glyphs", "asset://map/glyphs/{fontstack}/{range}.pbf")
            .put("sources", sources)
            .put("layers", layers)

        return BuiltOfflineStyle(
            json = root.toString(),
            layerIdsByCategory = categoryMap.mapValues { it.value.toList() },
            waterFillLayerIds = waterFillIds,
            waterLineLayerIds = waterLineIds,
            landcoverFillLayerIds = landcoverFillIds,
            roadLineLayerIds = roadLineIds,
            buildingFillLayerIds = buildingFillIds,
            boundaryLineLayerIds = boundaryLineIds
        )
    }

    private data class StylePalette(
        val bg: String,
        val land: String,
        val park: String,
        val landuse: String,
        val water: String,
        val waterLine: String,
        val road: String,
        val building: String,
        val boundary: String,
        val label: String,
        val labelHalo: String,
        val grid: String
    )
}
