package com.polaris.browser

internal class PrivateSession {
    private var active: String? = null
    fun profile(): String = active ?: "polaris-incognito-${java.util.UUID.randomUUID()}".also { active = it }
    fun retire(): String? = active.also { active = null }
}

// One prompt at a time. A late Android result must match the original ticket.
internal class SitePrompt(val owner: Any, val request: Any, val result: (Boolean) -> Unit) {
    var code = -1
    var dismiss: () -> Unit = {}
}

internal class PromptGate {
    var current: SitePrompt? = null
        private set

    fun begin(prompt: SitePrompt): Boolean {
        if (current != null) return false
        current = prompt
        return true
    }

    fun finish(prompt: SitePrompt, allowed: Boolean, notify: Boolean = true) {
        if (current !== prompt) return
        current = null
        prompt.dismiss()
        if (notify) prompt.result(allowed)
    }

    fun cancel(owner: Any, request: Any? = null, notify: Boolean = true) {
        val p = current ?: return
        if (p.owner === owner && (request == null || request === p.request)) finish(p, false, notify)
    }
}

internal enum class Recovery { KEEP, FINISHED, DISCARD, INTERRUPTED }

internal fun recovery(active: Boolean, pending: Boolean?): Recovery = when {
    active -> Recovery.KEEP
    pending == false -> Recovery.FINISHED
    pending == true -> Recovery.DISCARD
    else -> Recovery.INTERRUPTED
}
