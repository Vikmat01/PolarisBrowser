package com.polaris.browser

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.webkit.*

internal fun MainActivity.requestGeo(origin: String, callback: GeolocationPermissions.Callback) {
    val host = Uri.parse(origin).host ?: origin
    confirm("Доступ к геопозиции", "$host хочет знать, где вы находитесь.", "Разрешить", "Запретить",
        onYes = {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
                callback.invoke(origin, true, false)
            else {
                pendingGeo = origin to callback
                requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), MainActivity.REQ_GEO)
            }
        },
        onNo = { callback.invoke(origin, false, false) })
}

internal fun MainActivity.handleWebPermission(r: PermissionRequest) {
    val wants = r.resources.toList()
    val grantable = wants.filter {
        it == PermissionRequest.RESOURCE_VIDEO_CAPTURE || it == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
                it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
    }
    if (grantable.isEmpty()) { r.deny(); return }
    if (grantable.all { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }) { r.grant(grantable.toTypedArray()); return }
    val what = buildList {
        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in grantable) add("камере")
        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in grantable) add("микрофону")
    }.joinToString(" и ")
    confirm("Доступ к $what", "${r.origin.host} запрашивает доступ к $what.", "Разрешить", "Запретить",
        onYes = {
            val need = buildList {
                if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in grantable) add(Manifest.permission.CAMERA)
                if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in grantable) add(Manifest.permission.RECORD_AUDIO)
            }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (need.isEmpty()) r.grant(grantable.toTypedArray())
            else { pendingPermission = r; requestPermissions(need.toTypedArray(), MainActivity.REQ_MEDIA) }
        },
        onNo = { r.deny() })
}

internal fun MainActivity.completePermission(code: Int, res: IntArray) {
    val ok = res.isNotEmpty() && res.all { it == PackageManager.PERMISSION_GRANTED }
    when (code) {
        MainActivity.REQ_MEDIA -> pendingPermission?.let { r ->
            if (ok) r.grant(r.resources.filter {
                it == PermissionRequest.RESOURCE_VIDEO_CAPTURE || it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
            }.toTypedArray()) else r.deny()
            pendingPermission = null
        }
        MainActivity.REQ_GEO -> pendingGeo?.let { (o, cb) -> cb.invoke(o, res.any { it == PackageManager.PERMISSION_GRANTED }, false); pendingGeo = null }
    }
}
