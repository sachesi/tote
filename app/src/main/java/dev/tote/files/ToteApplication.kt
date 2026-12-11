package dev.tote.files

import android.app.Application
import android.content.ComponentCallbacks2
import dev.tote.files.di.AppContainer

class ToteApplication : Application() {

    val container: AppContainer by lazy { AppContainer(this) }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            container.thumbnailCache.clearMemory()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        container.thumbnailCache.clearMemory()
    }
}
