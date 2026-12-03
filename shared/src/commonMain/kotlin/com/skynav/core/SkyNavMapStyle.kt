package com.skynav.core

/**
 * SkyNav's own map style, designed for flying rather than driving (SeeYou-Navigator-like):
 *  - ground coloured by height + soft multi-directional relief (from free elevation tiles),
 *  - water and rivers clearly blue, forests faint,
 *  - only the roads you can see from the air, thin; no shops, buildings or POI clutter,
 *  - towns and named peaks with their height,
 *  - contour lines with labels every 100 m when a MapTiler key is set.
 *
 * Vector data: OpenFreeMap (OpenMapTiles schema, free, no key). Shared by the Android and iPhone apps, so both draw the same map; each app writes it to a file
 * (the offline downloader fetches everything it references, including the relief).
 */
object SkyNavMapStyle {
    const val OFM = "https://tiles.openfreemap.org"
    const val DEM = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png"

    /** Height colours (m → colour) of the light and dark SkyNav maps, as in [build] / [darken]. */
    val RAMP_LIGHT = listOf(0 to "#e6f0d6", 100 to "#cfe6b0", 250 to "#b4d98a", 450 to "#9ccb68", 600 to "#8fc25a",
        750 to "#98c25a", 900 to "#c4d86c", 1050 to "#e8e47e", 1200 to "#f2e88a", 1350 to "#ebcd74", 1500 to "#d9ae62",
        1800 to "#bf9458", 2300 to "#b6a697", 3200 to "#ddd8d3", 4500 to "#ffffff")
    val RAMP_DARK = listOf(0 to "#161c22", 100 to "#18221e", 250 to "#1b2a20", 450 to "#1f3322", 600 to "#263723",
        750 to "#303a24", 900 to "#3a3d25", 1050 to "#443f27", 1200 to "#4c4128", 1350 to "#52422b", 1500 to "#55432f",
        1800 to "#56483d", 2300 to "#5e5a56", 3200 to "#7d7b79", 4500 to "#a9a9a9")

    /** The fixed height colours as a color-relief expression (JSON). */
    fun fixedRamp(dark: Boolean): String = rampJson((if (dark) RAMP_DARK else RAMP_LIGHT).map { it.first.toDouble() to it.second })

    /**
     * "Relative to screen" height colours: the green → yellow → brown part of the scale (250–1800 m colours)
     * is stretched over the heights actually on screen, [lo]..[hi] m, so benches, plateaus and small
     * ridges stand out. Below [lo] / above [hi] the end colours.
     */
    fun adaptiveRamp(lo: Double, hi: Double, dark: Boolean): String {
        val band = (if (dark) RAMP_DARK else RAMP_LIGHT).filter { it.first in 250..1800 }
        val span = (hi - lo).coerceAtLeast(100.0)
        val n = band.size - 1
        return rampJson(band.mapIndexed { i, (_, c) -> (lo + span * i / n) to c })
    }

    private fun rampJson(stops: List<Pair<Double, String>>): String =
        """["interpolate", ["linear"], ["elevation"], """ +
            stops.joinToString(", ") { (h, c) -> fmt("%.1f, \"%s\"", h, c) } + "]"

