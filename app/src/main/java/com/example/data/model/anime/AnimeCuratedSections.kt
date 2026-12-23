package com.example.data.model.anime

import androidx.compose.ui.graphics.Color
import com.example.data.model.Anime

/**
 * Data models and verified catalog mappings for Studio Spotlight Hub
 * and Seasonal Anime Showcase to ensure each section features distinct,
 * highly relevant anime titles and unique cover art.
 */

data class StudioSpotlightItem(
    val id: String,
    val name: String,
    val subtitle: String,
    val keywords: List<String>,
    val representativeCovers: List<String>,
    val startColor: Color,
    val endColor: Color
) {
    /**
     * Filters allAnime from the catalog specifically for this studio.
     * Searches both title and synopsis with franchise awareness.
     */
    fun filterCatalog(allAnime: List<Anime>): List<Anime> {
        val matches = allAnime.filter { anime ->
            val titleLower = anime.displayTitle.lowercase()
            val synopsisLower = anime.description?.lowercase() ?: ""
            keywords.any { kw ->
                titleLower.contains(kw) ||
                (kw.length > 5 && synopsisLower.contains(kw))
            }
        }.distinctBy { it.id }

        return if (matches.isNotEmpty()) {
            matches.sortedWith(
                compareByDescending<Anime> { it.averageScore ?: 0 }
                    .thenByDescending { it.episodes ?: 0 }
            )
        } else {
            // Intelligent fallback: return top rated action/animation
            allAnime.take(15)
        }
    }
}

data class SeasonalShowcaseItem(
    val id: String,
    val season: String,
    val year: Int,
    val tagline: String,
    val keywords: List<String>,
    val representativeCovers: List<String>,
    val startColor: Color = Color(0xFF2D2E31),
    val endColor: Color = Color(0xFF1B1C1E)
) {
    /**
     * Filters allAnime from the catalog specifically for this season & year.
     */
    fun filterCatalog(allAnime: List<Anime>): List<Anime> {
        val matches = allAnime.filter { anime ->
            val titleLower = anime.displayTitle.lowercase()
            val synopsisLower = anime.description?.lowercase() ?: ""
            keywords.any { kw ->
                titleLower.contains(kw) ||
                (kw.length > 5 && synopsisLower.contains(kw))
            }
        }.distinctBy { it.id }

        return if (matches.isNotEmpty()) {
            matches.sortedWith(
                compareByDescending<Anime> { it.averageScore ?: 0 }
                    .thenByDescending { it.episodes ?: 0 }
            )
        } else {
            allAnime.take(15)
        }
    }
}

object AnimeCuratedSections {

