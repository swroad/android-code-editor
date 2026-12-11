package app.pocketcode

import android.app.Application
import app.pocketcode.settings.Settings

class PocketApp : Application() {
    lateinit var settings: Settings
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = Settings(this)
        app.pocketcode.ui.SetiIcons.init(this)
    }

    companion object {
        lateinit var instance: PocketApp
            private set
    }
}
