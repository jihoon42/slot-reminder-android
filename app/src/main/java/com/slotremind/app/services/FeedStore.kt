package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.api.apiCall
import com.slotremind.app.api.apiCallNoBody
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Feed
import com.slotremind.app.model.FeedCreated
import com.slotremind.app.model.FeedInput
import com.slotremind.app.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The user's ICS feeds as the feeds screen lists, makes and revokes them (docs/app-ios.md §4, §6). The list is
 * read from the server when the screen is entered and when it is pulled down; nothing is kept on disk. A feed's
 * URL exists only in the answer to `createFeed`, which the screen shows once and this class does not keep.
 * 401s never reach this class: the interceptor signs the session out and the call is simply abandoned.
 */
class FeedStore(private val api: SlotRemindApi) {
    /** @property feeds active feeds, oldest first (the server's order: by creation). */
    data class State(
        val feeds: List<Feed> = emptyList(),
        val loadState: LoadState = LoadState.Idle,
    ) {
        fun feed(id: Long): Feed? = feeds.firstOrNull { it.id == id }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Bumped by [reset]; a call that outlives it drops its result. */
    private var generation = 0

    /** `listFeeds`. A failure keeps what was loaded before. */
    suspend fun load() {
        val generation = generation
        _state.update { it.copy(loadState = LoadState.Loading) }
        val result = apiCall { api.listFeeds() }
        if (this.generation != generation) return
        _state.update { state ->
            when (result) {
                is ApiResult.Success -> state.copy(feeds = ordered(result.value), loadState = LoadState.Loaded)
                is ApiResult.Failure -> state.copy(loadState = TimetableStore.loadFailure(result.failure))
            }
        }
    }

    /**
     * `createFeed`: the feed joins the list, and its URL is returned — the one time it exists. A 503 means this
     * server has no public address for feed URLs ([ApiFailure.ServiceUnavailable]); a 400 that the account has
     * twenty already. An answer whose URL is not one is [ApiFailure.UnexpectedResponse] of 201.
     */
    suspend fun create(input: FeedInput): ApiResult<FeedCreated> {
        val generation = generation
        var result = apiCall { api.createFeed(input) }
        if (result is ApiResult.Success && result.value.feedUrl == null) {
            result = ApiResult.Failure(ApiFailure.UnexpectedResponse(result.status))
        }
        if (this.generation != generation) return ApiResult.Failure(ApiFailure.SessionExpired)
        if (result is ApiResult.Success) {
            val created = result.value.feed
            _state.update { state -> state.copy(feeds = ordered(state.feeds.filter { it.id != created.id } + created)) }
        }
        return result
    }

    /**
     * `revokeFeed`: the URL stops working and the feed leaves the list. null when it is gone — also when the server
     * no longer had it, which is what was asked for.
     */
    suspend fun revoke(id: Long): ApiFailure? {
        val generation = generation
        val failure = apiCallNoBody { api.revokeFeed(id) }.failureOrNull?.takeUnless { it == ApiFailure.NotFound }
        if (this.generation != generation) return ApiFailure.SessionExpired
        if (failure == null) _state.update { state -> state.copy(feeds = state.feeds.filter { it.id != id }) }
        return failure
    }

    /** The session's user changed (docs/app-ios.md §5.1): a logout or another account forgets the list. */
    fun sessionUserChanged(previous: User?, current: User?) {
        if (previous != null && previous.id != current?.id) reset()
    }

    /** Signed out: forget the list. A call still running drops its result. */
    fun reset() {
        generation += 1
        _state.value = State()
    }

    companion object {
        fun ordered(feeds: List<Feed>): List<Feed> = feeds.sortedWith(compareBy({ it.createdAt }, { it.id }))
    }
}
