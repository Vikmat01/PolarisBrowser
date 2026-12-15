package com.polaris.browser

/** One grant table per WebView. Replace it atomically when scripts change. */
internal class ScriptAccess {
    private data class Entry(val id: Long, val grants: Set<String>)
    @Volatile private var entries = emptyMap<String, Entry>()

    fun replace(scripts: Map<Long, List<String>>): Map<Long, String> {
        val tokens = scripts.mapValues { java.util.UUID.randomUUID().toString() }
        entries = tokens.entries.associate { (id, token) ->
            token to Entry(id, scripts.getValue(id).map { normalize(it) }.toSet())
        }
        return tokens
    }

    private fun normalize(name: String) = name.replace("GM.", "GM_").lowercase()

    fun allows(token: String, grant: String, id: Long? = null): Boolean {
        val entry = entries[token] ?: return false
        return (id == null || id == entry.id) && "none" !in entry.grants &&
            normalize(grant) in entry.grants
    }
}
