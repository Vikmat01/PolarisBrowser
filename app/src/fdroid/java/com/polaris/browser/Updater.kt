package com.polaris.browser

import android.app.Activity
import android.content.Context

/** Updates are handled by the store. No network or installer code is linked here. */
internal object Updater {
    const val githubBuild = false
    fun autoCheck(act: MainActivity) = Unit
    fun manualCheck(act: Activity) = Unit
    fun stableOnly(ctx: Context) = true
}
