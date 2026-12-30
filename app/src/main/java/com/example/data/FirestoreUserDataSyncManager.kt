package com.example.data

import android.content.Context
import android.util.Log
import com.example.data.local.AnimeDatabase
import com.example.data.local.AnimeEntity
import com.example.data.local.ContinueWatchingEntity
import com.example.ui.theme.AppThemeConfig
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Firestore Ultra-Low-Quota Two-Way Cloud Synchronization Engine (v2 single-doc).
 *
 * Designed for 30,000+ DAU on Firebase Spark FREE tier (50k reads/day, 20k writes/day):
 * - All watchlist + continue_watching state lives in ONE document: `users/{uid}/sync/state`
 *   (1 read/day on startup instead of ~21 reads/user, 1 coalesced write instead of 5-10/day).
 * - Legacy `users/{uid}/watchlist` & `users/{uid}/continue_watching` subcollections are
 *   automatically migrated ONE TIME per UID when `sync/state` does not yet exist (0 data loss).
 * - Local Room DB saves stay 100% instantaneous; cloud flushes are debounced/batched.
 */
object FirestoreUserDataSyncManager {
    private const val TAG = "FirestoreSyncManager"

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var firestore: FirebaseFirestore? = null
    @Volatile
    private var appContext: Context? = null

    // Legacy listener fields retained as null (live listeners disabled for free-tier scaling).
    private var watchlistListener: ListenerRegistration? = null
    private var continueWatchingListener: ListenerRegistration? = null

    // Coalesced dirty flags & flush scheduling
    private val watchlistDirty = AtomicBoolean(false)
    private val continueWatchingDirty = AtomicBoolean(false)
    @Volatile
    private var debouncedFlushJob: Job? = null
    @Volatile
    private var activeFlushUid: String? = null

    // Ultra-conservative free-tier intervals (30k DAU @ ~35% signed-in = ~10.5k active accounts)
    private const val SESSION_SYNC_THROTTLE_MS = 24L * 60L * 60L * 1000L       // 1 read/user/day
    private const val PROFILE_META_THROTTLE_MS = 7L * 24L * 60L * 60L * 1000L  // 1 read+write/user/week
    private const val CW_CLOUD_FLUSH_INTERVAL_MS = 6L * 60L * 60L * 1000L      // max ~1-2 writes/user/day
    private const val WATCHLIST_DEBOUNCE_MS = 45L * 1000L                      // merge rapid taps into 1 write

    // Document size safety caps (keeps doc well under Firestore's 1 MB hard limit)
    private const val MAX_WATCHLIST_ITEMS = 400
    private const val MAX_CONTINUE_WATCHING_ITEMS = 60

    private const val SYNC_PREFS_NAME = "maqi_sync_prefs"
    private const val KEY_LAST_SESSION_SYNC_MS = "last_session_sync_ms"
    private const val KEY_LAST_SESSION_SYNC_UID = "last_session_sync_uid"
    private const val KEY_LAST_PROFILE_META_MS = "last_profile_meta_ms"
    private const val KEY_LAST_PROFILE_META_UID = "last_profile_meta_uid"
    private const val KEY_LAST_CW_FLUSH_MS = "last_cw_flush_ms"
    private const val KEY_MIGRATED_V2_UID = "sync_v2_migrated_uid"
    private const val KEY_DIRTY_WATCHLIST = "sync_v2_dirty_watchlist"
    private const val KEY_DIRTY_CW = "sync_v2_dirty_cw"

    fun init(context: Context) {
        appContext = context.applicationContext
        try {
            firestore = FirebaseFirestore.getInstance()
            val prefs = appContext!!.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
            watchlistDirty.set(prefs.getBoolean(KEY_DIRTY_WATCHLIST, false))
            continueWatchingDirty.set(prefs.getBoolean(KEY_DIRTY_CW, false))
            Log.d(TAG, "FirestoreUserDataSyncManager v2 initialized")
        } catch (e: Exception) {
            Log.w(TAG, "Firestore initialization fallback: ${e.message}")
        }
    }

