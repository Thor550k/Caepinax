package com.caelivern.caepinax.feature.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.util.LruCache
import androidx.core.graphics.PathParser
import com.caelivern.caepinax.core.map.MapWaypointMarker
import com.caelivern.caepinax.core.map.UserLocationVisualTrust
import com.caelivern.caepinax.feature.waypoints.toCartoSymbol

/**
 * Renders and caches Vesper Nexus cut-corner marker badges and user-location pucks
 * as MapLibre style bitmaps without pulling any UI dependencies into core layers.
 */
object VesperMapMarkerBitmapFactory {
    private val cache = LruCache<String, Bitmap>(64)

    fun waypointIconKey(marker: MapWaypointMarker, isLight: Boolean): String =
        "wp_${marker.icon.storedName}_${marker.color.storedName}_" +
            "${marker.isFavorite}_${marker.isActiveDestination}_${marker.isSelected}_$isLight"

    fun getOrCreateWaypointBitmap(
        marker: MapWaypointMarker,
        isLight: Boolean,
        density: Float
    ): Pair<String, Bitmap> {
        val key = waypointIconKey(marker, isLight)
        cache.get(key)?.let { return key to it }

        val sizeDp = if (marker.isActiveDestination || marker.isSelected) 40f else 34f
        val sizePx = (sizeDp * density).toInt().coerceAtLeast(48)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val pad = sizePx * 0.12f
        val cut = (sizePx - pad * 2f) * 0.26f
        val badgePath = buildCutCornerPath(pad, pad, sizePx - pad, sizePx - pad, cut)

        val accentColor = Color.parseColor("#${marker.color.hex}")
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isLight) Color.argb(242, 248, 251, 255) else Color.argb(238, 12, 18, 26)
        }
        canvas.drawPath(badgePath, fillPaint)

        val tintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(if (isLight) 42 else 54, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        }
        canvas.drawPath(badgePath, tintFill)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = if (marker.isActiveDestination) Color.parseColor("#4FB8FF") else accentColor
            strokeWidth = (if (marker.isActiveDestination || marker.isSelected) 3.0f else 1.8f) * density
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(badgePath, strokePaint)

        val symbol = marker.icon.toCartoSymbol()
        val rawPath = runCatching { PathParser.createPathFromPathData(symbol.pathData) }.getOrNull()
        if (rawPath != null) {
            val iconSize = sizePx * 0.44f
            val scale = iconSize / 24f
            val matrix = Matrix().apply {
                postScale(scale, scale)
                postTranslate((sizePx - iconSize) / 2f, (sizePx - iconSize) / 2f)
            }
            val scaled = Path(rawPath).apply { transform(matrix) }
            val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (isLight) Color.parseColor("#111A24") else Color.parseColor("#EAF2FA")
                if (symbol.solid) {
                    style = Paint.Style.FILL
                } else {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.85f * scale * 1.15f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
            }
            canvas.drawPath(scaled, glyphPaint)
        }

        if (marker.isFavorite) {
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.parseColor("#F2B84B")
            }
            canvas.drawCircle(sizePx - pad * 1.25f, pad * 1.25f, 4.2f * density, dotPaint)
        }

        cache.put(key, bitmap)
        return key to bitmap
    }

    fun userLocationIconKey(trust: UserLocationVisualTrust, isLight: Boolean): String =
        "user_loc_${trust.name}_$isLight"

    fun getOrCreateUserLocationBitmap(
        trust: UserLocationVisualTrust,
        isLight: Boolean,
        density: Float
    ): Pair<String, Bitmap> {
        val key = userLocationIconKey(trust, isLight)
        cache.get(key)?.let { return key to it }

        val sizePx = (24f * density).toInt().coerceAtLeast(32)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = sizePx / 2f
        val cy = sizePx / 2f

        val ringColor = when (trust) {
            UserLocationVisualTrust.LIVE -> Color.parseColor("#4FB8FF")
            UserLocationVisualTrust.DEGRADED -> Color.parseColor("#F2B84B")
            UserLocationVisualTrust.CACHED -> Color.parseColor("#8E9EB2")
        }
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(60, Color.red(ringColor), Color.green(ringColor), Color.blue(ringColor))
        }
        canvas.drawCircle(cx, cy, sizePx * 0.45f, haloPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isLight) Color.WHITE else Color.BLACK
        }
        canvas.drawCircle(cx, cy, sizePx * 0.30f, borderPaint)

        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = ringColor
        }
        canvas.drawCircle(cx, cy, sizePx * 0.22f, corePaint)

        cache.put(key, bitmap)
        return key to bitmap
    }

    private fun buildCutCornerPath(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cut: Float
    ): Path = Path().apply {
        moveTo(left + cut, top)
        lineTo(right - cut, top)
        lineTo(right, top + cut)
        lineTo(right, bottom - cut)
        lineTo(right - cut, bottom)
        lineTo(left + cut, bottom)
        lineTo(left, bottom - cut)
        lineTo(left, top + cut)
        close()
    }
}
