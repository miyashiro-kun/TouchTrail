package com.ian.touchtrail

import android.app.Application

class TapApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PaimonAssets.init(this)
        JellyAssets.init(this)
        YugiohAssets.init(this)
    }
}
