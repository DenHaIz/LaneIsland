package com.laneisland

import android.app.Application

class LaneApp : Application() {

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
    }

    companion object {
        /** Плеер, ради которого всё и задумано. */
        const val SOURCE_PACKAGE = "com.skiy.lane"
        const val TAG = "LaneIsland"

        lateinit var prefs: Prefs
            private set
    }
}
