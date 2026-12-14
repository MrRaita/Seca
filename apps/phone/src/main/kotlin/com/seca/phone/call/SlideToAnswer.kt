package com.seca.phone.call

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.seca.core.design.SecaIcons
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sign

/** One end of a track: what it is, how it looks, and what taking the handle to it does. */
internal class SlideEnd(
    val icon: ImageVector,
    val colors: Pair<Color, Color>,
    val label: String,
    val choose: () -> Unit,
)

/**
 * One handle that answers a ringing call to one side and declines it to the other.
 *
 * Answering and declining are two buttons side by side everywhere else, which is what lets a
 * thumb or a cheek press the wrong one. Here they are the two ends of one track and the handle
 * starts between them, so neither is under anything until the handle has been taken somewhere
 * on purpose. Either end colours the track as it is approached, and the phone ticks once when
 * letting go would act.
 *
 * Answer is on the side the owner has put it on, the same side as everywhere else on the call
 * screen, so what the handle does and where the buttons would be agree.
 *
 * A screen reader cannot drag, and is given the same two choices: activating the handle
 * answers, and declining is among its other actions.
 */
@Composable
internal fun SlideToAnswer(
    answerLabel: String,
    declineLabel: String,
    answer: Pair<Color, Color>,
    decline: Pair<Color, Color>,
    answerOnLeft: Boolean,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val answering = SlideEnd(SecaIcons.Phone, answer, answerLabel, onAnswer)
    val declining = SlideEnd(SecaIcons.CallEnd, decline, declineLabel, onDecline)
    SlideBetween(
        left = if (answerOnLeft) answering else declining,
        right = if (answerOnLeft) declining else answering,
        primary = answering,
        secondary = declining,
        restIcon = SecaIcons.Phone,
        modifier = modifier,
    )
}

/**
 * One handle that ends a call to whichever side it is slid.
 *
 * Both ends are the same, so there is nothing to choose between and no wrong side: the point of
 * sliding it is that it takes a movement, not which way. Otherwise it is the handle that answers
 * and declines, and behaves the same.
 */
@Composable
internal fun SlideToHangUp(
    label: String,
    colors: Pair<Color, Color>,
    onHangUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hangUp = SlideEnd(SecaIcons.CallEnd, colors, label, onHangUp)
    SlideBetween(left = hangUp, right = hangUp, primary = hangUp, secondary = null, restIcon = SecaIcons.CallEnd, modifier = modifier)
}

/**
 * A handle on a track with something at each end. Sliding it to an end, far enough, chooses that
 * end.
 *
 * Sides are the screen's and not the language's: the direction is a movement of the hand and it
 * is the same movement for everybody, so it is laid out as it is moved and not as it is read.
 *
 * The handle is where the finger has put it, from the first movement. As it goes it takes on
 * the colour and the look of what is at the end it is heading for, and when it is far enough it
 * settles onto that end as if drawn in, with a click, so there is no doubt it has been taken.
 *
 * [primary] is what activating the handle does for a screen reader, which cannot drag, and
 * [secondary], if there is one, is among its other actions.
 */
