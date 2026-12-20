package io.github.lucvdlee.dinnerrecipes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoreModeTest {
    private val publix = PRELOADED_STORES.first { it.id == "publix-town-park" }
    // About 0.0045° of latitude is 500 m.
    private fun mode(left: Int = 3) = StoreMode(Prefs(MemoryKV())).apply { itemsLeft = { left } }

    @Test fun asksOnArrival() {
        val m = mode()
        m.onLocation(publix.lat + 0.0005, publix.lon)
        assertEquals("publix-town-park", m.prompt.value?.id)
    }

    @Test fun quietWithEmptyList() {
        val m = mode(left = 0)
        m.onLocation(publix.lat, publix.lon)
        assertNull(m.prompt.value)
    }

    @Test fun notNowLastsUntilYouLeave() {
        val m = mode()
        m.onLocation(publix.lat, publix.lon); m.decline(publix.id)
        m.onLocation(publix.lat, publix.lon)
        assertNull(m.prompt.value)
        m.onLocation(publix.lat + 0.0045, publix.lon) // 500 m away
        m.onLocation(publix.lat, publix.lon)
        assertEquals(publix.id, m.prompt.value?.id)
    }

    @Test fun endsOnlyAfterTwoMinutesAway() {
        val m = mode()
        m.enter(publix.id)
        m.onLocation(publix.lat + 0.0027, publix.lon, now = 0) // 300 m: still inside the 400 m exit
        assertEquals(publix.id, m.active.value)
        m.onLocation(publix.lat + 0.0045, publix.lon, now = 1_000)
        m.onLocation(publix.lat + 0.0045, publix.lon, now = 61_000)
        assertEquals(publix.id, m.active.value)
        m.onLocation(publix.lat + 0.0045, publix.lon, now = 121_000)
        assertNull(m.active.value)
    }

    @Test fun comingBackResetsTheWait() {
        val m = mode()
        m.enter(publix.id)
        m.onLocation(publix.lat + 0.0045, publix.lon, now = 0)
        m.onLocation(publix.lat, publix.lon, now = 60_000)
        m.onLocation(publix.lat + 0.0045, publix.lon, now = 130_000)
        assertEquals(publix.id, m.active.value)
    }
}