    /**
     * Called when a user logs in, signs up, or opens the app with an active auth session.
     * Auto startup syncs run at most once per 24h per UID (1 Firestore read in steady state).
     * Explicit login passes force = true.
     */
    fun startUserSessionSync(context: Context, uid: String, email: String?, force: Boolean = false) {
        val ctx = context.applicationContext
        appContext = ctx
        val db = firestore ?: return
        activeFlushUid = uid

        syncScope.launch {
            try {
                val syncPrefs = ctx.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val lastSyncMs = syncPrefs.getLong(KEY_LAST_SESSION_SYNC_MS, 0L)
                val lastSyncUid = syncPrefs.getString(KEY_LAST_SESSION_SYNC_UID, null)
                if (!force && lastSyncUid == uid && (now - lastSyncMs) in 0 until SESSION_SYNC_THROTTLE_MS) {
                    Log.d(TAG, "Skipping session cloud sync (cached within 24h window)")
                    return@launch
                }

                Log.d(TAG, "Starting single-doc v2 cloud sync for UID: $uid (force=$force)")
                com.example.data.notification.NotificationHelper.initializeFcm(ctx)

                // 1. User profile metadata (only on explicit login OR once per 7 days)
                val lastMetaMs = syncPrefs.getLong(KEY_LAST_PROFILE_META_MS, 0L)
                val lastMetaUid = syncPrefs.getString(KEY_LAST_PROFILE_META_UID, null)
                val shouldSyncMeta = force ||
                    lastMetaUid != uid ||
                    (now - lastMetaMs) !in 0 until PROFILE_META_THROTTLE_MS

                if (shouldSyncMeta) {
                    syncUserMetaOnce(ctx, db, uid, email, now, syncPrefs)
                }

                // 2. Single-document v2 sync (`users/{uid}/sync/state`) — 1 read total!
                syncStateSingleDocTwoWay(ctx, db, uid, now, syncPrefs)

                syncPrefs.edit()
                    .putLong(KEY_LAST_SESSION_SYNC_MS, now)
                    .putString(KEY_LAST_SESSION_SYNC_UID, uid)
                    .apply()

            } catch (e: Exception) {
                Log.e(TAG, "Error in startUserSessionSync: ${e.message}", e)
            }
        }
    }

    private suspend fun syncUserMetaOnce(
        context: Context,
        db: FirebaseFirestore,
        uid: String,
        email: String?,
        now: Long,
        syncPrefs: android.content.SharedPreferences
    ) {
        try {
            val userDocRef = db.collection("users").document(uid)
            val currentTheme = AppThemeConfig.characterThemeState.value
            val currentName = ProfileSyncManager.displayName.value
            val currentBio = ProfileSyncManager.bioStatus.value
            val currentColor = ProfileSyncManager.avatarColor.value

            val userMeta = hashMapOf<String, Any>(
                "displayName" to currentName,
                "bioStatus" to currentBio,
                "avatarThemeColor" to currentColor,
                "activeTheme" to currentTheme,
                "lastLoginAt" to now,
                "updatedAt" to now
            )
            if (!email.isNullOrBlank()) {
                userMeta["email"] = email
            }

            val userSnapshot = userDocRef.get().await()
            if (!userSnapshot.exists()) {
                userMeta["createdAt"] = now
                userDocRef.set(userMeta, SetOptions.merge()).await()
            } else {
                ProfileSyncManager.applyRemoteProfile(
                    context = context,
                    name = userSnapshot.getString("displayName"),
                    bio = userSnapshot.getString("bioStatus"),
                    color = userSnapshot.getString("avatarThemeColor")
                )
                val remoteTheme = userSnapshot.getString("activeTheme")
                if (!remoteTheme.isNullOrBlank() && remoteTheme != currentTheme) {
                    syncScope.launch(Dispatchers.Main) {
                        AppThemeConfig.updateTheme(context, remoteTheme)
                    }
                }
                val lastLogin = userSnapshot.getLong("lastLoginAt") ?: 0L
                val metaChanged = (userSnapshot.getString("displayName") != currentName) ||
                    (userSnapshot.getString("bioStatus") != currentBio) ||
                    (userSnapshot.getString("avatarThemeColor") != currentColor)
                if (metaChanged || (now - lastLogin >= PROFILE_META_THROTTLE_MS)) {
                    userDocRef.set(userMeta, SetOptions.merge()).await()
                }
            }
            syncPrefs.edit()
                .putLong(KEY_LAST_PROFILE_META_MS, now)
                .putString(KEY_LAST_PROFILE_META_UID, uid)
                .apply()
        } catch (e: Exception) {
            Log.w(TAG, "Profile meta sync skipped: ${e.message}")
        }
    }

