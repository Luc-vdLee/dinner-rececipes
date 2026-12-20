package io.github.lucvdlee.dinnerrecipes

import android.app.Application

class DinnerApp : Application() {
    lateinit var prefs: Prefs
    lateinit var timers: Timers
    lateinit var groceries: Groceries
    lateinit var site: SiteData
    lateinit var storeMode: StoreMode
    lateinit var storeGeo: StoreGeo

    /** Activities on screen (MainActivity counts itself in onStart / onStop). */
    var visible = 0

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        timers = Timers(this)
        site = SiteData(this)
        groceries = Groceries(this, prefs)
        storeMode = StoreMode(prefs)
        storeGeo = StoreGeo(this, prefs, storeMode)
        storeMode.appVisible = { visible > 0 }
        storeMode.itemsLeft = { groceries.state.value.items.count { !it.checked } }
        storeGeo.sync()
    }
}
