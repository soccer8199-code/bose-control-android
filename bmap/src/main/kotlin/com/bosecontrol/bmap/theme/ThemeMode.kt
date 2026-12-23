package com.bosecontrol.bmap.theme

enum class ThemeMode(
    val shortLabelKo: String,
    val descriptionKo: String
) {
    SYSTEM(
        shortLabelKo = "시스템",
        descriptionKo = "기기 화면 설정에 맞춰 자동으로 바뀌어요"
    ),
    LIGHT(
        shortLabelKo = "라이트",
        descriptionKo = "항상 밝은 화면으로 표시해요"
    ),
    DARK(
        shortLabelKo = "다크",
        descriptionKo = "항상 어두운 화면으로 표시해요"
    );

    /**
     * Resolves the effective dark-theme boolean given the current Android system dark state.
     */
    fun resolveDarkTheme(isSystemDark: Boolean): Boolean = when (this) {
        SYSTEM -> isSystemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        val DEFAULT: ThemeMode = SYSTEM

        fun fromName(raw: String?): ThemeMode {
            val normalized = raw?.trim()?.uppercase() ?: return DEFAULT
            return entries.firstOrNull { it.name == normalized } ?: DEFAULT
        }
    }
}