    private fun normalizeWatchlistType(id: Int, rawType: String?): String {
        val t = rawType?.trim()?.lowercase() ?: ""
        return when {
            t == "anime" || t in listOf("releasing", "finished", "not_yet_released", "cancelled", "hiatus") -> "anime"
            t == "movie" -> "movie"
            t == "tv" || t == "series" -> "tv"
            com.example.data.moviebox.MovieBoxCatalogBridge.isMovieBoxId(id) -> {
                val resolved = com.example.data.moviebox.MovieBoxCatalogBridge.resolve(id)
                when {
                    resolved != null && resolved.isSeries -> "tv"
                    resolved != null && !resolved.isSeries -> "movie"
                    else -> "tv"
                }
            }
            id >= 10_000_000 -> "movie"
            else -> "tv"
        }
    }

    private fun stateDocRef(db: FirebaseFirestore, uid: String) =
        db.collection("users").document(uid).collection("sync").document("state")

    @Suppress("UNCHECKED_CAST")
    private suspend fun syncStateSingleDocTwoWay(
        context: Context,
        db: FirebaseFirestore,
        uid: String,
        now: Long,
        syncPrefs: android.content.SharedPreferences
    ) {
        val animeDao = AnimeDatabase.getDatabase(context).animeDao()
        val docRef = stateDocRef(db, uid)
        val stateSnap = docRef.get().await()

        val localWatchlist = animeDao.getAllWatchlistOnce()
        val localCw = animeDao.getAllContinueWatchingOnce()
        val localWlMap = localWatchlist.associateBy { it.id }.toMutableMap()
        val localCwMap = localCw.associateBy { it.animeId }.toMutableMap()

        var needsCloudWrite = watchlistDirty.get() || continueWatchingDirty.get()

        if (stateSnap.exists()) {
            // Merge remote watchlist map -> local Room DB
            val remoteWlRaw = stateSnap.get("watchlist") as? Map<*, *>
            val remoteWlIds = mutableSetOf<Int>()
            remoteWlRaw?.forEach { (k, v) ->
                val map = v as? Map<*, *> ?: return@forEach
                val id = (map["id"] as? Number)?.toInt() ?: k.toString().toIntOrNull() ?: return@forEach
                remoteWlIds.add(id)
                val rawType = map["type"] as? String
                val canonicalType = normalizeWatchlistType(id, rawType)
                val remoteStatus = (map["status"] as? String) ?: "PLAN_TO_WATCH"
                val remoteProgress = (map["episodeProgress"] as? Number)?.toInt() ?: 0
                val totalEpisodes = (map["totalEpisodes"] as? Number)?.toInt()
                val score = (map["score"] as? Number)?.toDouble() ?: 0.0
                val remoteAddedAt = (map["addedAt"] as? Number)?.toLong() ?: now

                val existing = localWlMap[id]
                val finalType = if (existing?.type?.equals("anime", ignoreCase = true) == true) "anime" else canonicalType
                val finalProgress = maxOf(existing?.episodeProgress ?: 0, remoteProgress)
                val finalStatus = if (existing != null && existing.addedAt > remoteAddedAt) existing.status else remoteStatus

                val merged = AnimeEntity(
                    id = id,
                    title = (map["title"] as? String).orEmpty().ifBlank { existing?.title.orEmpty() },
                    coverImage = (map["coverImage"] as? String).orEmpty().ifBlank { existing?.coverImage.orEmpty() },
                    bannerImage = (map["bannerImage"] as? String) ?: existing?.bannerImage,
                    type = finalType,
                    status = finalStatus,
                    episodeProgress = finalProgress,
                    totalEpisodes = totalEpisodes ?: existing?.totalEpisodes,
                    score = if (score > 0.0) score else (existing?.score ?: 0.0),
                    addedAt = maxOf(existing?.addedAt ?: 0L, remoteAddedAt)
                )
                animeDao.addToWatchlist(merged)
                localWlMap[id] = merged
                if (existing != null && (existing.episodeProgress > remoteProgress || existing.addedAt > remoteAddedAt)) {
                    needsCloudWrite = true
                }
            }
            if (localWlMap.keys.any { it !in remoteWlIds }) {
                needsCloudWrite = true
            }

            // Merge remote continueWatching map -> local Room DB
            val remoteCwRaw = stateSnap.get("continueWatching") as? Map<*, *>
            val remoteCwIds = mutableSetOf<Int>()
            remoteCwRaw?.forEach { (k, v) ->
                val map = v as? Map<*, *> ?: return@forEach
                val animeId = (map["animeId"] as? Number)?.toInt() ?: k.toString().toIntOrNull() ?: return@forEach
                remoteCwIds.add(animeId)
                val remoteLastWatchedAt = (map["lastWatchedAt"] as? Number)?.toLong() ?: 0L
                val existing = localCwMap[animeId]
                if (existing != null && existing.lastWatchedAt > remoteLastWatchedAt) {
                    needsCloudWrite = true
                    return@forEach
                }
                val merged = ContinueWatchingEntity(
                    animeId = animeId,
                    title = (map["title"] as? String).orEmpty(),
                    coverImage = (map["coverImage"] as? String).orEmpty(),
                    bannerImage = map["bannerImage"] as? String,
                    episodeNumber = (map["episodeNumber"] as? Number)?.toInt() ?: 1,
                    episodeTitle = (map["episodeTitle"] as? String).orEmpty(),
                    progressSeconds = (map["progressSeconds"] as? Number)?.toInt() ?: 0,
                    totalSeconds = (map["totalSeconds"] as? Number)?.toInt() ?: 0,
                    isAnime = (map["isAnime"] as? Boolean) ?: false,
                    lastWatchedAt = if (remoteLastWatchedAt > 0L) remoteLastWatchedAt else now,
                    playerType = (map["playerType"] as? String).orEmpty()
                )
                animeDao.saveContinueWatching(merged)
                localCwMap[animeId] = merged
            }
            if (localCwMap.keys.any { it !in remoteCwIds }) {
                needsCloudWrite = true
            }
        } else {
            // ONE-TIME migration from legacy subcollections (`watchlist` + `continue_watching`)
            val migratedUid = syncPrefs.getString(KEY_MIGRATED_V2_UID, null)
            if (migratedUid != uid) {
                Log.d(TAG, "Running one-time legacy subcollection -> sync/state migration for UID: $uid")
                migrateLegacyCollectionsIntoLocal(db, uid, animeDao, localWlMap, localCwMap, now)
            }
            needsCloudWrite = localWlMap.isNotEmpty() || localCwMap.isNotEmpty()
        }

        syncPrefs.edit().putString(KEY_MIGRATED_V2_UID, uid).apply()

        if (needsCloudWrite) {
            writeFullSnapshot(db, uid, localWlMap.values.toList(), localCwMap.values.toList(), now, syncPrefs)
        }
    }

