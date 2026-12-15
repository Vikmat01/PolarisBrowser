package com.polaris.browser

import java.net.URL

internal object SecurityPolicy {
    fun attachPrivate(expected: String, bind: () -> String): Boolean = try {
        bind() == expected
    } catch (_: Exception) {
        false
    }

    fun sameOrigin(a: URL, b: URL) =
        a.protocol.equals(b.protocol, true) && a.host.equals(b.host, true) &&
            (if (a.port < 0) a.defaultPort else a.port) == (if (b.port < 0) b.defaultPort else b.port)

    fun allowHeader(name: String, trusted: Boolean) = trusted ||
        name.trim().lowercase() !in setOf("cookie", "cookie2", "authorization", "proxy-authorization")

    fun <T> validUpdate(packageName: String, expectedPackage: String, version: String?, expected: String,
                        code: Long, installedCode: Long, signers: Set<T>, installedSigners: Set<T>) =
        packageName == expectedPackage && version == expected && expected.isNotBlank() &&
            code > installedCode && signers.isNotEmpty() && signers == installedSigners
}
