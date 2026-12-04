package com.coparently.app.screenshots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.coparently.app.R
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.presentation.availability.CalendarShareAnswerContent
import com.coparently.app.presentation.availability.CalendarSharingGroup
import com.coparently.app.presentation.availability.CalendarSharingRowActions
import com.coparently.app.presentation.availability.CalendarSharingRows
import com.coparently.app.presentation.availability.OwnerRow
import com.coparently.app.presentation.availability.ViewerRow
import com.coparently.app.presentation.changerequests.CalendarShareRequestRow
import com.coparently.app.testing.RobolectricTestApplication
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The co-parent's calendar shared by consent (design 2026-12-04, § Asking and answering): Settings'
 * Calendars group in each state of its two rows, the owner's answer sheet (answering a request, and
 * changing a granted share), the titles consent and the Requests row.
 *
 * @param variant Language, theme, font scale and palette for this run
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [SCREENSHOT_SDK], application = RobolectricTestApplication::class)
class CalendarSharingScreenshots(variant: ScreenshotVariant) : ScreenshotMatrix(variant) {

    @Test
    fun groupNotShared() = snap("calendar_sharing_group_none") {
        Group(ViewerRow.NotShared, OwnerRow.NotShared)
    }

    @Test
    fun groupAsked() = snap("calendar_sharing_group_asked") {
        Group(ViewerRow.Asked, OwnerRow.Requested)
    }

    @Test
    fun groupRefused() = snap("calendar_sharing_group_refused") {
        Group(ViewerRow.Refused(closed = true, askAgainFromMillis = HOLD_ENDS), OwnerRow.Shared(ShareMode.BUSY))
    }

    @Test
    fun groupGranted() = snap("calendar_sharing_group_granted") {
        Group(
            ViewerRow.Granted(ShareMode.TITLES, readable = true, layerOn = true, inHeader = false),
            OwnerRow.Shared(ShareMode.TITLES)
        )
    }

    @Test
    fun answerSheet() = snap("calendar_sharing_answer_sheet") {
        CalendarShareAnswerContent(coParentName = "Lana", current = null, googleCounts = true, onChoose = {})
    }

    @Test
    fun changeSheet() = snap("calendar_sharing_change_sheet") {
        CalendarShareAnswerContent(coParentName = "Lana", current = ShareMode.BUSY, googleCounts = false, onChoose = {})
    }

    @Test
    fun titlesConsent() = snap("calendar_sharing_titles_consent") { TitlesConsentFixture() }

    @Test
    fun requestRow() = snap("calendar_sharing_request_row") {
        CalendarShareRequestRow(coParentName = "Pavel", onOpen = {})
    }

    companion object {
        /** When a closing's seven-day hold ends: 20 May 2026, midday UTC, inside the pinned month. */
        private const val HOLD_ENDS = 1_779_278_400_000L

        /** The variants this class runs over. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants(): List<Array<Any>> = ScreenshotVariants.parameters(ScreenshotVariants.TEXT_HEAVY)
    }
}

@Composable
private fun Group(viewer: ViewerRow, owner: OwnerRow) {
    CalendarSharingGroup(
        rows = CalendarSharingRows(coParentName = "Lana", viewer = viewer, owner = owner),
        actions = CalendarSharingRowActions(
            onAsk = {},
            onWithdraw = {},
            onStop = {},
            onLayerOn = {},
            onInHeader = {},
            onOpenMine = {}
        )
    )
}

/**
 * The titles consent as its dialog draws it: the dialog opens a window of its own that a node
 * capture does not see, so its title, text and two answers are drawn here in the dialog's anatomy.
 */
@Composable
private fun TitlesConsentFixture() {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = stringResource(R.string.calendar_titles_consent_title),
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = stringResource(R.string.calendar_titles_consent_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(modifier = Modifier.align(Alignment.End)) {
                TextButton(onClick = {}) { Text(stringResource(R.string.common_dialog_cancel)) }
                TextButton(onClick = {}) { Text(stringResource(R.string.calendar_titles_consent_agree)) }
            }
        }
    }
}
