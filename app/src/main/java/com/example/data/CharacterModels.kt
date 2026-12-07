package com.example.data

enum class CharacterCatalog(val label: String) {
    COMICS("Comics"),
    MANGA("Manga"),
    WORLD("World")
}

data class CharacterPowerStats(
    val intelligence: Int,
    val strength: Int,
    val speed: Int,
    val durability: Int,
    val power: Int,
    val combat: Int
)

data class ComicCharacter(
    val id: String,
    val catalog: CharacterCatalog,
    val name: String,
    val subtitle: String?,
    val imageUrl: String?,
    val publisher: String,
    val alignment: String?,
    val firstAppearance: String?,
    val placeOfBirth: String?,
    val race: String?,
    val gender: String?,
    val occupation: String?,
    val aliases: List<String>,
    val bio: String?,
    val favoritesCount: Int?,
    val powerStats: CharacterPowerStats?,
    val sourceUrl: String?
) {
    fun formatShareText(): String = buildString {
        appendLine(name)
        subtitle?.takeIf { it.isNotBlank() }?.let { appendLine(it) }
        appendLine("Publisher / Origin: $publisher")
        firstAppearance?.takeIf { it.isNotBlank() && it != "-" }?.let {
            appendLine("First Appearance: $it")
        }
        sourceUrl?.let { append("More: $it") }
    }.trim()
}

data class CharacterPageResult(
    val items: List<ComicCharacter>,
    val hasMore: Boolean,
    val errorMessage: String? = null
)
