package com.example.ui.viewmodel

/**
 * Semantic ViewModel reference dedicated to Home Screen operations.
 *
 * Covers:
 * - Home Screen Feeds: trendingHome, heroItems, homeCategories, homeSections, curatedCollections
 * - Home Cache & Refresh: loadHomeScreenData(), refreshHomeScreenData(), retryHome()
 *
 * Aliased to [AnimeViewModel] to preserve single-ViewModel lifecycle scoping in MainActivity
 * while eliminating conceptual mismatch between Home (Movies/Web Series) and Anime screens.
 */
typealias HomeViewModel = AnimeViewModel
