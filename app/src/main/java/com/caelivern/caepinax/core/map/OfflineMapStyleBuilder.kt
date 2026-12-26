package com.caelivern.caepinax.core.map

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
    val layerIdsByCategory: Map<MapLayerCategory, List<String>>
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
 * - Deterministic priority ordering for overlapping PMTiles regions.
 * - Categorized layer IDs for zero-reload in-place visibility toggling.
 */
object OfflineMapStyleBuilder {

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
        visibility: MapLayerVisibility
    ): BuiltOfflineStyle {
        val palette = when (theme) {
            MapStyleTheme.AMOLED_DARK -> StylePalette(
                bg = "#000000",
                land = "#07110C",
                park = "#0D1E15",
                landuse = "#111A16",
                water = "#0E334F",
                waterLine = "#4FB8FF",
                road = "#586A7D",
                building = "#1C2733",
                boundary = "#4FB8FF",
                label = "#DCEAF7",
                labelHalo = "#000000",
                grid = "#4FB8FF"
            )
            MapStyleTheme.SMOKY_SLATE -> StylePalette(
                bg = "#12161C",
                land = "#182420",
                park = "#1F3026",
                landuse = "#1B222A",
                water = "#164669",
                waterLine = "#6FCBFF",
                road = "#728599",
                building = "#2A3440",
                boundary = "#6FCBFF",
                label = "#EAF2FA",
                labelHalo = "#12161C",
                grid = "#6FCBFF"
            )
            MapStyleTheme.HIGH_CONTRAST_LIGHT -> StylePalette(
                bg = "#F4F7FA",
                land = "#DCEAD8",
                park = "#CFE5C8",
                landuse = "#E6E9ED",
                water = "#9ACDF2",
                waterLine = "#1E74B3",
                road = "#52606D",
                building = "#C8D0D8",
                boundary = "#0E5A8A",
                label = "#111A24",
                labelHalo = "#FFFFFF",
                grid = "#1E5B85"
            )
        }

        val sources = JSONObject()
        val layers = JSONArray()
        val categoryMap = MapLayerCategory.entries.associateWith { mutableListOf<String>() }

        fun vis(enabled: Boolean): String = if (enabled) "visible" else "none"

        fun addLayer(category: MapLayerCategory?, layer: JSONObject) {
            layers.put(layer)
            if (category != null) {
                categoryMap.getValue(category) += layer.getString("id")
            }
        }

        // Background
        addLayer(
            null,
            JSONObject()
                .put("id", "caepinax-bg")
                .put("type", "background")
                .put("paint", JSONObject().put("background-color", palette.bg))
        )

        // Optional bundled synthetic demonstration GeoJSON basemap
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
                    .put("paint", JSONObject().put("fill-color", palette.land).put("fill-opacity", 0.95))
            )
            addLayer(
                MapLayerCategory.WATER_NATURAL,
                JSONObject()
                    .put("id", "demo-meadow")
                    .put("type", "fill")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","subtype"],"meadow"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                    .put("paint", JSONObject().put("fill-color", palette.park).put("fill-opacity", 0.9))
            )
            addLayer(
                MapLayerCategory.WATER_NATURAL,
                JSONObject()
                    .put("id", "demo-contour")
                    .put("type", "line")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"contour_zone"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                    .put("paint", JSONObject().put("line-color", palette.waterLine).put("line-width", 1.0).put("line-opacity", 0.35))
            )
            addLayer(
                MapLayerCategory.COORDINATE_GRID,
                JSONObject()
                    .put("id", "demo-graticule")
                    .put("type", "line")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"graticule"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showCoordinateGrid)))
                    .put("paint", JSONObject().put("line-color", palette.grid).put("line-width", 0.7).put("line-opacity", 0.18))
            )
            addLayer(
                MapLayerCategory.WATER_NATURAL,
                JSONObject()
                    .put("id", "demo-water")
                    .put("type", "fill")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"water"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                    .put("paint", JSONObject().put("fill-color", palette.water).put("fill-outline-color", palette.waterLine))
            )
            addLayer(
                MapLayerCategory.WATER_NATURAL,
                JSONObject()
                    .put("id", "demo-waterway")
                    .put("type", "line")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"waterway"]"""))
                    .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                    .put("paint", JSONObject().put("line-color", palette.waterLine).put("line-width", 2.0).put("line-opacity", 0.85))
            )
            addLayer(
                MapLayerCategory.ROADS_BUILDINGS,
                JSONObject()
                    .put("id", "demo-road")
                    .put("type", "line")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"road"]"""))
                    .put("layout", JSONObject().put("line-cap", "round").put("line-join", "round").put("visibility", vis(visibility.showRoadsAndBuildings)))
                    .put("paint", JSONObject().put("line-color", palette.road).put("line-width", 3.4))
            )
            addLayer(
                MapLayerCategory.ROADS_BUILDINGS,
                JSONObject()
                    .put("id", "demo-trail")
                    .put("type", "line")
                    .put("source", "demo_basin")
                    .put("filter", JSONArray("""["==",["get","kind"],"trail"]"""))
                    .put("layout", JSONObject().put("line-cap", "round").put("line-join", "round").put("visibility", vis(visibility.showRoadsAndBuildings)))
                    .put("paint", JSONObject().put("line-color", "#D4A359").put("line-width", 2.0).put("line-dasharray", JSONArray(listOf(2.2, 1.8))))
            )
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
                            .put("text-size", 12)
                            .put("text-offset", JSONArray(listOf(0, 1.2)))
                            .put("text-anchor", "top")
                            .put("visibility", vis(visibility.showGeographicLabels))
                    )
                    .put("paint", JSONObject().put("text-color", palette.label).put("text-halo-color", palette.labelHalo).put("text-halo-width", 1.6))
            )
        }

        // Real locally imported PMTiles v3 regions ordered deterministically by priority (low -> high)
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
                addLayer(
                    MapLayerCategory.WATER_NATURAL,
                    JSONObject()
                        .put("id", "${sourceId}_landcover")
                        .put("type", "fill")
                        .put("source", sourceId)
                        .put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                        .put("paint", JSONObject().put("fill-color", palette.land).put("fill-opacity", 0.9))
                )
            }
            schema.park?.let { sl ->
                addLayer(
                    MapLayerCategory.WATER_NATURAL,
                    JSONObject()
                        .put("id", "${sourceId}_park")
                        .put("type", "fill")
                        .put("source", sourceId)
                        .put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                        .put("paint", JSONObject().put("fill-color", palette.park).put("fill-opacity", 0.85))
                )
            }
            schema.landuse?.let { sl ->
                addLayer(
                    MapLayerCategory.WATER_NATURAL,
                    JSONObject()
                        .put("id", "${sourceId}_landuse")
                        .put("type", "fill")
                        .put("source", sourceId)
                        .put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                        .put("paint", JSONObject().put("fill-color", palette.landuse).put("fill-opacity", 0.7))
                )
            }
            schema.water?.let { sl ->
                addLayer(
                    MapLayerCategory.WATER_NATURAL,
                    JSONObject()
                        .put("id", "${sourceId}_water")
                        .put("type", "fill")
                        .put("source", sourceId)
                        .put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                        .put("paint", JSONObject().put("fill-color", palette.water).put("fill-outline-color", palette.waterLine))
                )
            }
            schema.waterway?.let { sl ->
                addLayer(
                    MapLayerCategory.WATER_NATURAL,
                    JSONObject()
                        .put("id", "${sourceId}_waterway")
                        .put("type", "line")
                        .put("source", sourceId)
                        .put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showWaterAndNatural)))
                        .put("paint", JSONObject().put("line-color", palette.waterLine).put("line-width", 2.0))
                )
            }
            schema.buildings?.let { sl ->
                addLayer(
                    MapLayerCategory.ROADS_BUILDINGS,
                    JSONObject()
                        .put("id", "${sourceId}_building")
                        .put("type", "fill")
                        .put("source", sourceId)
                        .put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showRoadsAndBuildings)))
                        .put("paint", JSONObject().put("fill-color", palette.building).put("fill-opacity", 0.85))
                )
            }
            schema.roads?.let { sl ->
                addLayer(
                    MapLayerCategory.ROADS_BUILDINGS,
                    JSONObject()
                        .put("id", "${sourceId}_roads")
                        .put("type", "line")
                        .put("source", sourceId)
                        .put("source-layer", sl)
                        .put("layout", JSONObject().put("line-cap", "round").put("line-join", "round").put("visibility", vis(visibility.showRoadsAndBuildings)))
                        .put("paint", JSONObject().put("line-color", palette.road).put("line-width", 2.6))
                )
            }
            schema.boundaries?.let { sl ->
                addLayer(
                    MapLayerCategory.ADMIN_BOUNDARIES,
                    JSONObject()
                        .put("id", "${sourceId}_boundary")
                        .put("type", "line")
                        .put("source", sourceId)
                        .put("source-layer", sl)
                        .put("layout", JSONObject().put("visibility", vis(visibility.showAdminBoundaries)))
                        .put("paint", JSONObject().put("line-color", palette.boundary).put("line-width", 1.5).put("line-dasharray", JSONArray(listOf(4.0, 2.0))))
                )
            }
            schema.places?.let { sl ->
                addLayer(
                    MapLayerCategory.GEO_LABELS,
                    JSONObject()
                        .put("id", "${sourceId}_places")
                        .put("type", "symbol")
                        .put("source", sourceId)
                        .put("source-layer", sl)
                        .put(
                            "layout",
                            JSONObject()
                                .put("text-field", JSONArray("""["coalesce",["get","name"],""]"""))
                                .put("text-font", JSONArray(listOf("Inter Regular")))
                                .put("text-size", 13)
                                .put("visibility", vis(visibility.showGeographicLabels))
                        )
                        .put("paint", JSONObject().put("text-color", palette.label).put("text-halo-color", palette.labelHalo).put("text-halo-width", 1.6))
                )
            }
            schema.pois?.let { sl ->
                addLayer(
                    MapLayerCategory.GEO_LABELS,
                    JSONObject()
                        .put("id", "${sourceId}_pois")
                        .put("type", "symbol")
                        .put("source", sourceId)
                        .put("source-layer", sl)
                        .put(
                            "layout",
                            JSONObject()
                                .put("text-field", JSONArray("""["coalesce",["get","name"],""]"""))
                                .put("text-font", JSONArray(listOf("Inter Regular")))
                                .put("text-size", 11)
                                .put("visibility", vis(visibility.showGeographicLabels))
                        )
                        .put("paint", JSONObject().put("text-color", palette.label).put("text-halo-color", palette.labelHalo).put("text-halo-width", 1.4))
                )
            }
        }

        val root = JSONObject()
            .put("version", 8)
            .put("name", "Caepinax Offline Style (${theme.name})")
            .put("glyphs", "asset://map/glyphs/{fontstack}/{range}.pbf")
            .put("sources", sources)
            .put("layers", layers)

        return BuiltOfflineStyle(
            json = root.toString(),
            layerIdsByCategory = categoryMap.mapValues { it.value.toList() }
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
