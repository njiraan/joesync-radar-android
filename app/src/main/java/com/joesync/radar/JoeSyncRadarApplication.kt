package com.joesync.radar

import android.app.Application
import com.clerk.api.Clerk

class JoeSyncRadarApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Clerk.initialize(
            context = this,
            publishableKey = BuildConfig.CLERK_PUBLISHABLE_KEY
        )
    }
}
