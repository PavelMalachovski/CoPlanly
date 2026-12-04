package com.coparently.app.presentation.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.coparently.app.domain.family.FamilyMemberRef
import com.coparently.app.presentation.platform.ProvideAndroidPlatform
import com.coparently.app.presentation.theme.CoPlanlyTheme
import com.coparently.app.presentation.theme.ContrastLevel
import com.coparently.app.testing.RobolectricTestApplication
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The co-parent who shares their calendar, first in the header of Home and of the Calendar (design
 * `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, § Header): a picture on
 * Home, the toggle of their calendar on the Calendar, and on both a long press — or TalkBack's
 * action — that asks once and then takes them out of the header. The row keeps its height and the
 * avatars their width, so the header stands still between the two tabs.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = RobolectricTestApplication::class)
class FamilyAvatarsCoParentTest {

    @get:Rule
    val rule = createComposeRule()

    private var toggles = 0
    private var removals = 0

    private fun avatar(layerOn: Boolean, toggles: Boolean) = CoParentAvatar(
        name = "Pavel",
        photoUrl = null,
        layerOn = layerOn,
        onToggle = if (toggles) ({ this.toggles++ }) else null,
        onRemove = { removals++ }
    )

    private fun members(count: Int) = listOf("Anna", "Leo", "Eva", "Max").take(count).map {
        FamilyMember(ref = FamilyMemberRef.Child(it), name = it)
    }

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            ProvideAndroidPlatform {
                CoPlanlyTheme(darkTheme = false, contrastLevel = ContrastLevel.STANDARD) {
                    CompositionLocalProvider(LocalPhotoViewerUid provides "uid") { content() }
                }
            }
        }
    }

    private fun showAvatars(coParent: CoParentAvatar, filter: MemberFilter? = null) = show {
        FamilyAvatarsAndGear(members = members(2), onSettings = null, filter = filter, coParent = coParent)
    }

    private val calendarNode get() = rule.onNodeWithContentDescription("Pavel’s calendar")

    @Test
    fun homeShowsTheCoParentAsAPicture() {
        showAvatars(avatar(layerOn = true, toggles = false))

        calendarNode
            .assertIsDisplayed()
            .assert(!hasClickAction())
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
        // One stop for TalkBack: the initial is not a node of its own, and the removal is one action.
        rule.onAllNodesWithText("P").assertCountEquals(0)
        assertEquals(
            listOf("Remove from the top bar"),
            calendarNode.fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }
        )
        calendarNode.performClick()
        assertEquals(0, toggles)
        rule.onAllNodesWithText("Remove Pavel from the top bar?").assertCountEquals(0)
    }

    @Test
    fun calendarTogglesTheLayer() {
        showAvatars(
            avatar(layerOn = true, toggles = true),
            filter = MemberFilter(selected = emptyList(), onToggle = {})
        )

        calendarNode
            .assertIsOn()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .performClick()

        assertEquals(1, toggles)
    }

    @Test
    fun calendarShowsAnOffLayerUnringedButStillThere() {
        showAvatars(
            avatar(layerOn = false, toggles = true),
            filter = MemberFilter(selected = emptyList(), onToggle = {})
        )

        calendarNode.assertIsDisplayed().assertIsOff()
    }

    @Test
    fun longPressAsksThenRemoves() {
        showAvatars(avatar(layerOn = true, toggles = false))

        calendarNode.performTouchInput { longClick() }
        rule.onNodeWithText("Remove Pavel from the top bar?").assertIsDisplayed()
        rule.onNodeWithText("Settings brings it back.").assertIsDisplayed()
        assertEquals(0, removals)

        rule.onNodeWithText("Remove").performClick()

        assertEquals(1, removals)
        rule.onAllNodesWithText("Remove Pavel from the top bar?").assertCountEquals(0)
    }

    @Test
    fun longPressOnTheCalendarAsksAndNeitherTogglesNorRemovesOnCancel() {
        showAvatars(
            avatar(layerOn = true, toggles = true),
            filter = MemberFilter(selected = emptyList(), onToggle = {})
        )

        calendarNode.performTouchInput { longClick() }
        rule.onNodeWithText("Remove Pavel from the top bar?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()

        assertEquals(0, toggles)
        assertEquals(0, removals)
        rule.onAllNodesWithText("Remove Pavel from the top bar?").assertCountEquals(0)
    }

    @Test
    fun talkBackHasTheRemoveAction() {
        showAvatars(avatar(layerOn = true, toggles = true), filter = MemberFilter(emptyList()) {})

        // Exactly one way to remove for TalkBack: the custom action, and no long-click action beside it.
        calendarNode.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
        val actions = calendarNode.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(1, actions.size)
        val remove = actions.single()
        assertEquals("Remove from the top bar", remove.label)
        rule.runOnIdle { remove.action() }

        rule.onNodeWithText("Remove Pavel from the top bar?").assertIsDisplayed()
        rule.onNodeWithText("Remove").performClick()
        assertEquals(1, removals)
        assertEquals(0, toggles)
    }

    @Test
    fun rowKeepsItsHeight() {
        val calendarFilter = MemberFilter(selected = emptyList(), onToggle = {})
        show {
            Column {
                AppHeaderRow(
                    modifier = Modifier.testTag("row"),
                    leading = { Box(modifier = Modifier.weight(1f)) },
                    trailing = {
                        FamilyAvatarsAndGear(
                            members = members(4),
                            onSettings = {},
                            filter = calendarFilter,
                            coParent = avatar(layerOn = true, toggles = true)
                        )
                    }
                )
                // The block is as wide with the co-parent as without, on Home and on the Calendar.
                Box(modifier = Modifier.testTag("home-without")) {
                    FamilyAvatarsAndGear(members = members(4), onSettings = {})
                }
                Box(modifier = Modifier.testTag("home-with")) {
                    FamilyAvatarsAndGear(
                        members = members(4),
                        onSettings = {},
                        coParent = avatar(layerOn = true, toggles = false)
                    )
                }
                Box(modifier = Modifier.testTag("calendar-without")) {
                    FamilyAvatarsAndGear(members = members(4), onSettings = {}, filter = calendarFilter)
                }
                Box(modifier = Modifier.testTag("calendar-with")) {
                    FamilyAvatarsAndGear(
                        members = members(4),
                        onSettings = {},
                        filter = calendarFilter,
                        coParent = avatar(layerOn = true, toggles = true)
                    )
                }
            }
        }

        rule.onNodeWithTag("row").assertHeightIsEqualTo(APP_HEADER_HEIGHT)
        fun bounds(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        assertEquals(bounds("home-without").width, bounds("home-with").width)
        assertEquals(bounds("home-without").height, bounds("home-with").height)
        assertEquals(bounds("calendar-without").width, bounds("calendar-with").width)
        assertEquals(bounds("calendar-without").height, bounds("calendar-with").height)
    }
}
