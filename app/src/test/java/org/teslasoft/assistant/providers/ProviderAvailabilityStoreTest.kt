package org.teslasoft.assistant.providers

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.preferences.FakeSharedPreferences

class ProviderAvailabilityStoreTest {
    @Test fun confirmedDiscoverySurvivesANewStoreAndFailedLookupsKeepTheResult() {
        val prefs = FakeSharedPreferences()
        val store = ProviderAvailabilityStore(prefs)
        store.remember("profile", "model", "https://api.example/", "", setOf("NEW"))
        store.remember("profile", "model", "https://api.example", "", null)
        assertEquals(setOf("new"), ProviderAvailabilityStore(prefs).known("profile", "model", "https://api.example", ""))
    }

    @Test fun anotherModelProfileOrDiscoverySourceNeverUsesTheOldWarning() {
        val store = ProviderAvailabilityStore(FakeSharedPreferences())
        store.remember("profile", "model", "https://api.example", "/providers/{model}", setOf("new"))
        assertNull(store.known("other", "model", "https://api.example", "/providers/{model}"))
        assertNull(store.known("profile", "other", "https://api.example", "/providers/{model}"))
        assertNull(store.known("profile", "model", "https://other.example", "/providers/{model}"))
        assertNull(store.known("profile", "model", "https://api.example", "/different"))
    }

    @Test fun aLaterAuthoritativeResultCanConfirmTheProviderReturned() {
        val store = ProviderAvailabilityStore(FakeSharedPreferences())
        store.remember("profile", "model", "https://api.example", "", emptySet())
        assertEquals(emptySet<String>(), store.known("profile", "model", "https://api.example", ""))
        store.remember("profile", "model", "https://api.example", "", setOf("returned"))
        assertEquals(setOf("returned"), store.known("profile", "model", "https://api.example", ""))
    }

    @Test fun anOlderLookupFinishingLateCannotEraseANewerAuthoritativeResult() {
        val prefs = FakeSharedPreferences()
        ProviderAvailabilityStore(prefs).remember("profile", "model", "host", "", setOf("new"), 20L)
        ProviderAvailabilityStore(prefs).remember("profile", "model", "host", "", setOf("old"), 10L)
        assertEquals(setOf("new"), ProviderAvailabilityStore(prefs).known("profile", "model", "host", ""))
    }
}
