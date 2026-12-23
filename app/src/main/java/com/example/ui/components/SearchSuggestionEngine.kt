package com.example.ui.components

import java.util.Locale
import kotlin.math.min

/**
 * Intelligent Spell Suggestion and Fuzzy Matching Engine for Aniflux / Anime Streaming App.
 * Handles common misspellings, character name aliases, Romanized/English anime titles,
 * Bollywood/Hollywood movies, TV series, and fuzzy Levenshtein distance matching.
 */
object SearchSuggestionEngine {

    // Curated rich vocabulary of popular anime, movies, series, characters, and common misspellings
    private val POPULAR_TITLES = listOf(
        // High Profile Anime Titles
        "Naruto",
        "Naruto Shippuden",
        "Boruto: Naruto Next Generations",
        "Attack on Titan",
        "Shingeki no Kyojin",
        "Jujutsu Kaisen",
        "Demon Slayer: Kimetsu no Yaiba",
        "One Piece",
        "Bleach",
        "Bleach: Thousand-Year Blood War",
        "Death Note",
        "Solo Leveling",
        "Dragon Ball Z",
        "Dragon Ball Super",
        "Dragon Ball Daima",
        "My Hero Academia",
        "Boku no Hero Academia",
        "Chainsaw Man",
        "Hunter x Hunter",
        "Tokyo Ghoul",
        "Fullmetal Alchemist: Brotherhood",
        "SPY x FAMILY",
        "Vinland Saga",
        "Cyberpunk: Edgerunners",
        "Black Clover",
        "Sword Art Online",
        "Mob Psycho 100",
        "Steins;Gate",
        "Cowboy Bebop",
        "Code Geass",
        "Blue Lock",
        "Haikyuu!!",
        "Oshi no Ko",
        "Kaiju No. 8",
        "Frieren: Beyond Journey's End",
        "Dandadan",
        "Wind Breaker",
        "Hell's Paradise",
        "Tokyo Revengers",
        "Dr. STONE",
        "One Punch Man",
        "Mashle: Magic and Muscles",
        "Classroom of the Elite",
        "Re:Zero - Starting Life in Another World",
        "Mushoku Tensei: Jobless Reincarnation",
        "That Time I Got Reincarnated as a Slime",
        "The Eminence in Shadow",
        "Shangri-La Frontier",
        "Delicious in Dungeon",
        "Overlord",
        "Fire Force",
        "Dororo",
        "Noragami",
        "Assassination Classroom",
        "Akame ga Kill!",
        "Seven Deadly Sins",
        "Neon Genesis Evangelion",
        "Death Parade",
        "Your Name",
        "Weathering With You",
        "Suzume",
        "A Silent Voice",
        "Spirited Away",
        "Princess Mononoke",
        "Howl's Moving Castle",

        // Indian / Bollywood / Web Series & Blockbusters
        "Panchayat",
        "Mirzapur",
        "The Family Man",
        "Sacred Games",
        "Farzi",
        "Paatal Lok",
        "Gullak",
        "Kota Factory",
        "Asur",
        "Special OPS",
        "Scam 1992",
        "Aspirants",
        "Pushpa 2: The Rule",
        "Pushpa: The Rise",
        "Stree 2",
        "Stree",
        "Awarapan 2",
        "Awarapan",
        "Kalki 2898 AD",
        "Kantara",
        "Salaar: Part 1 - Ceasefire",
        "K.G.F: Chapter 2",
        "K.G.F: Chapter 1",
        "RRR",
        "Baahubali 2: The Conclusion",
        "Jawan",
        "Pathaan",
        "Animal",
        "Dangal",
        "Brahmāstra: Part One – Shiva",
        "12th Fail",
        "Shaitaan",
        "Munjya",
        "Maharaja",
        "Chandu Champion",
        "Fighter",

        // Hollywood Movies & Global Hits
        "The Boys",
        "Squid Game",
        "Stranger Things",
        "Wednesday",
        "Money Heist",
        "Breaking Bad",
        "Better Call Saul",
        "Game of Thrones",
        "House of the Dragon",
        "Peaky Blinders",
        "Lucifer",
        "Dark",
        "Vikings",
        "The Last of Us",
        "Fallout",
        "Arcane",
        "Dune: Part Two",
        "Dune",
        "Oppenheimer",
        "Interstellar",
        "Inception",
        "The Dark Knight",
        "The Batman",
        "Avengers: Endgame",
        "Avengers: Infinity War",
        "Spider-Man: Across the Spider-Verse",
        "Spider-Man: No Way Home",
        "Deadpool & Wolverine",
        "John Wick: Chapter 4",
        "Avatar: The Way of Water"
    )

