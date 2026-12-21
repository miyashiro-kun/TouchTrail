package com.ian.touchtrail

import android.app.Application
import com.google.android.material.color.DynamicColors

class TapApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PaimonAssets.init(this)
        JellyAssets.init(this)
        YugiohAssets.init(this)
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
