package com.bosecontrol.bmap.update

data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    companion object {
        private val PATTERN = Regex("""v?(\d+)\.(\d+)(?:\.(\d+))?""")

        fun parse(raw: String?): SemVer? {
            if (raw.isNullOrBlank()) return null
            val m = PATTERN.find(raw.trim()) ?: return null
            val major = m.groupValues[1].toIntOrNull() ?: return null
            val minor = m.groupValues[2].toIntOrNull() ?: return null
            val patch = m.groupValues[3].toIntOrNull() ?: 0
            return SemVer(major, minor, patch)
        }

        fun isNewer(candidateTag: String?, currentVersion: String?): Boolean {
            val cand = parse(candidateTag) ?: return false
            val curr = parse(currentVersion) ?: return false
            return cand > curr
        }
    }
}