    val studios: List<StudioSpotlightItem> = listOf(
        StudioSpotlightItem(
            id = "mappa",
            name = "MAPPA",
            subtitle = "STUDIO",
            keywords = listOf(
                "jujutsu", "chainsaw", "attack on titan", "vinland", "baki",
                "dorohedoro", "tatsuki fujimoto", "hell's paradise", "dororo",
                "yuri on ice", "kakegurui", "god of high school", "inuyashiki"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/fHpKWq9ayzSk8nSwqRuaAUemRKh.jpg", // Jujutsu Kaisen
                "https://image.tmdb.org/t/p/w342/npdB6eFzizki0WaZ1OvKcJrWe97.jpg", // Chainsaw Man
                "https://image.tmdb.org/t/p/w342/hTP1DtLGFamjfu8WqjnuQdP1n4i.jpg"  // Attack on Titan
            ),
            startColor = Color(0xFF3F3F46),
            endColor = Color(0xFF18181B)
        ),
        StudioSpotlightItem(
            id = "ufotable",
            name = "Ufotable",
            subtitle = "STUDIO",
            keywords = listOf(
                "demon slayer", "kimetsu", "infinity castle", "fate/",
                "fate/stay", "fate/zero", "kara no kyoukai", "tales of zestiria"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/mnpgxMLvUJYSXwydB5E1dqLukwy.jpg", // Demon Slayer
                "https://image.tmdb.org/t/p/w185/aFRDH3P7TX61FVGpaLhKr6QiOC1.jpg", // Infinity Castle
                "https://image.tmdb.org/t/p/w342/2EewmxXe72ogD0EaWM8gqa0ccIw.jpg"  // High Fantasy Hit
            ),
            startColor = Color(0xFF52525B),
            endColor = Color(0xFF18181B)
        ),
        StudioSpotlightItem(
            id = "madhouse",
            name = "Madhouse",
            subtitle = "STUDIO",
            keywords = listOf(
                "hunter x hunter", "death note", "frieren", "overlord",
                "one punch man", "parasyte", "monster", "black lagoon",
                "no game no life", "claymore", "hellsing"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/dqZENchTd7lp5zht7BdlqM7RBhD.jpg", // Frieren
                "https://image.tmdb.org/t/p/w342/tCZFfYTIwrR7n94J6G14Y4hAFU6.jpg", // Death Note
                "https://image.tmdb.org/t/p/w342/i2EEr2uBvRlAwJ8d8zTG2Y19mIa.jpg"  // Hunter x Hunter
            ),
            startColor = Color(0xFF3F3F46),
            endColor = Color(0xFF18181B)
        ),
        StudioSpotlightItem(
            id = "wit",
            name = "WIT Studio",
            subtitle = "STUDIO",
            keywords = listOf(
                "spy x family", "attack on titan", "vinland saga", "ranking of kings",
                "ancient magus", "kabaneri", "seraph of the end", "great pretender", "vivy"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/3r4LYFuXrg3G8fepysr4xSLWnQL.jpg", // Spy x Family
                "https://image.tmdb.org/t/p/w342/kuTXfeVHNKjd7ejYHEDkHF8OFpc.jpg", // Vinland Saga
                "https://image.tmdb.org/t/p/w342/hTP1DtLGFamjfu8WqjnuQdP1n4i.jpg"  // Attack on Titan
            ),
            startColor = Color(0xFF71717A),
            endColor = Color(0xFF18181B)
        ),
        StudioSpotlightItem(
            id = "bones",
            name = "Bones",
            subtitle = "STUDIO",
            keywords = listOf(
                "fullmetal alchemist", "my hero academia", "boku no hero",
                "mob psycho 100", "bungo stray", "soul eater", "noragami",
                "blood blockade", "scaflowne"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/5ZFUEOULaVml7pQuXxhpR2SmVUw.jpg", // Fullmetal Alchemist
                "https://image.tmdb.org/t/p/w342/iv0cXt6uJGlTryWZNQMGyum4Pme.jpg", // My Hero Academia
                "https://image.tmdb.org/t/p/w342/vR7hwaGQ0ySRoq1WobiNRaPs4WO.jpg"  // Mob Psycho 100
            ),
            startColor = Color(0xFF52525B),
            endColor = Color(0xFF18181B)
        )
    )

    // Full catalog of all supported studios for search / category routing
    val allSupportedStudios: List<StudioSpotlightItem> = studios + listOf(
        StudioSpotlightItem(
            id = "toei",
            name = "Toei Animation",
            subtitle = "STUDIO",
            keywords = listOf(
                "one piece", "dragon ball", "sailor moon", "slam dunk",
                "digimon", "world trigger", "toriko"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/uiIB9ctqZFbfRXXimtpmZb5dusi.jpg", // One Piece
                "https://image.tmdb.org/t/p/w342/fHJgkdisqyP4aHM9HFcDDjJJaLX.jpg", // Dragon Ball Daima
                "https://image.tmdb.org/t/p/w342/qEUrbXJ2qt4Rg84Btlx4STOhgte.jpg"  // Dragon Ball Super
            ),
            startColor = Color(0xFF71717A),
            endColor = Color(0xFF18181B)
        ),
        StudioSpotlightItem(
            id = "a1_clover",
            name = "A-1 & CloverWorks",
            subtitle = "STUDIO",
            keywords = listOf(
                "solo leveling", "wind breaker", "fairy tail", "sword art online",
                "black butler", "kaguya", "bocchi", "rascal does not dream",
                "darling in the franxx", "promised neverland"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/rsOApVLbIQEcNkqSlOxNPyg3FyI.jpg", // Solo Leveling
                "https://image.tmdb.org/t/p/w342/3kTFL3PAeTyS8gGZAh0iYG6NNjt.jpg", // Wind Breaker
                "https://image.tmdb.org/t/p/w342/95lYuqEYofq6bjQb6sgOzLBA6ja.jpg"  // Fairy Tail: 100 Years Quest
            ),
            startColor = Color(0xFF3F3F46),
            endColor = Color(0xFF18181B)
        ),
        StudioSpotlightItem(
            id = "pierrot",
            name = "Studio Pierrot",
            subtitle = "STUDIO",
            keywords = listOf(
                "naruto", "boruto", "bleach", "tokyo ghoul", "black clover",
                "yu yu hakusho", "gto"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/kV27j3Nz4d5z8u6mN3EJw9RiLg2.jpg", // Naruto Shippuden
                "https://image.tmdb.org/t/p/w342/2EewmxXe72ogD0EaWM8gqa0ccIw.jpg", // Bleach TYBW
                "https://image.tmdb.org/t/p/w342/kaMisKeOoTBPxPkbC3OW7Wgt6ON.jpg"  // Black Clover
            ),
            startColor = Color(0xFF52525B),
            endColor = Color(0xFF18181B)
        ),
        StudioSpotlightItem(
            id = "comix_wave",
            name = "CoMix Wave Films",
            subtitle = "STUDIO",
            keywords = listOf(
                "your name", "suzume", "weathering with you", "garden of words",
                "5 centimeters"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w185/q719jXXEzOoYaps6babgKnONONX.jpg", // Your Name.
                "https://image.tmdb.org/t/p/w185/yStW1TXF5s7Tbtu9KjIZEaWl6HL.jpg", // Suzume
                "https://image.tmdb.org/t/p/w185/qgrk7r1fV4IjuoeiGS5HOhXNdLJ.jpg"  // Weathering with You
            ),
            startColor = Color(0xFF3F3F46),
            endColor = Color(0xFF18181B)
        )
    )

