package com.seca.phone.call

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * How the call screen's big buttons are pressed (#79).
 *
 * Stored by name, so the order here can change and an owner's choice survives it.
 */
enum class CallGesture {
    /** An ordinary button. */
    Tap,

    /** The button follows the finger upward and acts once it has gone far enough. */
    SwipeUp,

    /**
     * The button stays put and grows a little under the finger. A slice of colour fills in beside
     * it, up and towards the middle of the screen, and the call is answered or declined by taking
     * the finger far enough into it.
     */
    Circle,

    /**
     * A ringing call is answered or declined with one handle slid to one side or the other, and a
     * call in progress is ended by one slid to either. Where a button has no room for a handle, as
     * under the keypad, it takes [Circle].
     */
    Handle,
}

/** The gesture the call screen's big buttons answer to. */
internal val LocalCallGesture = staticCompositionLocalOf { CallGesture.Tap }

/**
 * The gesture the button that ends a call answers to. The same as [LocalCallGesture] unless the
 * owner has kept gestures for ringing calls, in which case ending one is a plain tap.
 */
internal val LocalHangUpGesture = staticCompositionLocalOf { CallGesture.Tap }

/**
 * Whether Answer is on the left of the screen and Decline on the right. Every gesture follows
 * the side its button is on, so this is the one thing that decides where they all point.
 */
internal val LocalAnswerOnLeft = staticCompositionLocalOf { false }

/** Makes a control act the way the owner chose. [tint] is the colour of what it does. */
@Composable
internal fun Modifier.actOnGesture(label: String, tint: Color, gesture: CallGesture, facing: Facing, onAct: () -> Unit): Modifier =
    when (gesture) {
        CallGesture.Tap -> actOnSwipeUp(label, bySwipe = false, onAct = onAct)
        CallGesture.SwipeUp -> actOnSwipeUp(label, bySwipe = true, tint = tint, onAct = onAct)
        CallGesture.Circle, CallGesture.Handle -> actOnCircle(label, tint, facing, onAct)
    }

/**
 * A value that is the finger's for as long as there is one, exactly and at once, and goes back to
 * nothing by itself when the finger lets go.
 *
 * Handing the finger's position to an animation, one launch per movement, leaves the button a
 * frame behind and moving at a speed of its own, which reads as it thinking about it.
 */
internal class Follow(private val scope: CoroutineScope) {
    var value by mutableFloatStateOf(0f)
        private set

    private var returning: Job? = null

    /** Takes the finger's position, stopping any return in progress. */
    fun to(target: Float) {
        returning?.cancel()
        returning = null
        value = target
    }

    /** Lets go: back to nothing, with a little overshoot. */
    fun release() {
        returning?.cancel()
        returning = scope.launch {
            animate(initialValue = value, targetValue = 0f, animationSpec = SETTLE) { now, _ -> value = now }
        }
    }
}

/**
 * What every gesture does about a pull being far enough, so that all of them do it alike: whether
 * letting go now would act, the click and the swell that say so, and keeping the control where it
 * was taken once it has acted.
 */
internal class Acceptance(private val scope: CoroutineScope, private val haptic: HapticFeedback) {
    private val progress = Animatable(1f)

    /** Whether letting go now would act. */
    var armed by mutableStateOf(false)
        private set

    /** Whether the control has acted and is waiting to be replaced, and takes no more touches. */
    var holding by mutableStateOf(false)
        private set

    /** How far through the moment of being accepted, from 0 to 1. At rest it is 1. */
    val moment: Float get() = progress.value

    /** Rises and falls over the moment of being accepted, and is nothing at rest. */
    val bump: Float get() = sin(PI * progress.value).toFloat()

    /** Takes whether the pull counts now, with a click when that changes, a firmer one on the way in. */
    fun counts(now: Boolean) {
        if (now == armed) return
        armed = now
        if (now) {
            haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            scope.launch {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(POP_MILLIS))
            }
        } else {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    /** The pull is over without having acted. */
    fun clear() {
        armed = false
    }

    /**
     * The gesture went through. The control stays where it was taken and fades with its screen,
     * rather than jumping home an instant before the screen is replaced. A screen still here a
     * moment later means the call did not change under the gesture, so it is given back to be
     * used again.
     */
    fun pass(act: () -> Unit, giveBack: () -> Unit) {
        holding = true
        act()
        scope.launch {
            delay(HOLD_MILLIS)
            holding = false
            armed = false
            giveBack()
        }
    }
}

/**
 * Whether a pull of [amount] is far enough to act, given whether it already was. Staying takes a
 * tenth less than getting there, so a finger resting on the line does not click back and forth.
 */
internal fun reaches(amount: Float, limit: Float, already: Boolean): Boolean =
    amount >= if (already) limit * LEAVE else limit

/** Back to rest with a little overshoot, as a released button on an elastic does. */
internal val SETTLE = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)

/** How much bigger a control is when it is far enough, and how much it swells on being accepted. */
internal const val GROWTH = 0.12f
internal const val POP_SCALE = 0.10f

/** The share of the way to the line that a pull has to stay beyond to still count, once it has counted. */
private const val LEAVE = 0.9f

/** How long the moment of being accepted lasts. */
private const val POP_MILLIS = 320

/** How long a control that acted stays where it was taken before it is given back, if its screen is still there. */
internal const val HOLD_MILLIS = 1200L
