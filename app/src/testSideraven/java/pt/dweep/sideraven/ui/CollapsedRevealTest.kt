/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package pt.dweep.sideraven.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pt.dweep.sideraven.SidebarIntent
import pt.dweep.sideraven.SidebarIntentHandler
import pt.dweep.sideraven.SidebarLook
import pt.dweep.sideraven.SidebarMode
import pt.dweep.sideraven.SidebarSide
import pt.dweep.sideraven.SidebarSpace
import pt.dweep.sideraven.SidebarTab
import pt.dweep.sideraven.SidebarUiState
import pt.dweep.sideraven.SpacesShown
import pt.dweep.sideraven.theme.SideravenTheme

/** Collapsed Mode's strip widens into the full Sidebar over the page. */
@RunWith(AndroidJUnit4::class)
class CollapsedRevealTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val intents = mutableListOf<SidebarIntent>()
    private var state by mutableStateOf(collapsed())
    private val dockedWidths = mutableListOf<Dp>()
    private var overlayActive = false

    private fun collapsed(side: SidebarSide = SidebarSide.Left) =
        SidebarUiState(
            isVisible = true,
            isPrivate = false,
            tabs = listOf(SidebarTab(id = "a", title = "A", url = "https://a.example", icon = null, isSelected = true)),
            mode = SidebarMode.Collapsed,
            side = side,
        )

    private fun show() {
        composeRule.setContent {
            SideravenTheme {
                SidebarContent(
                    state = state,
                    onDockedWidthChanged = { dockedWidths += it },
                    onOverlayActiveChanged = { overlayActive = it },
                    onIntent = { intent ->
                        intents += intent
                        if (intent == SidebarIntent.Reveal) state = state.copy(isRevealed = true)
                        if (intent == SidebarIntent.Dismiss) state = state.copy(isRevealed = false)
                    },
                )
            }
        }
    }

    private fun width() = composeRule.onNodeWithTag(SidebarTestTag.ROOT).getUnclippedBoundsInRoot().width

    private fun assertStrip() {
        assertEquals(CollapsedSidebarWidth, width())
        assertFalse(overlayActive)
        composeRule.onAllNodesWithTag(SidebarTestTag.SCRIM).assertCountEquals(0)
    }

    /** Swipes from the middle of the strip; positive goes toward the page. */
    private fun swipe(
        onTab: Boolean,
        by: Float,
    ) {
        composeRule.onNodeWithTag(if (onTab) SidebarTestTag.TAB_ITEM else SidebarTestTag.ROOT).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(by / 10, 0f)) }
            up()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `a swipe toward the page reveals, even starting on a tab`() {
        show()
        swipe(onTab = true, by = 400f)
        assertEquals(listOf<SidebarIntent>(SidebarIntent.Reveal), intents)
        // The same Sidebar, wider, with titles; the page keeps the strip's inset.
        assertTrue(width() > CollapsedSidebarWidth * 3)
        assertTrue(overlayActive)
        composeRule.onNodeWithText("A", useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithTag(SidebarTestTag.OVERLAY_PANEL).assertCountEquals(0)
        assertEquals(setOf(CollapsedSidebarWidth), dockedWidths.toSet())
    }

    @Test
    fun `on the right the swipe runs the other way`() {
        state = collapsed(SidebarSide.Right)
        show()
        swipe(onTab = true, by = -400f)
        assertEquals(listOf<SidebarIntent>(SidebarIntent.Reveal), intents)
    }

    @Test
    fun `a swipe toward the edge never reveals`() {
        show()
        swipe(onTab = true, by = -400f)
        assertFalse(SidebarIntent.Reveal in intents)
    }

    @Test
    fun `an empty spot reveals, a tab is still selected`() {
        show()
        composeRule.onNodeWithTag(SidebarTestTag.TAB_ITEM).performTouchInput {
            down(center)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(listOf<SidebarIntent>(SidebarIntent.SelectTab("a")), intents)
        intents.clear()
        composeRule.onNodeWithTag(SidebarTestTag.ROOT).performTouchInput {
            down(Offset(centerX, height * 0.5f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(listOf<SidebarIntent>(SidebarIntent.Reveal), intents)
    }

    @Test
    fun `while it widens the rows keep their open width, so nothing is laid out again each frame`() {
        show()
        composeRule.mainClock.autoAdvance = false
        state = state.copy(isRevealed = true)
        val rowWidths = mutableListOf<Dp>()
        repeat(24) {
            composeRule.mainClock.advanceTimeByFrame()
            rowWidths += composeRule.onNodeWithTag(SidebarTestTag.TAB_ITEM).getUnclippedBoundsInRoot().width
        }
        // At most one change, from the strip's row to the open one, before the widening is under way.
        val open = rowWidths.last()
        assertTrue(rowWidths.toString(), open > CollapsedSidebarWidth)
        assertTrue(rowWidths.toString(), rowWidths.drop(3).all { it == open })
        composeRule.mainClock.autoAdvance = true
    }

    @Test
    fun `the Space selector and the buttons stay where they were when it widens, and when it narrows`() {
        state =
            collapsed().copy(
                nextMode = SidebarMode.AutoHide,
                look = SidebarLook(spacesShown = SpacesShown.Header),
                spaces = listOf(SidebarSpace("work", "Work", "W", "blue", isCurrent = true)),
            )
        show()

        fun bounds(tag: String) = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        val newTab = bounds(SidebarTestTag.NEW_TAB)
        val toggle = bounds(SidebarTestTag.TOGGLE)
        val space = bounds(SidebarTestTag.SPACE_SWITCHER)
        composeRule.mainClock.autoAdvance = false
        state = state.copy(isRevealed = true)
        repeat(30) {
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals(newTab.top, bounds(SidebarTestTag.NEW_TAB).top)
            assertEquals(toggle.top, bounds(SidebarTestTag.TOGGLE).top)
        }
        val header = bounds(SidebarTestTag.SPACE_HEADER)
        assertEquals((space.top + space.bottom) / 2, (header.top + header.bottom) / 2)
        state = state.copy(isRevealed = false)
        repeat(30) {
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals(newTab.top, bounds(SidebarTestTag.NEW_TAB).top)
        }
        composeRule.mainClock.autoAdvance = true
    }

    @Test
    fun `a short pull settles back to the strip`() {
        show()
        composeRule.onNodeWithTag(SidebarTestTag.ROOT).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(6f, 0f), delayMillis = 30) }
            moveBy(Offset.Zero, delayMillis = 200)
            up()
        }
        composeRule.waitForIdle()
        assertFalse(SidebarIntent.Reveal in intents)
        assertStrip()
    }

    @Test
    fun `the page beside it, or a swipe toward the edge, narrows it back to the strip`() {
        show()
        swipe(onTab = false, by = 400f)
        composeRule.onNodeWithTag(SidebarTestTag.SCRIM).performTouchInput {
            down(Offset(width - 5f, centerY))
            up()
        }
        composeRule.waitForIdle()
        assertStrip()

        swipe(onTab = false, by = 400f)
        swipe(onTab = false, by = -400f)
        assertEquals(2, intents.count { it == SidebarIntent.Dismiss })
        assertStrip()
    }

    @Test
    fun `choosing Expanded keeps it open and gives the page its inset`() {
        show()
        swipe(onTab = false, by = 400f)
        state = state.copy(mode = SidebarMode.Persistent, isRevealed = false)
        composeRule.waitForIdle()
        assertEquals(sidebarWidth(SidebarMode.Persistent), dockedWidths.last())
        assertFalse(overlayActive)
        composeRule.onAllNodesWithTag(SidebarTestTag.SCRIM).assertCountEquals(0)
    }

    @Test
    fun `the keyboard and Reveal work in Collapsed but not in Persistent or Arrange Mode`() {
        var revealed = false
        val handler = SidebarIntentHandler(selectTab = {}, openNewTab = {}, setRevealed = { revealed = it })
        handler.handle(SidebarIntent.KeyboardToggleReveal, collapsed())
        assertTrue(revealed)
        handler.handle(SidebarIntent.KeyboardToggleReveal, collapsed().copy(isRevealed = true))
        assertFalse(revealed)
        handler.handle(SidebarIntent.KeyboardToggleReveal, collapsed().copy(mode = SidebarMode.Persistent))
        handler.handle(SidebarIntent.Reveal, collapsed().copy(arranging = true))
        assertFalse(revealed)
    }

    @Test
    fun `choosing a mode from the revealed Sidebar stores it and closes the overlay`() {
        var revealed = true
        var chosen: SidebarMode? = null
        val handler = SidebarIntentHandler(selectTab = {}, openNewTab = {}, setRevealed = { revealed = it }, setChosenMode = { chosen = it })
        handler.handle(SidebarIntent.ChooseMode(SidebarMode.Persistent), collapsed().copy(isRevealed = true))
        assertEquals(SidebarMode.Persistent, chosen)
        assertFalse(revealed)
    }
}
