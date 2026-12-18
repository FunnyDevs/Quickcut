package com.quickcut.app

import android.app.Application
import com.quickcut.app.widget.updateWidgets
import com.quickcut.domain.usecase.ObserveShortcuts
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class QuickcutApp : Application() {
    @Inject lateinit var observeShortcuts: ObserveShortcuts

    override fun onCreate() {
        super.onCreate()
        // Keeps the names and colours of widgets and home icons in step with edits made in the app.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            observeShortcuts().collect {
                updateWidgets(this@QuickcutApp, it)
                updateHomeIcons(this@QuickcutApp, it)
            }
        }
    }
}
