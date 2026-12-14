package com.lunz.chat.watch

import android.app.Application
import com.lunz.chat.mesh.PowerManager
import com.lunz.chat.watch.notification.WearNotificationCoordinator
import com.lunz.chat.watch.ui.WearPeerIdentityState

class LunzWatchApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PowerManager.getInstance(applicationContext)
        WearNotificationCoordinator.getInstance(applicationContext)
        WearPeerIdentityState.initialize(applicationContext)
    }
}
