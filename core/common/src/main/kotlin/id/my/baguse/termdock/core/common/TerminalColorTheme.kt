package id.my.baguse.termdock.core.common

enum class TerminalColorTheme(
    val id: String,
    val displayName: String,
    val backgroundArgb: Long,
    val foregroundArgb: Long,
    val accentArgb: Long,
) {
    DEFAULT_DARK("default-dark", "GitHub Dark", 0xFF0D1117, 0xFFE6EDF3, 0xFF58A6FF),
    TOKYO_NIGHT("tokyo-night", "Tokyo Night", 0xFF1A1B26, 0xFFC0CAF5, 0xFF7AA2F7),
    DRACULA("dracula", "Dracula", 0xFF282A36, 0xFFF8F8F2, 0xFFBD93F9),
    NORD("nord", "Nord", 0xFF2E3440, 0xFFD8DEE9, 0xFF88C0D0),
    CATPPUCCIN_MOCHA("catppuccin-mocha", "Catppuccin", 0xFF1E1E2E, 0xFFCDD6F4, 0xFFCBA6F7),
    ONE_DARK("one-dark", "One Dark", 0xFF282C34, 0xFFABB2BF, 0xFF61AFEF),
    SOLARIZED_LIGHT("solarized-light", "Solarized Light", 0xFFFDF6E3, 0xFF586E75, 0xFF268BD2),
    GITHUB_LIGHT("github-light", "GitHub Light", 0xFFF6F8FA, 0xFF1F2328, 0xFF0969DA),
    ;

    companion object {
        fun fromId(id: String, darkThemeFallback: Boolean = true): TerminalColorTheme =
            entries.firstOrNull { it.id == id }
                ?: if (darkThemeFallback) DEFAULT_DARK else GITHUB_LIGHT
    }
}
