package com.coparently.app.domain.legal

/**
 * The version of the terms of service (`docs/legal/TERMS-OF-SERVICE.md`) the app asks a parent to
 * accept. **Bump it when the terms change in a way a parent must accept again**: every account
 * whose recorded acceptance is older is then asked again, which is also how a change reaches a
 * parent before it takes effect (terms §12).
 */
const val TERMS_VERSION: Int = 1

/** What the signed-in parent's profile says about the terms. */
sealed interface TermsAnswer {
    /** Not known yet: nobody signed in, the server not heard from, or a failed read. Asks nothing. */
    data object Loading : TermsAnswer

    /** The parent accepted [version]. */
    data class Accepted(val version: Int) : TermsAnswer

    /** The server says the parent has accepted no version. */
    data object NotAccepted : TermsAnswer
}

/** Whether [answer] means the parent must be asked to accept [current] before going on. */
fun mustAcceptTerms(answer: TermsAnswer, current: Int = TERMS_VERSION): Boolean = when (answer) {
    TermsAnswer.Loading -> false
    TermsAnswer.NotAccepted -> true
    is TermsAnswer.Accepted -> answer.version < current
}