    // Direct alias mappings for common typos, short forms, character names, and variations
    private val ALIAS_MAP = mapOf(
        // Naruto variations & characters
        "narutoo" to "Naruto",
        "naroto" to "Naruto",
        "narutto" to "Naruto",
        "naruto shippudan" to "Naruto Shippuden",
        "naruto shipuden" to "Naruto Shippuden",
        "narutoshippuden" to "Naruto Shippuden",
        "sasuke" to "Naruto",
        "kakashi" to "Naruto",
        "itachi" to "Naruto Shippuden",
        "boruto" to "Boruto: Naruto Next Generations",

        // Jujutsu Kaisen variations & characters
        "jujustu" to "Jujutsu Kaisen",
        "jujitsu" to "Jujutsu Kaisen",
        "jujutsu" to "Jujutsu Kaisen",
        "jujutsu kaisan" to "Jujutsu Kaisen",
        "jjk" to "Jujutsu Kaisen",
        "gojo" to "Jujutsu Kaisen",
        "sukuna" to "Jujutsu Kaisen",
        "megumi" to "Jujutsu Kaisen",
        "itadori" to "Jujutsu Kaisen",
        "satoru gojo" to "Jujutsu Kaisen",

        // Demon Slayer variations
        "demn slayer" to "Demon Slayer: Kimetsu no Yaiba",
        "demon slayr" to "Demon Slayer: Kimetsu no Yaiba",
        "demonslayer" to "Demon Slayer: Kimetsu no Yaiba",
        "kimetsu" to "Demon Slayer: Kimetsu no Yaiba",
        "kimetsu no yaiba" to "Demon Slayer: Kimetsu no Yaiba",
        "nezuko" to "Demon Slayer: Kimetsu no Yaiba",
        "tanjiro" to "Demon Slayer: Kimetsu no Yaiba",
        "rengoku" to "Demon Slayer: Kimetsu no Yaiba",
        "muzan" to "Demon Slayer: Kimetsu no Yaiba",

        // One Piece variations
        "onepiece" to "One Piece",
        "one peice" to "One Piece",
        "one pece" to "One Piece",
        "luffy" to "One Piece",
        "lufy" to "One Piece",
        "zoro" to "One Piece",
        "sanji" to "One Piece",

        // Attack on Titan variations
        "attck on titan" to "Attack on Titan",
        "attack ontitan" to "Attack on Titan",
        "attack on titen" to "Attack on Titan",
        "aot" to "Attack on Titan",
        "shingeki" to "Attack on Titan",
        "shingeki no kyojin" to "Attack on Titan",
        "eren" to "Attack on Titan",
        "levi" to "Attack on Titan",
        "mikasa" to "Attack on Titan",

        // Bleach
        "blech" to "Bleach",
        "bleech" to "Bleach",
        "ichigo" to "Bleach",
        "aizen" to "Bleach",
        "tybw" to "Bleach: Thousand-Year Blood War",

        // Death Note
        "deat note" to "Death Note",
        "deathnote" to "Death Note",
        "light yagami" to "Death Note",
        "ryuk" to "Death Note",

        // Solo Leveling
        "sololeveling" to "Solo Leveling",
        "solo leveler" to "Solo Leveling",
        "sung jin woo" to "Solo Leveling",
        "jinwoo" to "Solo Leveling",
        "shadow monarch" to "Solo Leveling",

        // Dragon Ball
        "dragonball" to "Dragon Ball Z",
        "dragn ball" to "Dragon Ball Z",
        "dragon ball" to "Dragon Ball Z",
        "dbz" to "Dragon Ball Z",
        "dbs" to "Dragon Ball Super",
        "goku" to "Dragon Ball Z",
        "vegeta" to "Dragon Ball Z",

        // My Hero Academia
        "myhero" to "My Hero Academia",
        "my hero" to "My Hero Academia",
        "boku no hero" to "My Hero Academia",
        "mha" to "My Hero Academia",
        "bnha" to "My Hero Academia",
        "deku" to "My Hero Academia",
        "bakugo" to "My Hero Academia",
        "all might" to "My Hero Academia",

        // Chainsaw Man
        "chain saw" to "Chainsaw Man",
        "chainsaw" to "Chainsaw Man",
        "csm" to "Chainsaw Man",
        "denji" to "Chainsaw Man",
        "makima" to "Chainsaw Man",
        "power" to "Chainsaw Man",

        // Hunter x Hunter
        "hunterxhunter" to "Hunter x Hunter",
        "hxh" to "Hunter x Hunter",
        "gon" to "Hunter x Hunter",
        "killua" to "Hunter x Hunter",

        // Tokyo Ghoul
        "tokyo goul" to "Tokyo Ghoul",
        "tokyoghoul" to "Tokyo Ghoul",
        "kaneki" to "Tokyo Ghoul",

        // Frieren
        "friren" to "Frieren: Beyond Journey's End",
        "frieren" to "Frieren: Beyond Journey's End",
        "freiren" to "Frieren: Beyond Journey's End",
        "fern" to "Frieren: Beyond Journey's End",

        // Dandadan
        "dandadn" to "Dandadan",
        "dandan" to "Dandadan",
        "momo ayase" to "Dandadan",
        "okarun" to "Dandadan",

        // Kaiju No. 8
        "kaiju 8" to "Kaiju No. 8",
        "kaijuno8" to "Kaiju No. 8",
        "kaiju no 8" to "Kaiju No. 8",
        "kafka hibino" to "Kaiju No. 8",

        // One Punch Man
        "opm" to "One Punch Man",
        "saitama" to "One Punch Man",
        "genos" to "One Punch Man",

        // Spy x Family
        "spy family" to "SPY x FAMILY",
        "spyxfamily" to "SPY x FAMILY",
        "anya" to "SPY x FAMILY",
        "loid" to "SPY x FAMILY",
        "yor" to "SPY x FAMILY",

        // Blue Lock
        "bluelock" to "Blue Lock",
        "isagi" to "Blue Lock",
        "nagi" to "Blue Lock",

        // Web Series & Indian Shows
        "panchayt" to "Panchayat",
        "panchayat 3" to "Panchayat",
        "panchyat" to "Panchayat",
        "sachiv ji" to "Panchayat",
        "jeetu bhaiya" to "Panchayat",
        "mirzapr" to "Mirzapur",
        "mirzapur 3" to "Mirzapur",
        "kaleen bhaiya" to "Mirzapur",
        "guddu pandit" to "Mirzapur",
        "munna bhaiya" to "Mirzapur",
        "pushpa" to "Pushpa 2: The Rule",
        "pushpa2" to "Pushpa 2: The Rule",
        "pushpa 2" to "Pushpa 2: The Rule",
        "allu arjun" to "Pushpa 2: The Rule",
        "stree" to "Stree 2",
        "stree2" to "Stree 2",
        "awarapan" to "Awarapan 2",
        "awarapan2" to "Awarapan 2",
        "kalki" to "Kalki 2898 AD",
        "kalki 2898" to "Kalki 2898 AD",
        "kgf" to "K.G.F: Chapter 2",
        "kgf 2" to "K.G.F: Chapter 2",
        "rocky bhai" to "K.G.F: Chapter 2",
        "the boyz" to "The Boys",
        "theboys" to "The Boys",
        "homelander" to "The Boys",
        "billy butcher" to "The Boys",
        "squidgame" to "Squid Game",
        "squid games" to "Squid Game",
        "stranger thing" to "Stranger Things",
        "strangerthings" to "Stranger Things",
        "eleven" to "Stranger Things",
        "moneyheist" to "Money Heist",
        "money heist" to "Money Heist",
        "professor" to "Money Heist",
        "breakingbad" to "Breaking Bad",
        "breaking bad" to "Breaking Bad",
        "walter white" to "Breaking Bad",
        "heisenberg" to "Breaking Bad",
        "got" to "Game of Thrones",
        "game of throne" to "Game of Thrones",
        "house of dragon" to "House of the Dragon",
        "wednesday" to "Wednesday",
        "wednesday addams" to "Wednesday",
        "peaky blinders" to "Peaky Blinders",
        "thomas shelby" to "Peaky Blinders"
    )