    /**
     * SkyNav Dark: the same map (same data, offline from the same packs) in a dark palette – deep
     * blue-grey ground with muted height colours, grey roads, light labels on dark halos. Made by
     * swapping the colours of the light style, so both always show the same things.
     */
    fun darken(light: String): String {
        var s = light
        val swaps = listOf(
            "\"background-color\": \"#eef3e6\"" to "\"background-color\": \"#141a20\"",
            "0, \"#e6f0d6\", 100, \"#cfe6b0\", 250, \"#b4d98a\", 450, \"#9ccb68\", 600, \"#8fc25a\", 750, \"#98c25a\"" to
                "0, \"#161c22\", 100, \"#18221e\", 250, \"#1b2a20\", 450, \"#1f3322\", 600, \"#263723\", 750, \"#303a24\"",
            "900, \"#c4d86c\", 1050, \"#e8e47e\", 1200, \"#f2e88a\", 1350, \"#ebcd74\", 1500, \"#d9ae62\", 1800, \"#bf9458\"" to
                "900, \"#3a3d25\", 1050, \"#443f27\", 1200, \"#4c4128\", 1350, \"#52422b\", 1500, \"#55432f\", 1800, \"#56483d\"",
            "2300, \"#b6a697\", 3200, \"#ddd8d3\", 4500, \"#ffffff\"" to "2300, \"#5e5a56\", 3200, \"#7d7b79\", 4500, \"#a9a9a9\"",
            "\"fill-color\": \"#4f8a3c\"" to "\"fill-color\": \"#5f9a4c\"",
            "\"fill-color\": \"#ffffff\", \"fill-opacity\": 0.8" to "\"fill-color\": \"#9aa3ad\", \"fill-opacity\": 0.45",
            "\"hillshade-shadow-color\": \"#4a3c28\"" to "\"hillshade-shadow-color\": \"#000000\"",
            "rgba(255, 250, 215, 0.6)" to "rgba(255, 255, 255, 0.12)",
            "\"hillshade-accent-color\": \"#5a4a32\"" to "\"hillshade-accent-color\": \"#05070a\"",
            "\"fill-color\": \"#3f9de6\"" to "\"fill-color\": \"#1d4a72\"",
            "#2f8fe0" to "#2d6ca3", "#4aa0e2" to "#2d6ca3",
            "#8a7f95" to "#8a80a8",
            "\"line-color\": \"#ffffff\"" to "\"line-color\": \"#7c838c\"",
            "#7d7d7d" to "#6a6f75", "#6a6a8a" to "#5c5c7c",
            "#9a7a4e" to "#b8955f", "#8a6a3e" to "#cfa86e", "#6e5230" to "#e0c48e",
            "#1d5f99" to "#86bdf0", "#4a3218" to "#ecd6aa", "#6b4a26" to "#d0a26a",
            "\"circle-stroke-color\": \"#ffffff\"" to "\"circle-stroke-color\": \"#141a20\"",
            "#333333" to "#d6dbe1", "#3a3a3a" to "#e0e4e8", "#111111" to "#f4f6f8",
        )
        for ((a, b) in swaps) s = s.replace(a, b)
        // label halos: white → dark
        s = s.replace(Regex("rgba\\(255,255,255,0\\.(8|85|9)\\)"), "rgba(14,18,24,0.85)")
        return s.replace("\"name\": \"SkyNav Flying\"", "\"name\": \"SkyNav Dark\"")
    }

