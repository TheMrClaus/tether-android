package com.tether.app.testsupport

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A preferences store with no disk and no I/O thread (ta-iqke, ta-v67r): [data] is a StateFlow, so a screen that collects it
 * has the stored value on its first composition's effects, however loaded the host is. A test that needs the stored
 * value to be IN the screen before it acts (the default a screen shows until the disk answers is the opposite of
 * what the test stored) uses this instead of a file-backed DataStore, whose first read is a real thread hop.
 */
internal class InMemoryPreferencesStore(initial: Preferences = emptyPreferences()) : DataStore<Preferences> {
    private val state = MutableStateFlow(initial)
    override val data: Flow<Preferences> get() = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val next = transform(state.value)
        state.value = next
        return next
    }
}
