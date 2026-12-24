package com.example.ui.components

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable

/**
 * Helpers that prevent Compose LazyLayout crashes caused by duplicate IDs
 * (e.g., overlapping MovieBox / TMDB entries returned across mixed endpoints).
 *
 * Usage:
 *  - Prefer [deduplicatedByKey] when duplicates should simply be collapsed.
 *  - Use [duplicateSafeKey] when item order and count must be preserved.
 */
object DuplicateSafeLazyKeys {

    /**
     * Produces a deterministic, collision-proof Lazy key by appending the slot index
     * whenever the same logical ID appears more than once in a list.
     */
    fun safeKey(prefix: String, rawKey: Any, index: Int): String =
        "${prefix}_${rawKey}_$index"

    /**
     * Returns a copy of [items] keeping only the first occurrence of each key produced by [keySelector].
     */
    inline fun <T, K> deduplicate(items: List<T>, keySelector: (T) -> K): List<T> {
        if (items.size <= 1) return items
        val seen = HashSet<K>(items.size)
        val result = ArrayList<T>(items.size)
        for (item in items) {
            if (seen.add(keySelector(item))) {
                result.add(item)
            }
        }
        return result
    }

    /**
     * Returns a list of composite keys guaranteed to be unique even if [keySelector] collides.
     * First occurrence keeps `"$prefix_$rawKey"`; subsequent duplicates receive `"#$occ"`.
     */
    inline fun <T, K> buildUniqueKeys(
        items: List<T>,
        prefix: String,
        keySelector: (T) -> K
    ): List<String> {
        if (items.isEmpty()) return emptyList()
        val counts = HashMap<K, Int>(items.size)
        return List(items.size) { idx ->
            val raw = keySelector(items[idx])
            val occ = (counts[raw] ?: 0) + 1
            counts[raw] = occ
            if (occ == 1) "${prefix}_$raw" else "${prefix}_${raw}#$occ"
        }
    }
}

/**
 * Convenience extension for deduplicating a list before passing it to a Lazy container.
 */
inline fun <T, K> List<T>.distinctBySafeKey(keySelector: (T) -> K): List<T> =
    DuplicateSafeLazyKeys.deduplicate(this, keySelector)

/**
 * Drop-in [LazyListScope] helper guaranteeing unique keys across duplicate backend IDs.
 */
inline fun <T> LazyListScope.itemsDuplicateSafe(
    items: List<T>,
    prefix: String,
    crossinline rawKey: (T) -> Any,
    noinline contentType: (index: Int, item: T) -> Any? = { _, _ -> null },
    crossinline itemContent: @Composable (index: Int, item: T) -> Unit
) {
    val safeKeys = DuplicateSafeLazyKeys.buildUniqueKeys(items, prefix) { rawKey(it) }
    itemsIndexed(
        items = items,
        key = { index, _ -> safeKeys[index] },
        contentType = contentType
    ) { index, item ->
        itemContent(index, item)
    }
}

/**
 * Drop-in [LazyGridScope] helper guaranteeing unique keys across duplicate backend IDs.
 */
inline fun <T> LazyGridScope.itemsGridDuplicateSafe(
    items: List<T>,
    prefix: String,
    crossinline rawKey: (T) -> Any,
    noinline contentType: (index: Int, item: T) -> Any? = { _, _ -> null },
    crossinline itemContent: @Composable (index: Int, item: T) -> Unit
) {
    val safeKeys = DuplicateSafeLazyKeys.buildUniqueKeys(items, prefix) { rawKey(it) }
    itemsIndexed(
        items = items,
        key = { index, _ -> safeKeys[index] },
        contentType = contentType
    ) { index, item ->
        itemContent(index, item)
    }
}
