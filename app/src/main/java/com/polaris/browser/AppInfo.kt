package com.polaris.browser

import android.content.Context

internal object AppInfo {
    const val REPO = "Vikmat01/PolarisBrowser"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"

    fun current(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"
    } catch (_: Exception) { "0" }
}