@Composable
private fun SlideBetween(
    left: SlideEnd,
    right: SlideEnd,
    primary: SlideEnd,
    secondary: SlideEnd?,
    restIcon: ImageVector,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 8.dp).height(TRACK)) {
            val travel = with(LocalDensity.current) { ((maxWidth - THUMB) / 2 - INSET).toPx() }
            val scope = rememberCoroutineScope()
            val handle = remember { Follow(scope) }
            val haptic = LocalHapticFeedback.current
            val gate = remember { Acceptance(scope, haptic) }
            val chooseLeft by rememberUpdatedState(left.choose)
            val chooseRight by rememberUpdatedState(right.choose)
            val colors = MaterialTheme.colorScheme

            // How far towards one side the handle is, from nothing to all the way.
            fun towardsLeft() = (-handle.value / travel).coerceIn(0f, 1f)
            fun towardsRight() = (handle.value / travel).coerceIn(0f, 1f)

            Box(
                Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(colors.surfaceContainerHigh)
                    .drawBehind {
                        // A wash from each end, stronger the nearer the handle is to it, so the
                        // track says where the handle is going before it has got there.
                        drawRect(
                            Brush.horizontalGradient(
                                listOf(left.colors.first.copy(alpha = 0.10f + 0.35f * towardsLeft()), Color.Transparent),
                                endX = size.width * 0.6f,
                            ),
                        )
                        drawRect(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, right.colors.first.copy(alpha = 0.10f + 0.35f * towardsRight())),
                                startX = size.width * 0.4f,
                                endX = size.width,
                            ),
                        )
                    },
            )
            TrackEnd(left.icon, left.colors, { towardsLeft() }, { gate.bump }, Modifier.align(Alignment.CenterStart))
            TrackEnd(right.icon, right.colors, { towardsRight() }, { gate.bump }, Modifier.align(Alignment.CenterEnd))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    // Outside the layer that moves, for the reason the swipe's detector is.
                    .pointerInput(travel) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            if (gate.holding) return@awaitEachGesture
                            val lifted = drag(down.id) { change ->
                                change.consume()
                                val pulled = (change.position.x - down.position.x).coerceIn(-travel, travel)
                                gate.counts(reaches(abs(pulled), travel * ARMED, gate.armed))
                                // Far enough, the handle goes the rest of the way by itself, onto the end.
                                handle.to(if (gate.armed) travel * sign(pulled) else pulled)
                            }
                            when {
                                !lifted || !gate.armed -> {
                                    gate.clear()
                                    handle.release()
                                }
                                handle.value < 0f -> gate.pass(act = { chooseLeft() }, giveBack = { handle.release() })
                                else -> gate.pass(act = { chooseRight() }, giveBack = { handle.release() })
                            }
                        }
                    }
                    .graphicsLayer {
                        translationX = handle.value
                        val scale = 1f + THUMB_POP * gate.bump
                        scaleX = scale
                        scaleY = scale
                    }
                    .semantics {
                        this.role = Role.Button
                        this.contentDescription = if (secondary != null) "${primary.label} / ${secondary.label}" else primary.label
                        onClick(primary.label) {
                            primary.choose()
                            true
                        }
                        if (secondary != null) {
                            customActions = listOf(
                                CustomAccessibilityAction(secondary.label) {
                                    secondary.choose()
                                    true
                                },
                            )
                        }
                    }
                    .size(THUMB)
                    .clip(CircleShape)
                    .drawBehind {
                        // Takes the colour of the end it is heading for as it goes, until it has it.
                        drawRect(colors.primaryContainer)
                        drawRect(left.colors.first.copy(alpha = towardsLeft()))
                        drawRect(right.colors.first.copy(alpha = towardsRight()))
                    },
            ) {
                // And the look of it: the handle's own icon gives way to the one it is going to.
                Icon(
                    restIcon,
                    contentDescription = null,
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier.graphicsLayer { alpha = 1f - max(towardsLeft(), towardsRight()) },
                )
                Icon(left.icon, contentDescription = null, tint = left.colors.second, modifier = Modifier.graphicsLayer { alpha = towardsLeft() })
                Icon(right.icon, contentDescription = null, tint = right.colors.second, modifier = Modifier.graphicsLayer { alpha = towardsRight() })
            }
        }
    }
}

/** What one end of the track does, coloured as it does it, and brighter the closer the handle is. */
@Composable
private fun TrackEnd(icon: ImageVector, colours: Pair<Color, Color>, share: () -> Float, bump: () -> Float, modifier: Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            // Level with the handle's centre when the handle is all the way over.
            .padding(horizontal = INSET + (THUMB - END) / 2)
            .graphicsLayer {
                alpha = 0.55f + 0.45f * share()
                // And a swell when the handle lands on it, only on the end it landed on.
                val scale = 1f + 0.15f * share() + END_POP * bump() * share()
                scaleX = scale
                scaleY = scale
            }
            .size(END)
            .clip(CircleShape)
            .background(colours.first),
    ) {
        Icon(icon, contentDescription = null, tint = colours.second)
    }
}

/** How much the handle swells when it lands on an end, and how much that end does. */
private const val THUMB_POP = 0.10f
private const val END_POP = 0.25f

/** The track the handle slides along. */
private val TRACK = 76.dp

/** The handle. Wide enough for a thumb, and smaller than the track so there is a rim around it. */
private val THUMB = 64.dp

/** The rim between the handle and the end of the track. */
private val INSET = 6.dp

/** The two things at the ends of the track. */
private val END = 52.dp

/** The share of the way across at which letting go acts: not at the very end, which is a matter of pixels. */
private const val ARMED = 0.8f
