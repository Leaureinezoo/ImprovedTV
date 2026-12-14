package app.improvedtv

import android.app.Application

class ImprovedTvApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer.create(this)
        container.startup()
    }
}
