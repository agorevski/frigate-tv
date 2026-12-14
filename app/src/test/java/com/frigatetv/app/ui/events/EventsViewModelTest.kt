package com.frigatetv.app.ui.events

import com.frigatetv.app.data.FrigateEvent
import com.frigatetv.app.data.ServerProfile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class EventsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val home = ServerProfile(name = "Home", host = "example.invalid")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun quickReentryReusesPendingOrFreshResultsButStaleReentryRefreshes() {
        var now = 0L
        var calls = 0
        val response = CompletableDeferred<List<EventUi>>()
        val vm = EventsViewModel(fetch = { _, _, _ ->
            calls++
            response.await()
        }, elapsedMillis = { now })

        vm.bind(home)
        dispatcher.scheduler.runCurrent()
        vm.bind(home)
        dispatcher.scheduler.runCurrent()
        assertEquals(1, calls)

        response.complete(listOf(card("front")))
        dispatcher.scheduler.runCurrent()
        now += 1_000L
        vm.bind(home)
        assertEquals(listOf("front"), vm.state.value.cards.map { it.id })
        dispatcher.scheduler.runCurrent()
        assertEquals(1, calls)

        now += 60_000L
        vm.bind(home)
        dispatcher.scheduler.runCurrent()
        assertEquals(2, calls)
    }

    @Test
    fun slowCameraRequestCannotDelayOrOverwriteNewerFilterResults() {
        val slow = CompletableDeferred<Unit>()
        val queries = mutableListOf<Pair<TimeRange, String?>>()
        val vm = EventsViewModel(fetch = { _, range, camera ->
            queries += range to camera
            if (camera == "slow") withContext(NonCancellable) { slow.await() }
            listOf(card(camera ?: "unfiltered"))
        }, elapsedMillis = { 0L })

        vm.bind(home)
        dispatcher.scheduler.runCurrent()
        vm.setCamera("slow")
        assertEquals(EventsLoad.Loading, vm.state.value.load)
        assertTrue(vm.state.value.cards.isEmpty())
        dispatcher.scheduler.runCurrent()
        vm.setCamera("front")
        vm.setRange(TimeRange.WEEK)
        vm.setLabel(LabelFilter.PERSON)
        vm.setCamera("front")
        dispatcher.scheduler.runCurrent()
        assertEquals(listOf("front"), vm.state.value.cards.map { it.id })

        slow.complete(Unit)
        dispatcher.scheduler.runCurrent()
        assertEquals(listOf("front"), vm.state.value.cards.map { it.id })
        assertEquals(listOf(TimeRange.DAY to null, TimeRange.DAY to "slow", TimeRange.WEEK to "front"), queries)
    }

    @Test
    fun switchingProfilesClearsCameraAndRetryUsesTheNewServer() {
        val away = ServerProfile(name = "Away", host = "away.invalid")
        var fail = true
        val vm = EventsViewModel(fetch = { profile, _, camera ->
            if (profile == away && fail) throw IOException("offline")
            listOf(card(camera ?: profile.name))
        }, elapsedMillis = { 0L })

        vm.bind(home)
        vm.setCamera("front")
        dispatcher.scheduler.runCurrent()
        vm.bind(away)
        assertNull(vm.state.value.cameraId)
        assertTrue(vm.state.value.cards.isEmpty())
        dispatcher.scheduler.runCurrent()
        assertEquals(EventsLoad.Failed("offline"), vm.state.value.load)

        fail = false
        vm.retry()
        dispatcher.scheduler.runCurrent()
        assertEquals(listOf("Away"), vm.state.value.cards.map { it.id })
    }

    private fun card(id: String): EventUi = toUi(
        FrigateEvent(id, id, "person", null, 0.0, null, false, false, null),
        nowSeconds = 0.0,
        zone = ZoneOffset.UTC,
    )
}
