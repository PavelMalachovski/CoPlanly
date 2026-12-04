package com.coparently.app.domain.availability

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A tripwire on [CALENDAR_TITLES_CONSENT_VERSION]. A titles grant records the version its owner
 * agreed to, but nothing turns an existing titles grant back to busy times when the version moves:
 * the publisher keeps writing titles for it. So bumping the version is not enough on its own
 * (CLAUDE.md item 53, DPIA R26).
 */
class CalendarTitlesConsentVersionTest {

    @Test
    fun theTitlesConsentIsStillAtItsFirstVersion() {
        assertEquals(
            1,
            CALENDAR_TITLES_CONSENT_VERSION,
            "CALENDAR_TITLES_CONSENT_VERSION moved: in the same change, narrow every existing titles grant " +
                "made under an earlier version to busy times (or stop publishing titles for it until its owner " +
                "agrees again), then update this test - CLAUDE.md item 53 and DPIA R26."
        )
    }
}
