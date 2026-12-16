package com.polaris.browser

import android.Manifest
import android.content.pm.PackageManager
import android.webkit.*
import androidx.core.net.toUri

private var nextCode = 1000

private fun MainActivity.visibleOwner(tab: Tab) =
    !isFinishing && !isDestroyed && cur === tab && tab.web?.isAttachedToWindow == true && tab in tabs

private fun MainActivity.askSite(tab: Tab, request: Any, title: String, message: String,
                                 permissions: List<String>, result: (Boolean) -> Unit) {
    val web = tab.web
    val p = SitePrompt(tab, request) { allowed ->
        result(allowed && visibleOwner(tab) && web === tab.web)
    }
    if (!visibleOwner(tab) || !prompts.begin(p)) return result(false)
    val dialog = confirm(title, message, "Разрешить", "Запретить", onYes = {
        if (prompts.current !== p) return@confirm
        if (!visibleOwner(tab)) return@confirm prompts.finish(p, false)
        val missing = permissions.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) prompts.finish(p, true)
        else {
            if (nextCode > 65534) nextCode = 1000
            p.code = nextCode++
            try {
                requestPermissions(permissions.toTypedArray(), p.code)
            } catch (_: Exception) { prompts.finish(p, false) }
        }
    }, onNo = { prompts.finish(p, false) })
    p.dismiss = { if (dialog.isShowing) dialog.dismiss() }
}

internal fun MainActivity.requestGeo(tab: Tab, origin: String, callback: GeolocationPermissions.Callback) {
    val host = origin.toUri().host ?: origin
    askSite(tab, callback, "Доступ к геопозиции", "$host хочет знать, где вы находитесь.",
        listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) {
        callback.invoke(origin, it, false)
    }
}

internal fun MainActivity.handleWebPermission(tab: Tab, r: PermissionRequest) {
    if (!visibleOwner(tab)) return r.deny()
    val resources = r.resources.filter {
        it == PermissionRequest.RESOURCE_VIDEO_CAPTURE || it == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
            it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
    }
    if (resources.isEmpty()) return r.deny()
    val permissions = mutableListOf<String>()
    val what = buildList {
        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in resources) {
            add("камере")
            permissions.add(Manifest.permission.CAMERA)
        }
        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in resources) {
            add("микрофону")
            permissions.add(Manifest.permission.RECORD_AUDIO)
        }
    }.joinToString(" и ")
    if (permissions.isEmpty()) return r.grant(resources.toTypedArray())
    askSite(tab, r, "Доступ к $what", "${r.origin.host} запрашивает доступ к $what.", permissions) {
        if (it) r.grant(resources.toTypedArray()) else r.deny()
    }
}

internal fun MainActivity.completePermission(code: Int, res: IntArray) {
    val p = prompts.current ?: return
    if (p.code < 0 || p.code != code) return
    val granted = PackageManager.PERMISSION_GRANTED
    val ok = if (p.request is GeolocationPermissions.Callback) granted in res
        else res.isNotEmpty() && res.all { it == granted }
    prompts.finish(p, ok)
}