    data class SpellSuggestion(
        val originalQuery: String,
        val suggestedTitle: String,
        val isDifferent: Boolean,
        val confidence: Float,
        val reason: String = "Suggested Correction"
    )

    /**
     * Finds the best spell correction suggestion for a given user query.
     */
    fun findBestSuggestion(
        query: String,
        additionalTitles: List<String> = emptyList()
    ): SpellSuggestion? {
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        if (cleanQuery.length < 2) return null

        // 1. Direct Alias Lookup (Instant match for known character names, abbreviations, common misspellings)
        val directAlias = ALIAS_MAP[cleanQuery]
        if (directAlias != null) {
            val isDiff = !cleanQuery.equals(directAlias.trim().lowercase(Locale.ROOT))
            return SpellSuggestion(
                originalQuery = query,
                suggestedTitle = directAlias,
                isDifferent = isDiff,
                confidence = 0.98f,
                reason = "Popular Match"
            )
        }

        // 2. Check if query is contained as a word within an alias
        for ((alias, title) in ALIAS_MAP) {
            if (cleanQuery.length >= 3 && (cleanQuery.contains(alias) || alias.contains(cleanQuery))) {
                if (!cleanQuery.equals(title.lowercase(Locale.ROOT))) {
                    return SpellSuggestion(
                        originalQuery = query,
                        suggestedTitle = title,
                        isDifferent = true,
                        confidence = 0.90f,
                        reason = "Related Title"
                    )
                }
            }
        }

        // Combine base popular titles with dynamic titles from current state
        val pool = (POPULAR_TITLES + additionalTitles).distinct()

        // 3. Exact Substring / Word Match
        for (candidate in pool) {
            val candClean = candidate.lowercase(Locale.ROOT)
            if (candClean.equals(cleanQuery, ignoreCase = true)) {
                return null // Already exact match
            }
            if (candClean.startsWith(cleanQuery) && cleanQuery.length >= 3) {
                return SpellSuggestion(
                    originalQuery = query,
                    suggestedTitle = candidate,
                    isDifferent = true,
                    confidence = 0.85f,
                    reason = "Title Completion"
                )
            }
        }

        // 4. Fuzzy Levenshtein Distance Matching
        var bestMatch: String? = null
        var minDistance = Int.MAX_VALUE
        var bestCandidateLength = 1

        for (candidate in pool) {
            val candClean = candidate.lowercase(Locale.ROOT)
            
            // Check full candidate distance
            val dist = computeLevenshteinDistance(cleanQuery, candClean)
            
            // Also check distance against individual words or simplified prefix
            val simplifiedCand = candClean.replace(Regex("[^a-z0-9 ]"), "")
            val simplifiedQuery = cleanQuery.replace(Regex("[^a-z0-9 ]"), "")
            val simplifiedDist = computeLevenshteinDistance(simplifiedQuery, simplifiedCand)

            val effectiveDist = min(dist, simplifiedDist)

            // Dynamic threshold based on query length
            val maxAllowedDist = when {
                cleanQuery.length <= 4 -> 1
                cleanQuery.length <= 7 -> 2
                cleanQuery.length <= 11 -> 3
                else -> 4
            }

            if (effectiveDist <= maxAllowedDist && effectiveDist < minDistance) {
                minDistance = effectiveDist
                bestMatch = candidate
                bestCandidateLength = candidate.length
            }
        }

        if (bestMatch != null && minDistance > 0) {
            val confidence = 1f - (minDistance.toFloat() / (cleanQuery.length.coerceAtLeast(1) + 2))
            return SpellSuggestion(
                originalQuery = query,
                suggestedTitle = bestMatch,
                isDifferent = true,
                confidence = confidence.coerceIn(0.5f, 0.95f),
                reason = "Did you mean"
            )
        }

        return null
    }

