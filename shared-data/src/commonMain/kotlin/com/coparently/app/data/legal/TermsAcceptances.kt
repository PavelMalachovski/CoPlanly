package com.coparently.app.data.legal

import com.coparently.app.data.platform.logger
import com.coparently.app.data.remote.firebase.DocumentPath
import com.coparently.app.data.remote.firebase.FirestoreClient
import com.coparently.app.data.remote.firebase.SetMerge
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.domain.legal.TERMS_VERSION
import com.coparently.app.domain.legal.TermsAnswer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.time.Clock

/**
 * Which version of the terms of service the signed-in parent accepted:
 * `users/{uid}.termsAccepted = {version, acceptedAt}`, written by its owner alone
 * (`firestore.rules`' `termsAcceptedShapeValid`). The record of the contract, so Firestore only,
 * like `ParentRoles`: nothing but the signed-in parent's own value is ever read.
 */
class TermsAcceptances(
    private val firestore: FirestoreClient,
    private val auth: SignedInUser
) {

    /**
     * The signed-in parent's answer, live, following sign-in and sign-out. [TermsAnswer.Loading]
     * until the server has spoken: a cached snapshot without the field may only mean the cache is
     * cold, and a failed read says nothing, so neither asks.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeMine(): Flow<TermsAnswer> = auth.observeCurrentUid().flatMapLatest { uid ->
        if (uid == null) {
            flowOf(TermsAnswer.Loading)
        } else {
            firestore.observe(DocumentPath(USERS, uid))
                .map { snapshot ->
                    // `as?`: a value of another type must not throw inside the listener.
                    val stored = (snapshot.data?.get(FIELD) as? Map<*, *>)?.get(KEY_VERSION) as? Number
                    when {
                        stored != null -> TermsAnswer.Accepted(stored.toInt())
                        snapshot.isFromCache -> TermsAnswer.Loading
                        else -> TermsAnswer.NotAccepted
                    }
                }
                .catch { error ->
                    logger.w(TAG, "The terms acceptance could not be read", error)
                    emit(TermsAnswer.Loading)
                    awaitCancellation()
                }
        }
    }.distinctUntilChanged()

    /**
     * Records that the signed-in parent accepted the current terms, now. A merge of one key, so
     * nothing else on the profile is touched.
     *
     * @return Whether the write landed.
     */
    suspend fun acceptCurrent(): Boolean {
        val uid = auth.getCurrentUid() ?: return false
        val acceptance = mapOf(KEY_VERSION to TERMS_VERSION, KEY_AT to Clock.System.now().toEpochMilliseconds())
        return try {
            firestore.set(DocumentPath(USERS, uid), mapOf(FIELD to acceptance), SetMerge.Merge)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.w(TAG, "The terms acceptance could not be saved", e)
            false
        }
    }

    private companion object {
        const val TAG = "TermsAcceptances"
        const val USERS = "users"
        const val FIELD = "termsAccepted"
        const val KEY_VERSION = "version"
        const val KEY_AT = "acceptedAt"
    }
}
