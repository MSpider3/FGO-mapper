package io.github.fgomapper.mapper

/**
 * Matches Waydroid's `persist.waydroid.fake_touch` comma-separated simple-glob list against
 * package names (same semantics as Waydroid's `ViewRootImpl`: split by comma, trim, simple `*`
 * glob).
 */
object FakeTouchMatcher {
    private val FGO_PACKAGES = listOf(
        "com.aniplex.fategrandorder.en",
        "com.aniplex.fategrandorder",
    )

    fun matches(propValue: String?, packageName: String): Boolean {
        if (propValue.isNullOrBlank()) return false
        return propValue.split(',').any { raw ->
            val pattern = raw.trim()
            pattern.isNotEmpty() && globToRegex(pattern).matches(packageName)
        }
    }

    fun coversFgo(propValue: String?): Boolean = FGO_PACKAGES.all { matches(propValue, it) }

    private fun globToRegex(glob: String): Regex {
        val sb = StringBuilder("^")
        for (ch in glob) {
            if (ch == '*') sb.append(".*") else sb.append(Regex.escape(ch.toString()))
        }
        sb.append('$')
        return Regex(sb.toString())
    }
}