    /**
     * Returns top 4 alternative suggested search queries to explore when user gets 0 results or is exploring.
     */
    fun getAlternativeSuggestions(
        query: String,
        additionalTitles: List<String> = emptyList(),
        maxCount: Int = 4
    ): List<String> {
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        val pool = (POPULAR_TITLES + additionalTitles).distinct()

        val results = mutableListOf<String>()

        // 1. If best suggestion exists, put it first
        val best = findBestSuggestion(query, additionalTitles)
        if (best != null && best.isDifferent) {
            results.add(best.suggestedTitle)
        }

        // 2. Add candidates with partial word overlaps
        val words = cleanQuery.split(" ").filter { it.length >= 2 }
        if (words.isNotEmpty()) {
            for (candidate in pool) {
                val candLower = candidate.lowercase(Locale.ROOT)
                if (words.any { candLower.contains(it) } && !results.contains(candidate)) {
                    results.add(candidate)
                    if (results.size >= maxCount) break
                }
            }
        }

        // 3. Fill remaining with top popular defaults if needed
        val defaults = listOf(
            "Solo Leveling",
            "Jujutsu Kaisen",
            "Demon Slayer",
            "One Piece",
            "Attack on Titan",
            "Panchayat",
            "Pushpa 2",
            "Stranger Things"
        )
        for (item in defaults) {
            if (results.size >= maxCount) break
            if (!results.contains(item) && !item.equals(cleanQuery, ignoreCase = true)) {
                results.add(item)
            }
        }

        return results.take(maxCount)
    }

    /**
     * Standard Levenshtein distance algorithm for calculating edit distance between two strings.
     */
    private fun computeLevenshteinDistance(s1: String, s2: String): Int {
        val dp = Array(s1.length + 1) { IntArray(s2.length + 1) }

        for (i in 0..s1.length) {
            dp[i][0] = i
        }
        for (j in 0..s2.length) {
            dp[0][j] = j
        }

        for (i in 1..s1.length) {
            for (j in 1..s2.length) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                dp[i][j] = min(
                    dp[i - 1][j] + 1, // deletion
                    min(
                        dp[i][j - 1] + 1, // insertion
                        dp[i - 1][j - 1] + cost // substitution
                    )
                )
            }
        }
        return dp[s1.length][s2.length]
    }
}
