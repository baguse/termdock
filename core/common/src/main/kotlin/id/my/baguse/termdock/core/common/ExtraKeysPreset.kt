package id.my.baguse.termdock.core.common

/**
 * Shared extra-keys layout presets for the terminal accessory bar and settings.
 */
enum class ExtraKeysPreset(
    val id: String,
    val label: String,
    val symbols: List<String>,
    val showExtendedKeys: Boolean = true,
) {
    DEFAULT(
        id = "DEFAULT",
        label = "Default",
        symbols = listOf("/", "-", "|"),
    ),
    CODING(
        id = "CODING",
        label = "Coding ({ } [ ] ~)",
        symbols = listOf("~", "/", "-", "|", "{", "}", "[", "]", "(", ")", "=", "$"),
    ),
    SYSADMIN(
        id = "SYSADMIN",
        label = "Sysadmin (&& > |)",
        symbols = listOf("|", "&&", ">", "~", "/", "-"),
    ),
    MINIMAL(
        id = "MINIMAL",
        label = "Minimal",
        symbols = emptyList(),
        showExtendedKeys = false,
    );

    companion object {
        fun fromId(id: String): ExtraKeysPreset =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
