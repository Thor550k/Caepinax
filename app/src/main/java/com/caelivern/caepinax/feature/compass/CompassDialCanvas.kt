package com.caelivern.caepinax.feature.compass

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxMotion
import com.caelivern.caepinax.core.designsystem.theme.LocalCaepinaxTheme
import com.caelivern.caepinax.core.orientation.CompassState
import com.caelivern.caepinax.core.orientation.ContinuousAngleTracker
import com.caelivern.caepinax.core.orientation.HeadingMath
import com.caelivern.caepinax.core.orientation.isTrustworthy
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Prominent rotating compass rose with 5°/15°/30°/90° graduations, cardinal (N/E/S/W) and
 * intercardinal (NE/SE/SW/NW) markers, wraparound-safe shortest-arc rotation across 359° <-> 0°,
 * and reduced-motion instant snap support.
 */
@Composable
fun CompassDialCanvas(
    headingDeg: Float?,
    state: CompassState,
    modifier: Modifier = Modifier,
    targetBearingDeg: Float? = null,
    targetArrived: Boolean = false,
    targetReliable: Boolean = true
) {
    val tokens = LocalCaepinaxTheme.current
    val motion = LocalCaepinaxMotion.current
    val reduceMotion = motion.reduceMotion

    // Track continuous unwrapped dial angle so crossing 359° <-> 0° never spins backwards 359°.
    val angleTracker = remember { ContinuousAngleTracker() }
    val continuousTarget = remember(headingDeg) { angleTracker.update(headingDeg) }

    val displayedAngle by animateFloatAsState(
        targetValue = continuousTarget,
        animationSpec = if (reduceMotion || headingDeg == null) tween(durationMillis = 0) else tween(durationMillis = 120),
        label = "CompassDialRotation"
    )

    val ringAccent = when {
        state is CompassState.Unavailable || state is CompassState.CalibrationRequired -> tokens.telemetryError
        state is CompassState.Degraded || state is CompassState.Stale -> tokens.telemetryWarning
        state.isTrustworthy -> tokens.accentGraphic
        else -> tokens.telemetryAcquiring
    }
    val northColor = if (state.isTrustworthy) tokens.accentGraphic else ringAccent
    val primaryInk = tokens.primaryInk
    val secondaryInk = tokens.secondaryInk
    val isLight = tokens.isLight
    val hasValidHeading = headingDeg != null

    val cardinalPaint = remember(primaryInk) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = primaryInk.toArgb()
        }
    }
    val northPaint = remember(northColor) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = northColor.toArgb()
        }
    }
    val intercardinalPaint = remember(secondaryInk) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = secondaryInk.toArgb()
        }
    }

    val semanticSummary = if (headingDeg != null) {
        "Compass dial pointing ${HeadingMath.formatHeadingDegrees(headingDeg)} ${HeadingMath.cardinalFullName(headingDeg).orEmpty()}"
    } else {
        "Compass dial awaiting valid heading"
    }

    Canvas(
        modifier = modifier.semantics { contentDescription = semanticSummary }
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f - 10.dp.toPx()
        val dialRotationDeg = if (hasValidHeading) -displayedAngle else 0f

        // Outer bezel ring
        drawCircle(
            color = ringAccent.copy(alpha = if (isLight) 0.65f else 0.50f),
            radius = radius,
            center = center,
            style = Stroke(width = 2.2.dp.toPx())
        )
        drawCircle(
            color = secondaryInk.copy(alpha = if (isLight) 0.14f else 0.12f),
            radius = radius * 0.62f,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )

        // Fixed top lubber line (device forward reference)
        val lubberTop = center.y - radius - 7.dp.toPx()
        val lubberBottom = center.y - radius + 8.dp.toPx()
        drawLine(
            color = primaryInk,
            start = Offset(center.x, lubberTop),
            end = Offset(center.x, lubberBottom),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Rotating rose
        rotate(degrees = dialRotationDeg, pivot = center) {
            for (deg in 0 until 360 step 5) {
                val rad = (deg - 90) * PI / 180.0
                val isCardinal = deg % 90 == 0
                val isMajor = deg % 30 == 0
                val isMid = deg % 15 == 0
                val innerLen = when {
                    isCardinal -> 16.dp.toPx()
                    isMajor -> 12.dp.toPx()
                    isMid -> 9.dp.toPx()
                    else -> 5.dp.toPx()
                }
                val start = Offset(
                    x = center.x + ((radius - innerLen) * cos(rad)).toFloat(),
                    y = center.y + ((radius - innerLen) * sin(rad)).toFloat()
                )
                val end = Offset(
                    x = center.x + (radius * cos(rad)).toFloat(),
                    y = center.y + (radius * sin(rad)).toFloat()
                )
                drawLine(
                    color = when {
                        deg == 0 -> northColor
                        isCardinal -> primaryInk.copy(alpha = 0.90f)
                        isMajor -> secondaryInk.copy(alpha = 0.72f)
                        else -> secondaryInk.copy(alpha = 0.34f)
                    },
                    start = start,
                    end = end,
                    strokeWidth = when {
                        deg == 0 -> 3.2.dp.toPx()
                        isCardinal -> 2.4.dp.toPx()
                        isMajor -> 1.6.dp.toPx()
                        else -> 1.dp.toPx()
                    },
                    cap = StrokeCap.Round
                )
            }

            // North pointer triangle inside the dial
            val tipY = center.y - radius + 17.dp.toPx()
            val baseY = tipY + 11.dp.toPx()
            val halfW = 6.dp.toPx()
            val northPath = Path().apply {
                moveTo(center.x, tipY)
                lineTo(center.x + halfW, baseY)
                lineTo(center.x - halfW, baseY)
                close()
            }
            drawPath(path = northPath, color = northColor)

            // Active waypoint direct-bearing marker on outer bezel (wraparound-safe via dial rotation)
            if (targetBearingDeg != null && targetBearingDeg.isFinite()) {
                val targetColor = when {
                    targetArrived -> tokens.telemetryLive
                    targetReliable -> tokens.accentGraphic
                    else -> tokens.telemetryWarning
                }
                rotate(degrees = targetBearingDeg, pivot = center) {
                    val mTipY = center.y - radius - 2.dp.toPx()
                    val mMidY = mTipY + 9.dp.toPx()
                    val mBotY = mTipY + 18.dp.toPx()
                    val mHalfW = 7.dp.toPx()
                    val markerPath = Path().apply {
                        moveTo(center.x, mTipY)
                        lineTo(center.x + mHalfW, mMidY)
                        lineTo(center.x, mBotY)
                        lineTo(center.x - mHalfW, mMidY)
                        close()
                    }
                    drawPath(path = markerPath, color = targetColor)
                    drawPath(
                        path = markerPath,
                        color = if (isLight) Color.White else Color.Black,
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                }
            }

            // Cardinal & intercardinal labels
            val labelRadius = radius - 42.dp.toPx()
            val interRadius = radius - 36.dp.toPx()
            cardinalPaint.textSize = 15.dp.toPx()
            northPaint.textSize = 16.dp.toPx()
            intercardinalPaint.textSize = 11.dp.toPx()

            val cardinals = listOf(0 to "N", 90 to "E", 180 to "S", 270 to "W")
            for ((deg, label) in cardinals) {
                val rad = (deg - 90) * PI / 180.0
                val lx = center.x + (labelRadius * cos(rad)).toFloat()
                val ly = center.y + (labelRadius * sin(rad)).toFloat()
                val paint = if (deg == 0) northPaint else cardinalPaint
                val baseline = ly - (paint.ascent() + paint.descent()) / 2f
                drawContext.canvas.nativeCanvas.drawText(label, lx, baseline, paint)
            }

            val inters = listOf(45 to "NE", 135 to "SE", 225 to "SW", 315 to "NW")
            for ((deg, label) in inters) {
                val rad = (deg - 90) * PI / 180.0
                val lx = center.x + (interRadius * cos(rad)).toFloat()
                val ly = center.y + (interRadius * sin(rad)).toFloat()
                val baseline = ly - (intercardinalPaint.ascent() + intercardinalPaint.descent()) / 2f
                drawContext.canvas.nativeCanvas.drawText(label, lx, baseline, intercardinalPaint)
            }

            // Center cross & subtle needle only when a heading exists (never fabricate on unavailable)
            if (hasValidHeading) {
                val northNeedle = Path().apply {
                    moveTo(center.x, center.y - radius * 0.42f)
                    lineTo(center.x + 7.dp.toPx(), center.y)
                    lineTo(center.x - 7.dp.toPx(), center.y)
                    close()
                }
                drawPath(path = northNeedle, color = northColor)

                val southNeedle = Path().apply {
                    moveTo(center.x, center.y + radius * 0.34f)
                    lineTo(center.x + 5.dp.toPx(), center.y)
                    lineTo(center.x - 5.dp.toPx(), center.y)
                    close()
                }
                drawPath(
                    path = southNeedle,
                    color = secondaryInk.copy(alpha = 0.55f),
                    style = Stroke(width = 1.8.dp.toPx())
                )
            }
        }

        // Center pivot cap
        drawCircle(color = primaryInk, radius = 4.5.dp.toPx(), center = center)
        drawCircle(color = if (isLight) Color.White else Color.Black, radius = 2.dp.toPx(), center = center)
    }
}
