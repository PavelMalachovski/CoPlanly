package com.coparently.app.di.koin

import com.coparently.app.BuildConfig
import com.coparently.app.domain.ai.AiAssistAvailability
import org.koin.dsl.module

/**
 * Whether this build offers AI at all: the drafts, the summary and the assistant. Their clients
 * are `:shared-data`'s (`aiDataModule`), the same on the iPhone.
 *
 * The model runs server-side (SEC-1's rule since the Gemini subsystem was deleted): nothing here
 * holds a key, and [AiAssistAvailability] comes from `BuildConfig.AI_ASSIST_ENABLED` — off in a
 * release build until billing (MON-11) exists.
 */
val aiModule = module {
    single { AiAssistAvailability(enabled = BuildConfig.AI_ASSIST_ENABLED) }
}
