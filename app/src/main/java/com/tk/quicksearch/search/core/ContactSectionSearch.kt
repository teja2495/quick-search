package com.tk.quicksearch.search.core

import android.content.Context
import com.tk.quicksearch.search.contacts.components.ContactImageCache
import com.tk.quicksearch.search.contacts.components.ContactUiConstants
import com.tk.quicksearch.search.data.ContactRepository
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.data.withQueryCancellation
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import com.tk.quicksearch.search.utils.SearchQueryContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Contacts section of the secondary search: single-pass in-memory snapshot matching & ranking,
 * two-speed display hydration, and avatar prefetching.
 *
 * When the snapshot and eager contact details are already cached, search emits immediately (0ms).
 * When eager contacts still need a ContactsProvider Data read, a short coalescing delay avoids
 * redundant IPC during rapid typing before hydrating only the visible top rows; the rest follow
 * in a second emission.
 */
internal class ContactSectionSearch(
        private val context: Context,
        private val isLowRamDevice: Boolean,
        private val contactRepository: ContactRepository,
        private val userPreferences: UserAppPreferences,
) {
        internal companion object {
                /** Rows hydrated before the first emission in regular (collapsed) search. */
                const val EAGER_HYDRATION_COUNT_REGULAR = 5

                /** Rows hydrated before the first emission in Contacts alias (expanded) search. */
                const val EAGER_HYDRATION_COUNT_ALIAS = 12

                /** Short coalescing wait before hitting ContactsProvider Data for uncached contacts. */
                private const val UNCACHED_HYDRATION_DEBOUNCE_MS = 40L
                private const val AVATAR_PREFETCH_COUNT = 5
        }

        private val avatarSizePx by lazy {
                (ContactUiConstants.CONTACT_AVATAR_SIZE * context.resources.displayMetrics.density)
                        .roundToInt()
                        .coerceAtLeast(1)
        }
        private val avatarPrefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val avatarPrefetchLock = Any()
        private var avatarPrefetchJob: Job? = null

        internal class Request(
                val queryContext: SearchQueryContext,
                val excludedContactIds: Set<Long>,
                val resultLimit: Int,
                val isAliasSearch: Boolean,
                val enableFuzzyMatching: Boolean,
                val fuzzyCandidateLimit: Int,
                val fuzzyMinScore: Int,
                val fuzzyMaxEditDistance: Int,
                val allowNumberSearch: Boolean,
                val recencyIndex: RecentResultRankingUtils.RecencyIndex,
                val secondaryRankingSignal: SecondaryRankingSignal,
        )

        /**
         * Builds the section spec for one query. [onResults] receives every list the section
         * emits, so the caller's final results end up fully hydrated.
         */
        fun sectionSpec(
                shouldSearch: Boolean,
                request: Request,
                onResults: (List<ContactInfo>) -> Unit,
        ): SectionSearchSpec {
                // Eagerly hydrated top rows and remaining unhydrated rows waiting for followUp.
                var eagerHydrated: List<ContactInfo>? = null
                var remainingRanked: List<ContactInfo>? = null
                val eagerCount =
                        if (request.isAliasSearch) {
                                EAGER_HYDRATION_COUNT_ALIAS
                        } else {
                                EAGER_HYDRATION_COUNT_REGULAR
                        }
                return SectionSearchSpec(
                        section = SearchSection.CONTACTS,
                        shouldSearch = shouldSearch,
                        search = { SectionSearchResultPayload.Contacts(searchAndRank(request)) },
                        applyResult = { payload ->
                                if (payload is SectionSearchResultPayload.Contacts) {
                                        val ranked = payload.results
                                        if (ranked.isEmpty()) {
                                                onResults(emptyList())
                                                UnifiedSectionSearchResult.Contacts(emptyList())
                                        } else {
                                                val eagerSlice =
                                                        if (ranked.size > eagerCount) {
                                                                ranked.take(eagerCount)
                                                        } else {
                                                                ranked
                                                        }
                                                if (!contactRepository.areAllDetailsCached(eagerSlice)) {
                                                        delay(UNCACHED_HYDRATION_DEBOUNCE_MS)
                                                        currentCoroutineContext().ensureActive()
                                                }
                                                val hydratedTop = hydrate(eagerSlice)
                                                scheduleAvatarPrefetch(hydratedTop)
                                                val shown =
                                                        if (ranked.size > eagerCount) {
                                                                eagerHydrated = hydratedTop
                                                                remainingRanked = ranked.drop(eagerCount)
                                                                hydratedTop + remainingRanked.orEmpty()
                                                        } else {
                                                                hydratedTop
                                                        }
                                                onResults(shown)
                                                UnifiedSectionSearchResult.Contacts(shown)
                                        }
                                } else {
                                        UnifiedSectionSearchResult.Skipped(SearchSection.CONTACTS)
                                }
                        },
                        followUp = {
                                val top = eagerHydrated
                                val rest = remainingRanked
                                eagerHydrated = null
                                remainingRanked = null
                                if (top == null || rest.isNullOrEmpty()) {
                                        null
                                } else {
                                        val hydratedRest = hydrate(rest)
                                        val combined = top + hydratedRest
                                        onResults(combined)
                                        UnifiedSectionSearchResult.Contacts(combined)
                                }
                        },
                )
        }

        private suspend fun searchAndRank(request: Request): List<ContactInfo> {
                val searchJob = currentCoroutineContext().job
                return contactRepository.searchAndRankFromSnapshot(
                        queryContext = request.queryContext,
                        excludedContactIds = request.excludedContactIds,
                        contactNicknames = userPreferences.getAllContactNicknames(),
                        recentContactScores = request.recencyIndex.contactScores,
                        contactOpenCounts = request.recencyIndex.contactOpenCounts,
                        secondaryRankingSignal = request.secondaryRankingSignal,
                        enableFuzzyMatching = request.enableFuzzyMatching,
                        fuzzyCandidateLimit = request.fuzzyCandidateLimit,
                        fuzzyMinScore = request.fuzzyMinScore,
                        fuzzyMaxEditDistance = request.fuzzyMaxEditDistance,
                        resultLimit = request.resultLimit,
                        allowNumberSearch = request.allowNumberSearch,
                        ensureActive = searchJob::ensureActive,
                )
        }

        private suspend fun hydrate(contacts: List<ContactInfo>): List<ContactInfo> {
                if (contacts.isEmpty()) return contacts
                currentCoroutineContext().ensureActive()
                if (contactRepository.areAllDetailsCached(contacts)) {
                        return contactRepository.hydrateContactsForDisplay(contacts, null)
                }
                return withQueryCancellation { cancellationSignal ->
                        contactRepository.hydrateContactsForDisplay(contacts, cancellationSignal)
                }
        }

        private fun scheduleAvatarPrefetch(contacts: List<ContactInfo>) {
                if (isLowRamDevice || contacts.isEmpty()) return
                val targets = contacts.take(AVATAR_PREFETCH_COUNT)
                if (targets.none { it.photoUri != null }) return
                synchronized(avatarPrefetchLock) {
                        avatarPrefetchJob?.cancel()
                        avatarPrefetchJob =
                                avatarPrefetchScope.launch {
                                        ContactImageCache.prefetchPhotos(context, targets, avatarSizePx)
                                }
                }
        }
}
