package com.example.data.model

/**
 * Model representing a Movie Genre Card shown on the Anime screen horizontal slider.
 *
 * NOTE FOR USER:
 * Aap yahan [posterUrl] me apna khud ka image/poster link laga sakte hain!
 * Replace any posterUrl with your custom poster URL.
 */
data class MovieGenreCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val genreKeyword: String,
    val posterUrl: String,
    val badge: String = "MOVIE RANK",
    val accentColorHex: String = "#E50914"
)

object MovieGenreCardDefaults {
    /**
     * "Sweet Love 💕" horizontal theme cards exactly matching user screenshot:
     * - Harem : Girlfriends!
     * - Love Stories
     * - Waifu Academy
     * - Heartfelt Romance
     */
    val sweetLoveCards = listOf(
        MovieGenreCard(
            id = "sweet_love_harem",
            title = "Harem : Girlfriends!",
            subtitle = "Harem, Waifu & Dating Sim Hits",
            genreKeyword = "harem",
            posterUrl = "https://image.tmdb.org/t/p/w1280/ullfy98STkno11rDGi44SK6llwx.jpg", // Rent-a-Girlfriend high-res banner
            badge = "HAREM RANK",
            accentColorHex = "#EC4899"
        ),
        MovieGenreCard(
            id = "sweet_love_stories",
            title = "Love Stories",
            subtitle = "Sweet Romance & Couples",
            genreKeyword = "romance",
            posterUrl = "https://image.tmdb.org/t/p/w1280/rRu2yhxhPxywgWADU19ZeDu0pzK.jpg", // My Happy Marriage couple banner
            badge = "ROMANCE RANK",
            accentColorHex = "#A855F7"
        ),
        MovieGenreCard(
            id = "sweet_love_waifu",
            title = "Waifu Academy",
            subtitle = "Campus & Cute Girls",
            genreKeyword = "school",
            posterUrl = "https://image.tmdb.org/t/p/w1280/8yFwnqu64ufUMmGnw63Wq8YmYEu.jpg", // Girls' Frontline / Academy
            badge = "CAMPUS RANK",
            accentColorHex = "#06B6D4"
        ),
        MovieGenreCard(
            id = "sweet_love_heartfelt",
            title = "Heartfelt Bonds",
            subtitle = "Emotional Love & Drama",
            genreKeyword = "love",
            posterUrl = "https://image.tmdb.org/t/p/w1280/5lAMQMWpXMsirvtLLvW7cJgEPkU.jpg", // A Silent Voice banner
            badge = "EMOTIONAL",
            accentColorHex = "#F43F5E"
        )
    )

    /**
     * Horizontal cards for Anime Movie categories that strictly contain ONLY movies (0 series)
     * as verified directly in the Ani Worker JSON dataset.
     *
     * NOTE: Aap in poster URLs ko apne manpasand poster/backdrop link se kabhi bhi replace kar sakte hain!
     */
    val defaultCards = listOf(
        MovieGenreCard(
            id = "movie_action",
            title = "Action Battles",
            subtitle = "67 Ranked Anime Movies",
            genreKeyword = "Action",
            posterUrl = "https://image.tmdb.org/t/p/w1280/63RnEJRNzRDvi0Fv4jhrT2eh0fl.jpg", // Demon Slayer Infinity Castle / Top Action
            badge = "67 MOVIES",
            accentColorHex = "#EF4444"
        ),
        MovieGenreCard(
            id = "movie_fantasy",
            title = "Fantasy & Magic",
            subtitle = "125 Ranked Anime Movies",
            genreKeyword = "Fantasy",
            posterUrl = "https://image.tmdb.org/t/p/w1280/5NrTEJfBJkKXVtn0aruyuH1rQ4.jpg", // Digimon Adventure tri. / Fantasy World
            badge = "125 MOVIES",
            accentColorHex = "#8B5CF6"
        ),
        MovieGenreCard(
            id = "movie_adventure",
            title = "Epic Adventure",
            subtitle = "121 Ranked Anime Movies",
            genreKeyword = "Adventure",
            posterUrl = "https://image.tmdb.org/t/p/w1280/tUbwMOYP4cuGL1sQ0edz5943rBY.jpg", // My Hero Academia: You're Next
            badge = "121 MOVIES",
            accentColorHex = "#F59E0B"
        ),
        MovieGenreCard(
            id = "movie_scifi",
            title = "Sci-Fi & Future",
            subtitle = "74 Ranked Anime Movies",
            genreKeyword = "Science Fiction",
            posterUrl = "https://image.tmdb.org/t/p/w1280/1EAxNqdkVnp48a7NUuNBHGflowM.jpg", // Evangelion: 3.0+1.0
            badge = "74 MOVIES",
            accentColorHex = "#06B6D4"
        ),
        MovieGenreCard(
            id = "movie_romance",
            title = "Romance & Heart",
            subtitle = "11 Emotional Anime Movies",
            genreKeyword = "Romance",
            posterUrl = "https://image.tmdb.org/t/p/w1280/5lAMQMWpXMsirvtLLvW7cJgEPkU.jpg", // A Silent Voice
            badge = "11 MOVIES",
            accentColorHex = "#EC4899"
        ),
        MovieGenreCard(
            id = "movie_tv_special",
            title = "TV Specials & Movies",
            subtitle = "18 Feature Film Specials",
            genreKeyword = "TV Movie",
            posterUrl = "https://image.tmdb.org/t/p/w1280/1JGIM4tQFO4FjjSq9SULGxqJSBN.jpg", // Winx Feature Film
            badge = "18 SPECIALS",
            accentColorHex = "#A855F7"
        ),
        MovieGenreCard(
            id = "movie_music",
            title = "Music & Melodies",
            subtitle = "6 Musical Anime Movies",
            genreKeyword = "Music",
            posterUrl = "https://image.tmdb.org/t/p/w1280/llm8JA9OnDI29exEvBlriO5Lsjj.jpg", // Scooby-Doo! and the Goblin King
            badge = "6 MOVIES",
            accentColorHex = "#10B981"
        ),
        MovieGenreCard(
            id = "movie_horror",
            title = "Horror & Spooky",
            subtitle = "3 Spooky Anime Movies",
            genreKeyword = "Horror",
            posterUrl = "https://image.tmdb.org/t/p/w1280/jiWfL7ilvshB5i9wUhVRZZNJb5l.jpg", // Scooby-Doo on Zombie Island
            badge = "3 MOVIES",
            accentColorHex = "#6366F1"
        ),
        MovieGenreCard(
            id = "movie_history",
            title = "History & Legends",
            subtitle = "3 Historical Anime Films",
            genreKeyword = "History",
            posterUrl = "https://image.tmdb.org/t/p/w1280/bHtZJiGIHozTz9EgBswDFMJ70ly.jpg", // Buddha Legends
            badge = "3 MOVIES",
            accentColorHex = "#D97706"
        )
    )
}
