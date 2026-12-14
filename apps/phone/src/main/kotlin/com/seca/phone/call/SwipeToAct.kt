package com.seca.phone.call

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.max

/**
 * Makes a control act on an upward swipe rather than on a tap.
 *
 * Asked for twice, in an issue and by e-mail, by people who had answered and ended calls they
 * never meant to: a phone against a cheek or in a pocket presses whatever is under it, and the
 * three buttons that matter most are the ones that are hardest to undo.
 *
 * The tap is replaced rather than kept alongside, which is the point. A control that still
 * answers a stray touch protects nobody, so with this on there is nothing here a tap can do.
 *
 * A screen reader is the exception, and deliberately: dragging is not a gesture TalkBack
 * performs for its user, so the semantics action stays, and activating the button there does
 * what it always did. Somebody using a screen reader is not the person pocket-dialling.
 *
 * The button is where the finger has put it, one for one, from the first movement, up to the
 * line where letting go acts and no further. It springs back only once it is let go.
 */
@Composable
internal fun Modifier.actOnSwipeUp(label: String, bySwipe: Boolean, tint: Color = Color.Unspecified, onAct: () -> Unit): Modifier {
    if (!bySwipe) return clickable(onClickLabel = label, role = Role.Button, onClick = onAct)

    // The screen is rebuilt whenever the call changes; the gesture must not be restarted with it.
    val act by rememberUpdatedState(onAct)
    val scope = rememberCoroutineScope()
    val lift = remember { Follow(scope) }
    val haptic = LocalHapticFeedback.current
    val gate = remember { Acceptance(scope, haptic) }
    val density = LocalDensity.current
    val reach = with(density) { REACH.toPx() }
    val line = with(density) { WAVE_LINE.toPx() }

    return drawBehind {
        // A ring goes out from where the button has got to when it gets there.
        val progress = gate.moment
        if (tint != Color.Unspecified && progress < 0.999f) {
            val own = max(size.width, size.height) / 2f
            drawCircle(
                color = tint.copy(alpha = WAVE * (1f - progress)),
                radius = own * (1f + WAVE_GROWTH * progress),
                center = center + Offset(0f, -lift.value),
                style = Stroke(line),
            )
        }
    }
        // The detector sits outside the layer that moves. Inside it the pointer would be measured
        // against a button that is itself moving, and the two would feed each other.
        .pointerInput(reach) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (gate.holding) return@awaitEachGesture
                val lifted = drag(down.id) { change ->
                    change.consume()
                    val up = (down.position.y - change.position.y).coerceAtLeast(0f)
                    lift.to(up.coerceAtMost(reach))
                    gate.counts(reaches(up, reach, gate.armed))
                }
                if (lifted && gate.armed) {
                    gate.pass(act = { act() }, giveBack = { lift.release() })
                } else {
                    gate.clear()
                    lift.release()
                }
            }
        }
        .graphicsLayer {
            translationY = -lift.value
            val scale = 1f + GROWTH * (lift.value / reach).coerceIn(0f, 1f) + POP_SCALE * gate.bump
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

/** How far up the button has to go. Short enough for one thumb, long enough not to happen by itself. */
private val REACH = 56.dp

/** The ring that goes out from a swiped button when it gets there: how strong, how far, how thick. */
private const val WAVE = 0.5f
private const val WAVE_GROWTH = 0.7f
private val WAVE_LINE = 2.dp