    private suspend fun migrateLegacyCollectionsIntoLocal(
        db: FirebaseFirestore,
        uid: String,
        animeDao: com.example.data.local.AnimeDao,
        localWlMap: MutableMap<Int, AnimeEntity>,
        localCwMap: MutableMap<Int, ContinueWatchingEntity>,
        now: Long
    ) {
        try {
            val wlDocs = db.collection("users").document(uid).collection("watchlist").get().await()
            for (doc in wlDocs.documents) {
                val id = doc.getLong("id")?.toInt() ?: doc.id.toIntOrNull() ?: continue
                val canonicalType = normalizeWatchlistType(id, doc.getString("type"))
                val remoteAddedAt = doc.getLong("addedAt") ?: now
                val remoteProgress = doc.getLong("episodeProgress")?.toInt() ?: 0
                val existing = localWlMap[id]
                val finalType = if (existing?.type?.equals("anime", ignoreCase = true) == true) "anime" else canonicalType
                val entity = AnimeEntity(
                    id = id,
                    title = doc.getString("title").orEmpty().ifBlank { existing?.title.orEmpty() },
                    coverImage = doc.getString("coverImage").orEmpty().ifBlank { existing?.coverImage.orEmpty() },
                    bannerImage = doc.getString("bannerImage") ?: existing?.bannerImage,
                    type = finalType,
                    status = if (existing != null && existing.addedAt > remoteAddedAt) existing.status else (doc.getString("status") ?: "PLAN_TO_WATCH"),
                    episodeProgress = maxOf(existing?.episodeProgress ?: 0, remoteProgress),
                    totalEpisodes = doc.getLong("totalEpisodes")?.toInt() ?: existing?.totalEpisodes,
                    score = doc.getDouble("score") ?: existing?.score ?: 0.0,
                    addedAt = maxOf(existing?.addedAt ?: 0L, remoteAddedAt)
                )
                animeDao.addToWatchlist(entity)
                localWlMap[id] = entity
            }
        } catch (e: Exception) {
            Log.w(TAG, "Legacy watchlist migration read skipped: ${e.message}")
        }

        try {
            val cwDocs = db.collection("users").document(uid).collection("continue_watching").get().await()
            for (doc in cwDocs.documents) {
                val animeId = doc.getLong("animeId")?.toInt() ?: doc.id.toIntOrNull() ?: continue
                val remoteLastWatchedAt = doc.getLong("lastWatchedAt") ?: 0L
                val existing = localCwMap[animeId]
                if (existing != null && existing.lastWatchedAt > remoteLastWatchedAt) continue
                val entity = ContinueWatchingEntity(
                    animeId = animeId,
                    title = doc.getString("title").orEmpty(),
                    coverImage = doc.getString("coverImage").orEmpty(),
                    bannerImage = doc.getString("bannerImage"),
                    episodeNumber = doc.getLong("episodeNumber")?.toInt() ?: 1,
                    episodeTitle = doc.getString("episodeTitle").orEmpty(),
                    progressSeconds = doc.getLong("progressSeconds")?.toInt() ?: 0,
                    totalSeconds = doc.getLong("totalSeconds")?.toInt() ?: 0,
                    isAnime = doc.getBoolean("isAnime") ?: false,
                    lastWatchedAt = if (remoteLastWatchedAt > 0L) remoteLastWatchedAt else now,
                    playerType = doc.getString("playerType").orEmpty()
                )
                animeDao.saveContinueWatching(entity)
                localCwMap[animeId] = entity
            }
        } catch (e: Exception) {
            Log.w(TAG, "Legacy continue_watching migration read skipped: ${e.message}")
        }
    }

