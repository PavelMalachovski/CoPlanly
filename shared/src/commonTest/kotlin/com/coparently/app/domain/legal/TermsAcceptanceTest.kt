package com.coparently.app.domain.legal

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TermsAcceptanceTest {

    @Test
    fun anUnknownAnswerAsksNothing() {
        assertFalse(mustAcceptTerms(TermsAnswer.Loading))
    }

    @Test
    fun noAcceptanceAsks() {
        assertTrue(mustAcceptTerms(TermsAnswer.NotAccepted))
    }

    @Test
    fun anOlderVersionAsksAgain() {
        assertTrue(mustAcceptTerms(TermsAnswer.Accepted(1), current = 2))
    }

    @Test
    fun theCurrentOrALaterVersionAsksNothing() {
        assertFalse(mustAcceptTerms(TermsAnswer.Accepted(TERMS_VERSION)))
        assertFalse(mustAcceptTerms(TermsAnswer.Accepted(TERMS_VERSION + 1)))
    }
}
