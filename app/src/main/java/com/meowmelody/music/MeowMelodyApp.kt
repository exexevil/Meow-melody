package com.meowmelody.music

import android.app.Application
import com.meowmelody.music.core.AppContainer

class MeowMelodyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTerminate() {
        container.visualizerEngine.stop()
        container.audioEffectsManager.release()
        container.playbackController.release()
        super.onTerminate()
    }
}