    private suspend fun writeFullSnapshot(
        db: FirebaseFirestore,
        uid: String,
        watchlist: List<AnimeEntity>,
        continueWatching: List<ContinueWatchingEntity>,
        now: Long,
        syncPrefs: android.content.SharedPreferences
    ) {
        val wlMap = HashMap<String, Map<String, Any?>>()
        watchlist
            .sortedByDescending { it.addedAt }
            .take(MAX_WATCHLIST_ITEMS)
            .forEach { item ->
                wlMap[item.id.toString()] = hashMapOf(
                    "id" to item.id,
                    "title" to item.title,
                    "coverImage" to item.coverImage,
                    "bannerImage" to item.bannerImage,
                    "type" to normalizeWatchlistType(item.id, item.type),
                    "status" to item.status,
                    "episodeProgress" to item.episodeProgress,
                    "totalEpisodes" to item.totalEpisodes,
                    "score" to item.score,
                    "addedAt" to item.addedAt
                )
            }

        val cwMap = HashMap<String, Map<String, Any?>>()
        continueWatching
            .sortedByDescending { it.lastWatchedAt }
            .take(MAX_CONTINUE_WATCHING_ITEMS)
            .forEach { item ->
                cwMap[item.animeId.toString()] = hashMapOf(
                    "animeId" to item.animeId,
                    "title" to item.title,
                    "coverImage" to item.coverImage,
                    "bannerImage" to item.bannerImage,
                    "episodeNumber" to item.episodeNumber,
                    "episodeTitle" to item.episodeTitle,
                    "progressSeconds" to item.progressSeconds,
                    "totalSeconds" to item.totalSeconds,
                    "isAnime" to item.isAnime,
                    "lastWatchedAt" to item.lastWatchedAt,
                    "playerType" to item.playerType
                )
            }

        val payload = hashMapOf<String, Any>(
            "schemaVersion" to 2,
            "updatedAt" to now,
            "watchlist" to wlMap,
            "continueWatching" to cwMap
        )

        // Full overwrite (not merge) so deletions from watchlist/continue_watching propagate cleanly!
        stateDocRef(db, uid).set(payload).await()

        watchlistDirty.set(false)
        continueWatchingDirty.set(false)
        syncPrefs.edit()
            .putLong(KEY_LAST_CW_FLUSH_MS, now)
            .putBoolean(KEY_DIRTY_WATCHLIST, false)
            .putBoolean(KEY_DIRTY_CW, false)
            .apply()
        Log.d(TAG, "Flushed single-doc sync/state (wl=${wlMap.size}, cw=${cwMap.size})")
    }

