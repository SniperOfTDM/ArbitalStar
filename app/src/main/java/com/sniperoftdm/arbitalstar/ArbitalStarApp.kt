// Copyright (c) 2026 SniperOfTDM. All rights reserved.
// See LICENSE at the repository root.

package com.sniperoftdm.arbitalstar

import android.app.Application
import android.content.ComponentCallbacks2
import com.sniperoftdm.arbitalstar.app.AppContainer

class ArbitalStarApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::container.isInitialized) return
        val aggressive = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        container.artworkLoader.trimCache(aggressive = aggressive)
        container.artistArtLoader.trimCache(aggressive = aggressive)
        container.waveformExtractor.trimCache(aggressive = aggressive)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (!::container.isInitialized) return
        container.artworkLoader.trimCache(aggressive = true)
        container.artistArtLoader.trimCache(aggressive = true)
        container.waveformExtractor.trimCache(aggressive = true)
    }
}
