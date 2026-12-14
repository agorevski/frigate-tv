package com.frigatetv.app.ui.events

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.frigatetv.app.data.FrigateRepository
import com.frigatetv.app.data.ServerProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** Result of the current profile, camera and time-range query. */
sealed interface EventsLoad {
    data object Loading : EventsLoad
    data class Loaded(val events: List<EventUi>) : EventsLoad
    data class Failed(val message: String?) : EventsLoad
}

/**
 * Event list state. [rows] and [cards] are derived from [load] and [label] so the screen only lays them out.
 * [cards] is the filtered event list in grid order; the detail view pages through it.
 */
data class EventsUiState(
    val profile: ServerProfile? = null,
    val label: LabelFilter = LabelFilter.ALL,
    val range: TimeRange = TimeRange.DAY,
    /** Null means every enabled camera. */
    val cameraId: String? = null,
    val load: EventsLoad = EventsLoad.Loading,
    val rows: List<GridRow> = emptyList(),
    val cards: List<EventUi> = emptyList(),
)

private const val REENTRY_FRESH_MS = 30_000L
private const val MILLIS_PER_SECOND = 1_000.0

private suspend fun fetchEvents(profile: ServerProfile, range: TimeRange, cameraId: String?): List<EventUi> {
    val now = System.currentTimeMillis() / MILLIS_PER_SECOND
    val events = FrigateRepository(profile).events(limit = 200, after = now - range.seconds, camera = cameraId)
    return withContext(Dispatchers.Default) {
        val zone = ZoneId.systemDefault()
        events.map { toUi(it, now, zone) }
    }
}

class EventsViewModel(
    private val fetch: suspend (ServerProfile, TimeRange, String?) -> List<EventUi> = ::fetchEvents,
    private val elapsedMillis: () -> Long = SystemClock::elapsedRealtime,
) : ViewModel() {

    private val _state = MutableStateFlow(EventsUiState())
    val state: StateFlow<EventsUiState> = _state.asStateFlow()

    private var query: Job? = null
    private var lastLoadedAt = 0L

    /** A quick return to the tab reuses the current request or result, never another profile's cards. */
    fun bind(profile: ServerProfile) {
        val s = _state.value
        val fresh = s.load is EventsLoad.Loaded && elapsedMillis() - lastLoadedAt < REENTRY_FRESH_MS
        if (s.profile != profile) {
            request(s.copy(profile = profile, cameraId = null))
        } else if (query?.isActive != true && !fresh) {
            request(s)
        }
    }

    fun setLabel(label: LabelFilter) {
        _state.update { if (label == it.label) it else withRows(it.copy(label = label)) }
    }

    fun setRange(range: TimeRange) {
        val s = _state.value
        if (range != s.range) request(s.copy(range = range))
    }

    fun setCamera(cameraId: String?) {
        val s = _state.value
        if (cameraId != s.cameraId) request(s.copy(cameraId = cameraId))
    }

    fun retry() {
        val s = _state.value
        if (s.load is EventsLoad.Failed) request(s)
    }

    private fun withRows(s: EventsUiState): EventsUiState {
        val events = (s.load as? EventsLoad.Loaded)?.events
        val rows = events?.let { buildRows(it, s.label) }.orEmpty()
        return s.copy(rows = rows, cards = rows.mapNotNull { (it as? CardRow)?.ui })
    }

    private fun request(s: EventsUiState) {
        query?.cancel()
        _state.value = s.copy(load = EventsLoad.Loading, rows = emptyList(), cards = emptyList())
        val profile = s.profile ?: return
        query = viewModelScope.launch {
            val load = runCatching { EventsLoad.Loaded(fetch(profile, s.range, s.cameraId)) }
                .getOrElse { e ->
                    if (e is CancellationException) throw e
                    EventsLoad.Failed(e.message)
                }
            // A slow HTTP call may finish after a newer filter or server has already loaded.
            ensureActive()
            if (load is EventsLoad.Loaded) lastLoadedAt = elapsedMillis()
            _state.update { withRows(it.copy(load = load)) }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { EventsViewModel() }
        }
    }
}