    private fun markDirty(watchlist: Boolean = false, continueWatching: Boolean = false) {
        val ctx = appContext
        if (watchlist) watchlistDirty.set(true)
        if (continueWatching) continueWatchingDirty.set(true)
        ctx?.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)?.edit()?.apply {
            if (watchlist) putBoolean(KEY_DIRTY_WATCHLIST, true)
            if (continueWatching) putBoolean(KEY_DIRTY_CW, true)
            apply()
        }
    }

    private fun scheduleDebouncedWatchlistFlush() {
        debouncedFlushJob?.cancel()
        debouncedFlushJob = syncScope.launch {
            delay(WATCHLIST_DEBOUNCE_MS)
            val ctx = appContext ?: return@launch
            flushPendingCloudSync(ctx, force = true)
        }
    }

    /**
     * Flushes dirty local Room DB changes to `users/{uid}/sync/state` in ONE single write.
     * - Watchlist changes flush promptly (45s debounce or on app background).
     * - Continue Watching-only changes are throttled to once per 6 hours to fit Spark free tier.
     */
    fun flushPendingCloudSync(context: Context, force: Boolean = false) {
        val uid = ProfileSyncManager.currentUserUid.value ?: activeFlushUid ?: return
        val db = firestore ?: return
        val ctx = context.applicationContext
        appContext = ctx

        val wlDirty = watchlistDirty.get()
        val cwDirty = continueWatchingDirty.get()
        if (!wlDirty && !cwDirty) return

        val prefs = ctx.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastCwFlush = prefs.getLong(KEY_LAST_CW_FLUSH_MS, 0L)
        val canFlush = force || wlDirty || (now - lastCwFlush !in 0 until CW_CLOUD_FLUSH_INTERVAL_MS)
        if (!canFlush) return

        syncScope.launch {
            try {
                val dao = AnimeDatabase.getDatabase(ctx).animeDao()
                writeFullSnapshot(db, uid, dao.getAllWatchlistOnce(), dao.getAllContinueWatchingOnce(), now, prefs)
            } catch (e: Exception) {
                Log.w(TAG, "Coalesced cloud flush deferred: ${e.message}")
            }
        }
    }

    // ==========================================
    // Outbound mutation methods (Local -> Coalesced Single-Doc Cloud Flush)
    // ==========================================

    @Suppress("UNUSED_PARAMETER")
    fun onSaveWatchlist(entity: AnimeEntity) {
        if (ProfileSyncManager.currentUserUid.value == null) return
        markDirty(watchlist = true)
        scheduleDebouncedWatchlistFlush()
    }

    @Suppress("UNUSED_PARAMETER")
    fun onDeleteWatchlist(id: Int) {
        if (ProfileSyncManager.currentUserUid.value == null) return
        markDirty(watchlist = true)
        scheduleDebouncedWatchlistFlush()
    }

    fun onClearWatchlist() {
        if (ProfileSyncManager.currentUserUid.value == null) return
        markDirty(watchlist = true)
        scheduleDebouncedWatchlistFlush()
    }

    @Suppress("UNUSED_PARAMETER")
    fun onSaveContinueWatching(entity: ContinueWatchingEntity) {
        if (ProfileSyncManager.currentUserUid.value == null) return
        markDirty(continueWatching = true)
        val ctx = appContext ?: return
        val prefs = ctx.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
        val lastCwFlush = prefs.getLong(KEY_LAST_CW_FLUSH_MS, 0L)
        val now = System.currentTimeMillis()
        // Never spam writes per movie/tick; flush at most once every 6h in background!
        if (now - lastCwFlush !in 0 until CW_CLOUD_FLUSH_INTERVAL_MS) {
            flushPendingCloudSync(ctx, force = false)
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun onDeleteContinueWatching(animeId: Int) {
        if (ProfileSyncManager.currentUserUid.value == null) return
        markDirty(continueWatching = true)
        val ctx = appContext ?: return
        flushPendingCloudSync(ctx, force = false)
    }

    fun onClearContinueWatching() {
        if (ProfileSyncManager.currentUserUid.value == null) return
        markDirty(continueWatching = true)
        val ctx = appContext ?: return
        flushPendingCloudSync(ctx, force = true)
    }

    fun onUserThemeChanged(theme: String) {
        val uid = ProfileSyncManager.currentUserUid.value ?: return
        val db = firestore ?: return

        syncScope.launch {
            try {
                val data = hashMapOf<String, Any>(
                    "activeTheme" to theme,
                    "updatedAt" to System.currentTimeMillis()
                )
                db.collection("users").document(uid)
                    .set(data, SetOptions.merge())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to sync user theme to Firestore: ${e.message}")
            }
        }
    }

    fun onUserSignedOut(context: Context) {
        val ctx = context.applicationContext
        val uid = ProfileSyncManager.currentUserUid.value ?: activeFlushUid
        val db = firestore
        val hadDirty = watchlistDirty.get() || continueWatchingDirty.get()

        debouncedFlushJob?.cancel()
        debouncedFlushJob = null
        watchlistListener?.remove()
        continueWatchingListener?.remove()
        watchlistListener = null
        continueWatchingListener = null
        activeFlushUid = null

        val prefs = ctx.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_LAST_SESSION_SYNC_MS)
            .remove(KEY_LAST_SESSION_SYNC_UID)
            .remove(KEY_LAST_PROFILE_META_MS)
            .remove(KEY_LAST_PROFILE_META_UID)
            .remove(KEY_LAST_CW_FLUSH_MS)
            .remove(KEY_MIGRATED_V2_UID)
            .remove(KEY_DIRTY_WATCHLIST)
            .remove(KEY_DIRTY_CW)
            .apply()

        syncScope.launch {
            try {
                val animeDao = AnimeDatabase.getDatabase(ctx).animeDao()
                // Flush pending progress once BEFORE wiping local DB on explicit sign-out
                if (hadDirty && uid != null && db != null) {
                    runCatching {
                        writeFullSnapshot(
                            db,
                            uid,
                            animeDao.getAllWatchlistOnce(),
                            animeDao.getAllContinueWatchingOnce(),
                            System.currentTimeMillis(),
                            prefs
                        )
                    }
                }
                watchlistDirty.set(false)
                continueWatchingDirty.set(false)
                animeDao.clearWatchlist()
                animeDao.clearContinueWatching()
            } catch (e: Exception) {
                Log.w(TAG, "Error cleaning local database on sign-out", e)
            }
        }
    }
}
