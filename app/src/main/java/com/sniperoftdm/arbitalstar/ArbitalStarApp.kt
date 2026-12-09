package com.sniperoftdm.arbitalstar

import android.app.Application
import com.sniperoftdm.arbitalstar.app.AppContainer

class ArbitalStarApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
    }
}
