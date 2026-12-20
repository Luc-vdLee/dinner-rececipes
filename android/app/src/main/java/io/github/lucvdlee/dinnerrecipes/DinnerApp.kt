package io.github.lucvdlee.dinnerrecipes

import android.app.Application

class DinnerApp : Application() {
    lateinit var prefs: Prefs
    lateinit var timers: Timers
    lateinit var groceries: Groceries
    lateinit var site: SiteData

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        timers = Timers(this)
        site = SiteData(this)
        groceries = Groceries(this, prefs)
    }
}
