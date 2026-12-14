package com.seca.phone

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.seca.phone.call.SlideToAnswer
import com.seca.phone.call.SlideToHangUp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Answering to one side and declining to the other, with one handle, on whichever side Answer is.
 *
 * As with the other gestures, what matters is what a touch that was not meant cannot do: a tap
 * and a short drag must answer nothing and decline nothing. And it is a handle between two
 * choices, so the other thing worth testing is that each way reaches the right one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class SlideToAnswerTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val outcomes = mutableListOf<String>()

    private fun handle(answerOnLeft: Boolean = false) {
        composeRule.setContent {
            Box(Modifier.width(360.dp)) {
                SlideToAnswer(
                    answerLabel = "Answer",
                    declineLabel = "Decline",
                    answer = Color.Green to Color.Black,
                    decline = Color.Red to Color.White,
                    answerOnLeft = answerOnLeft,
                    onAnswer = { outcomes += "answer" },
                    onDecline = { outcomes += "decline" },
                )
            }
        }
    }

    /** The handle that ends a call, with one end each side. */
    private fun hangUpHandle() {
        composeRule.setContent {
            Box(Modifier.width(360.dp)) {
                SlideToHangUp(
                    label = "Hang up",
                    colors = Color.Red to Color.White,
                    onHangUp = { outcomes += "hang up" },
                )
            }
        }
    }

    private fun drag(by: Float, handle: String = HANDLE) {
        composeRule.onNodeWithContentDescription(handle).performTouchInput {
            swipe(start = center, end = Offset(center.x + by.dp.toPx(), center.y))
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `sliding the handle to the right answers when Answer is on the right`() {
        handle(answerOnLeft = false)
        drag(200f)
        assertEquals(listOf("answer"), outcomes)
    }

    @Test
    fun `sliding the handle to the left declines when Answer is on the right`() {
        handle(answerOnLeft = false)
        drag(-200f)
        assertEquals(listOf("decline"), outcomes)
    }

    @Test
    fun `the handle follows Answer to the left`() {
        handle(answerOnLeft = true)
        drag(-200f)
        assertEquals(listOf("answer"), outcomes)
    }

    @Test
    fun `the handle follows Decline to the right`() {
        handle(answerOnLeft = true)
        drag(200f)
        assertEquals(listOf("decline"), outcomes)
    }

    @Test
    fun `a slide that stops short does nothing`() {
        handle()
        drag(-40f)
        drag(40f)
        assertEquals(emptyList<String>(), outcomes)
    }

    @Test
    fun `a tap does nothing`() {
        handle()
        composeRule.onNodeWithContentDescription(HANDLE).performClick()
        composeRule.waitForIdle()
        assertEquals("a tap reached a choice, which is what the handle exists to prevent", emptyList<String>(), outcomes)
    }

    @Test
    fun `a screen reader can answer and can decline`() {
        handle()
        val node = composeRule.onNodeWithContentDescription(HANDLE)
        node.performSemanticsAction(SemanticsActions.OnClick)
        val decline = node.fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        composeRule.runOnIdle { decline.action() }
        assertEquals(listOf("answer", "decline"), outcomes)
    }

    @Test
    fun `sliding the hang-up handle to the left ends the call`() {
        hangUpHandle()
        drag(-200f, HANG_UP)
        assertEquals(listOf("hang up"), outcomes)
    }

    @Test
    fun `sliding the hang-up handle to the right ends the call too`() {
        hangUpHandle()
        drag(200f, HANG_UP)
        assertEquals(listOf("hang up"), outcomes)
    }

    @Test
    fun `a short slide of the hang-up handle does nothing`() {
        hangUpHandle()
        drag(-40f, HANG_UP)
        drag(40f, HANG_UP)
        assertEquals(emptyList<String>(), outcomes)
    }

    @Test
    fun `a tap on the hang-up handle does nothing`() {
        hangUpHandle()
        composeRule.onNodeWithContentDescription(HANG_UP).performClick()
        composeRule.waitForIdle()
        assertEquals("a tap ended the call, which is what the handle exists to prevent", emptyList<String>(), outcomes)
    }

    @Test
    fun `a screen reader can end the call with the hang-up handle`() {
        hangUpHandle()
        composeRule.onNodeWithContentDescription(HANG_UP).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("hang up"), outcomes)
    }

    private companion object {
        const val HANG_UP = "Hang up"
        const val HANDLE = "Answer / Decline"
    }
}
