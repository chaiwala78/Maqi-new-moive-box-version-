package com.example.data.repository

import android.content.Context

/**
 * Dedicated Repository for Home Screen content (Movies, Web Series, Curated Collections, TMDB Proxy).
 *
 * Distinct and cleanly separated from [AnimeCatalogRepository], which strictly handles
 * the Anime catalog (Cloudflare Worker & GitHub raw dataset).
 *
 * Alias for [AnimeRepository] to provide unambiguous semantic naming across the codebase.
 */
typealias HomeRepository = AnimeRepository
