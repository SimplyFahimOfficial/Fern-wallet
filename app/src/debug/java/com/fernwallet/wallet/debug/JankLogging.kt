package com.fernwallet.wallet.debug

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.metrics.performance.JankStats
import androidx.startup.Initializer
import com.fernwallet.navigation.Navigation
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import timber.log.Timber

/**
 * Logs every janky frame with the screen it happened on, so a developer sees jank while using the
 * app. Debug builds only (JankStats is a debugImplementation dependency and this file lives in
 * src/debug): nothing is recorded or sent in release, and benchmark builds are measured by the
 * macrobenchmarks' frame timing instead.
 */
class JankLogging : Initializer<Unit> {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun navigation(): Navigation
    }

    override fun create(context: Context) {
        val app = context.applicationContext as Application
        val tracked = HashMap<Activity, JankStats>()
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                tracked.getOrPut(activity) {
                    JankStats.createAndTrack(activity.window) { frame ->
                        if (frame.isJank) {
                            // The class name only: screens carry transactions and amounts.
                            val screen = EntryPointAccessors.fromApplication(app, Deps::class.java)
                                .navigation().currentScreen?.let { it::class.simpleName }
                            val uiMs = frame.frameDurationUiNanos / NANOS_PER_MS
                            Timber.tag(TAG).w("Janky frame on %s: UI %d ms", screen, uiMs)
                        }
                    }
                }.isTrackingEnabled = true
            }

            override fun onActivityPaused(activity: Activity) {
                tracked[activity]?.isTrackingEnabled = false
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?): Unit = Unit
            override fun onActivityStarted(activity: Activity): Unit = Unit
            override fun onActivityStopped(activity: Activity): Unit = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle): Unit = Unit
            override fun onActivityDestroyed(activity: Activity) {
                // The tracker holds the window, which holds the activity: drop it or it leaks.
                tracked.remove(activity)?.isTrackingEnabled = false
            }
        })
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()

    private companion object {
        const val TAG = "FernJank"
        const val NANOS_PER_MS = 1_000_000L
    }
}
