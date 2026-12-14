package com.seca.phone

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.seca.phone.call.Facing
import com.seca.phone.call.actOnCircle
import com.seca.phone.call.weightOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Answering, declining and hanging up by taking a finger into a slice of colour beside the button.
 *
 * As with the other gestures, what matters is what a touch that was not meant cannot do: a tap, a
 * short pull and a pull the wrong way must all do nothing. The rest is the slice itself, which has
 * to be where it points and fade out just beyond its edge.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class CircleGestureTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var acted = false

    /** A button with the slice of colour beside it, in the middle of the window. */
    private fun circle(facing: Facing = Facing.UpRight) {
        composeRule.setContent {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .testTag(TAG)
                        .actOnCircle("Answer", Color.Green, facing) { acted = true }
                        .size(76.dp),
                ) {}
            }
        }
    }

    /** Puts a finger down in the middle of the button and takes it [dx] and [dy] dp away before letting go. */
    private fun pull(dx: Float, dy: Float) {
        composeRule.onNodeWithTag(TAG).performTouchInput {
            swipe(start = center, end = Offset(center.x + dx.dp.toPx(), center.y + dy.dp.toPx()))
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `taking the finger into the slice answers`() {
        circle(Facing.UpRight)
        pull(dx = 50f, dy = -50f)
        assertTrue("a pull into the slice did not act", acted)
    }

    @Test
    fun `the slice is where it points and nowhere else`() {
        circle(Facing.UpRight)
        pull(dx = -70f, dy = 0f)
        pull(dx = 0f, dy = 70f)
        pull(dx = -50f, dy = 50f)
        assertFalse("a pull away from the slice acted", acted)
    }

    @Test
    fun `a pull that stops short of the edge does nothing`() {
        circle(Facing.UpRight)
        pull(dx = 20f, dy = -20f)
        assertFalse("letting go well short of the edge acted", acted)
    }

    @Test
    fun `a slice pointing up takes a pull straight up and not one to the side`() {
        circle(Facing.Up)
        pull(dx = 80f, dy = 0f)
        assertFalse("a pull to the side acted for a slice that points up", acted)
        pull(dx = 0f, dy = -80f)
        assertTrue("a pull straight up did not act", acted)
    }

    @Test
    fun `a tap does nothing on the circle`() {
        circle()
        composeRule.onNodeWithTag(TAG).performClick()
        composeRule.waitForIdle()
        assertFalse("a tap acted, which is the thing the ring exists to prevent", acted)
    }

    @Test
    fun `a screen reader still has its way into the circle`() {
        circle()
        composeRule.onNodeWithTag(TAG).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue("the accessibility action did not act, leaving the button unreachable", acted)
    }

    @Test
    fun `a pull counts in full inside the slice and fades out just beyond it`() {
        val facing = Facing.UpRight
        assertEquals(1f, facing.weightOf(Offset(1f, -1f)), 0.001f)
        assertEquals(1f, facing.weightOf(Offset(1f, 0f)), 0.01f)
        assertEquals(0f, facing.weightOf(Offset(-1f, 0f)), 0.001f)
        assertEquals(0f, facing.weightOf(Offset(0f, 1f)), 0.001f)
        // Sixty degrees from the middle of the slice is five beyond its edge, which is just
        // into the fade.
        val beyond = facing.weightOf(Offset(0f, -1f).rotatedBy(-15f))
        assertTrue("the colour did not fade out beyond the slice", beyond in 0.05f..0.95f)
    }

    /** [this] turned clockwise by [degrees], on a screen where down is positive. */
    private fun Offset.rotatedBy(degrees: Float): Offset {
        val r = Math.toRadians(degrees.toDouble())
        return Offset(
            (x * Math.cos(r) - y * Math.sin(r)).toFloat(),
            (x * Math.sin(r) + y * Math.cos(r)).toFloat(),
        )
    }

    private companion object {
        const val TAG = "act"
    }
}
