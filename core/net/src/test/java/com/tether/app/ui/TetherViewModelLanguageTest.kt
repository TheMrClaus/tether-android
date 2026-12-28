package com.tether.app.ui

import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.prefs.InMemoryDraftStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TetherViewModelLanguageTest {
    private val dispatcher = StandardTestDispatcher()
    private val models = TestViewModels()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        models.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun aBannerStaysUntilTheLanguageChanges() = runTest(dispatcher) {
        val vm = models.track(TetherViewModel(object : StubClient() {}, InMemoryDraftStore(), monotonicClock = { 0 }))
        advanceUntilIdle()
        vm.logout()
        advanceUntilIdle()
        val notice = vm.logoutNotice.value
        assertNotNull(notice)
        vm.reportLocalError("Not connected")
        vm.onLanguageChanged()
        assertEquals("Not connected", vm.activeToast.value)
        assertEquals(notice, vm.logoutNotice.value)
        I18n.use(I18n.PT_BR) { vm.onLanguageChanged() }
        assertNull(vm.toast.value)
        assertNull(vm.activeToast.value)
        assertNull(vm.logoutNotice.value)
    }
}
