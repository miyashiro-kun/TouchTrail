package com.ian.touchtrail

import android.app.Application

import com.google.android.material.color.DynamicColors

class TapApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        LogRecorder.start(this)
        L.init(this)
        MusicLevel.init(this)
        Adb.init(this)
        PaimonAssets.init(this)
        JellyAssets.init(this)
        YugiohAssets.init(this)
        MaskAssets.init(this)
        Lv999Assets.init(this)
        KupuAssets.init(this)
        RobinAssets.init(this)
        RobinSong.init(this)
        JiXuanAssets.init(this)
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
