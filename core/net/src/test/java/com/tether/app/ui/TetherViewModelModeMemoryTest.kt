package com.tether.app.ui

import com.tether.app.client.ConfirmedMode
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.prefs.InMemoryDraftStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** W142: the view model hands a confirmed in-chat Mode to the New chat preferences. */
@OptIn(ExperimentalCoroutinesApi::class)
class TetherViewModelModeMemoryTest {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private class Client : StubClient() {
        override val serverUrl = MutableStateFlow<String?>("https://a.example:443")
        val confirmed = MutableSharedFlow<ConfirmedMode>(extraBufferCapacity = 4)
        override val confirmedModes: Flow<ConfirmedMode> get() = confirmed
    }

    @Test fun aConfirmedModeIsStoredForNewChats() = runTest(dispatcher) {
        val client = Client()
        val store = InMemoryDraftStore()
        TetherViewModel(client, store, monotonicClock = { testScheduler.currentTime })
        runCurrent()
        client.confirmed.emit(ConfirmedMode("https://a.example:443", "claude", "plan"))
        runCurrent()
        val preferences = store.readDraftPreferences("https://a.example:443")["providerPreferences"] as JsObj?
        assertEquals(JsStr("plan"), (preferences?.get("claude") as JsObj?)?.get("mode"))
    }
}