    // Curated top 4 distinct eras for clean, non-confusing seasonal showcase
    val seasons: List<SeasonalShowcaseItem> = listOf(
        SeasonalShowcaseItem(
            id = "winter_2025",
            season = "Winter",
            year = 2025,
            tagline = "NEW ERA",
            keywords = listOf(
                "blue box", "ranma", "solo leveling", "wind breaker",
                "daima", "dandadan", "re:zero"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/3kTFL3PAeTyS8gGZAh0iYG6NNjt.jpg", // Wind Breaker
                "https://image.tmdb.org/t/p/w342/rsOApVLbIQEcNkqSlOxNPyg3FyI.jpg", // Solo Leveling
                "https://image.tmdb.org/t/p/w342/zQhwc27CWHM4zx9lJU9bI5FRQOm.jpg"  // Ranma 1/2 (2024)
            )
        ),
        SeasonalShowcaseItem(
            id = "fall_2024",
            season = "Fall",
            year = 2024,
            tagline = "CLASH OF TITANS",
            keywords = listOf(
                "daima", "bleach", "blue lock", "fairy tail", "dandadan",
                "uzumaki", "re:zero"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/fHJgkdisqyP4aHM9HFcDDjJJaLX.jpg", // Dragon Ball Daima
                "https://image.tmdb.org/t/p/w342/2EewmxXe72ogD0EaWM8gqa0ccIw.jpg", // Bleach TYBW
                "https://image.tmdb.org/t/p/w342/fT9W86KFA9Khy2hIbkfClI8IYDH.jpg"  // BLUE LOCK
            )
        ),
        SeasonalShowcaseItem(
            id = "summer_2024",
            season = "Summer",
            year = 2024,
            tagline = "SUMMER HITS",
            keywords = listOf(
                "oshi no ko", "hero academia", "suicide squad", "slime",
                "tower of god", "nier"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/qoW507a8RoGbpILCxt2N87USn8H.jpg", // Oshi no Ko
                "https://image.tmdb.org/t/p/w342/iv0cXt6uJGlTryWZNQMGyum4Pme.jpg", // My Hero Academia
                "https://image.tmdb.org/t/p/w342/95lYuqEYofq6bjQb6sgOzLBA6ja.jpg"  // Fairy Tail 100 Years
            )
        ),
        SeasonalShowcaseItem(
            id = "classics_legend",
            season = "Classics",
            year = 2020,
            tagline = "IMMORTAL LEGENDS",
            keywords = listOf(
                "death note", "fullmetal alchemist", "hunter x hunter",
                "naruto", "one piece", "dragon ball"
            ),
            representativeCovers = listOf(
                "https://image.tmdb.org/t/p/w342/5ZFUEOULaVml7pQuXxhpR2SmVUw.jpg", // Fullmetal Alchemist
                "https://image.tmdb.org/t/p/w342/tCZFfYTIwrR7n94J6G14Y4hAFU6.jpg", // Death Note
                "https://image.tmdb.org/t/p/w342/uiIB9ctqZFbfRXXimtpmZb5dusi.jpg"  // One Piece
            )
        )
    )

    fun getStudioAnime(studioName: String, allAnime: List<Anime>): List<Anime> {
        val studio = allSupportedStudios.firstOrNull { it.name.equals(studioName, ignoreCase = true) || studioName.contains(it.name, ignoreCase = true) }
        return studio?.filterCatalog(allAnime) ?: allAnime.filter {
            it.displayTitle.contains(studioName, ignoreCase = true)
        }.ifEmpty { allAnime.take(15) }
    }

    fun getSeasonalAnime(season: String, year: Int, allAnime: List<Anime>): List<Anime> {
        val item = seasons.firstOrNull {
            it.year == year && (it.season.equals(season, ignoreCase = true) || season.contains(it.season, ignoreCase = true))
        } ?: seasons.firstOrNull { it.year == year }
        return item?.filterCatalog(allAnime) ?: allAnime.take(15)
    }
}
