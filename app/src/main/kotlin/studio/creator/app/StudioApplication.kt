package studio.creator.app

import android.app.Application

/** Application entry point. Installs the crash reporter before any screen starts. */
class StudioApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
    }
}
