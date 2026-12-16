package com.polaris.browser

/** A final release follows all previews of the same numbered version. */
internal data class UpdateVersion(val major: Int, val minor: Int, val patch: Int, val preview: Int?) :
    Comparable<UpdateVersion> {
    override fun compareTo(other: UpdateVersion): Int = compareValuesBy(this, other,
        { it.major }, { it.minor }, { it.patch }, { it.preview == null }, { it.preview ?: 0 })

    companion object {
        private val pattern = Regex("""v?([0-9]+)\.([0-9]+)(?:\.([0-9]+))?(?:-debug\.([1-9][0-9]*))?""")

        fun parse(text: String): UpdateVersion? {
            val parts = pattern.matchEntire(text)?.groupValues ?: return null
            return UpdateVersion(parts[1].toIntOrNull() ?: return null, parts[2].toIntOrNull() ?: return null,
                parts[3].ifEmpty { "0" }.toIntOrNull() ?: return null,
                if (parts[4].isEmpty()) null else parts[4].toIntOrNull() ?: return null)
        }

        fun candidate(tag: String, draft: Boolean, prerelease: Boolean, stableOnly: Boolean): UpdateVersion? {
            if (draft || !tag.startsWith("v") || (stableOnly && prerelease)) return null
            return parse(tag)?.takeIf { (it.preview != null) == prerelease }
        }

        fun newer(version: String, installed: String, stableOnly: Boolean): Boolean {
            val target = parse(version) ?: return false
            return (!stableOnly || target.preview == null) && target > (parse(installed) ?: return false)
        }
    }
}
