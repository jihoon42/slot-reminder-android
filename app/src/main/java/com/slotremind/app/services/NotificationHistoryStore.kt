package com.slotremind.app.services

import com.slotremind.app.api.ApiResult
import com.slotremind.app.api.SlotRemindApi
import com.slotremind.app.api.apiCall
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.NotificationItem
import com.slotremind.app.model.NotificationPage
import com.slotremind.app.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The notification history as its screen shows it (docs/app-ios.md §4, §6): pages of `listNotifications`, newest
 * first, read when the screen is entered, pulled down, or scrolled to its end. Nothing is kept on disk. 401s never
 * reach this class: the interceptor signs the session out and the call is simply abandoned.
 */
class NotificationHistoryStore(private val api: SlotRemindApi) {
    /**
     * @property items every item read so far, newest first, each once.
     * @property loadState the first page.
     * @property nextOffset the `offset` of the next page; null when the list is complete (or nothing has been read).
     * @property loadMoreFailure why the next page could not be read; cleared by the next attempt.
     */
    data class State(
        val items: List<NotificationItem> = emptyList(),
        val loadState: LoadState = LoadState.Idle,
        val nextOffset: Int? = null,
        val isLoadingMore: Boolean = false,
        val loadMoreFailure: ApiFailure? = null,
    ) {
        /** Whether the screen's end should ask for more. */
        val hasMore: Boolean
            get() = nextOffset != null
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Bumped by [reset] and by every first page: a page that outlives it is dropped. */
    private var generation = 0

    /** The first page, replacing what is shown once it has arrived. A failure keeps what was loaded before. */
    suspend fun load() {
        generation += 1
        val generation = generation
        _state.update { it.copy(loadState = LoadState.Loading, loadMoreFailure = null, isLoadingMore = false) }
        val result = fetch(0)
        if (this.generation != generation) return
        _state.update { state ->
            when (result) {
                is ApiResult.Success -> state.copy(items = unique(result.value.items), nextOffset = result.value.nextOffset, loadState = LoadState.Loaded)
                is ApiResult.Failure -> state.copy(loadState = TimetableStore.loadFailure(result.failure))
            }
        }
    }

    /** The next page, appended; nothing when there is none or one is on its way. */
    suspend fun loadMore() {
        val current = state.value
        val offset = current.nextOffset ?: return
        if (current.isLoadingMore || current.loadState != LoadState.Loaded) return
        val generation = generation
        _state.update { it.copy(isLoadingMore = true, loadMoreFailure = null) }
        val result = fetch(offset)
        if (this.generation != generation) return
        _state.update { state ->
            when (result) {
                is ApiResult.Success -> state.copy(items = unique(state.items + result.value.items), nextOffset = result.value.nextOffset, isLoadingMore = false)
                is ApiResult.Failure -> state.copy(isLoadingMore = false, loadMoreFailure = result.failure.takeUnless { it == ApiFailure.SessionExpired })
            }
        }
    }

    private suspend fun fetch(offset: Int): ApiResult<NotificationPage> = apiCall { api.listNotifications(limit = PAGE_SIZE, offset = offset) }

    /** The session's user changed (docs/app-ios.md §5.1): a logout or another account forgets the history. */
    fun sessionUserChanged(previous: User?, current: User?) {
        if (previous != null && previous.id != current?.id) reset()
    }

    /** Signed out: forget everything. A page still on its way is dropped. */
    fun reset() {
        generation += 1
        _state.value = State()
    }

    companion object {
        /** The spec's default page. */
        const val PAGE_SIZE = 30

        /** A notification planned between two page reads shifts the pages by one: an item seen twice is kept once. */
        fun unique(items: List<NotificationItem>): List<NotificationItem> {
            val seen = HashSet<Long>()
            return items.filter { seen.add(it.id) }
        }
    }
}
