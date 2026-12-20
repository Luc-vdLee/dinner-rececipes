package io.github.lucvdlee.dinnerrecipes

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A store saved on this phone. chain is the store-menu id (walmart, publix, ...) whose layout it uses. */
@Serializable
data class SavedStore(val id: String, val name: String, val chain: String, val lat: Double, val lon: Double)

/** Luc's regular stores (coordinates from publix.com and OpenStreetMap), filled in on first launch. Each phone can rename, delete or add its own. */
val PRELOADED_STORES = listOf(
    SavedStore("publix-town-park", "Publix Town Park", "publix", 28.567814, -81.196284),
    SavedStore("walmart-colonial", "Walmart Supercenter, Colonial", "walmart", 28.5658995, -81.2178025),
    SavedStore("target-waterford", "Target Waterford Lakes", "target", 28.5519875, -81.2017931),
    SavedStore("sprouts-waterford", "Sprouts Waterford Lakes", "sprouts", 28.5458484, -81.2011014),
)

/** Straight-line distance in meters. */
fun meters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * r * asin(sqrt(a))
}

/**
 * Store mode: near a saved store, offer to open the grocery list in that store's order with the
 * screen kept on. It ends by itself once the phone has been past the exit distance for 2 minutes.
 *
 * Locations come from the app while it's open (every minute or so), or from Android's geofences
 * with the app closed when "Also when the app is closed" is picked (StoreGeo.kt).
 */
class StoreMode(private val prefs: Prefs) {
    companion object {
        const val LEAVE_MS = 2 * 60 * 1000L
    }

    private val _stores = MutableStateFlow(prefs.savedStores ?: PRELOADED_STORES.also { prefs.savedStores = it })
    val stores: StateFlow<List<SavedStore>> = _stores.asStateFlow()

    private val _active = MutableStateFlow(prefs.storeModeActive?.takeIf { id -> _stores.value.any { it.id == id } })
    /** The store we're in store mode for, or null. */
    val active: StateFlow<String?> = _active.asStateFlow()

    private val _prompt = MutableStateFlow<SavedStore?>(null)
    /** "You're at ... Enter store mode?" while the app is open. */
    val prompt: StateFlow<SavedStore?> = _prompt.asStateFlow()

    /** Set by the app: shows the arrival notification when the app isn't on screen. */
    var notifyArrival: (SavedStore) -> Unit = {}
    var clearArrival: () -> Unit = {}
    /** Set by the app: whether a screen of the app is showing. */
    var appVisible: () -> Boolean = { true }
    /** Set by the app: unchecked items on the grocery list. */
    var itemsLeft: () -> Int = { 1 }
    /** Set by the app: re-register geofences after stores or settings change. */
    var onChanged: () -> Unit = {}

    fun store(id: String?) = _stores.value.firstOrNull { it.id == id }

    // ---------- Locations ----------

    /** A new location fix, from the open app or a background check. */
    fun onLocation(lat: Double, lon: Double, now: Long = System.currentTimeMillis()) {
        val enter = prefs.enterMeters
        val exit = prefs.exitMeters.coerceAtLeast(enter + 50)
        val dist = _stores.value.associate { it.id to meters(lat, lon, it.lat, it.lon) }

        // Forget "Not now" once you've left that store, so the next visit asks again.
        val declined = prefs.declined
        val stillDeclined = declined.filter { (dist[it] ?: Double.MAX_VALUE) <= exit }
        if (stillDeclined != declined) prefs.declined = stillDeclined

        val activeId = _active.value
        if (activeId != null) {
            val d = dist[activeId]
            if (d == null || d > exit) {
                val since = prefs.outsideSince
                if (since == 0L) prefs.outsideSince = now
                else if (now - since >= LEAVE_MS - 10_000) end()
            } else if (prefs.outsideSince != 0L) prefs.outsideSince = 0L
            return
        }

        val here = _stores.value.filter { (dist[it.id] ?: Double.MAX_VALUE) <= enter }.minByOrNull { dist[it.id]!! }
        if (here == null) {
            // Walked away before answering.
            _prompt.value?.let { p -> if ((dist[p.id] ?: Double.MAX_VALUE) > exit) { _prompt.value = null; clearArrival() } }
            return
        }
        arrive(here)
    }

    /** Arrived at a saved store (a location fix or a geofence). */
    fun arrive(s: SavedStore) {
        if (!prefs.storeModeOn || _active.value != null || s.id in prefs.declined) return
        if (_prompt.value?.id == s.id) return
        if (itemsLeft() == 0) return
        if (appVisible()) _prompt.value = s
        else if (prefs.storeModeWhen == "always") { _prompt.value = s; notifyArrival(s) }
    }

    /** Left the exit area according to a geofence: start the 2-minute wait. */
    fun leftArea(id: String, now: Long = System.currentTimeMillis()) {
        if (_active.value == id && prefs.outsideSince == 0L) prefs.outsideSince = now
        if (_prompt.value?.id == id) { _prompt.value = null; clearArrival() }
    }

    // ---------- Answers ----------

    fun enter(id: String) {
        if (store(id) == null) return
        _active.value = id
        prefs.storeModeActive = id
        prefs.outsideSince = 0L
        _prompt.value = null
        clearArrival()
    }

    fun decline(id: String) {
        prefs.declined = (prefs.declined + id).distinct()
        if (_prompt.value?.id == id) _prompt.value = null
        clearArrival()
    }

    fun end() {
        _active.value?.let { id -> prefs.declined = (prefs.declined + id).distinct() } // don't ask again before you've left
        _active.value = null
        prefs.storeModeActive = null
        prefs.outsideSince = 0L
        _prompt.value = null
        clearArrival()
    }

    // ---------- Saved stores ----------

    private fun save(list: List<SavedStore>) { _stores.value = list; prefs.savedStores = list; onChanged() }

    fun addStore(name: String, chain: String, lat: Double, lon: Double): SavedStore {
        val s = SavedStore("s" + java.lang.Long.toString(System.currentTimeMillis(), 36), name, chain, lat, lon)
        save(_stores.value + s)
        return s
    }

    fun updateStore(id: String, name: String, chain: String) = save(_stores.value.map { if (it.id == id) it.copy(name = name, chain = chain) else it })

    fun deleteStore(id: String) {
        if (_active.value == id) end()
        save(_stores.value.filter { it.id != id })
    }
}