    /**
     * @param mapPack / demPack  region pack files (pmtiles://file://…): map and relief then come from
     *   the phone, fully offline, instead of OpenFreeMap and AWS.
     */
    fun build(maptilerKey: String?, demMaxZoom: Int, mapPack: String? = null, demPack: String? = null, contourPack: String? = null): String {
        val omtSource = if (mapPack != null) """{"type": "vector", "url": "$mapPack",
            "attribution": "© OpenStreetMap contributors"}""" else """{"type": "vector", "url": "$OFM/planet"}"""
        val demSource = if (demPack != null) """{"type": "raster-dem", "url": "$demPack", "encoding": "terrarium", "tileSize": 256,
            "attribution": "Elevation: Mapzen/AWS Terrain Tiles"}"""
            else """{"type": "raster-dem", "tiles": ["$DEM"], "encoding": "terrarium", "tileSize": 256, "maxzoom": $demMaxZoom,
            "attribution": "Elevation: Mapzen/AWS Terrain Tiles"}"""
        // Contour lines: from the region pack (offline) if it has them, else MapTiler (online, needs a key)
        val contourSource = when {
            contourPack != null -> """,
    "contours": {"type": "vector", "url": "$contourPack"}"""
            maptilerKey != null -> """,
    "contours": {"type": "vector", "url": "https://api.maptiler.com/tiles/contours/tiles.json?key=$maptilerKey"}"""
            else -> ""
        }
        val contourLayers = if (contourSource.isNotEmpty()) """
    {"id": "contour", "type": "line", "source": "contours", "source-layer": "contour", "minzoom": 11,
     "filter": ["!=", ["get", "nth_line"], 10],
     "paint": {"line-color": "#9a7a4e", "line-opacity": 0.25, "line-width": ["interpolate", ["linear"], ["zoom"], 11, 0.3, 15, 0.6]}},
    {"id": "contour-index", "type": "line", "source": "contours", "source-layer": "contour", "minzoom": 10,
     "filter": ["==", ["get", "nth_line"], 10],
     "paint": {"line-color": "#8a6a3e", "line-opacity": 0.45, "line-width": ["interpolate", ["linear"], ["zoom"], 10, 0.5, 15, 1.1]}},
    {"id": "contour-label", "type": "symbol", "source": "contours", "source-layer": "contour", "minzoom": 12,
     "filter": ["==", ["get", "nth_line"], 10],
     "layout": {"symbol-placement": "line", "text-field": ["concat", ["to-string", ["get", "height"]], " m"],
                "text-font": ["Noto Sans Regular"], "text-size": 10, "symbol-spacing": 350},
     "paint": {"text-color": "#6e5230", "text-halo-color": "rgba(255,255,255,0.85)", "text-halo-width": 1.2}},""" else ""

        return """
{
  "version": 8,
  "name": "SkyNav Flying",
  "glyphs": "$OFM/fonts/{fontstack}/{range}.pbf",
  "sources": {
    "omt": $omtSource,
    "dem": $demSource$contourSource
  },
  "layers": [
    {"id": "background", "type": "background", "paint": {"background-color": "#eef3e6"}},

    {"id": "relief-colour", "type": "color-relief", "source": "dem",
     "paint": {"color-relief-opacity": 1.0, "color-relief-color":
       ["interpolate", ["linear"], ["elevation"],
         0, "#e6f0d6", 100, "#cfe6b0", 250, "#b4d98a", 450, "#9ccb68", 600, "#8fc25a", 750, "#98c25a",
         900, "#c4d86c", 1050, "#e8e47e", 1200, "#f2e88a", 1350, "#ebcd74", 1500, "#d9ae62", 1800, "#bf9458",
         2300, "#b6a697", 3200, "#ddd8d3", 4500, "#ffffff"
       ]}},
    {"id": "landcover-wood", "type": "fill", "source": "omt", "source-layer": "landcover",
     "filter": ["==", ["get", "class"], "wood"],
     "paint": {"fill-color": "#4f8a3c", "fill-opacity": ["interpolate", ["linear"], ["zoom"], 10, 0.0, 14, 0.12]}},
    {"id": "landcover-ice", "type": "fill", "source": "omt", "source-layer": "landcover",
     "filter": ["==", ["get", "class"], "ice"], "paint": {"fill-color": "#ffffff", "fill-opacity": 0.8}},
    {"id": "hillshade", "type": "hillshade", "source": "dem",
     "paint": {"hillshade-method": "multidirectional", "hillshade-exaggeration": 0.9,
               "hillshade-shadow-color": "#4a3c28", "hillshade-highlight-color": "rgba(255, 250, 215, 0.6)",
               "hillshade-accent-color": "#5a4a32"}},

    {"id": "water", "type": "fill", "source": "omt", "source-layer": "water",
     "paint": {"fill-color": "#3f9de6"}},
    {"id": "river", "type": "line", "source": "omt", "source-layer": "waterway",
     "filter": ["==", ["get", "class"], "river"],
     "paint": {"line-color": "#2f8fe0", "line-width": ["interpolate", ["linear"], ["zoom"], 7, 1.0, 14, 3.0]}},
    {"id": "stream", "type": "line", "source": "omt", "source-layer": "waterway", "minzoom": 12,
     "filter": ["!=", ["get", "class"], "river"],
     "paint": {"line-color": "#4aa0e2", "line-width": 0.8}},
$contourLayers
    {"id": "boundary", "type": "line", "source": "omt", "source-layer": "boundary",
     "filter": ["all", ["<=", ["get", "admin_level"], 4], ["!=", ["get", "maritime"], 1]],
     "paint": {"line-color": "#8a7f95", "line-width": 1, "line-dasharray": [3, 2], "line-opacity": 0.7}},

    {"id": "road-minor", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": 12,
     "filter": ["in", ["get", "class"], ["literal", ["minor", "service", "track"]]],
     "paint": {"line-color": "#ffffff", "line-width": ["interpolate", ["linear"], ["zoom"], 12, 0.4, 15, 1.2], "line-opacity": 0.7}},
    {"id": "road-mid", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": 9,
     "filter": ["in", ["get", "class"], ["literal", ["secondary", "tertiary"]]],
     "paint": {"line-color": "#ffffff", "line-width": ["interpolate", ["linear"], ["zoom"], 9, 0.5, 14, 1.8], "line-opacity": 0.85}},
    {"id": "road-main", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": 6,
     "filter": ["in", ["get", "class"], ["literal", ["motorway", "trunk", "primary"]]],
     "paint": {"line-color": "#ffffff", "line-width": ["interpolate", ["linear"], ["zoom"], 6, 0.7, 14, 2.6]}},
    {"id": "railway", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": 10,
     "filter": ["==", ["get", "class"], "rail"],
     "paint": {"line-color": "#7d7d7d", "line-width": 1, "line-dasharray": [2, 2]}},
    {"id": "cable", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": 12,
     "filter": ["==", ["get", "class"], "cable_car"],
     "paint": {"line-color": "#d0302f", "line-width": 1}},
    {"id": "airfield", "type": "line", "source": "omt", "source-layer": "aeroway", "minzoom": 10,
     "filter": ["==", ["get", "class"], "runway"],
     "paint": {"line-color": "#6a6a8a", "line-width": ["interpolate", ["linear"], ["zoom"], 10, 1.5, 15, 8]}},

    {"id": "water-name", "type": "symbol", "source": "omt", "source-layer": "water_name", "minzoom": 9,
     "layout": {"text-field": ["get", "name"], "text-font": ["Noto Sans Italic"], "text-size": 12},
     "paint": {"text-color": "#1d5f99", "text-halo-color": "rgba(255,255,255,0.8)", "text-halo-width": 1.2}},
    {"id": "peak-dot", "type": "circle", "source": "omt", "source-layer": "mountain_peak", "minzoom": 10,
     "paint": {"circle-radius": 3, "circle-color": "#6b4a26", "circle-stroke-color": "#ffffff", "circle-stroke-width": 1}},
    {"id": "peak-name", "type": "symbol", "source": "omt", "source-layer": "mountain_peak", "minzoom": 10,
     "layout": {"text-field": ["case", ["has", "ele"], ["concat", ["get", "name"], "\n", ["to-string", ["get", "ele"]], " m"], ["get", "name"]],
                "text-font": ["Noto Sans Regular"], "text-size": 11, "text-offset": [0, 0.7], "text-anchor": "top", "text-optional": true},
     "paint": {"text-color": "#4a3218", "text-halo-color": "rgba(255,255,255,0.85)", "text-halo-width": 1.3}},
    {"id": "place-village", "type": "symbol", "source": "omt", "source-layer": "place", "minzoom": 11,
     "filter": ["in", ["get", "class"], ["literal", ["village", "hamlet"]]],
     "layout": {"text-field": ["get", "name"], "text-font": ["Noto Sans Regular"], "text-size": 11},
     "paint": {"text-color": "#333333", "text-halo-color": "rgba(255,255,255,0.85)", "text-halo-width": 1.3}},
    {"id": "place-town", "type": "symbol", "source": "omt", "source-layer": "place", "minzoom": 8,
     "filter": ["==", ["get", "class"], "town"],
     "layout": {"text-field": ["get", "name"], "text-font": ["Noto Sans Bold"], "text-size": ["interpolate", ["linear"], ["zoom"], 8, 11, 13, 15]},
     "paint": {"text-color": "#3a3a3a", "text-halo-color": "rgba(255,255,255,0.9)", "text-halo-width": 1.5}},
    {"id": "place-city", "type": "symbol", "source": "omt", "source-layer": "place", "minzoom": 5,
     "filter": ["==", ["get", "class"], "city"],
     "layout": {"text-field": ["get", "name"], "text-font": ["Noto Sans Bold"], "text-size": ["interpolate", ["linear"], ["zoom"], 5, 12, 12, 18]},
     "paint": {"text-color": "#111111", "text-halo-color": "rgba(255,255,255,0.9)", "text-halo-width": 1.6}}
  ]
}
"""
    }
}
