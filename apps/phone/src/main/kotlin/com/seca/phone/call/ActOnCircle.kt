package com.seca.phone.call

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max

/**
 * Which way the slice of colour round a button points, as the screen is laid out and not as it
 * is read: up, and in towards the middle of the screen, so it always has room.
 *
 * [degrees] is the direction of the middle of the slice, clockwise from the right.
 */
internal enum class Facing(val degrees: Float) {
    /** For the button on the left. */
    UpRight(-45f),

    /** For the button on the right. */
    UpLeft(-135f),

    /** For a button in the middle. */
    Up(-90f),
}

/** The angle between the way [this] points and the way [offset] goes, from 0 to 180 degrees. */
internal fun Facing.angleTo(offset: Offset): Float {
    val angle = Math.toDegrees(atan2(offset.y, offset.x).toDouble()).toFloat()
    val apart = abs(angle - degrees) % 360f
    return if (apart > 180f) 360f - apart else apart
}

/**
 * How much of a pull in the direction of [offset] counts: all of it inside the slice and none a
 * little beyond it, fading between, so that a finger drifting over the edge fades the colour out
 * instead of switching it off.
 */
internal fun Facing.weightOf(offset: Offset): Float =
    (1f - (angleTo(offset) - HALF_SLICE) / SOFT_EDGE).coerceIn(0f, 1f)

/**
 * Makes a control act when the finger is taken far enough into the slice of colour beside it.
 *
 * The button does not move. It grows a little as it is touched, and a slice of its colour fills
 * in on the side that faces the middle of the screen, denser the further from the button and
 * denser still the further the finger has gone. There is no line round it: the shape is only the
 * colour, and its straight sides fade out so it does not read as a piece cut from something. A
 * finger that strays out of the slice takes the colour back with it, and letting go there does
 * nothing.
 *
 * It is a drag, not a tap, for the reason [actOnSwipeUp] is: a tap does nothing here, apart from
 * growing the button. The colour is drawn behind the button and takes no room in the layout.
 */
@Composable
internal fun Modifier.actOnCircle(label: String, tint: Color, facing: Facing, onAct: () -> Unit): Modifier {
    val act by rememberUpdatedState(onAct)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val gate = remember { Acceptance(scope, haptic) }
    val touch = remember { Animatable(0f) }
    var pulled by remember { mutableStateOf(Offset.Zero) }
    val reach = with(LocalDensity.current) { REACH.toPx() }

    /** Whether letting go with the finger [at] this far from where it began would act. */
    fun meant(at: Offset): Boolean =
        reaches(at.getDistance(), reach * ARMED, gate.armed) &&
            facing.angleTo(at) <= HALF_SLICE + if (gate.armed) STAY_SLACK else 0f

    fun letGo() {
        pulled = Offset.Zero
        gate.clear()
        scope.launch { touch.animateTo(0f, tween(HIDE_MILLIS)) }
    }

    return drawBehind {
        val grown = touch.value
        if (grown <= 0.001f) return@drawBehind
        val own = max(size.width, size.height) / 2f
        // The slice is the same size whatever the finger does; what the finger changes is how deep
        // the colour is, which follows it as it goes in and comes back out as it does.
        val progress = (pulled.getDistance() / reach).coerceIn(0f, 1f) * facing.weightOf(pulled)
        paintSlice(
            tint = tint,
            facing = facing,
            own = own,
            radius = own + reach,
            strength = FILL_REST * grown + FILL_GAIN * progress + POP_FILL * gate.bump,
        )
    }
        .pointerInput(reach) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (gate.holding) return@awaitEachGesture
                scope.launch { touch.animateTo(1f, tween(GROW_MILLIS)) }
                val lifted = drag(down.id) { change ->
                    change.consume()
                    pulled = change.position - down.position
                    gate.counts(meant(pulled))
                }
                if (lifted && gate.armed) gate.pass(act = { act() }, giveBack = ::letGo) else letGo()
            }
        }
        .graphicsLayer {
            val scale = 1f + GROWTH * touch.value + POP_SCALE * gate.bump
            scaleX = scale
            scaleY = scale
        }
        .semantics {
            this.role = Role.Button
            onClick(label) {
                onAct()
                true
            }
        }
}

/**
 * Draws the slice of colour: a circle of [radius] whose colour is clear at the button's edge
 * ([own]) and [strength] strong at the rim, cut down to the part that [facing] points at, with
 * straight sides that fade out rather than stop.
 */
private fun DrawScope.paintSlice(tint: Color, facing: Facing, own: Float, radius: Float, strength: Float) {
    val rim = strength.coerceIn(0f, 1f)
    rotate(facing.degrees, center) {
        drawIntoCanvas { canvas ->
            val bounds = Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius)
            canvas.saveLayer(bounds, Paint())
            drawCircle(
                brush = Brush.radialGradient(
                    0f to tint.copy(alpha = 0f),
                    own / radius to tint.copy(alpha = 0f),
                    1f to tint.copy(alpha = rim),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
            // Keeps only the slice, which in this turned frame is the one that points to the right.
            val half = HALF_SLICE / 360f
            val soft = (HALF_SLICE + SOFT_EDGE) / 360f
            drawRect(
                brush = Brush.sweepGradient(
                    0f to Color.Black,
                    half to Color.Black,
                    soft to Color.Transparent,
                    (1f - soft) to Color.Transparent,
                    (1f - half) to Color.Black,
                    1f to Color.Black,
                    center = center,
                ),
                topLeft = bounds.topLeft,
                size = bounds.size,
                blendMode = BlendMode.DstIn,
            )
            canvas.restore()
        }
    }
}

/** How far the finger has to go into the slice, from where it touched. */
private val REACH = 72.dp

/** The share of [REACH] at which letting go acts. Short of it, so reaching it is not a matter of pixels. */
private const val ARMED = 0.85f

/**
 * Half the slice's width, so the slice is a little more than a quarter of a circle, and how far
 * beyond its edge the colour fades out.
 */
private const val HALF_SLICE = 55f
private const val SOFT_EDGE = 25f

/** How far past the slice's edge, in degrees, a finger can drift and still count, once it has counted. */
private const val STAY_SLACK = 6f

/** How strong the colour is at the rim for a finger that has only touched, how much more it gains by the edge, and how much it deepens on being accepted. */
private const val FILL_REST = 0.16f
private const val FILL_GAIN = 0.5f
private const val POP_FILL = 0.25f

/** How long the button takes to grow under a finger, and the colour to go when it lets go. */
private const val GROW_MILLIS = 120
private const val HIDE_MILLIS = 140
