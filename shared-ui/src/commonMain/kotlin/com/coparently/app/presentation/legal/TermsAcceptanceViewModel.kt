package com.coparently.app.presentation.legal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.coparently.app.data.legal.TermsAcceptances
import com.coparently.app.domain.legal.TermsAnswer
import com.coparently.app.domain.legal.mustAcceptTerms
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Whether the signed-in parent must accept the current terms of service before going on, and the
 * acceptance itself (`TermsAcceptanceGate`). Accounts created before the terms were published, and
 * every account after a [com.coparently.app.domain.legal.TERMS_VERSION] bump, are asked once.
 */
class TermsAcceptanceViewModel(private val acceptances: TermsAcceptances) : ViewModel() {

    /** True while the parent must be asked; false while the answer is unknown. */
    val mustAccept: StateFlow<Boolean> = acceptances.observeMine()
        .map { mustAcceptTerms(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), mustAcceptTerms(TermsAnswer.Loading))

    private val _failed = MutableStateFlow(false)

    /** Whether the last acceptance could not be saved. */
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    /** Records the acceptance; the question goes away when the profile says so. */
    fun accept() {
        viewModelScope.launch { _failed.value = !acceptances.acceptCurrent() }
    }

    private companion object {
        const val STOP_MS = 5_000L
    }
}
