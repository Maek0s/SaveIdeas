package com.maek0s.saveideas.sync

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether any screen of the app can be seen. */
internal class AppVisibility : Application.ActivityLifecycleCallbacks {
    private var started = 0
    private val currentlyVisible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = currentlyVisible.asStateFlow()

    override fun onActivityStarted(activity: Activity) = started()
    override fun onActivityStopped(activity: Activity) = stopped(rotating = activity.isChangingConfigurations)

    fun started() {
        started++
        currentlyVisible.value = true
    }

    /** With [rotating], the same screen is about to start again. */
    fun stopped(rotating: Boolean) {
        started--
        if (!rotating) currentlyVisible.value = started > 0
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
